package dev.hopline.steam

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * The `addr` of a `steam` invite entry: the host's SteamID64 and a per-session secret, written
 * `<steamid64>/<token>` (token: 16 random bytes, base64url without padding). The guest sends the
 * token first on the Steam connection; the host opens the game connection only when it matches, so
 * knowing someone's SteamID is not enough to reach their world.
 *
 * Voice: the host appends its voice servers as `;<mod>=<udp port>` (e.g. `;svc=24454;plasmo=25565`,
 * from Hopline's `HoplineVoice.hostEndpoints`). A guest with that voice mod opens one more Steam
 * connection per mod, sends a voice hello (magic, token, mod id) and, after the host's ack, carries
 * the mod's UDP datagrams over it. Unknown or malformed voice entries are ignored.
 */
internal data class SteamAddress(val steamId: Long, val token: ByteArray, val voice: List<Voice> = emptyList()) {
    /** One voice server of the host: Hopline's voice mod id ("svc", "plasmo") and its UDP port. */
    data class Voice(val mod: String, val port: Int)

    fun encode(): String = "${java.lang.Long.toUnsignedString(steamId)}/${B64.encodeToString(token)}" +
        voice.joinToString("") { ";${it.mod}=${it.port}" }

    /** Never prints the SteamID or the token. */
    override fun toString(): String = "SteamAddress(…)"

    override fun equals(other: Any?): Boolean =
        other is SteamAddress && other.steamId == steamId && other.token.contentEquals(token) && other.voice == voice

    override fun hashCode(): Int = steamId.hashCode() * 31 + token.contentHashCode()

    companion object {
        const val TOKEN_BYTES = 16
        private val B64 = Base64.getUrlEncoder().withoutPadding()
        private val random = SecureRandom()

        /** The first message a guest sends: magic, then the token. */
        val HELLO_MAGIC = byteArrayOf('H'.code.toByte(), 'L'.code.toByte(), 'S'.code.toByte(), '1'.code.toByte())

        /** First message of a voice connection: magic, token, then the voice mod id (ASCII). */
        val VOICE_HELLO_MAGIC = byteArrayOf('H'.code.toByte(), 'L'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())

        /** The host's reply to a valid voice hello; voice datagrams flow only after it. */
        val VOICE_ACK = byteArrayOf('H'.code.toByte(), 'L'.code.toByte(), 'V'.code.toByte(), 'A'.code.toByte())

        private val VOICE_MOD = Regex("[a-z0-9-]{1,16}")

        fun newToken(): ByteArray = ByteArray(TOKEN_BYTES).also(random::nextBytes)

        /** Null when [text] is not a well-formed address of an individual Steam account. */
        fun parse(text: String?): SteamAddress? {
            val sections = text?.trim()?.split(';') ?: return null
            val parts = sections[0].split('/')
            if (parts.size != 2) return null
            val id = runCatching { java.lang.Long.parseUnsignedLong(parts[0]) }.getOrNull() ?: return null
            if (!isIndividualAccount(id)) return null
            val token = runCatching { Base64.getUrlDecoder().decode(parts[1]) }.getOrNull() ?: return null
            if (token.size != TOKEN_BYTES) return null
            val voice = sections.drop(1).mapNotNull { s ->
                val kv = s.split('=')
                val port = kv.getOrNull(1)?.toIntOrNull()
                if (kv.size == 2 && VOICE_MOD.matches(kv[0]) && port != null && port in 1..65535) Voice(kv[0], port) else null
            }.distinctBy { it.mod }
            return SteamAddress(id, token, voice)
        }

        fun voiceHello(token: ByteArray, mod: String): ByteArray = VOICE_HELLO_MAGIC + token + mod.toByteArray(Charsets.US_ASCII)

        /** The voice mod id when [message] is a voice hello carrying [token]; null otherwise. */
        fun voiceHelloMod(message: ByteArray, token: ByteArray): String? {
            val head = VOICE_HELLO_MAGIC.size + token.size
            if (message.size <= head || message.size > head + 16) return null
            if (!message.copyOfRange(0, VOICE_HELLO_MAGIC.size).contentEquals(VOICE_HELLO_MAGIC)) return null
            if (!MessageDigest.isEqual(message.copyOfRange(VOICE_HELLO_MAGIC.size, head), token)) return null
            val mod = String(message, head, message.size - head, Charsets.US_ASCII)
            return mod.takeIf { VOICE_MOD.matches(it) }
        }

        /** Universe Public (1) and account type Individual (1): what a signed-in player's SteamID is. */
        fun isIndividualAccount(steamId: Long): Boolean =
            (steamId ushr 56) == 1L && ((steamId ushr 52) and 0xF) == 1L && (steamId and 0xFFFFFFFFL) != 0L

        fun hello(token: ByteArray): ByteArray = HELLO_MAGIC + token

        /** Whether [message] is the hello carrying [token] (constant-time comparison). */
        fun isHello(message: ByteArray, token: ByteArray): Boolean {
            if (message.size != HELLO_MAGIC.size + token.size) return false
            if (!message.copyOfRange(0, HELLO_MAGIC.size).contentEquals(HELLO_MAGIC)) return false
            return MessageDigest.isEqual(message.copyOfRange(HELLO_MAGIC.size, message.size), token)
        }
    }
}
