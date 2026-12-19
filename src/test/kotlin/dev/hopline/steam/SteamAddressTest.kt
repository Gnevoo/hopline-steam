package dev.hopline.steam

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SteamAddressTest {
    private val id = 76561197960287930L // a public example SteamID (universe 1, individual)

    @Test
    fun `round trip`() {
        val a = SteamAddress(id, SteamAddress.newToken())
        val parsed = SteamAddress.parse(a.encode())
        assertNotNull(parsed)
        assertEquals(a, parsed)
    }

    @Test
    fun `rejects malformed addresses`() {
        val token = "AAAAAAAAAAAAAAAAAAAAAA" // 16 zero bytes
        assertNotNull(SteamAddress.parse("$id/$token"))
        assertNull(SteamAddress.parse(null))
        assertNull(SteamAddress.parse(""))
        assertNull(SteamAddress.parse("$id"))
        assertNull(SteamAddress.parse("$id/$token/x"))
        assertNull(SteamAddress.parse("abc/$token"))
        assertNull(SteamAddress.parse("$id/AAAA")) // short token
        assertNull(SteamAddress.parse("$id/!!!!")) // not base64url
        assertNull(SteamAddress.parse("123/$token")) // not an individual account
        assertNull(SteamAddress.parse("${id and 0xFFFFFFFFL.inv()}/$token")) // account number 0
    }

    @Test
    fun `toString hides the id and token`() {
        val a = SteamAddress(id, ByteArray(16) { 7 })
        assertFalse(a.toString().contains(id.toString()))
        assertFalse(a.toString().contains(a.encode().substringAfter('/')))
    }

    @Test
    fun `hello carries the token`() {
        val token = SteamAddress.newToken()
        val other = SteamAddress.newToken()
        assertTrue(SteamAddress.isHello(SteamAddress.hello(token), token))
        assertFalse(SteamAddress.isHello(SteamAddress.hello(other), token))
        assertFalse(SteamAddress.isHello(token, token))
        assertFalse(SteamAddress.isHello(SteamAddress.hello(token) + byteArrayOf(1), token))
    }
}
