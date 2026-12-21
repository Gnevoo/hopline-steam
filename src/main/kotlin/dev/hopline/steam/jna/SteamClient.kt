package dev.hopline.steam.jna

import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import dev.hopline.steam.jna.SteamAbi as A

/** Why Steam cannot be used; [reasonKey] is a translation key for the invite screen. */
internal class SteamUnavailableException(val reasonKey: String, message: String) : Exception(message)

/** A connection's state as [SteamClient.connectionInfo] reads it. */
/** Live numbers of a connection ([SteamClient.realTimeStatus]). */
internal data class RealTimeStatus(
    val pingMs: Int,
    val qualityLocal: Float,
    val qualityRemote: Float,
    val outBytesPerSec: Float,
    val inBytesPerSec: Float,
    val sendRate: Int,
    val pendingReliable: Int,
    val sentUnackedReliable: Int,
    val queueTimeUsec: Long,
)

internal data class ConnectionInfo(val state: Int, val listenSocket: Int, val relayed: Boolean, val endReason: Int, val endDebug: String)

/**
 * One connection to the running Steam client as app 480, through the client library's versioned
 * interfaces (no steam_api). Create with [open]; [shutdown] releases the pipe, after which Steam no
 * longer shows the player in the game. Steam's networking interfaces lock internally, so methods
 * may be called from any thread; callbacks are read only by [pollCallbacks]'s caller.
 */
internal class SteamClient private constructor(
    private val lib: NativeLibrary,
    private val client: NativeInterface,
    private val pipe: Int,
    private val user: Int,
    private val sockets: NativeInterface,
    private val utils: NativeInterface,
    private val steamUser: NativeInterface?,
    private val friends: NativeInterface?,
) {
    /** Our own SteamID64. */
    val steamId: Long

    private val getCallback: Function = lib.getFunction(A.EXPORT_BGET_CALLBACK)
    private val freeLastCallback: Function = lib.getFunction(A.EXPORT_FREE_LAST_CALLBACK)
    private val callbackMsg = Memory(A.CALLBACK_MSG_SIZE.toLong())

    @Volatile
    private var closed = false

    init {
        val identity = Memory(A.IDENTITY_SIZE.toLong()).apply { clear() }
        val ok = sockets.callBool(A.SOCKETS_GET_IDENTITY, identity)
        steamId = if (ok && identity.getInt(A.IDENTITY_OFF_TYPE.toLong()) == A.IDENTITY_TYPE_STEAMID) {
            identity.getLong(A.IDENTITY_OFF_STEAMID64.toLong())
        } else {
            0L
        }
    }

    fun loggedOn(): Boolean = steamUser?.callBool(A.USER_BLOGGEDON) ?: (steamId != 0L)

    /** The player's Steam name, or null. */
    fun personaName(): String? = friends?.callPointer(A.FRIENDS_GET_PERSONA_NAME)?.getString(0, "UTF-8")

    /** Starts fetching the relay network config and measuring pings, so the first connection is quick. */
    fun initRelayNetworkAccess() {
        utils.callBool(A.UTILS_CHECK_PING_DATA_UP_TO_DATE, 1e10f)
    }

    /** ESteamNetworkingAvailability of the relay network (100 = ready). */
    fun relayNetworkStatus(): Int = utils.callInt(A.UTILS_GET_RELAY_NETWORK_STATUS, Memory(512))

    fun setGlobalConfigInt(key: Int, value: Int): Boolean {
        val v = Memory(4).apply { setInt(0, value) }
        return utils.callBool(A.UTILS_SET_CONFIG_VALUE, key, A.CONFIG_SCOPE_GLOBAL, Pointer.NULL, A.CONFIG_TYPE_INT32, v)
    }

    /** Sets an int32 config value on one connection (e.g. its send rate). */
    fun setConnectionConfigInt(conn: Int, key: Int, value: Int): Boolean {
        val v = Memory(4).apply { setInt(0, value) }
        return utils.callBool(A.UTILS_SET_CONFIG_VALUE, key, A.CONFIG_SCOPE_CONNECTION, Pointer(conn.toLong() and 0xFFFFFFFFL), A.CONFIG_TYPE_INT32, v)
    }

    fun createListenSocketP2P(virtualPort: Int): Int =
        sockets.callInt(A.SOCKETS_CREATE_LISTEN_SOCKET_P2P, virtualPort, 0, Pointer.NULL)

    fun connectP2P(remoteSteamId: Long, virtualPort: Int): Int =
        sockets.callInt(A.SOCKETS_CONNECT_P2P, SteamStructs.identity(remoteSteamId), virtualPort, 0, Pointer.NULL)

    /** EResult; 1 = OK. */
    fun acceptConnection(conn: Int): Int = sockets.callInt(A.SOCKETS_ACCEPT_CONNECTION, conn)

    fun closeConnection(conn: Int, reason: Int, debug: String, linger: Boolean) {
        sockets.callBool(A.SOCKETS_CLOSE_CONNECTION, conn, reason, debug, linger)
    }

    fun closeListenSocket(socket: Int) {
        sockets.callBool(A.SOCKETS_CLOSE_LISTEN_SOCKET, socket)
    }

    /** Sends [len] bytes of [buf] with [flags] (default reliable, in order); EResult (1 = OK, 25 = send buffer full). */
    fun send(conn: Int, buf: Memory, len: Int, flags: Int = A.SEND_RELIABLE_NO_NAGLE): Int =
        sockets.callInt(A.SOCKETS_SEND_MESSAGE_TO_CONNECTION, conn, buf, len, flags, Pointer.NULL)

    /**
     * Up to [slots]`.size() / 8` waiting messages, each copied out and released; null when the
     * handle is no longer valid.
     */
    fun receive(conn: Int, slots: Memory): List<ByteArray>? {
        val max = (slots.size() / Native.POINTER_SIZE).toInt()
        val n = sockets.callInt(A.SOCKETS_RECEIVE_MESSAGES_ON_CONNECTION, conn, slots, max)
        if (n < 0) return null
        if (n == 0) return emptyList()
        val out = ArrayList<ByteArray>(n)
        for (i in 0 until n) {
            val msg = slots.getPointer(i.toLong() * Native.POINTER_SIZE)
            out.add(SteamStructs.messageBytes(msg))
            SteamStructs.releaseMessage(msg)
        }
        return out
    }

    fun realTimeStatus(conn: Int): RealTimeStatus? {
        val st = Memory(A.RT_STATUS_SIZE.toLong()).apply { clear() }
        if (sockets.callInt(A.SOCKETS_GET_CONNECTION_REAL_TIME_STATUS, conn, st, 0, Pointer.NULL) != A.RESULT_OK) return null
        return SteamStructs.realTimeStatus(st)
    }

    fun connectionInfo(conn: Int): ConnectionInfo? {
        val info = Memory(A.CONN_INFO_SIZE.toLong()).apply { clear() }
        if (!sockets.callBool(A.SOCKETS_GET_CONNECTION_INFO, conn, info)) return null
        return SteamStructs.connectionInfo(info)
    }

    /**
     * Reads every waiting callback on our pipe. Calls [onStatusChanged] with the connection handle of
     * each connection status change (the rest are discarded). Call from one thread only.
     */
    fun pollCallbacks(onStatusChanged: (Int) -> Unit) {
        if (closed) return
        while ((getCallback.invokeInt(arrayOf<Any?>(pipe, callbackMsg)) and 0xFF) != 0) {
            try {
                if (callbackMsg.getInt(A.CALLBACK_MSG_OFF_ID.toLong()) == A.CALLBACK_CONNECTION_STATUS_CHANGED) {
                    val param = callbackMsg.getPointer(A.CALLBACK_MSG_OFF_PARAM.toLong())
                    if (param != null) onStatusChanged(param.getInt(0))
                }
            } finally {
                freeLastCallback.invokeInt(arrayOf<Any?>(pipe))
            }
        }
    }

    /** Releases the user and the pipe. */
    fun shutdown() {
        if (closed) return
        closed = true
        runCatching { client.callVoid(A.CLIENT_RELEASE_USER, pipe, user) }
        runCatching { client.callBool(A.CLIENT_RELEASE_STEAM_PIPE, pipe) }
    }

    companion object {
        @Volatile
        private var library: NativeLibrary? = null
        private val loadLock = Any()

        /** Loads the client library once per process (it is never unloaded). */
        private fun library(): NativeLibrary {
            library?.let { return it }
            synchronized(loadLock) {
                library?.let { return it }
                if (Native.POINTER_SIZE != 8) {
                    throw SteamUnavailableException("hopline.steam.status.unsupported", "only 64-bit Java is supported")
                }
                val path = SteamLocator.clientLibrary()
                    ?: throw SteamUnavailableException("hopline.steam.status.not_installed", "Steam client library not found")
                path.parent?.let { SteamLocator.addLibraryFolder(it) }
                val lib = try {
                    NativeLibrary.getInstance(path.toString())
                } catch (e: Throwable) {
                    throw SteamUnavailableException("hopline.steam.status.not_installed", "cannot load Steam client library: ${e.message}")
                } finally {
                    SteamLocator.resetLibraryFolder()
                }
                library = lib
                return lib
            }
        }

        /** Connects to the running Steam client as app [SteamAbi.APP_ID]. */
        fun open(): SteamClient {
            if (!SteamLocator.steamRunning()) {
                throw SteamUnavailableException("hopline.steam.status.not_running", "Steam is not running")
            }
            // Before the first load: the library's C runtime copies the environment when it loads.
            SteamLocator.setAppIdEnvironment(A.APP_ID)
            val lib = library()
            val create = lib.getFunction(A.EXPORT_CREATE_INTERFACE)
            val clientPtr = A.CLIENT_VERSIONS.firstNotNullOfOrNull { create.invokePointer(arrayOf<Any?>(it, Pointer.NULL)) }
                ?: throw SteamUnavailableException("hopline.steam.status.unsupported", "no known ISteamClient version")
            val client = NativeInterface(clientPtr)
            val pipe = client.callInt(A.CLIENT_CREATE_STEAM_PIPE)
            if (pipe == 0) throw SteamUnavailableException("hopline.steam.status.not_running", "CreateSteamPipe failed")
            val user = client.callInt(A.CLIENT_CONNECT_TO_GLOBAL_USER, pipe)
            if (user == 0) {
                client.callBool(A.CLIENT_RELEASE_STEAM_PIPE, pipe)
                throw SteamUnavailableException("hopline.steam.status.not_signed_in", "ConnectToGlobalUser failed")
            }
            fun generic(version: String) = client.callPointer(A.CLIENT_GET_GENERIC_INTERFACE, user, pipe, version)?.let(::NativeInterface)
            val sockets = generic(A.SOCKETS_VERSION)
            val utils = generic(A.UTILS_VERSION)
            if (sockets == null || utils == null) {
                client.callVoid(A.CLIENT_RELEASE_USER, pipe, user)
                client.callBool(A.CLIENT_RELEASE_STEAM_PIPE, pipe)
                throw SteamUnavailableException("hopline.steam.status.unsupported", "Steam networking interfaces missing")
            }
            val steamUser = client.callPointer(A.CLIENT_GET_ISTEAMUSER, user, pipe, A.USER_VERSION)?.let(::NativeInterface)
            val friends = client.callPointer(A.CLIENT_GET_ISTEAMFRIENDS, user, pipe, A.FRIENDS_VERSION)?.let(::NativeInterface)
            val steam = SteamClient(lib, client, pipe, user, sockets, utils, steamUser, friends)
            if (steam.steamId == 0L || !steam.loggedOn()) {
                steam.shutdown()
                throw SteamUnavailableException("hopline.steam.status.not_signed_in", "Steam is not signed in")
            }
            return steam
        }
    }
}
