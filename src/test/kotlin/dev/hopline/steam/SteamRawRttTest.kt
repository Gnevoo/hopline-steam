package dev.hopline.steam

import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Steam's own round trip on one PC, without Hopline's bridges or TCP: 8 bytes echoed between the
 * two ends of a P2P connection to our own account, both polled in a tight loop. Tells Steam's
 * latency apart from ours. HOPLINE_STEAM_BENCH=1 only.
 */
class SteamRawRttTest {
    @Test
    fun `raw steam round trip`() {
        if (System.getenv("HOPLINE_STEAM_BENCH") != "1") return
        val steam = SteamService.acquire()
        try {
            val ls = steam.createListenSocketP2P(SteamService.VIRTUAL_PORT + 1)
            val accepted = CompletableFuture<Int>()
            SteamService.addListener(ls) { accepted.complete(it) }
            val a = steam.connectP2P(steam.steamId, SteamService.VIRTUAL_PORT + 1)
            val b = accepted.get(15, TimeUnit.SECONDS)
            assertTrue(SteamService.awaitConnected(steam, a, 15_000, "test") != null)
            assertTrue(SteamService.awaitConnected(steam, b, 15_000, "test") != null)
            val la = SteamService.SteamLink(steam, a)
            val lb = SteamService.SteamLink(steam, b)
            val msg = ByteArray(8)
            val rtts = ArrayList<Double>()
            repeat(300) { i ->
                val t0 = System.nanoTime()
                la.send(msg, 8)
                var got: List<ByteArray>
                do { got = lb.receive()!! } while (got.isEmpty())
                lb.send(msg, 8)
                do { got = la.receive()!! } while (got.isEmpty())
                if (i >= 20) rtts += (System.nanoTime() - t0) / 1e6
                Thread.sleep(10)
            }
            rtts.sort()
            println("RAW rtt n=%d p50=%.2f ms p95=%.2f ms max=%.2f ms".format(rtts.size, rtts[rtts.size / 2], rtts[rtts.size * 95 / 100], rtts.last()))
            // Same, but each end served by its own thread that parks 0.5 ms when idle (like a bridge).
            val echo = Thread {
                while (!Thread.currentThread().isInterrupted) {
                    val m = lb.receive() ?: break
                    if (m.isEmpty()) java.util.concurrent.locks.LockSupport.parkNanos(500_000) else lb.send(msg, 8)
                }
            }.apply { isDaemon = true; start() }
            val parked = ArrayList<Double>()
            repeat(200) { i ->
                val t0 = System.nanoTime()
                la.send(msg, 8)
                var got: List<ByteArray>
                do {
                    got = la.receive()!!
                    if (got.isEmpty()) java.util.concurrent.locks.LockSupport.parkNanos(500_000)
                } while (got.isEmpty())
                if (i >= 20) parked += (System.nanoTime() - t0) / 1e6
                Thread.sleep(10)
            }
            echo.interrupt()
            parked.sort()
            println("RAW parked rtt n=%d p50=%.2f ms p95=%.2f ms max=%.2f ms".format(parked.size, parked[parked.size / 2], parked[parked.size * 95 / 100], parked.last()))
            la.close("done")
            lb.close("done")
            steam.closeListenSocket(ls)
            SteamService.removeListener(ls)
        } finally {
            SteamService.release()
        }
    }
}
