package dev.hopline.steam.native

import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Pointer
import dev.hopline.steam.native.SteamAbi as A

/** Reads and writes the few Steam structs this add-on uses, at the offsets pinned in [SteamAbi]. */
internal object SteamStructs {
    /** A SteamNetworkingIdentity holding a SteamID64. */
    fun identity(steamId64: Long): Memory = Memory(A.IDENTITY_SIZE.toLong()).apply {
        clear()
        setInt(A.IDENTITY_OFF_TYPE.toLong(), A.IDENTITY_TYPE_STEAMID)
        setInt(A.IDENTITY_OFF_CBSIZE.toLong(), 8)
        setLong(A.IDENTITY_OFF_STEAMID64.toLong(), steamId64)
    }

    /** The payload of a SteamNetworkingMessage_t. */
    fun messageBytes(msg: Pointer): ByteArray {
        val size = msg.getInt(A.MSG_OFF_SIZE.toLong())
        if (size <= 0) return ByteArray(0)
        val data = msg.getPointer(A.MSG_OFF_DATA.toLong()) ?: return ByteArray(0)
        return data.getByteArray(0, size)
    }

    /** `SteamNetworkingMessage_t::Release()`: calls the message's own release function. */
    fun releaseMessage(msg: Pointer) {
        val release = msg.getPointer(A.MSG_OFF_RELEASE.toLong()) ?: return
        Function.getFunction(release).invokeVoid(arrayOf<Any?>(msg))
    }

    fun connectionInfo(info: Pointer): ConnectionInfo = ConnectionInfo(
        state = info.getInt(A.CONN_INFO_OFF_STATE.toLong()),
        listenSocket = info.getInt(A.CONN_INFO_OFF_LISTEN_SOCKET.toLong()),
        relayed = info.getInt(A.CONN_INFO_OFF_RELAY_POP.toLong()) != 0,
        endReason = info.getInt(A.CONN_INFO_OFF_END_REASON.toLong()),
        endDebug = info.getString(A.CONN_INFO_OFF_END_DEBUG.toLong(), "UTF-8").take(127),
    )
}
