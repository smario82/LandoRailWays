package com.landonfire.lrw.client;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.menu.CargoConfigMenu;
import com.landonfire.lrw.menu.DeviationMenu;
import com.landonfire.lrw.menu.StationMenu;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import com.landonfire.lrw.entity.LrwCargoMinecart;
import com.landonfire.lrw.entity.LrwMinecart;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.registries.RegisterEvent;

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

    /**
     * 26.4: anche i renderer delle entità stanno in un registro client ("entity_renderer");
     * EntityRenderersEvent.RegisterRenderers non esiste più. Il nome deve essere identico a quello dell'EntityType.
     */
    @SubscribeEvent
    public static void registerRenderers(RegisterEvent event) {
        event.register(ClientRegistries.ENTITY_RENDERER, helper -> {
            EntityRendererProvider<LrwMinecart> passenger =
                    ctx -> new LrwMinecartRenderer<>(ctx, LrwMinecartRenderer.MINECART_TEXTURE);
            EntityRendererProvider<LrwCargoMinecart> cargo =
                    ctx -> new LrwMinecartRenderer<>(ctx, LrwMinecartRenderer.MINECART_TEXTURE, LrwMinecartRenderer.CHEST_TEXTURE);
            helper.register(id("lrw_minecart"), passenger);
            helper.register(id("lrw_cargo_minecart"), cargo);
        });
    }

    /**
     * 26.4: le schermate dei menu stanno nel registro client "menu_screen" (RegisterMenuScreensEvent non esiste più).
     * Il nome di ogni voce deve essere identico a quello del MenuType; ogni costruttore è un oggetto distinto
     * perché il registro rifiuta valori duplicati.
     */
    @SubscribeEvent
    public static void registerScreens(RegisterEvent event) {
        event.register(ClientRegistries.MENU_SCREEN, helper -> {
            MenuScreens.ScreenConstructor<StationMenu, StationScreen> station = (menu, inv, title) -> new StationScreen(menu, inv, title);
            MenuScreens.ScreenConstructor<DeviationMenu, DeviationScreen> deviation = (menu, inv, title) -> new DeviationScreen(menu, inv, title);
            MenuScreens.ScreenConstructor<CargoConfigMenu, CargoConfigScreen> cargo = (menu, inv, title) -> new CargoConfigScreen(menu, inv, title);
            helper.register(id("station"), station);
            helper.register(id("deviation"), deviation);
            helper.register(id("cargo_config"), cargo);
        });
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(LandoRailWay.MOD_ID, path);
    }
}
