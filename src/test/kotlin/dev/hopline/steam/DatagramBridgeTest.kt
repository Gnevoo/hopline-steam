package dev.hopline.steam

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DatagramBridgeTest {
    private class PipeLink(private val inbox: ConcurrentLinkedQueue<ByteArray>, private val outbox: ConcurrentLinkedQueue<ByteArray>, private val capacity: Int = 1000) : MessageLink {
        @Volatile
        var open = true

        override fun send(data: ByteArray, len: Int): MessageLink.SendResult {
            if (!open) return MessageLink.SendResult.CLOSED
            if (outbox.size >= capacity) return MessageLink.SendResult.BUSY
            outbox.add(data.copyOf(len))
            return MessageLink.SendResult.OK
        }

        override fun receive(): List<ByteArray>? {
            if (!open) return null
            val out = ArrayList<ByteArray>()
            while (true) out.add(inbox.poll() ?: break)
            return out
        }

        override fun isOpen(): Boolean = open

        override fun close(reason: String) {
            open = false
        }
    }

    private val loopback = InetAddress.getByName("127.0.0.1")

    private fun socket() = DatagramSocket(InetSocketAddress(loopback, 0)).apply { soTimeout = 3_000 }

    @Test
    fun `voice datagrams go guest to server and back`() {
        val a = ConcurrentLinkedQueue<ByteArray>()
        val b = ConcurrentLinkedQueue<ByteArray>()
        val server = socket()
        val client = socket()
        val guest = DatagramBridge(socket(), PipeLink(a, b), "g").start()
        val host = DatagramBridge(socket(), PipeLink(b, a), "h", InetSocketAddress(loopback, server.localPort)).start()
        try {
            val payload = ByteArray(900) { it.toByte() }
            client.send(DatagramPacket(payload, payload.size, InetSocketAddress(loopback, guest.localPort)))
            val buf = ByteArray(2048)
            val atServer = DatagramPacket(buf, buf.size)
            server.receive(atServer)
            assertContentEquals(payload, atServer.data.copyOf(atServer.length))
            assertEquals(host.localPort, atServer.port)
            // The server answers the host bridge; the guest bridge hands it to the last local sender.
            val reply = byteArrayOf(1, 2, 3)
            server.send(DatagramPacket(reply, reply.size, atServer.socketAddress))
            val atClient = DatagramPacket(ByteArray(64), 64)
            client.receive(atClient)
            assertContentEquals(reply, atClient.data.copyOf(atClient.length))
        } finally {
            guest.close(); host.close(); server.close(); client.close()
        }
    }

    @Test
    fun `host side ignores datagrams that are not from the voice server`() {
        val a = ConcurrentLinkedQueue<ByteArray>()
        val b = ConcurrentLinkedQueue<ByteArray>()
        val server = socket()
        val stranger = socket()
        val host = DatagramBridge(socket(), PipeLink(b, a), "h", InetSocketAddress(loopback, server.localPort)).start()
        try {
            stranger.send(DatagramPacket(byteArrayOf(9), 1, InetSocketAddress(loopback, host.localPort)))
            server.send(DatagramPacket(byteArrayOf(7), 1, InetSocketAddress(loopback, host.localPort)))
            val deadline = System.currentTimeMillis() + 3_000
            while (a.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(5)
            Thread.sleep(50)
            assertEquals(listOf(7.toByte()), a.map { it.single() })
        } finally {
            host.close(); server.close(); stranger.close()
        }
    }

    @Test
    fun `a busy link drops datagrams and closing stops the bridge`() {
        val a = ConcurrentLinkedQueue<ByteArray>()
        val b = ConcurrentLinkedQueue<ByteArray>()
        val link = PipeLink(a, b, capacity = 2)
        val client = socket()
        val guest = DatagramBridge(socket(), link, "g").start()
        try {
            repeat(5) { client.send(DatagramPacket(byteArrayOf(it.toByte()), 1, InetSocketAddress(loopback, guest.localPort))) }
            val deadline = System.currentTimeMillis() + 3_000
            while (guest.dropped < 3 && System.currentTimeMillis() < deadline) Thread.sleep(5)
            assertEquals(2, b.size)
            assertEquals(3L, guest.dropped)
            link.open = false
            val end = System.currentTimeMillis() + 3_000
            while (!guest.isClosed && System.currentTimeMillis() < end) Thread.sleep(5)
            assertTrue(guest.isClosed)
        } finally {
            guest.close(); client.close()
        }
    }
}
