package dev.buildlink;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/** Ponto de entrada do mod. O ID precisa ser igual ao {@code mod_id} em gradle.properties. */
@Mod(BuildLink.MOD_ID)
public final class BuildLink {
    public static final String MOD_ID = "buildlink";
    public static final Logger LOGGER = LogUtils.getLogger();

    public BuildLink(ModContainer container) {
        LOGGER.info("BuildLink {} carregado", container.getModInfo().getVersion());
        NeoForge.EVENT_BUS.addListener(BuildLinkServer::onServerStarted);
        NeoForge.EVENT_BUS.addListener(BuildLinkServer::onServerStopping);
        NeoForge.EVENT_BUS.addListener(BuildLinkCommand::register);
    }
}
