package dev.hopline.steam

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketException
import java.util.concurrent.locks.LockSupport

/**
 * Carries UDP datagrams (voice chat) over a [MessageLink], one datagram per message, with no
 * ordering or retries: what cannot be sent now is dropped, as UDP would.
 *
 * [peer] is where datagrams from the link go: the voice server's address on the host side. When it
 * is null (the guest side), they go to whoever last sent a datagram to [socket], i.e. the local
 * voice client. Two daemon threads; [close] stops both and closes the socket and the link.
 */
internal class DatagramBridge(
    private val socket: DatagramSocket,
    val link: MessageLink,
    private val name: String,
    private val peer: InetSocketAddress? = null,
    private val onClosed: (DatagramBridge) -> Unit = {},
) : AutoCloseable {
    private val closedFlag = java.util.concurrent.atomic.AtomicBoolean(false)
    private val closed: Boolean get() = closedFlag.get()

    @Volatile
    private var lastSender: InetSocketAddress? = null

    /** Datagrams dropped because the link was busy, for logs and tests. */
    @Volatile
    var dropped = 0L
        private set

    val localPort: Int get() = socket.localPort

    fun start(): DatagramBridge {
        Thread(::socketToLink, "Hopline-Steam-Voice-$name-up").apply { isDaemon = true }.start()
        Thread(::linkToSocket, "Hopline-Steam-Voice-$name-down").apply { isDaemon = true }.start()
        return this
    }

    private fun socketToLink() {
        val buf = ByteArray(MAX_DATAGRAM)
        val packet = DatagramPacket(buf, buf.size)
        try {
            while (!closed) {
                packet.setData(buf, 0, buf.size)
                socket.receive(packet)
                if (peer == null) lastSender = packet.socketAddress as InetSocketAddress
                else if (packet.socketAddress != peer) continue // only the voice server talks to the host side
                when (link.send(packet.data.copyOfRange(packet.offset, packet.offset + packet.length), packet.length)) {
                    MessageLink.SendResult.OK -> Unit
                    MessageLink.SendResult.BUSY -> dropped++
                    MessageLink.SendResult.CLOSED -> break
                }
            }
        } catch (_: SocketException) {
            // closed
        } catch (e: Exception) {
            SteamService.LOG.debug("Steam voice {}: {}", name, e.toString())
        } finally {
            close()
        }
    }

    private fun linkToSocket() {
        try {
            while (!closed) {
                val messages = link.receive() ?: break
                if (messages.isEmpty()) {
                    if (!link.isOpen()) break
                    LockSupport.parkNanos(IDLE_WAIT_NS)
                    continue
                }
                val target = peer ?: lastSender ?: continue // no local client yet: nothing to deliver to
                for (m in messages) socket.send(DatagramPacket(m, m.size, target))
            }
        } catch (_: SocketException) {
            // closed
        } catch (e: Exception) {
            SteamService.LOG.debug("Steam voice {}: {}", name, e.toString())
        } finally {
            close()
        }
    }

    override fun close() {
        if (!closedFlag.compareAndSet(false, true)) return
        runCatching { socket.close() }
        link.close("voice closed")
        runCatching { onClosed(this) }
    }

    val isClosed: Boolean get() = closed

    companion object {
        /** Largest UDP payload. */
        const val MAX_DATAGRAM = 65_507
        const val IDLE_WAIT_NS = 500_000L
    }
}
