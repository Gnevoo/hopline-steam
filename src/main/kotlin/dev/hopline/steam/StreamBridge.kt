package dev.hopline.steam

import java.io.IOException
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.LockSupport

/** A reliable, ordered message connection to a peer (a Steam connection, or a fake in tests). */
internal interface MessageLink {
    enum class SendResult { OK, BUSY, CLOSED }

    fun send(data: ByteArray, len: Int): SendResult

    /** Messages waiting now (possibly none); null once the link is closed. */
    fun receive(): List<ByteArray>?

    /** False once the peer closed or the connection failed. */
    fun isOpen(): Boolean

    fun close(reason: String)
}

/**
 * Carries a TCP stream over a [MessageLink]: every read from the socket becomes one message, and
 * messages are written back in order. Two daemon threads; closing either side closes both.
 * [initial] are messages that arrived before the bridge started.
 */
internal class StreamBridge(
    private val socket: Socket,
    val link: MessageLink,
    private val name: String,
    private val initial: List<ByteArray> = emptyList(),
    private val onClosed: (StreamBridge) -> Unit = {},
) : AutoCloseable {
    private val closed = AtomicBoolean(false)

    val isClosed: Boolean get() = closed.get()

    fun start(): StreamBridge {
        socket.tcpNoDelay = true
        Thread(::pumpUp, "Hopline-Steam-Up-$name").apply { isDaemon = true }.start()
        Thread(::pumpDown, "Hopline-Steam-Down-$name").apply { isDaemon = true }.start()
        return this
    }

    /** TCP -> link. */
    private fun pumpUp() {
        val buf = ByteArray(CHUNK)
        try {
            val input = socket.getInputStream()
            while (!closed.get()) {
                val n = input.read(buf)
                if (n < 0) break
                if (n == 0) continue
                var waitedNs = 0L
                while (true) {
                    when (link.send(buf, n)) {
                        MessageLink.SendResult.OK -> break
                        MessageLink.SendResult.CLOSED -> return
                        MessageLink.SendResult.BUSY -> {
                            if (closed.get() || waitedNs > SEND_GIVE_UP_NS) return
                            LockSupport.parkNanos(BUSY_WAIT_NS)
                            waitedNs += BUSY_WAIT_NS
                        }
                    }
                }
            }
        } catch (_: IOException) {
            // Socket closed.
        } catch (_: Throwable) {
            // Steam call failed: close below.
        } finally {
            close()
        }
    }

    /** link -> TCP. */
    private fun pumpDown() {
        try {
            val out = socket.getOutputStream()
            for (m in initial) out.write(m)
            if (initial.isNotEmpty()) out.flush()
            var lastStateCheckNs = System.nanoTime()
            while (!closed.get()) {
                val msgs = link.receive() ?: break
                if (msgs.isEmpty()) {
                    val now = System.nanoTime()
                    if (now - lastStateCheckNs > STATE_CHECK_EVERY_NS) {
                        lastStateCheckNs = now
                        if (!link.isOpen()) break
                    }
                    // One timer tick: about 1 ms while Steam is loaded (it raises Windows' timer
                    // resolution, and SteamService does too), 15.6 ms otherwise.
                    LockSupport.parkNanos(IDLE_WAIT_NS)
                    continue
                }
                for (m in msgs) out.write(m)
                out.flush()
            }
        } catch (_: IOException) {
            // Socket closed.
        } catch (_: Throwable) {
            // Steam call failed: close below.
        } finally {
            close()
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { socket.close() }
        runCatching { link.close("bridge closed") }
        onClosed(this)
    }

    private companion object {
        const val CHUNK = 64 * 1024
        const val IDLE_WAIT_NS = 500_000L
        const val BUSY_WAIT_NS = 2_000_000L
        const val SEND_GIVE_UP_NS = 30_000_000_000L
        const val STATE_CHECK_EVERY_NS = 100_000_000L
    }
}
