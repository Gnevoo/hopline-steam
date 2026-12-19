package dev.hopline.steam.fabric

import dev.hopline.steam.SteamTransportProvider
import org.slf4j.LoggerFactory
import net.fabricmc.api.ClientModInitializer

class HoplineSteamFabric : ClientModInitializer {
    override fun onInitializeClient() {
        try {
            SteamTransportProvider.register()
        } catch (e: LinkageError) {
            LoggerFactory.getLogger("Hopline Steam").error("Hopline Steam needs a Hopline version with transport providers: {}", e.toString())
        }
    }
}
