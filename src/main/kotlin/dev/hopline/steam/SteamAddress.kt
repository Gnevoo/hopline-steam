package dev.hopline.steam

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * The `addr` of a `steam` invite entry: the host's SteamID64 and a per-session secret, written
 * `<steamid64>/<token>` (token: 16 random bytes, base64url without padding). The guest sends the
 * token first on the Steam connection; the host opens the game connection only when it matches, so
 * knowing someone's SteamID is not enough to reach their world.
 */
internal data class SteamAddress(val steamId: Long, val token: ByteArray) {
    fun encode(): String = "${java.lang.Long.toUnsignedString(steamId)}/${B64.encodeToString(token)}"

    /** Never prints the SteamID or the token. */
    override fun toString(): String = "SteamAddress(…)"

    override fun equals(other: Any?): Boolean =
        other is SteamAddress && other.steamId == steamId && other.token.contentEquals(token)

    override fun hashCode(): Int = steamId.hashCode() * 31 + token.contentHashCode()

    companion object {
        const val TOKEN_BYTES = 16
        private val B64 = Base64.getUrlEncoder().withoutPadding()
        private val random = SecureRandom()

        /** The first message a guest sends: magic, then the token. */
        val HELLO_MAGIC = byteArrayOf('H'.code.toByte(), 'L'.code.toByte(), 'S'.code.toByte(), '1'.code.toByte())

        fun newToken(): ByteArray = ByteArray(TOKEN_BYTES).also(random::nextBytes)

        /** Null when [text] is not a well-formed address of an individual Steam account. */
        fun parse(text: String?): SteamAddress? {
            val parts = text?.trim()?.split('/') ?: return null
            if (parts.size != 2) return null
            val id = runCatching { java.lang.Long.parseUnsignedLong(parts[0]) }.getOrNull() ?: return null
            if (!isIndividualAccount(id)) return null
            val token = runCatching { Base64.getUrlDecoder().decode(parts[1]) }.getOrNull() ?: return null
            if (token.size != TOKEN_BYTES) return null
            return SteamAddress(id, token)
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
