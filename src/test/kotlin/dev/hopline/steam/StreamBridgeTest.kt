package dev.hopline.steam

import dev.hopline.steam.jna.SteamAbi
import dev.hopline.api.transport.HoplineTransports
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Two bridges joined by an in-memory message link carry a TCP stream end to end. */
class StreamBridgeTest {
    /** One direction of a fake Steam connection pair. */
    private class FakeLink(private val inbox: ConcurrentLinkedQueue<ByteArray>, private val outbox: ConcurrentLinkedQueue<ByteArray>) : MessageLink {
        @Volatile var open = true
        lateinit var peer: FakeLink
        var busyOnce = true

        override fun send(data: ByteArray, len: Int): MessageLink.SendResult {
            if (!open) return MessageLink.SendResult.CLOSED
            if (busyOnce) {
                busyOnce = false
                return MessageLink.SendResult.BUSY
            }
            outbox.add(data.copyOf(len))
            return MessageLink.SendResult.OK
        }

        override fun receive(): List<ByteArray>? {
            if (!open && inbox.isEmpty()) return null
            val out = ArrayList<ByteArray>()
            while (true) out.add(inbox.poll() ?: break)
            return out
        }

        override fun isOpen() = open && peer.open

        override fun close(reason: String) {
            open = false
        }
    }

    private fun pair(): Pair<FakeLink, FakeLink> {
        val ab = ConcurrentLinkedQueue<ByteArray>()
        val ba = ConcurrentLinkedQueue<ByteArray>()
        val a = FakeLink(inbox = ba, outbox = ab)
        val b = FakeLink(inbox = ab, outbox = ba)
        a.peer = b
        b.peer = a
        return a to b
    }

    /** A connected socket pair over loopback: (ours, theirs). */
    private fun sockets(): Pair<Socket, Socket> {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val client = Socket(InetAddress.getLoopbackAddress(), server.localPort)
            return client to server.accept()
        }
    }

    @Test
    fun `bytes cross both ways and closing one end closes the other`() {
        val (linkA, linkB) = pair()
        val (guestGame, guestBridgeSide) = sockets()
        val (hostBridgeSide, hostServer) = sockets()
        val early = "early".toByteArray()
        val bridgeA = StreamBridge(guestBridgeSide, linkA, "a").start()
        val bridgeB = StreamBridge(hostBridgeSide, linkB, "b", initial = listOf(early)).start()

        val big = ByteArray(300_000) { (it % 251).toByte() }
        guestGame.getOutputStream().apply { write(big); flush() }
        val received = ByteArrayOutputStream()
        val input = hostServer.getInputStream()
        hostServer.soTimeout = 5_000
        val buf = ByteArray(65536)
        while (received.size() < early.size + big.size) {
            val n = input.read(buf)
            assertTrue(n > 0)
            received.write(buf, 0, n)
        }
        assertEquals("early", String(received.toByteArray(), 0, early.size))
        assertTrue(big.contentEquals(received.toByteArray().copyOfRange(early.size, received.size())))

        hostServer.getOutputStream().apply { write("pong".toByteArray()); flush() }
        guestGame.soTimeout = 5_000
        val back = ByteArray(4)
        var got = 0
        while (got < 4) got += guestGame.getInputStream().read(back, got, 4 - got)
        assertEquals("pong", String(back))

        guestGame.close()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!(bridgeA.isClosed && bridgeB.isClosed) && System.nanoTime() < deadline) Thread.sleep(10)
        assertTrue(bridgeA.isClosed, "guest bridge closed")
        assertTrue(bridgeB.isClosed, "host bridge closed after the peer link closed")
        hostServer.soTimeout = 2_000
        assertEquals(-1, input.read())
    }

    @Test
    fun `round trip through two bridges without Steam`() {
        if (System.getenv("HOPLINE_STEAM_BENCH") != "1") return
        dev.hopline.steam.jna.SteamLocator.highResolutionTimer(true)
        val (linkA, linkB) = pair()
        linkA.busyOnce = false
        linkB.busyOnce = false
        val (game, guestSide) = sockets()
        val (hostSide, server) = sockets()
        listOf(game, server).forEach { it.tcpNoDelay = true }
        StreamBridge(guestSide, linkA, "a").start()
        StreamBridge(hostSide, linkB, "b").start()
        kotlin.concurrent.thread(isDaemon = true) {
            runCatching { val b = ByteArray(8); val i = server.getInputStream(); val o = server.getOutputStream(); while (true) { var g = 0; while (g < 8) g += i.read(b, g, 8 - g); o.write(b); o.flush() } }
        }
        val rtts = ArrayList<Double>()
        val b = ByteArray(8)
        repeat(120) { n ->
            val t0 = System.nanoTime()
            game.getOutputStream().apply { write(b); flush() }
            var g = 0
            while (g < 8) g += game.getInputStream().read(b, g, 8 - g)
            if (n >= 20) rtts += (System.nanoTime() - t0) / 1e6
            Thread.sleep(20)
        }
        rtts.sort()
        println("BRIDGE rtt without Steam: p50=%.2f ms p95=%.2f ms max=%.2f ms".format(rtts[rtts.size / 2], rtts[rtts.size * 95 / 100], rtts.last()))
        dev.hopline.steam.jna.SteamLocator.highResolutionTimer(false)
    }

    @Test
    fun `the steam provider type is accepted by Hopline's registry`() {
        assertTrue(SteamTransportProvider.TYPE !in HoplineTransports.BUILT_IN_TYPES)
        assertTrue(Regex("[a-z0-9-]{1,32}").matches(SteamTransportProvider.TYPE))
        assertEquals(480, SteamAbi.APP_ID)
    }
}
