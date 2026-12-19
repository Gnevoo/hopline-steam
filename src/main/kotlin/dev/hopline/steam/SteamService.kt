package dev.hopline.steam

import com.sun.jna.Memory
import com.sun.jna.Native
import dev.hopline.steam.native.ConnectionInfo
import dev.hopline.steam.native.SteamAbi
import dev.hopline.steam.native.SteamClient
import dev.hopline.steam.native.SteamLocator
import dev.hopline.steam.native.SteamUnavailableException
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * Owns the one connection to Steam. It opens on first use ([acquire]) and closes when the last user
 * [release]s it, so Steam shows the player in Spacewar only while a world is shared or joined
 * through Steam. While open, a pump thread reads Steam's callbacks and hands incoming connections to
 * the listener registered for their listen socket.
 */
internal object SteamService {
    val LOG: Logger = LoggerFactory.getLogger("Hopline Steam")

    /** Virtual port for Hopline's Steam connections (other app-480 mods use other ports). */
    const val VIRTUAL_PORT = 0x484C

    private const val PUMP_INTERVAL_MS = 10L
    private const val STATUS_CACHE_MS = 2_000L
    private const val SEND_BUFFER_BYTES = 4 * 1024 * 1024

    /** The pipe stays open this long after the last user, so lingering closes flush and threads finish their last Steam call. */
    private const val CLOSE_DELAY_MS = 1_500L

    fun interface IncomingListener {
        fun onIncoming(conn: Int)
    }

    private val lock = Any()
    private var client: SteamClient? = null
    private var users = 0
    private var pump: Thread? = null
    private var generation = 0
    private val listeners = ConcurrentHashMap<Int, IncomingListener>()

    @Volatile
    private var lastFailure: SteamUnavailableException? = null

    @Volatile
    private var cachedStatus: Pair<Long, String?>? = null

    /** The open client, or null. */
    fun current(): SteamClient? = synchronized(lock) { client }

    /**
     * Null when Steam can be used (open, or openable on demand); otherwise a translation key saying
     * why not. Cheap: cached for two seconds.
     */
    fun unavailableReason(): String? {
        if (synchronized(lock) { client } != null) return null
        val now = System.currentTimeMillis()
        cachedStatus?.let { (at, reason) -> if (now - at < STATUS_CACHE_MS) return reason }
        val reason = when {
            SteamLocator.clientLibrary() == null -> "hopline_steam.status.not_installed"
            !SteamLocator.steamRunning() -> "hopline_steam.status.not_running"
            else -> lastFailure?.reasonKey?.takeIf { it == "hopline_steam.status.unsupported" }
        }
        cachedStatus = now to reason
        return reason
    }

    /** Opens Steam if needed and counts a user; throws [SteamUnavailableException]. */
    fun acquire(): SteamClient = synchronized(lock) {
        client?.let {
            users++
            generation++
            return it
        }
        val c = try {
            SteamClient.open()
        } catch (e: SteamUnavailableException) {
            lastFailure = e
            cachedStatus = null
            throw e
        } catch (e: Throwable) {
            val wrapped = SteamUnavailableException("hopline_steam.status.unsupported", e.toString())
            lastFailure = wrapped
            cachedStatus = null
            throw wrapped
        }
        lastFailure = null
        runCatching { c.setGlobalConfigInt(SteamAbi.CONFIG_SEND_BUFFER_SIZE, SEND_BUFFER_BYTES) }
        iceOverride()?.let { runCatching { c.setGlobalConfigInt(SteamAbi.CONFIG_P2P_TRANSPORT_ICE_ENABLE, it) } }
        c.initRelayNetworkAccess()
        client = c
        users = 1
        startPump(c)
        LOG.info("Steam connected as app {}", SteamAbi.APP_ID)
        c
    }

    /** Drops a user; the last one closes the connection to Steam. */
    fun release() {
        val gen = synchronized(lock) {
            if (users == 0) return
            users--
            if (users > 0) return
            ++generation
        }
        Thread({
            try {
                Thread.sleep(CLOSE_DELAY_MS)
            } catch (_: InterruptedException) {
            }
            val toClose = synchronized(lock) {
                if (users > 0 || generation != gen) return@Thread
                val c = client
                client = null
                pump?.interrupt()
                pump = null
                listeners.clear()
                c
            } ?: return@Thread
            toClose.shutdown()
            LOG.info("Steam disconnected")
        }, "Hopline-Steam-Close").apply { isDaemon = true }.start()
    }

    fun addListener(listenSocket: Int, listener: IncomingListener) {
        listeners[listenSocket] = listener
    }

    fun removeListener(listenSocket: Int) {
        listeners.remove(listenSocket)
    }

    /**
     * `-Dhopline.steam.ice=<int>`: Steam's P2P_Transport_ICE_Enable (0 off, 2 private, 4 public,
     * 6 both). Unset: the player's own Steam setting decides whether their IP is shared.
     */
    private fun iceOverride(): Int? = System.getProperty("hopline.steam.ice")?.trim()?.toIntOrNull()

    private fun startPump(c: SteamClient) {
        val t = Thread({
            while (!Thread.currentThread().isInterrupted) {
                try {
                    c.pollCallbacks(::onStatusChanged)
                } catch (e: Throwable) {
                    LOG.warn("Steam callback pump error: {}", e.toString())
                }
                try {
                    Thread.sleep(PUMP_INTERVAL_MS)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }, "Hopline-Steam-Pump")
        t.isDaemon = true
        pump = t
        t.start()
    }

    private fun onStatusChanged(conn: Int) {
        val c = current() ?: return
        val info = c.connectionInfo(conn) ?: return
        if (info.state != SteamAbi.STATE_CONNECTING || info.listenSocket == SteamAbi.INVALID_HANDLE) return
        val listener = listeners[info.listenSocket]
        if (listener == null) {
            c.closeConnection(conn, 0, "not listening", false)
            return
        }
        val result = c.acceptConnection(conn)
        if (result != SteamAbi.RESULT_OK) {
            LOG.warn("Steam: could not accept a connection (EResult {})", result)
            c.closeConnection(conn, 0, "accept failed", false)
            return
        }
        listener.onIncoming(conn)
    }

    /** Waits until [conn] is connected; false when it closed, timed out, or [isCancelled]. */
    fun awaitConnected(c: SteamClient, conn: Int, timeoutMs: Long, isCancelled: () -> Boolean = { false }): ConnectionInfo? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline && !isCancelled()) {
            val info = c.connectionInfo(conn) ?: return null
            when (info.state) {
                SteamAbi.STATE_CONNECTED -> return info
                SteamAbi.STATE_CONNECTING, SteamAbi.STATE_FINDING_ROUTE -> Thread.sleep(20)
                else -> {
                    LOG.info("Steam connection ended (reason {}: {})", info.endReason, info.endDebug)
                    return null
                }
            }
        }
        return null
    }

    /** [MessageLink] over one Steam connection. Send from one thread and receive from one thread. */
    class SteamLink(private val c: SteamClient, val conn: Int) : MessageLink {
        private val sendBuf = Memory(64L * 1024)
        private val slots = Memory(32L * Native.POINTER_SIZE)

        @Volatile
        private var closed = false

        override fun send(data: ByteArray, len: Int): MessageLink.SendResult {
            if (closed) return MessageLink.SendResult.CLOSED
            sendBuf.write(0, data, 0, len)
            return when (c.send(conn, sendBuf, len)) {
                SteamAbi.RESULT_OK -> MessageLink.SendResult.OK
                SteamAbi.RESULT_LIMIT_EXCEEDED -> MessageLink.SendResult.BUSY
                else -> MessageLink.SendResult.CLOSED
            }
        }

        override fun receive(): List<ByteArray>? = if (closed) null else c.receive(conn, slots)

        override fun isOpen(): Boolean {
            if (closed) return false
            val state = c.connectionInfo(conn)?.state ?: return false
            return state == SteamAbi.STATE_CONNECTED || state == SteamAbi.STATE_CONNECTING ||
                state == SteamAbi.STATE_FINDING_ROUTE
        }

        override fun close(reason: String) {
            if (closed) return
            closed = true
            runCatching { c.closeConnection(conn, 0, reason, true) }
        }
    }
}
