package com.liskovsoft.youtubeapi.videoinfo.V2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentTurnedOffTest {
    private fun page(vararg items: String) = commentPage(
        """{"onResponseReceivedEndpoints":[{"reloadContinuationItemsCommand":{"continuationItems":[${items.joinToString(",")}]}}]}""")

    @Test fun aTurnedOffMessageClosesTheDiscussionAndDropsTheCreateKey() {
        val page = page(
            """{"messageRenderer":{"text":{"simpleText":"Comments are turned off. Learn more"}}}""",
            """{"commentsHeaderRenderer":{"countText":{"simpleText":"17 Comments"},
                "createRenderer":{"commentSimpleboxRenderer":{"submitButton":{"buttonRenderer":{"serviceEndpoint":
                {"createCommentEndpoint":{"createCommentParams":"create"}}}}}}}}""",
        )
        assertTrue(page.turnedOff)
        assertNull(page.createKey)
        assertEquals("17 Comments", page.total)
    }

    @Test fun anOpenDiscussionKeepsItsCountFromThePage() {
        val page = page("""{"commentsHeaderRenderer":{"countText":{"simpleText":"3 Comments"}}}""")
        assertFalse(page.turnedOff)
        assertEquals("3 Comments", page.total)
    }
}
