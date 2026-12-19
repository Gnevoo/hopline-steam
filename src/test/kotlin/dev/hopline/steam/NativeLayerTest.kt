package dev.hopline.steam

import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import dev.hopline.steam.native.NativeInterface
import dev.hopline.steam.native.SteamAbi
import dev.hopline.steam.native.SteamStructs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Vtable dispatch and struct layouts against a fake C++ object built in native memory. */
class NativeLayerTest {
    interface IntFn : Callback { fun invoke(self: Pointer, a: Int, b: Int): Int }
    interface BoolFn : Callback { fun invoke(self: Pointer, p: Pointer): Int }

    private val seen = mutableListOf<String>()
    private val keep = mutableListOf<Any>() // callbacks must stay reachable

    /** An object whose vtable slot 0 adds, slot 1 returns a "bool" with garbage high bits. */
    private fun fakeObject(): Pointer {
        val add = object : IntFn {
            override fun invoke(self: Pointer, a: Int, b: Int): Int { seen += "add $a $b"; return a + b }
        }
        val boolWithGarbage = object : BoolFn {
            override fun invoke(self: Pointer, p: Pointer): Int { seen += "bool ${p.getInt(0)}"; return 0x7F00 }
        }
        keep += add
        keep += boolWithGarbage
        val vtable = Memory(2L * Native.POINTER_SIZE)
        vtable.setPointer(0, CallbackReference.getFunctionPointer(add))
        vtable.setPointer(Native.POINTER_SIZE.toLong(), CallbackReference.getFunctionPointer(boolWithGarbage))
        val obj = Memory(Native.POINTER_SIZE.toLong())
        obj.setPointer(0, vtable)
        keep += vtable
        keep += obj
        return obj
    }

    @Test
    fun `vtable calls pass the object and arguments in order`() {
        val iface = NativeInterface(fakeObject())
        assertEquals(7, iface.callInt(0, 3, 4))
        assertEquals("add 3 4", seen.last())
    }

    @Test
    fun `bool returns only look at the low byte`() {
        val iface = NativeInterface(fakeObject())
        val arg = Memory(4).apply { setInt(0, 42) }
        assertFalse(iface.callBool(1, arg), "0x7F00 has a zero low byte: false")
        assertEquals("bool 42", seen.last())
    }

    @Test
    fun `identity holds a SteamID64`() {
        val id = SteamStructs.identity(76561197960287930L)
        assertEquals(SteamAbi.IDENTITY_SIZE.toLong(), id.size())
        assertEquals(SteamAbi.IDENTITY_TYPE_STEAMID, id.getInt(0))
        assertEquals(8, id.getInt(4))
        assertEquals(76561197960287930L, id.getLong(8))
        assertEquals(0, id.getInt(16))
    }

    @Test
    fun `connection info is read at the header offsets`() {
        val info = Memory(SteamAbi.CONN_INFO_SIZE.toLong()).apply { clear() }
        info.setInt(144, 65536)
        info.setInt(172, 0x616d73) // a relay POP id
        info.setInt(176, SteamAbi.STATE_CONNECTED)
        info.setInt(180, 1001)
        info.setString(184, "closed by peer")
        val parsed = SteamStructs.connectionInfo(info)
        assertEquals(SteamAbi.STATE_CONNECTED, parsed.state)
        assertEquals(65536, parsed.listenSocket)
        assertTrue(parsed.relayed)
        assertEquals(1001, parsed.endReason)
        assertEquals("closed by peer", parsed.endDebug)
    }

    interface ReleaseFn : Callback { fun invoke(msg: Pointer) }

    @Test
    fun `messages are copied out and released through their own function`() {
        val payload = Memory(5).apply { write(0, "hola!".toByteArray(), 0, 5) }
        val msg = Memory(216).apply { clear() }
        var released: Pointer? = null
        val release = object : ReleaseFn { override fun invoke(msg: Pointer) { released = msg } }
        keep += release
        msg.setPointer(SteamAbi.MSG_OFF_DATA.toLong(), payload)
        msg.setInt(SteamAbi.MSG_OFF_SIZE.toLong(), 5)
        msg.setPointer(SteamAbi.MSG_OFF_RELEASE.toLong(), CallbackReference.getFunctionPointer(release))
        assertEquals("hola!", String(SteamStructs.messageBytes(msg)))
        SteamStructs.releaseMessage(msg)
        assertEquals(Pointer.nativeValue(msg), Pointer.nativeValue(released))
    }
}
