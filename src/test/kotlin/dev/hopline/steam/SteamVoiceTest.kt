package dev.hopline.steam

import dev.hopline.steam.SteamAddress.Voice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SteamVoiceTest {
    private val id = 76561197960287930L
    private val token = SteamAddress.newToken()

    @Test
    fun `voice servers round trip in the address`() {
        val a = SteamAddress(id, token, listOf(Voice("svc", 24454), Voice("plasmo", 25565)))
        val text = a.encode()
        assertEquals(true, text.endsWith(";svc=24454;plasmo=25565"))
        assertEquals(a, SteamAddress.parse(text))
    }

    @Test
    fun `an address without voice still parses, and bad voice entries are ignored`() {
        val base = SteamAddress(id, token).encode()
        assertEquals(emptyList(), assertNotNull(SteamAddress.parse(base)).voice)
        val parsed = assertNotNull(SteamAddress.parse("$base;svc=0;plasmo=70000;Bad=1;x;svc=24454;svc=1;future-mod=4000"))
        assertEquals(listOf(Voice("svc", 24454), Voice("future-mod", 4000)), parsed.voice)
    }

    @Test
    fun `voice hello carries the mod and needs the token`() {
        val hello = SteamAddress.voiceHello(token, "plasmo")
        assertEquals("plasmo", SteamAddress.voiceHelloMod(hello, token))
        assertNull(SteamAddress.voiceHelloMod(hello, SteamAddress.newToken()))
        assertNull(SteamAddress.voiceHelloMod(SteamAddress.hello(token), token))
        assertNull(SteamAddress.voiceHelloMod(SteamAddress.voiceHello(token, "BAD MOD"), token))
        assertNull(SteamAddress.voiceHelloMod(SteamAddress.VOICE_HELLO_MAGIC + token, token))
        // A game hello is never mistaken for a voice hello and vice versa.
        assertEquals(false, SteamAddress.isHello(hello, token))
    }

    @Test
    fun `host advertises valid voice servers once per mod`() {
        val got = SteamVoice.advertised(listOf(Voice("svc", 24454), Voice("svc", 1), Voice("plasmo", 0), Voice("Plasmo", 25565), Voice("plasmo", 25565)))
        assertEquals(listOf(Voice("svc", 24454), Voice("plasmo", 25565)), got)
    }

    @Test
    fun `guest bridges only the voice mods it has`() {
        val offered = listOf(Voice("svc", 24454), Voice("plasmo", 25565))
        assertEquals(listOf(Voice("plasmo", 25565)), SteamVoice.guestPlan(offered) { it == "plasmo" })
        assertEquals(emptyList(), SteamVoice.guestPlan(offered) { false })
        assertEquals(offered, SteamVoice.guestPlan(offered) { true })
    }
}
