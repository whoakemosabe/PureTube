package com.hhst.youtubelite.data.media

import com.liskovsoft.youtubeapi.videoinfo.V2.browsePage
import org.junit.Assert.assertEquals
import org.junit.Test

class TileViewCountsTest {
    // Shape of a TVHTML5 tile from FEtopics_gaming, 2026-12-05 (count after a play icon, word only in the label).
    private fun tile(count: String, label: String) = """{"contents":{"tvBrowseRenderer":{"content":{"tvSurfaceContentRenderer":{"content":{"sectionListRenderer":{"contents":[{"shelfRenderer":{"title":{"simpleText":"Trending videos"},"content":{"horizontalListRenderer":{"items":[{"tileRenderer":{"style":"TILE_STYLE_YTLR_DEFAULT","header":{"tileHeaderRenderer":{"thumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/vi/rCXwcQDtZM4/hq720.jpg","width":640,"height":360}]},"thumbnailOverlays":[{"thumbnailOverlayTimeStatusRenderer":{"text":{"simpleText":"18:01"},"style":"DEFAULT"}}]}},"metadata":{"tileMetadataRenderer":{"title":{"simpleText":"ROBLOX SNIPE FOR ANIMALS!"},"lines":[{"lineRenderer":{"items":[{"lineItemRenderer":{"text":{"simpleText":"Foltyn"}}},{"lineItemRenderer":{"text":{"simpleText":"   "}}},{"lineItemRenderer":{"icon":{"iconType":"PLAY_ARROW_OUTLINED"}}},{"lineItemRenderer":{"text":{"accessibility":{"accessibilityData":{"label":"$label"}},"simpleText":"$count"}}},{"lineItemRenderer":{"text":{"simpleText":"   "}}},{"lineItemRenderer":{"text":{"accessibility":{"accessibilityData":{"label":"15 hours ago"}},"simpleText":"15h ago"}}}]}}]}},"contentId":"rCXwcQDtZM4","contentType":"TILE_CONTENT_TYPE_VIDEO","onSelectCommand":{"watchEndpoint":{"videoId":"rCXwcQDtZM4"}}}}]}}}}]}}}}}}}"""

    private fun video(body: String) = browsePage(body).let { page -> (page.items + page.groups.flatMap { it.items }) }
        .first { it.id == "rCXwcQDtZM4" }

    @Test fun bareTileCountGetsItsWordBack() {
        val item = video(TileViewCounts.normalize(tile("724K", "724 thousand views")))
        assertEquals("724K views", item.viewCount)
        assertEquals("15h ago", item.published)
        assertEquals("Foltyn", item.author)
    }

    @Test fun liveTileCountReadsAsWatching() {
        assertEquals("1.4K watching", video(TileViewCounts.normalize(tile("1.4K", "1.4 thousand watching"))).viewCount)
    }

    @Test fun textThatAlreadyHasItsWordIsUntouched() {
        val body = tile("12M views", "12 million views")
        assertEquals(body, TileViewCounts.normalize(body))
    }

    @Test fun textFirstOrderIsHandledToo() {
        val body = """{"simpleText":"724K","accessibility":{"accessibilityData":{"label":"724 thousand views"}}} PLAY_ARROW"""
        assertEquals("""{"simpleText":"724K views","accessibility":{"accessibilityData":{"label":"724 thousand views"}}} PLAY_ARROW""",
            TileViewCounts.normalize(body))
    }
}
