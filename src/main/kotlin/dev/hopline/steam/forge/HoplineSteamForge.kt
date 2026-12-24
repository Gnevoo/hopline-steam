package dev.hopline.steam.forge

import dev.hopline.steam.SteamTransportProvider
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.fml.loading.FMLEnvironment
import org.apache.logging.log4j.LogManager

/** Forge entry point from 1.16.5 to 1.20.1. Forge's @Mod has no dist filter, so a dedicated server skips it here. */
@Mod("hopline_steam")
class HoplineSteamForge {
    init {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            try {
                SteamTransportProvider.registerChecked()
            } catch (e: LinkageError) {
                LogManager.getLogger("Hopline Steam").error("Hopline Steam needs Hopline 1.1.1 or newer on Forge (transport API 1): {}", e.toString())
            }
        }
    }
}
