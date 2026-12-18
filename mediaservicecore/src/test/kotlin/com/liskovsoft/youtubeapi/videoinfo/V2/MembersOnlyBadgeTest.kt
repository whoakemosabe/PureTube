package com.liskovsoft.youtubeapi.videoinfo.V2

import org.junit.Assert.*
import org.junit.Test

/** Shapes taken from live WEB and TVHTML5 replies for a members-only upload (Dec 2026). */
class MembersOnlyBadgeTest {
    private fun lockup(badges: String) = searchPage("""{
        "contents":[{"lockupViewModel":{
            "contentId":"abcdefghijk","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
            "metadata":{"lockupMetadataViewModel":{"title":{"content":"Title"},
                "metadata":{"contentMetadataViewModel":{"metadataRows":[
                    {"metadataParts":[{"text":{"content":"21 hours ago"}}]} $badges
                ]}}}},
            "rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"watchEndpoint":{"videoId":"abcdefghijk"}}}}}
        }}]}
    """).items.single()

    @Test fun webLockupMembersBadge() {
        val item = lockup(""",{"badges":[{"badgeViewModel":{"badgeText":"Members only","badgeStyle":"BADGE_MEMBERS_ONLY","iconName":"SPONSORSHIP_STAR"}}]}""")
        assertTrue(item.membersOnly)
        assertEquals("21 hours ago", item.published)
    }

    @Test fun plainLockupIsNotMembersOnly() {
        assertFalse(lockup("").membersOnly)
        assertFalse(lockup(""",{"badges":[{"badgeViewModel":{"badgeText":"New","badgeStyle":"BADGE_DEFAULT"}}]}""").membersOnly)
    }

    @Test fun tvTileMembersBadge() {
        val item = searchPage("""{"contents":[{"tileRenderer":{
            "contentId":"abcdefghijk","contentType":"TILE_CONTENT_TYPE_VIDEO",
            "onSelectCommand":{"watchEndpoint":{"videoId":"abcdefghijk"}},
            "metadata":{"tileMetadataRenderer":{"title":{"simpleText":"Title"},"lines":[
                {"lineRenderer":{"items":[{"lineItemRenderer":{"text":{"simpleText":"21h ago"}}}]}},
                {"lineRenderer":{"items":[{"lineItemRenderer":{"badge":{"metadataBadgeRenderer":{
                    "icon":{"iconType":"SPONSORSHIP_STAR"},"style":"BADGE_STYLE_TYPE_MEMBERS_ONLY","label":"Members only"}}}}]}}
            ]}}
        }}]}""").items.single()
        assertTrue(item.membersOnly)
    }

    @Test fun aMenuEntryDoesNotMarkTheCard() {
        val item = searchPage("""{"contents":[{"videoRenderer":{"videoId":"abcdefghijk","title":{"simpleText":"T"},
            "menu":{"menuRenderer":{"items":[{"style":"BADGE_STYLE_TYPE_MEMBERS_ONLY"}]}}}}]}""").items.single()
        assertFalse(item.membersOnly)
    }

    @Test fun watchPageReadsTheBadgeOnWebAndTv() {
        val web = watchPage("""{"contents":{"twoColumnWatchNextResults":{"results":{"results":{"contents":[
            {"videoPrimaryInfoRenderer":{"title":{"runs":[{"text":"T"}]},"badges":[{"metadataBadgeRenderer":{
                "icon":{"iconType":"SPONSORSHIP_STAR"},"style":"BADGE_STYLE_TYPE_MEMBERS_ONLY","label":"Members only"}}]}}
        ]}}}}}""", "abcdefghijk")
        assertTrue(web.membersOnly)
        val tv = watchPage("""{"contents":{"singleColumnWatchNextResults":{"results":{"results":{"contents":[
            {"itemSectionRenderer":{"contents":[{"videoMetadataRenderer":{"title":{"simpleText":"T"},"videoId":"abcdefghijk",
                "badges":[{"metadataBadgeRenderer":{"style":"BADGE_STYLE_TYPE_MEMBERS_ONLY","label":"Members only"}}]}}]}}
        ]}}}}}""", "abcdefghijk")
        assertTrue(tv.membersOnly)
        val plain = watchPage("""{"contents":{"twoColumnWatchNextResults":{"results":{"results":{"contents":[
            {"videoPrimaryInfoRenderer":{"title":{"runs":[{"text":"T"}]}}}]}}}}}""", "abcdefghijk")
        assertFalse(plain.membersOnly)
    }
}
