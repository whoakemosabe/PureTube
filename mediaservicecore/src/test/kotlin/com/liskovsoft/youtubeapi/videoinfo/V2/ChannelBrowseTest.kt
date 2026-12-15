package com.liskovsoft.youtubeapi.videoinfo.V2
import org.junit.Assert.*
import org.junit.Test
class ChannelBrowseTest {
    @Test fun preservesMetadataAndServerTabParameters() {
        val p = channelPage("""{"metadata":{"channelMetadataRenderer":{"externalId":"UC1","title":"Name","description":"About"}},"tabs":[{"tabRenderer":{"title":"Videos","endpoint":{"browseEndpoint":{"browseId":"UC1","params":"opaque"}}}}]}""")
        assertEquals("Name", p.title); assertEquals("opaque", p.page.tabs.single().params)
        val q = channelQuery("UC1", params = p.page.tabs.single().params, search = "a\"b")
        assertEquals("a\"b", jsonObject(q.body)!!.text("query")); assertEquals("opaque", jsonObject(q.body)!!.text("params"))
        assertEquals("", channelQuery("bad/id").url)
    }

    /** Live 2026-10 structure: the header wraps the view model, pageHeaderRenderer.content.pageHeaderViewModel. */
    @Test fun readsTheWrappedPageHeaderRendererChannelHeader() {
        val page = channelPage("""{"header":{"pageHeaderRenderer":{"pageTitle":"Wrapped","content":{"pageHeaderViewModel":{"title":{"dynamicTextViewModel":{"text":{"content":"Wrapped"}}},"image":{"decoratedAvatarViewModel":{"avatar":{"avatarViewModel":{"image":{"sources":[{"url":"https://yt3.googleusercontent.com/avatar=s120"}]}}}}},"metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"@handle"}}]},{"metadataParts":[{"text":{"content":"2.68M subscribers"}},{"text":{"content":"6.1K videos"}}]}]}},"banner":{"imageBannerViewModel":{"image":{"sources":[{"url":"https://yt3.googleusercontent.com/banner=s170"}]}}}}}}}}""".trimIndent())
        assertEquals("Wrapped", page.title)
        assertEquals("@handle", page.handle)
        assertEquals("2.68M subscribers", page.subscriberCount)
        assertEquals("6.1K videos", page.videoCount)
        assertEquals("https://yt3.googleusercontent.com/avatar=s120", page.thumbnail)
        assertEquals("https://yt3.googleusercontent.com/banner=s170", page.banner)
    }

    @Test fun pageTitleFallsBackWhenTheViewModelIsMissing() {
        val page = channelPage("""{"header":{"pageHeaderRenderer":{"pageTitle":"OnlyTitle"}}}""")
        assertEquals("OnlyTitle", page.title)
    }

    /** Channel playlists tabs answer with lockupViewModel items; metadata rows feed the author. */
    @Test fun readsLockupViewModelPlaylistItems() {
        val page = browsePage("""{"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"title":"Playlists","selected":true,"content":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[{"gridRenderer":{"items":[{"lockupViewModel":{"contentId":"PL1","contentType":"LOCKUP_CONTENT_TYPE_PLAYLIST","onSelectCommand":{"innertubeCommand":{"browseEndpoint":{"browseId":"PL1","params":"pp"}}},"contentImage":{"collectionThumbnailViewModel":{"primaryThumbnail":{"thumbnailViewModel":{"image":{"sources":[{"url":"https://i.ytimg.com/vi/a/webp"}]}}}}},"thumbnailBadgeViewModel":{"text":"10 videos","badgeStyle":"DEFAULT"},"metadata":{"lockupMetadataViewModel":{"title":{"content":"Playlist One"},"metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"Owner"},"navigationEndpoint":{"browseEndpoint":{"browseId":"UCowner"}}}]},{"metadataParts":[{"text":{"content":"100K views"}}]}]}}}}}}]}}]}}]}}}}]}}}""".trimIndent())
        val item = page.items.single()
        assertEquals("playlist", item.kind); assertEquals("PL1", item.id); assertEquals("Playlist One", item.title)
        assertNull(item.playlistId); assertEquals("Owner", item.author)
        assertEquals("10 videos", item.videoCountText); assertEquals("100K views", item.viewCount)
        assertEquals("https://i.ytimg.com/vi/a/webp", item.thumbnail)
    }

    @Test fun readsTheJoinButtonFromTheModernHeader() {
        val join = channelPage("""{"header":{"pageHeaderRenderer":{"pageTitle":"A","content":{"pageHeaderViewModel":{"actions":{"flexibleActionsViewModel":{"actionsRows":[{"actions":[{"buttonViewModel":{"title":"Subscribe"}},{"buttonViewModel":{"title":"Join"}}]}]}}}}}}}""")
        assertTrue(join.joinable)
        val plain = channelPage("""{"header":{"pageHeaderRenderer":{"pageTitle":"A","content":{"pageHeaderViewModel":{"actions":{"flexibleActionsViewModel":{"actionsRows":[{"actions":[{"buttonViewModel":{"title":"Subscribe"}}]}]}}}}}}}""")
        assertFalse(plain.joinable)
    }

    @Test fun readsTheOldSponsorButton() {
        assertTrue(channelPage("""{"header":{"c4TabbedHeaderRenderer":{"channelId":"UC1","title":"A","sponsorButton":{"buttonRenderer":{"text":{"simpleText":"Join"}}}}}}""").joinable)
    }

    @Test fun membersPlaylistIdSwapsTheChannelPrefix() {
        assertEquals("UUMOXuqSBlHAE6Xw-yeJA0Tunw", membersPlaylistId("UCXuqSBlHAE6Xw-yeJA0Tunw"))
        assertNull(membersPlaylistId("@handle"))
        assertNull(membersPlaylistId("UC"))
    }

    @Test fun membershipAnswerReadsThePlayerVerdict() {
        assertEquals(true, membershipAnswer("OK", null))
        assertEquals(false, membershipAnswer("UNPLAYABLE", "Join this channel to get access to members-only content like this video, and other exclusive perks."))
        assertNull(membershipAnswer("LOGIN_REQUIRED", "Sign in to confirm your age"))
        assertNull(membershipAnswer(null, null))
    }

    @Test fun membershipIsUnknownWhenSignedOut() {
        assertNull(membershipActive("dQw4w9WgXcQ", RequestContext(), object : HttpClient {
            override fun execute(request: HttpRequest): HttpReply = error("no request expected")
        }))
    }

    @Test fun membershipAsksTheAccountsTvPlayerWithTheSignatureTimestamp() {
        val requests = mutableListOf<HttpRequest>()
        val scripts = object : PlayerScriptProvider {
            override fun script(videoId: String, context: RequestContext, fresh: Boolean) =
                ReadResult(PlayerScript("https://www.youtube.com/s/player/test/base.js", "signatureTimestamp:20796"))
        }
        fun ask(body: String): Pair<Boolean?, String> {
            var detail = ""
            val member = membershipActive("dQw4w9WgXcQ", RequestContext("account", "access"), object : HttpClient {
                override fun execute(request: HttpRequest): HttpReply { requests += request; return HttpReply(200, body) }
            }, scripts) { detail = it }
            return member to detail
        }
        assertEquals(true, ask("""{"playabilityStatus":{"status":"OK"}}""").first)
        val request = requests.single()
        assertEquals("Bearer access", request.headers["Authorization"])
        val root = jsonObject(request.body)!!
        assertEquals("Samsung", root.path("context", "client")?.text("deviceMake"))
        assertEquals(20796, root.path("playbackContext", "contentPlaybackContext")?.int("signatureTimestamp"))
        val wall = ask("""{"playabilityStatus":{"status":"UNPLAYABLE","reason":"Join this channel to get access to members-only content like this video, and other exclusive perks."}}""")
        assertEquals(false, wall.first)
        assertTrue(wall.second.startsWith("status=UNPLAYABLE"))
    }
}
