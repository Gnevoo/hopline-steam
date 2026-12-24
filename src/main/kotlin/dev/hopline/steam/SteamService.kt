package dev.hopline.steam

import com.sun.jna.Memory
import com.sun.jna.Native
import dev.hopline.steam.jna.ConnectionInfo
import dev.hopline.steam.jna.SteamAbi
import dev.hopline.steam.jna.SteamClient
import dev.hopline.steam.jna.SteamLocator
import dev.hopline.steam.jna.SteamUnavailableException
import org.apache.logging.log4j.LogManager
import org.apache.logging.log4j.Logger
import java.util.concurrent.ConcurrentHashMap

/**
 * Owns the one connection to Steam. It opens on first use ([acquire]) and closes when the last user
 * [release]s it, so Steam shows the player in Spacewar only while a world is shared or joined
 * through Steam. While open, a pump thread reads Steam's callbacks and hands incoming connections to
 * the listener registered for their listen socket.
 */
internal object SteamService {
    /** Log4j, not SLF4J: every Minecraft version has it (1.12.2 and 1.16.5 have no SLF4J). */
    val LOG: Logger = LogManager.getLogger("Hopline Steam")

    const val STATUS_UNSUPPORTED = "hopline.steam.status.unsupported"

    /** Virtual port for Hopline's Steam connections (other app-480 mods use other ports). */
    const val VIRTUAL_PORT = 0x484C

    private const val PUMP_INTERVAL_MS = 10L
    private const val STATUS_CACHE_MS = 2_000L
    /**
     * Steam's own default is a fixed 256 KB/s: a join's chunk burst (several MB) then takes many
     * seconds, and every movement packet waits behind it in the one ordered stream. 2 MiB/s
     * (16 Mbit/s) suits common uplinks; `-Dhopline.steam.rate=<KB/s>` sets another fixed rate.
     */
    private const val DEFAULT_SEND_RATE_KB = 2048
    private const val MIN_SEND_RATE_KB = 128
    private const val MAX_SEND_RATE_KB = 100 * 1024

    /** About half a second at the default rate: room for a burst without seconds of queue. */
    private const val SEND_BUFFER_BYTES = 1024 * 1024
    private const val STATUS_LOG_EVERY_MS = 60_000L
    private const val RATE_GUARD_EVERY_MS = 3_000L
    private val links = java.util.concurrent.CopyOnWriteArrayList<SteamLink>()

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
    private var highResTimer = false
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
            SteamLocator.clientLibrary() == null -> "hopline.steam.status.not_installed"
            !SteamLocator.steamRunning() -> "hopline.steam.status.not_running"
            else -> lastFailure?.reasonKey?.takeIf { it == "hopline.steam.status.unsupported" }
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
            val wrapped = SteamUnavailableException("hopline.steam.status.unsupported", e.toString())
            lastFailure = wrapped
            cachedStatus = null
            throw wrapped
        }
        lastFailure = null
        val bufferKb = System.getProperty("hopline.steam.sendBufferKb")?.toIntOrNull()
        runCatching { c.setGlobalConfigInt(SteamAbi.CONFIG_SEND_BUFFER_SIZE, bufferKb?.times(1024) ?: SEND_BUFFER_BYTES) }
        val rate = sendRateBytes()
        runCatching {
            c.setGlobalConfigInt(SteamAbi.CONFIG_SEND_RATE_MIN, rate)
            c.setGlobalConfigInt(SteamAbi.CONFIG_SEND_RATE_MAX, rate)
        }
        iceOverride()?.let { runCatching { c.setGlobalConfigInt(SteamAbi.CONFIG_P2P_TRANSPORT_ICE_ENABLE, it) } }
        c.initRelayNetworkAccess()
        // `-Dhopline.steam.timer=off` (benchmarks): keep Windows' default 15.6 ms timer.
        highResTimer = System.getProperty("hopline.steam.timer") != "off"
        if (highResTimer) SteamLocator.highResolutionTimer(true)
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
                links.clear()
                c
            } ?: return@Thread
            toClose.shutdown()
            if (highResTimer) SteamLocator.highResolutionTimer(false)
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

    /** Bytes per second for SendRateMin and SendRateMax. */
    fun sendRateBytes(): Int {
        val kb = System.getProperty("hopline.steam.rate")?.trim()?.toIntOrNull()?.coerceIn(MIN_SEND_RATE_KB, MAX_SEND_RATE_KB)
            ?: DEFAULT_SEND_RATE_KB
        return kb * 1024
    }

    /** "direct" or "Steam relay", ping and queue of [link], or null when it is gone. */
    fun describe(link: SteamLink): String? {
        val c = current() ?: return null
        val info = c.connectionInfo(link.conn) ?: return null
        val rt = c.realTimeStatus(link.conn) ?: return null
        fun pct(q: Float) = if (q < 0) "n/a" else "%.0f%%".format(q * 100)
        return "%s, ping %d ms, quality %s/%s, out %.0f KB/s (rate %d KB/s), queued %d KB, queue %d ms".format(
            if (info.relayed) "Steam relay" else "direct", rt.pingMs, pct(rt.qualityLocal), pct(rt.qualityRemote),
            rt.outBytesPerSec / 1024, rt.sendRate / 1024, (rt.pendingReliable + rt.sentUnackedReliable) / 1024,
            rt.queueTimeUsec / 1000,
        )
    }

    /** Whether [link] goes through Valve's relays, and its ping in ms; null when it is gone. */
    fun route(link: SteamLink): Pair<Boolean, Int>? {
        val c = current() ?: return null
        val info = c.connectionInfo(link.conn) ?: return null
        val rt = c.realTimeStatus(link.conn) ?: return null
        return info.relayed to rt.pingMs
    }

    /** Logs [link]'s route and numbers once it has settled (a few seconds after connecting). */
    fun logSoon(link: SteamLink, side: String) {
        Thread({
            Thread.sleep(5_000)
            describe(link)?.let { LOG.info("Steam {} connection: {}", side, it) }
        }, "Hopline-Steam-Status").apply { isDaemon = true }.start()
    }

    /** Feeds each open connection's status to its [SendRateGuard] and applies a changed rate. */
    private fun guardRates(c: SteamClient) {
        for (link in links) {
            val rt = c.realTimeStatus(link.conn) ?: continue
            val before = link.rateGuard.rate
            val next = link.rateGuard.update(rt.qualityLocal, rt.qualityRemote, rt.pendingReliable + rt.sentUnackedReliable, rt.outBytesPerSec) ?: continue
            c.setConnectionConfigInt(link.conn, SteamAbi.CONFIG_SEND_RATE_MIN, next)
            c.setConnectionConfigInt(link.conn, SteamAbi.CONFIG_SEND_RATE_MAX, next)
            // Raises happen often while clean; log them only on reaching the cap.
            if (next < before || next == sendRateBytes()) {
                LOG.info("Steam: send rate {} -> {} KB/s ({}, ping {} ms)", before / 1024, next / 1024, link.rateGuard.lastReason, rt.pingMs)
            }
        }
    }

    private fun logLinks() {
        for (link in links) describe(link)?.let { LOG.info("Steam connection: {}", it) }
    }

    private fun startPump(c: SteamClient) {
        val t = Thread({
            var nextStatusLog = System.currentTimeMillis() + STATUS_LOG_EVERY_MS
            var nextRateGuard = System.currentTimeMillis() + RATE_GUARD_EVERY_MS
            while (!Thread.currentThread().isInterrupted) {
                try {
                    c.pollCallbacks(::onStatusChanged)
                    if (System.currentTimeMillis() >= nextRateGuard) {
                        nextRateGuard = System.currentTimeMillis() + RATE_GUARD_EVERY_MS
                        guardRates(c)
                    }
                    if (System.currentTimeMillis() >= nextStatusLog) {
                        nextStatusLog = System.currentTimeMillis() + STATUS_LOG_EVERY_MS
                        logLinks()
                    }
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
            c.closeConnection(conn, CloseReason.NOT_LISTENING, "host: not sharing a world", false)
            return
        }
        val result = c.acceptConnection(conn)
        if (result != SteamAbi.RESULT_OK) {
            LOG.warn("Steam: could not accept a connection (EResult {})", result)
            c.closeConnection(conn, CloseReason.HOST_ERROR, "host: accept failed ($result)", false)
            return
        }
        LOG.info("Steam host: incoming connection accepted")
        listener.onIncoming(conn)
    }

    /** Waits until [conn] is connected; false when it closed, timed out, or [isCancelled]. */
    /**
     * Our own reasons for closing a connection (CloseConnection's nReason must be in
     * k_ESteamNetConnectionEnd_App_Min..App_Max, 1000..1999; 0 would become 1000, "generic").
     * The peer sees the code and the text in its log.
     */
    object CloseReason {
        const val CONNECT_TIMEOUT = 1001
        const val CANCELLED = 1002
        const val BAD_HELLO = 1003
        const val LAN_PORT_FAILED = 1004
        const val HOST_STOPPED = 1005
        const val NOT_LISTENING = 1006
        const val HOST_ERROR = 1007
        const val NORMAL = 1010
    }

    fun stateName(state: Int): String = when (state) {
        SteamAbi.STATE_NONE -> "none"
        SteamAbi.STATE_CONNECTING -> "connecting"
        SteamAbi.STATE_FINDING_ROUTE -> "finding route"
        SteamAbi.STATE_CONNECTED -> "connected"
        SteamAbi.STATE_CLOSED_BY_PEER -> "closed by peer"
        SteamAbi.STATE_PROBLEM_DETECTED_LOCALLY -> "problem detected locally"
        else -> "state $state"
    }

    /** ESteamNetConnectionEnd ranges: ours (app), Steam local, Steam remote, Steam misc. */
    fun endReasonText(reason: Int, debug: String): String {
        val kind = when (reason) {
            0 -> "none"
            in 1000..1999 -> "Hopline"
            in 2000..2999 -> "app exception"
            in 3000..3999 -> "Steam, local problem"
            in 4000..4999 -> "Steam, remote problem"
            in 5000..5999 -> "Steam, misc"
            else -> "unknown"
        }
        return "$reason ($kind)" + if (debug.isNotBlank()) " '$debug'" else ""
    }

    /**
     * Waits until [conn] is connected and returns its info; null when it ended, timed out, or
     * [isCancelled]. Logs why it did not connect, with [side] ("guest" or "host").
     */
    fun awaitConnected(c: SteamClient, conn: Int, timeoutMs: Long, side: String, isCancelled: () -> Boolean = { false }): ConnectionInfo? {
        val start = System.currentTimeMillis()
        val deadline = start + timeoutMs
        var last: ConnectionInfo? = null
        while (System.currentTimeMillis() < deadline && !isCancelled()) {
            val info = c.connectionInfo(conn) ?: break
            last = info
            when (info.state) {
                SteamAbi.STATE_CONNECTED -> return info
                SteamAbi.STATE_CONNECTING, SteamAbi.STATE_FINDING_ROUTE -> Thread.sleep(20)
                else -> {
                    LOG.info(
                        "Steam {}: connection ended after {} ms: {}, end reason {}, relay network {}",
                        side, System.currentTimeMillis() - start, stateName(info.state),
                        endReasonText(info.endReason, info.endDebug), c.relayNetworkStatus(),
                    )
                    return null
                }
            }
        }
        LOG.info(
            "Steam {}: not connected after {} ms ({}), last state {}, relay network {}",
            side, System.currentTimeMillis() - start, if (isCancelled()) "cancelled" else "timed out",
            last?.let { stateName(it.state) } ?: "gone", c.relayNetworkStatus(),
        )
        return null
    }

    /** [MessageLink] over one Steam connection. Send from one thread and receive from one thread. */
    /**
     * One Steam connection as a [MessageLink]. [unreliable] links (voice datagrams) send each
     * message unreliably and drop what cannot go out at once, instead of queueing it.
     */
    class SteamLink(private val c: SteamClient, val conn: Int, unreliable: Boolean = false) : MessageLink {
        @Volatile
        private var sendFlags = if (unreliable) SteamAbi.SEND_UNRELIABLE_NO_DELAY else SteamAbi.SEND_RELIABLE_NO_NAGLE

        /** From now on send unreliably (a voice connection, after its hello). */
        fun useUnreliable() {
            sendFlags = SteamAbi.SEND_UNRELIABLE_NO_DELAY
        }

        private val sendBuf = Memory(64L * 1024)
        private val slots = Memory(64L * Native.POINTER_SIZE)
        val rateGuard = SendRateGuard(sendRateBytes())

        init {
            links.add(this)
        }

        @Volatile
        private var closed = false

        override fun send(data: ByteArray, len: Int): MessageLink.SendResult {
            if (closed) return MessageLink.SendResult.CLOSED
            sendBuf.write(0, data, 0, len)
            return when (c.send(conn, sendBuf, len, sendFlags)) {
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

        override fun close(reason: String) = close(CloseReason.NORMAL, reason)

        /** Closes with one of [CloseReason]'s codes and a short text the peer will log. */
        fun close(code: Int, reason: String) {
            if (closed) return
            closed = true
            links.remove(this)
            runCatching { c.closeConnection(conn, code, reason.take(120), true) }
        }
    }
}
