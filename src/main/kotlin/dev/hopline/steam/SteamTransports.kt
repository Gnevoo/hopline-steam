package dev.hopline.steam

import dev.hopline.steam.SteamService.LOG
import dev.hopline.steam.SteamService.CloseReason
import dev.hopline.steam.SteamService.SteamLink
import dev.hopline.steam.jna.SteamAbi
import dev.hopline.steam.jna.SteamClient
import dev.hopline.api.transport.HostedRoute
import dev.hopline.api.transport.RouteTunnel
import dev.hopline.api.transport.Text
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** The host waits longer than a guest's budget (TransportConnector.PROVIDER_CONNECT_TIMEOUT_MS), so the guest decides. */
private const val CONNECT_STATE_TIMEOUT_MS = 30_000L
private const val HELLO_TIMEOUT_MS = 10_000L
private const val LOCAL_CONNECT_TIMEOUT_MS = 3_000
private val bridgeIds = AtomicInteger()

/**
 * 127.0.0.1 as an IPv4 address: Hopline tells Minecraft to connect to "127.0.0.1", and NeoForge's
 * `-Djava.net.preferIPv6Addresses=system` makes `InetAddress.getLoopbackAddress()` return ::1.
 * TODO: use dev.hopline.util.Loopback.V4 once this branch is rebased onto main.
 */
internal val LOOPBACK_V4: InetAddress = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))

/**
 * The host side for one shared world: a Steam P2P listen socket. Each guest that sends the right
 * hello gets a TCP connection to the world's LAN port, bridged to its Steam connection.
 */
internal class SteamHost private constructor(
    private val steam: SteamClient,
    private val listenSocket: Int,
    private val lanPort: Int,
) : HostedRoute {
    private val token = SteamAddress.newToken()
    private val address = SteamAddress(steam.steamId, token).encode()
    private val bridges = CopyOnWriteArrayList<StreamBridge>()
    private val closed = AtomicBoolean(false)

    override fun addresses(): List<String> = if (closed.get()) emptyList() else listOf(address)

    private fun onIncoming(conn: Int) {
        Thread({ serve(conn) }, "Hopline-Steam-Host-Accept").apply { isDaemon = true }.start()
    }

    private fun serve(conn: Int) {
        val link = SteamLink(steam, conn)
        try {
            val info = SteamService.awaitConnected(steam, conn, CONNECT_STATE_TIMEOUT_MS, "host") { closed.get() }
            if (info == null) {
                if (closed.get()) link.close(CloseReason.HOST_STOPPED, "host: stopped sharing")
                else link.close(CloseReason.CONNECT_TIMEOUT, "host: not connected after ${CONNECT_STATE_TIMEOUT_MS / 1000} s")
                return
            }
            val first = awaitHello(link)
            if (first == null) {
                LOG.warn("Steam host: a connection did not send the invite's token; closed")
                link.close(CloseReason.BAD_HELLO, "host: wrong or missing invite token")
                return
            }
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(LOOPBACK_V4, lanPort), LOCAL_CONNECT_TIMEOUT_MS)
            } catch (e: Exception) {
                LOG.warn("Steam host: could not open the world's LAN port {}: {}", lanPort, e.toString())
                runCatching { socket.close() }
                link.close(CloseReason.LAN_PORT_FAILED, "host: world not reachable on its LAN port")
                return
            }
            val bridge = StreamBridge(socket, link, "h${bridgeIds.incrementAndGet()}", first) { bridges.remove(it) }
            bridges.add(bridge)
            if (closed.get()) {
                bridge.close()
                return
            }
            bridge.start()
            LOG.info("Steam: guest connected ({})", if (info.relayed) "via Steam relay" else "direct")
            SteamService.logSoon(link, "host")
        } catch (e: Throwable) {
            LOG.warn("Steam host: guest connection failed: {}", e.toString())
            link.close(CloseReason.HOST_ERROR, "host: ${e.javaClass.simpleName}")
        }
    }

    /** The messages after a valid hello (often none), or null when the first message is not one. */
    private fun awaitHello(link: SteamLink): List<ByteArray>? {
        val deadline = System.currentTimeMillis() + HELLO_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline && !closed.get()) {
            val msgs = link.receive() ?: return null
            if (msgs.isEmpty()) {
                Thread.sleep(5)
                continue
            }
            if (!SteamAddress.isHello(msgs[0], token)) return null
            return msgs.drop(1)
        }
        return null
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        SteamService.removeListener(listenSocket)
        runCatching { steam.closeListenSocket(listenSocket) }
        bridges.forEach { it.close() }
        bridges.clear()
        SteamService.release()
        LOG.info("Steam: stopped hosting")
    }

    companion object {
        /** Null when Steam cannot host now. */
        fun start(lanPort: Int): SteamHost? {
            val steam = SteamService.acquire()
            val ls = steam.createListenSocketP2P(SteamService.VIRTUAL_PORT)
            if (ls == SteamAbi.INVALID_HANDLE) {
                SteamService.release()
                LOG.warn("Steam: could not open a P2P listen socket")
                return null
            }
            val host = SteamHost(steam, ls, lanPort)
            SteamService.addListener(ls, host::onIncoming)
            LOG.info("Steam: hosting on Steam P2P")
            return host
        }
    }
}

/**
 * A guest's tunnel to a host over Steam: a local TCP port. The first game connection uses the Steam
 * connection opened by [connect]; any later one opens its own.
 */
internal class SteamGuestTunnel private constructor(
    private val steam: SteamClient,
    private val target: SteamAddress,
    first: SteamLink,
) : RouteTunnel {
    private val server = ServerSocket(0, 8, LOOPBACK_V4)
    private val bridges = CopyOnWriteArrayList<StreamBridge>()
    private val closed = AtomicBoolean(false)

    @Volatile
    private var spare: SteamLink? = first

    override val localPort: Int = server.localPort

    init {
        Thread(::acceptLoop, "Hopline-Steam-Guest-Accept").apply { isDaemon = true }.start()
    }

    private fun acceptLoop() {
        while (!closed.get()) {
            val socket = try {
                server.accept()
            } catch (_: Exception) {
                break
            }
            Thread({ bridge(socket) }, "Hopline-Steam-Guest-Open").apply { isDaemon = true }.start()
        }
    }

    private fun bridge(socket: Socket) {
        val link = synchronized(this) { spare.also { spare = null } }?.takeIf { it.isOpen() }
            ?: open(steam, target, CONNECT_STATE_TIMEOUT_MS) { closed.get() }
        if (link == null || closed.get()) {
            link?.close("tunnel closed")
            runCatching { socket.close() }
            return
        }
        val bridge = StreamBridge(socket, link, "g${bridgeIds.incrementAndGet()}") { bridges.remove(it) }
        bridges.add(bridge)
        if (closed.get()) bridge.close() else bridge.start()
    }

    /** Whether the game connection goes through Valve's relays, and its ping; null when none is open. */
    fun route(): Pair<Boolean, Int>? {
        val link = bridges.firstOrNull { !it.isClosed }?.link as? SteamLink ?: return null
        return SteamService.route(link)
    }

    /** "Connected through Steam (direct) · N ms" for Hopline's chat line after joining. */
    override fun summary(): Text? {
        val (relayed, ping) = route() ?: return null
        return Text(if (relayed) "hopline.steam.joined.relay" else "hopline.steam.joined.direct", ping)
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { server.close() }
        synchronized(this) { spare.also { spare = null } }?.close("tunnel closed")
        bridges.forEach { it.close() }
        bridges.clear()
        SteamService.release()
    }

    companion object {
        /** Opens a Steam connection to [target] and sends the hello; null on failure. */
        private fun open(steam: SteamClient, target: SteamAddress, timeoutMs: Long, isCancelled: () -> Boolean): SteamLink? {
            LOG.info("Steam guest: connecting to the host (relay network {}, budget {} ms)", steam.relayNetworkStatus(), timeoutMs)
            val conn = steam.connectP2P(target.steamId, SteamService.VIRTUAL_PORT)
            if (conn == SteamAbi.INVALID_HANDLE) {
                LOG.warn("Steam guest: ConnectP2P returned no handle")
                return null
            }
            val link = SteamLink(steam, conn)
            val info = SteamService.awaitConnected(steam, conn, timeoutMs, "guest", isCancelled)
            if (info == null) {
                if (isCancelled()) link.close(CloseReason.CANCELLED, "guest: join cancelled or another path won")
                else link.close(CloseReason.CONNECT_TIMEOUT, "guest: not connected after ${timeoutMs / 1000} s")
                return null
            }
            val hello = SteamAddress.hello(target.token)
            if (link.send(hello, hello.size) != MessageLink.SendResult.OK) {
                LOG.warn("Steam guest: could not send the invite token")
                link.close(CloseReason.HOST_ERROR, "guest: hello not sent")
                return null
            }
            LOG.info("Steam: connected to the host ({})", if (info.relayed) "via Steam relay" else "direct")
            SteamService.logSoon(link, "guest")
            return link
        }

        fun connect(addr: String, timeoutMs: Long, isCancelled: () -> Boolean): SteamGuestTunnel? {
            val target = SteamAddress.parse(addr) ?: run {
                LOG.warn("Steam: malformed invite entry")
                return null
            }
            val steam = SteamService.acquire()
            val link = try {
                open(steam, target, timeoutMs, isCancelled)
            } catch (e: Throwable) {
                LOG.warn("Steam: connect failed: {}", e.toString())
                null
            }
            if (link == null) {
                SteamService.release()
                return null
            }
            return try {
                SteamGuestTunnel(steam, target, link)
            } catch (e: Throwable) {
                link.close("local port failed")
                SteamService.release()
                null
            }
        }
    }
}
