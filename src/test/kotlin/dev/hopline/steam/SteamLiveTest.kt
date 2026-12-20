package dev.hopline.steam

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Real Steam on this PC, host and guest in one process (Steam P2P to our own account, which Steam
 * allows). Runs only with HOPLINE_STEAM_LIVE=1, Steam running and signed in. Steam shows Spacewar
 * while it runs.
 */
class SteamLiveTest {
    private fun tunnelLink(t: SteamGuestTunnel): SteamService.SteamLink? {
        val f = SteamGuestTunnel::class.java.getDeclaredField("bridges").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val bridges = f.get(t) as List<StreamBridge>
        return bridges.firstOrNull { !it.isClosed }?.link as? SteamService.SteamLink
    }

    private val live = System.getenv("HOPLINE_STEAM_LIVE") == "1"

    @Test
    fun `a TCP stream crosses Steam P2P from the guest tunnel to the host's LAN port`() {
        if (!live) return
        assertNull(SteamService.unavailableReason(), "Steam must be running")
        ServerSocket(0, 4, LOOPBACK_V4).use { lan ->
            // The "Minecraft server": echoes everything back.
            thread(isDaemon = true) {
                runCatching {
                    lan.accept().use { s -> s.getInputStream().copyTo(s.getOutputStream(), 8192) }
                }
            }
            val host = assertNotNull(SteamTransportProvider.startHosting(lan.localPort))
            try {
                val addr = host.addresses().single()
                val started = System.currentTimeMillis()
                val tunnel = assertNotNull(SteamTransportProvider.connect(addr, 20_000) { false })
                println("Steam connect took ${System.currentTimeMillis() - started} ms")
                tunnel.use {
                    Socket(LOOPBACK_V4, tunnel.localPort).use { game ->
                        game.soTimeout = 10_000
                        val payload = ByteArray(200_000) { (it * 7).toByte() }
                        thread(isDaemon = true) { game.getOutputStream().apply { write(payload); flush() } }
                        val back = ByteArray(payload.size)
                        var got = 0
                        while (got < back.size) {
                            val n = game.getInputStream().read(back, got, back.size - got)
                            assertTrue(n > 0)
                            got += n
                        }
                        assertTrue(payload.contentEquals(back))
                        // Round trip time of a small message.
                        val t0 = System.nanoTime()
                        game.getOutputStream().apply { write(byteArrayOf(1, 2, 3)); flush() }
                        val small = ByteArray(3)
                        var g = 0
                        while (g < 3) g += game.getInputStream().read(small, g, 3 - g)
                        println("Small message round trip: ${(System.nanoTime() - t0) / 1_000_000} ms")
                        val route = assertNotNull((tunnel as SteamGuestTunnel).route(), "route of an open tunnel")
                        println("Route: relayed=${route.first} ping=${route.second} ms")
                        println("Status: " + (SteamService.describe(assertNotNull(tunnelLink(tunnel))) ?: "none"))
                        assertEquals(listOf<Byte>(1, 2, 3), small.toList())
                    }
                }
                // A wrong token is refused: the host never opens the LAN connection.
                val wrong = SteamAddress.parse(addr)!!.copy(token = ByteArray(16)).encode()
                val bad = SteamTransportProvider.connect(wrong, 10_000) { false }
                if (bad != null) {
                    bad.use {
                        Socket(LOOPBACK_V4, bad.localPort).use { s ->
                            s.soTimeout = 5_000
                            s.getOutputStream().write(9)
                            assertEquals(-1, runCatching { s.getInputStream().read() }.getOrDefault(-1))
                        }
                    }
                }
            } finally {
                host.close()
            }
        }
    }
}
