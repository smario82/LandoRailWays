package com.landonfire.lrw.client;

import com.landonfire.lrw.LandoRailWay;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** Registrazioni solo client: su un server dedicato questa classe non viene mai caricata. */
@EventBusSubscriber(modid = LandoRailWay.MOD_ID, value = Dist.CLIENT)
public final class LrwClient {

    /** Tasto della mappa sinottica (default: N, modificabile in Opzioni > Controlli > Tasti). */
    public static final KeyMapping MAP_KEY = new KeyMapping("key.lrw.map", InputConstants.KEY_N, KeyMapping.Category.MISC);

    private LrwClient() {}

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(MAP_KEY);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (MAP_KEY.consumeClick()) {
            if (mc.gui.screen() == null && mc.player != null) {
                ClientMapHandler.request();
            }
        }
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LandoRailWay.LRW_MINECART.get(),
                ctx -> new LrwMinecartRenderer<>(ctx, LrwMinecartRenderer.MINECART_TEXTURE));
        event.registerEntityRenderer(LandoRailWay.LRW_CARGO_MINECART.get(),
                ctx -> new LrwMinecartRenderer<>(ctx, LrwMinecartRenderer.MINECART_TEXTURE, LrwMinecartRenderer.CHEST_TEXTURE));
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(LandoRailWay.STATION_MENU.get(), StationScreen::new);
        event.register(LandoRailWay.DEVIATION_MENU.get(), DeviationScreen::new);
        event.register(LandoRailWay.CARGO_CONFIG_MENU.get(), CargoConfigScreen::new);
    }
}
