package dev.hopline.steam.neoforge

import dev.hopline.steam.SteamTransportProvider
import org.apache.logging.log4j.LogManager
import net.neoforged.api.distmarker.Dist
import net.neoforged.fml.common.Mod

@Mod(value = "hopline_steam", dist = [Dist.CLIENT])
class HoplineSteamNeoForge {
    init {
        try {
            SteamTransportProvider.registerChecked()
        } catch (e: LinkageError) {
            LogManager.getLogger("Hopline Steam").error("Hopline Steam needs Hopline 1.1.0 or newer (transport API 1): {}", e.toString())
        }
    }
}
