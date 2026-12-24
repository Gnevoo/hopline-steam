package dev.hopline.steam.forge12;

import dev.hopline.steam.SteamTransportProvider;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import org.apache.logging.log4j.LogManager;

/** Forge 1.12.2 entry point. */
@Mod(
    modid = "hopline_steam",
    name = "Hopline Steam",
    useMetadata = true,
    clientSideOnly = true,
    acceptedMinecraftVersions = "[1.12.2]",
    acceptableRemoteVersions = "*",
    dependencies = "required-after:hopline@[1.2.0,2)"
)
public class HoplineSteamForge12 {
    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        try {
            SteamTransportProvider.INSTANCE.registerChecked();
        } catch (LinkageError e) {
            LogManager.getLogger("Hopline Steam").error("Hopline Steam needs Hopline 1.2.0 or newer (transport API 1): {}", e.toString());
        }
    }
}
