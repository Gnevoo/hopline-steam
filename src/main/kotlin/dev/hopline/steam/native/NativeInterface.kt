package dev.hopline.steam.native

import com.sun.jna.Function
import com.sun.jna.Native
import com.sun.jna.Pointer

/**
 * A C++ interface pointer from Steam's client library: its first word points to the vtable, and
 * each method takes the interface pointer as its first argument (x64: Windows and System V alike).
 * Only 64-bit processes are supported.
 */
internal class NativeInterface(val ptr: Pointer) {
    private fun method(index: Int): Function {
        val vtable = ptr.getPointer(0)
        return Function.getFunction(vtable.getPointer(index.toLong() * Native.POINTER_SIZE))
    }

    private fun args(rest: Array<out Any?>): Array<Any?> = arrayOf<Any?>(ptr, *rest)

    fun callInt(index: Int, vararg a: Any?): Int = method(index).invokeInt(args(a))

    /** C++ `bool` is one byte: the rest of the return register is garbage. */
    fun callBool(index: Int, vararg a: Any?): Boolean = (callInt(index, *a) and 0xFF) != 0

    fun callPointer(index: Int, vararg a: Any?): Pointer? = method(index).invokePointer(args(a))

    fun callVoid(index: Int, vararg a: Any?) = method(index).invokeVoid(args(a))
}
