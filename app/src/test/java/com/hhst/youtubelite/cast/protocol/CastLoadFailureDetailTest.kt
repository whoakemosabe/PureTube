package com.hhst.youtubelite.cast.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CastLoadFailureDetailTest {

    @Test
    fun keepsTheReceiversCodeAndReason() {
        assertEquals("detailedErrorCode=104 reason=INVALID_REQUEST",
            CastV2Session.loadFailureDetail(104, "INVALID_REQUEST"))
        assertEquals("detailedErrorCode=321", CastV2Session.loadFailureDetail(321, ""))
    }

    @Test
    fun dropsFreeTextReasonsAndEmptyPayloads() {
        assertNull(CastV2Session.loadFailureDetail(null, "see http://192.168.1.5/x"))
        assertNull(CastV2Session.loadFailureDetail(null, null))
    }
}
