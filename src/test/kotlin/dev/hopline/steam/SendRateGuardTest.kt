package dev.hopline.steam

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SendRateGuardTest {
    private val kb = 1024
    private val cap = 2048 * kb

    @Test
    fun `a clean link stays at the cap and logs nothing`() {
        val g = SendRateGuard(cap)
        repeat(5) { assertNull(g.update(1f, 1f, 0, 100f * kb)) }
        assertEquals(cap, g.rate)
    }

    @Test
    fun `loss lowers by 30 percent down to the floor, then a clean link climbs back to the cap`() {
        val g = SendRateGuard(cap)
        assertEquals((cap * 0.7).toInt(), g.update(0.95f, 1f, 0, 0f))
        assertTrue(g.lastReason.startsWith("packet loss"))
        repeat(20) { g.update(1f, 0.90f, 0, 0f) }
        assertEquals(SendRateGuard.DEFAULT_FLOOR, g.rate, "never below 256 KB/s")
        var steps = 0
        while (g.rate < cap && steps < 100) {
            g.update(1f, 1f, 0, 0f)
            steps++
        }
        assertEquals(cap, g.rate)
        assertTrue(steps in 10..30, "about +10% per clean interval: $steps steps")
    }

    @Test
    fun `unmeasured quality is ignored`() {
        val g = SendRateGuard(cap)
        assertNull(g.update(-1f, -1f, 0, 0f))
        assertEquals(cap, g.rate)
    }

    @Test
    fun `a growing queue lowers the rate only when the link sends below the rate`() {
        val burst = SendRateGuard(cap)
        // Queue growing while sending at the full rate: just a burst, keep the rate.
        listOf(100, 300, 600, 900).forEach { assertNull(burst.update(1f, 1f, it * kb, cap.toFloat())) }
        assertEquals(cap, burst.rate)

        val slow = SendRateGuard(cap)
        assertNull(slow.update(1f, 1f, 100 * kb, 500f * kb))
        assertNull(slow.update(1f, 1f, 300 * kb, 500f * kb))
        assertEquals((cap * 0.7).toInt(), slow.update(1f, 1f, 600 * kb, 500f * kb))
        assertTrue(slow.lastReason.startsWith("queue growing"))
    }

    @Test
    fun `a cap below the floor is kept`() {
        val g = SendRateGuard(128 * kb)
        g.update(0.5f, 0.5f, 0, 0f)
        assertEquals(128 * kb, g.rate)
    }
}
