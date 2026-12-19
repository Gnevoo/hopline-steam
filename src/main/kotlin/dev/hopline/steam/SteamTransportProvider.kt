package dev.hopline.steam

import dev.hopline.steam.native.SteamUnavailableException
import dev.hopline.transport.HostedTransport
import dev.hopline.transport.ProviderStatus
import dev.hopline.transport.ProviderTunnel
import dev.hopline.transport.TransportProvider
import dev.hopline.transport.TransportProviders

/** Hopline's `steam` transport: Steam P2P (NAT traversal) with Valve's relay network, as app 480. */
object SteamTransportProvider : TransportProvider {
    const val TYPE = "steam"

    override val type: String = TYPE
    override val displayName: String = "Steam"

    override fun status(): ProviderStatus {
        val reason = SteamService.unavailableReason()
        return if (reason == null) ProviderStatus(ProviderStatus.State.READY) else ProviderStatus(ProviderStatus.State.UNAVAILABLE, reason)
    }

    override fun startHosting(port: Int): HostedTransport? = try {
        SteamHost.start(port)
    } catch (e: SteamUnavailableException) {
        SteamService.LOG.info("Steam: not hosting: {}", e.message)
        null
    }

    override fun connect(addr: String, timeoutMs: Long, isCancelled: () -> Boolean): ProviderTunnel? = try {
        SteamGuestTunnel.connect(addr, timeoutMs, isCancelled)
    } catch (e: SteamUnavailableException) {
        SteamService.LOG.info("Steam: cannot connect: {}", e.message)
        null
    }

    private val registered = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Registers with Hopline once; called from each loader's client entrypoint. */
    @JvmStatic
    fun register() {
        if (!registered.compareAndSet(false, true)) return
        TransportProviders.register(this)
        SteamService.LOG.info("Hopline Steam registered (app {})", dev.hopline.steam.native.SteamAbi.APP_ID)
    }
}
