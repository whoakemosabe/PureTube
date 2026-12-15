package com.liskovsoft.youtubeapi.videoinfo.V2

data class ChannelPage(val id: String?, val title: String?, val description: String?, val thumbnail: String?, val subscriberCount: String?, val page: BrowsePage,
    val handle: String? = null, val banner: String? = null, val videoCount: String? = null, val subscribed: Boolean? = null,
    /** The header offers a channel membership (its Join button). False also means the page didn't say. */
    val joinable: Boolean = false)

/** Members-only uploads of channel `UC…` are the auto playlist `UUMO…`; null for any other id. */
fun membersPlaylistId(channelId: String): String? =
    channelId.takeIf { it.startsWith("UC") && it.length > 2 && videoIdAccepted(it) }?.let { "UUMO" + it.substring(2) }
/**
 * Whether the signed-in account is a member: asks the account's TV player for one of the
 * channel's members-only videos. True when it answers OK, false when it names the members
 * wall, null when it can't tell (signed out, a network or sign-in failure, another refusal).
 */
fun membershipActive(videoId: String, context: RequestContext, http: HttpClient): Boolean? {
    if (context.accessToken.isNullOrBlank()) return null
    val query = playerQuery(PlayerClient.TV, videoId, context.visitor)
    if (query.url.isEmpty()) return null
    val root = requestObject(contextualQuery(query, context), http).value ?: return null
    val answer = playerAnswer(root)
    return membershipAnswer(answer.status, answer.reason)
}

internal fun membershipAnswer(status: String?, reason: String?): Boolean? = when {
    status == "OK" -> true
    playerAccessRestriction(status, reason) == PlayerAccessRestriction.MEMBERS_ONLY -> false
    else -> null
}
fun channelPage(body: String, channelId: String? = null): ChannelPage = channelPage(jsonObject(body), channelId)

internal fun channelPage(root: Json.Obj?, channelId: String?): ChannelPage {
    val metadata = root?.objects("channelMetadataRenderer")?.firstOrNull()
    val header = root?.objects("c4TabbedHeaderRenderer")?.firstOrNull()
    val channelHeader = root?.objects("channelHeaderRenderer")?.firstOrNull()
    val wrapped = root?.objects("pageHeaderRenderer")?.firstOrNull()
    val modern = root?.objects("pageHeaderViewModel")?.firstOrNull()
    val labels = modern?.path("metadata", "contentMetadataViewModel")?.let { content ->
        content.objects("text").mapNotNull { it.text("content") }
    }.orEmpty() + channelHeader?.obj("subtitle")?.objects("lineItemRenderer")
        .orEmpty().mapNotNull { it.display("text") }
    val viewerSubscription = root?.let { current ->
        (channelId ?: metadata?.text("externalId") ?: header?.text("channelId"))?.let {
            viewerEntityState(current, ViewerEntityKind.SUBSCRIPTION, it)
        }
    }
    val subscribed = if (viewerSubscription != null) viewerSubscription.state?.toBooleanStrictOrNull() else
        channelHeader?.objects("subscribeButtonRenderer")?.firstOrNull()?.bool("subscribed")
        ?: root?.objects("subscribeButtonRenderer")?.firstOrNull()?.bool("subscribed")
        ?: root?.objects("toggleButtonRenderer")?.firstOrNull { toggle ->
            toggle.objects("subscribeEndpoint").isNotEmpty() || toggle.objects("unsubscribeEndpoint").isNotEmpty()
        }?.bool("isToggled")
    return ChannelPage(metadata?.text("externalId") ?: header?.text("channelId") ?: channelId,
        metadata?.text("title") ?: header?.text("title") ?: channelHeader?.display("title") ?: modern?.objects("dynamicTextViewModel")?.firstOrNull()?.display("text")
            ?: wrapped?.text("pageTitle"),
        metadata?.text("description") ?: channelHeader?.objects("aboutChannelViewModel")?.firstOrNull()?.text("description")
            ?: channelHeader?.objects("selectableTextRenderer")?.firstOrNull()?.display("compactDescription")
            ?: modern?.objects("descriptionPreviewViewModel")?.firstOrNull()?.display("description"),
        metadata?.thumbnail("avatar") ?: header?.thumbnail("avatar") ?: channelHeader?.thumbnail("avatar")
            ?: modern?.objects("avatarViewModel")?.firstOrNull()?.thumbnail("image"),
        header?.display("subscriberCountText") ?: labels.firstOrNull { it.contains("subscriber", true) }, browsePage(root),
        header?.display("channelHandleText") ?: labels.firstOrNull { it.startsWith("@") },
        header?.thumbnail("banner") ?: channelHeader?.thumbnail("backgroundImage")
            ?: modern?.objects("imageBannerViewModel")?.firstOrNull()?.thumbnail("image"),
        header?.display("videosCountText") ?: labels.firstOrNull { it.contains("video", true) }, subscribed,
        joinable(header, channelHeader, wrapped, modern))
}

/** A Join button in any header shape: the old sponsor button, or a header action titled Join. */
private fun joinable(vararg headers: Json.Obj?): Boolean = headers.any { header ->
    header != null && (header.objects("sponsorButton").isNotEmpty() ||
        header.objects("sponsorshipsOfferEndpoint").isNotEmpty() ||
        header.objects("buttonViewModel").any { it.text("title").equals("Join", true) } ||
        header.objects("buttonRenderer").any { it.display("text").equals("Join", true) })
}
fun channelQuery(channelId: String, context: RequestContext = RequestContext(), params: String? = null,
    continuation: String? = null, search: String? = null): PlayerQuery {
    if (!videoIdAccepted(channelId)) return PlayerQuery("", emptyMap(), "")
    if (search == null || continuation != null) return browseQuery(channelId, context, params, continuation)
    return youtubeQuery(YOUTUBE_API + "browse", payload("browseId" to channelId, "params" to (params ?: "EgZzZWFyY2jyBgQKAloA"), "query" to search), context)
}
fun loadChannel(channelId: String, context: RequestContext = RequestContext(), params: String? = null, continuation: String? = null,
    search: String? = null, http: HttpClient = JvmHttpClient()): ReadResult<ChannelPage> {
    val result = requestObject(channelQuery(channelId, context, params, continuation, search).withCompactResponse(), http)
    return if (result.ok) ReadResult(channelPage(result.value!!, channelId)) else ReadResult(error = result.error)
}

/** `@handle` names resolve through the navigation endpoint; a plain channel id passes through. */
fun resolveChannelId(id: String, context: RequestContext = RequestContext(), http: HttpClient = JvmHttpClient()): ReadResult<String> {
    if (!id.startsWith("@")) return ReadResult(id)
    val template = channelQuery("UC", context)
    val root = jsonObject(template.body) ?: return ReadResult(error = RequestError(RequestFailure.PARSE, "channel_not_found"))
    val fields = LinkedHashMap(root.fields)
    fields.remove("browseId")
    fields["url"] = Json.Str("https://www.youtube.com/" + id)
    val reply = requestObject(template.copy(url = YOUTUBE_API + "navigation/resolve_url", body = Json.Obj(fields).encode()), http)
    if (!reply.ok) return ReadResult(error = reply.error)
    val resolved = reply.value!!.objects("browseEndpoint").firstNotNullOfOrNull { it.text("browseId") }
        ?: return ReadResult(error = RequestError(RequestFailure.PARSE, "channel_not_found"))
    return ReadResult(resolved)
}
