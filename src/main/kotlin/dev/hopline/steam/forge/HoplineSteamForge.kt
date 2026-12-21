package dev.hopline.steam.forge

import dev.hopline.steam.SteamTransportProvider
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.fml.loading.FMLEnvironment
import org.slf4j.LoggerFactory

/** Forge 1.20.1 entry point. Forge's @Mod has no dist filter, so a dedicated server skips it here. */
@Mod("hopline_steam")
class HoplineSteamForge {
    init {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            try {
                SteamTransportProvider.registerChecked()
            } catch (e: LinkageError) {
                LoggerFactory.getLogger("Hopline Steam").error("Hopline Steam needs Hopline 1.1.1 or newer on Forge (transport API 1): {}", e.toString())
            }
        }
    }
}
