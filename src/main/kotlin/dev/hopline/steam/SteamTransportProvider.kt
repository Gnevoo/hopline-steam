package dev.hopline.steam

import dev.hopline.steam.jna.SteamAbi
import dev.hopline.steam.jna.SteamUnavailableException
import dev.hopline.steam.bridge.CancellableTransport
import dev.hopline.api.transport.HostedRoute
import dev.hopline.api.transport.HoplineTransports
import dev.hopline.api.transport.RouteAdvice
import dev.hopline.api.transport.RouteTunnel
import dev.hopline.api.transport.SlowRelayContext
import dev.hopline.api.transport.Text
import dev.hopline.api.transport.TransportStatus
import java.util.function.BooleanSupplier

/**
 * The `steam` transport: Steam P2P (NAT traversal) with Valve's relay network, as Spacewar (app
 * 480), through the Steam client the player has installed. Off quietly when Steam is not
 * installed, not running or not signed in; `-Dhopline.steam=off` turns it off entirely.
 */
internal object SteamTransportProvider : CancellableTransport() {
    /** `-Dhopline.steam=off` turns the Steam route off. */
    const val OFF_PROPERTY = "hopline.steam"

    const val TYPE = "steam"

    override val type: String = TYPE
    override val displayName: String = "Steam"

    override fun status(): TransportStatus {
        val reason = SteamService.unavailableReason()
        return if (reason == null) TransportStatus(TransportStatus.State.READY, null as Text?) else TransportStatus(TransportStatus.State.UNAVAILABLE, reason)
    }

    override fun slowRelayAdvice(ctx: SlowRelayContext): RouteAdvice? {
        val here = SteamAdvice.steamFromStatus(runCatching { SteamService.unavailableReason() }.getOrElse { SteamService.STATUS_UNSUPPORTED })
        return SteamAdvice.advice(SteamAdvice.decide(ctx.side, here, ctx.peerOffered))
    }

    override fun startHosting(port: Int): HostedRoute? = try {
        SteamHost.start(port)
    } catch (e: SteamUnavailableException) {
        SteamService.LOG.info("Steam: not hosting ({})", e.message)
        null
    }

    override fun open(addr: String, timeoutMs: Long, isCancelled: BooleanSupplier): RouteTunnel? = try {
        SteamGuestTunnel.connect(addr, timeoutMs) { isCancelled.asBoolean }
    } catch (e: SteamUnavailableException) {
        SteamService.LOG.info("Steam: cannot connect ({})", e.message)
        null
    }

    private val registered = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Transport API version this add-on was built for. */
    private const val NEEDS_API = 1

    /** Called by the loader entrypoints: checks Hopline's transport API, then [registerIfEnabled]. */
    fun registerChecked() {
        val api = HoplineTransports.API_VERSION
        if (api < NEEDS_API) {
            SteamService.LOG.error("Hopline Steam needs Hopline transport API {} or newer (this Hopline has {})", NEEDS_API, api)
            return
        }
        registerIfEnabled()
    }

    /** Adds the Steam transport unless `-Dhopline.steam=off`. Loads no Steam code. */
    fun registerIfEnabled() {
        if (System.getProperty(OFF_PROPERTY)?.trim().equals("off", ignoreCase = true)) {
            SteamService.LOG.info("Steam transport off ({}=off)", OFF_PROPERTY)
            return
        }
        if (!registered.compareAndSet(false, true)) return
        HoplineTransports.register(this)
        SteamService.LOG.info("Steam transport enabled (app {}); used only when Steam is running", SteamAbi.APP_ID)
    }
}
