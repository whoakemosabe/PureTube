package com.hhst.youtubelite.tv.browse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvAccountsTest {
    private val two = listOf(TvAccount("me", "Matt", "matt@example.com", null), TvAccount("brand", "Brand", null, null))

    @Test fun everyAccountThenTheWaysOut() {
        assertEquals(
            listOf(TvAccountPick.Use("me"), TvAccountPick.Use("brand"), TvAccountPick.OnThisDevice,
                TvAccountPick.AnotherGoogleAccount, TvAccountPick.SignOut),
            accountMenuRows(TvAccounts(two, selectedId = "me")),
        )
    }

    @Test fun theAccountInUseIsMarked() {
        val accounts = TvAccounts(two, selectedId = "brand")
        assertTrue(accounts.inUse(TvAccountPick.Use("brand")))
        assertFalse(accounts.inUse(TvAccountPick.Use("me")))
        assertFalse(accounts.inUse(TvAccountPick.OnThisDevice))
    }

    @Test fun onThisDeviceWinsOverTheSavedSelection() {
        val accounts = TvAccounts(two, selectedId = "me", onThisDevice = true)
        assertTrue(accounts.inUse(TvAccountPick.OnThisDevice))
        assertFalse(accounts.inUse(TvAccountPick.Use("me")))
    }
}
