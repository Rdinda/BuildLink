package dev.buildlink;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/** Ponto de entrada do mod. O ID precisa ser igual ao {@code mod_id} em gradle.properties. */
@Mod(BuildLink.MOD_ID)
public final class BuildLink {
    public static final String MOD_ID = "buildlink";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    /** Na mão, mostra as setas que movem a prévia e abre o menu de ajustes. */
    public static final DeferredItem<Item> WRENCH = ITEMS.registerSimpleItem("wrench", new Item.Properties().stacksTo(1));
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    static {
        TABS.register(MOD_ID, () -> CreativeModeTab.builder()
                .title(Component.translatable("buildlink.name"))
                .icon(WRENCH::toStack)
                .displayItems((parameters, output) -> output.accept(WRENCH))
                .build());
    }

    public BuildLink(IEventBus modBus, ModContainer container) {
        LOGGER.info("BuildLink {} carregado", container.getModInfo().getVersion());
        ITEMS.register(modBus);
        TABS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                event.accept(WRENCH);
            }
        });
        NeoForge.EVENT_BUS.addListener(BuildLinkServer::onServerStarted);
        NeoForge.EVENT_BUS.addListener(BuildLinkServer::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(BuildLinkServer::onServerStopping);
        NeoForge.EVENT_BUS.addListener(BuildLinkCommand::register);
    }
}
