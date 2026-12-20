package dev.hopline.steam.fabric

import dev.hopline.steam.SteamTransportProvider
import org.slf4j.LoggerFactory
import net.fabricmc.api.ClientModInitializer

class HoplineSteamFabric : ClientModInitializer {
    override fun onInitializeClient() {
        try {
            SteamTransportProvider.registerChecked()
        } catch (e: LinkageError) {
            LoggerFactory.getLogger("Hopline Steam").error("Hopline Steam needs Hopline 1.1.0 or newer (transport API 1): {}", e.toString())
        }
    }
}
