package dev.hopline.steam

import dev.hopline.api.transport.SlowRelayContext.Side
import dev.hopline.steam.SteamAdvice.Result
import dev.hopline.steam.SteamAdvice.Steam
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SteamAdviceTest {
    @Test
    fun guestWithoutSteamIsToldToOpenIt() {
        assertEquals(Result.GUEST_MISSING, SteamAdvice.decide(Side.GUEST, Steam.MISSING, true))
        assertEquals(Result.GUEST_MISSING, SteamAdvice.decide(Side.GUEST, Steam.MISSING, false))
    }

    @Test
    fun guestWithSteamAsksTheHost() {
        assertEquals(Result.HOST_MISSING_FOR_GUEST, SteamAdvice.decide(Side.GUEST, Steam.AVAILABLE, false))
    }

    @Test
    fun steamOnBothSidesThatFailedOnlyLogs() {
        assertEquals(Result.LOG_ONLY, SteamAdvice.decide(Side.GUEST, Steam.AVAILABLE, true))
        assertTrue(SteamAdvice.advice(Result.LOG_ONLY)!!.logOnly)
    }

    @Test
    fun hostSpeaksOnlyWhenItsOwnSteamIsMissing() {
        assertEquals(Result.HOST_MISSING, SteamAdvice.decide(Side.HOST, Steam.MISSING, null))
        assertEquals(Result.NONE, SteamAdvice.decide(Side.HOST, Steam.AVAILABLE, null))
    }

    @Test
    fun steamOffSaysNothing() {
        for (side in Side.entries) assertEquals(Result.NONE, SteamAdvice.decide(side, Steam.OFF, false))
        assertNull(SteamAdvice.advice(Result.NONE))
    }

    @Test
    fun statusMapping() {
        assertEquals(Steam.AVAILABLE, SteamAdvice.steamFromStatus(null))
        assertEquals(Steam.MISSING, SteamAdvice.steamFromStatus("hopline.steam.status.not_running"))
        assertEquals(Steam.MISSING, SteamAdvice.steamFromStatus("hopline.steam.status.not_installed"))
        assertEquals(Steam.OFF, SteamAdvice.steamFromStatus(SteamService.STATUS_UNSUPPORTED))
    }
}
