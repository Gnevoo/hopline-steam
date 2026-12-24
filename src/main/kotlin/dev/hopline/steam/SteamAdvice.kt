package dev.hopline.steam

import dev.hopline.api.transport.RouteAdvice
import dev.hopline.api.transport.SlowRelayContext
import dev.hopline.api.transport.Text

/**
 * What Hopline Steam says when Hopline reports a slow relay ([SlowRelayContext]). Hopline decides
 * when the relay is slow; this only decides whether opening Steam would help, and the words.
 * Pure, unit-tested.
 */
internal object SteamAdvice {
    /** Steam on this side: usable, missing (not installed, closed, signed out) or unsupported. */
    enum class Steam { AVAILABLE, MISSING, OFF }

    enum class Result {
        /** Nothing to say: Steam cannot help, or the host cannot know whether it would. */
        NONE,

        /** Steam was usable on both sides and still did not carry the session: log it. */
        LOG_ONLY,

        /** A guest without Steam. */
        GUEST_MISSING,

        /** A guest with Steam whose host did not offer it. */
        HOST_MISSING_FOR_GUEST,

        /** A host without Steam. */
        HOST_MISSING,
    }

    fun decide(side: SlowRelayContext.Side, here: Steam, peerOffered: Boolean?): Result = when {
        here == Steam.OFF -> Result.NONE
        side == SlowRelayContext.Side.HOST -> if (here == Steam.MISSING) Result.HOST_MISSING else Result.NONE
        here == Steam.MISSING -> Result.GUEST_MISSING
        peerOffered == true -> Result.LOG_ONLY
        peerOffered == false -> Result.HOST_MISSING_FOR_GUEST
        else -> Result.NONE
    }

    /** Maps a status detail key (null = ready) to [Steam]. */
    fun steamFromStatus(unavailableKey: String?): Steam = when (unavailableKey) {
        null -> Steam.AVAILABLE
        SteamService.STATUS_UNSUPPORTED -> Steam.OFF
        else -> Steam.MISSING
    }

    /** Written out in full, here and below: default arguments go through a Kotlin type that is relocated on old Forge. */
    private fun text(key: String) = Text(key, emptyList<String>())

    private val TITLE = text("hopline.steam.hint.title")

    fun advice(result: Result): RouteAdvice? = when (result) {
        Result.NONE -> null
        Result.LOG_ONLY -> RouteAdvice(TITLE, text("hopline.steam.hint.log_failed"), true)
        Result.GUEST_MISSING -> RouteAdvice(TITLE, text("hopline.steam.hint.self"), false)
        Result.HOST_MISSING_FOR_GUEST -> RouteAdvice(TITLE, text("hopline.steam.hint.peer_host"), false)
        Result.HOST_MISSING -> RouteAdvice(TITLE, text("hopline.steam.hint.host"), false)
    }
}
