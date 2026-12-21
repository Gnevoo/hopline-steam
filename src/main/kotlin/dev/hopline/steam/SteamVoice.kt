package dev.hopline.steam

import dev.hopline.api.transport.HoplineVoice

/**
 * Voice chat over Steam: which voice servers a host advertises and which ones a guest bridges.
 * The choices are pure ([advertised], [guestPlan]) and unit-tested; the calls into Hopline's
 * `HoplineVoice` are wrapped so an error there never breaks the game connection.
 */
internal object SteamVoice {
    private val MOD = Regex("[a-z0-9-]{1,16}")

    /** The host's voice servers worth advertising: well-formed ids, valid ports, one per mod. */
    fun advertised(endpoints: List<SteamAddress.Voice>): List<SteamAddress.Voice> =
        endpoints.filter { MOD.matches(it.mod) && it.port in 1..65535 }.distinctBy { it.mod }

    /** The host's voice servers this guest bridges: those whose mod is installed here. */
    fun guestPlan(offered: List<SteamAddress.Voice>, installed: (String) -> Boolean): List<SteamAddress.Voice> =
        offered.filter { installed(it.mod) }

    /** Hopline's voice servers for the world shared on [gamePort]; empty on any error. */
    fun hostEndpoints(gamePort: Int): List<SteamAddress.Voice> = try {
        advertised(HoplineVoice.hostEndpoints(gamePort).map { SteamAddress.Voice(it.mod, it.port) })
    } catch (e: Throwable) {
        SteamService.LOG.warn("Steam: voice servers unknown ({}); voice stays on Hopline's other routes", e.toString())
        emptyList()
    }

    fun installedLocally(mod: String): Boolean =
        runCatching { HoplineVoice.installedLocally(mod) }.getOrDefault(false)

    /** Where host-side bridge changes go; tests replace it. */
    @Volatile
    internal var hostSink: (mod: String, routeType: String, active: Boolean) -> Unit =
        { mod, route, active -> HoplineVoice.reportHostBridge(mod, route, active) }

    /** A guest's voice bridge for [mod] opened (or closed) on this host: Hopline's Voice row counts it. */
    fun reportHost(mod: String, active: Boolean) {
        runCatching { hostSink(mod, SteamTransportProvider.TYPE, active) }
            .onFailure { SteamService.LOG.debug("Steam: host voice status not reported: {}", it.toString()) }
    }

    fun report(mod: String, port: Int, active: Boolean) {
        runCatching { HoplineVoice.reportGuestBridge(mod, port, active) }
            .onFailure { SteamService.LOG.debug("Steam: voice status not reported: {}", it.toString()) }
    }
}
