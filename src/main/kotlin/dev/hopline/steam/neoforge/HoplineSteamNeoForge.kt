package dev.hopline.steam.neoforge

import dev.hopline.steam.SteamTransportProvider
import org.slf4j.LoggerFactory
import net.neoforged.api.distmarker.Dist
import net.neoforged.fml.common.Mod

@Mod(value = "hopline_steam", dist = [Dist.CLIENT])
class HoplineSteamNeoForge {
    init {
        try {
            SteamTransportProvider.register()
        } catch (e: LinkageError) {
            LoggerFactory.getLogger("Hopline Steam").error("Hopline Steam needs a Hopline version with transport providers: {}", e.toString())
        }
    }
}
