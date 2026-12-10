package com.landonfire.lrw;

import com.landonfire.lrw.block.CargoTerminalBlock;
import com.landonfire.lrw.block.DeviationRailBlock;
import com.landonfire.lrw.block.entity.CargoTerminalBlockEntity;
import com.landonfire.lrw.entity.LrwCargoMinecart;
import com.landonfire.lrw.menu.CargoConfigMenu;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import com.landonfire.lrw.block.StationBlock;
import com.landonfire.lrw.block.SuperPoweredRailBlock;
import com.landonfire.lrw.rails.LrwRailConfig;
import com.landonfire.lrw.block.entity.StationBlockEntity;
import com.landonfire.lrw.entity.LrwMinecart;
import com.landonfire.lrw.menu.DeviationMenu;
import com.landonfire.lrw.menu.StationMenu;
import com.landonfire.lrw.network.LrwNetwork;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

@Mod(LandoRailWay.MOD_ID)
public class LandoRailWay {

    public static final String MOD_ID = "lrw";

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    public static final DeferredRegister.Entities ENTITIES = DeferredRegister.createEntities(MOD_ID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);

    // ------------------------------------------------------------------ blocco stazione

    public static final DeferredBlock<Block> STATION_BLOCK = BLOCKS.registerBlock(
            "station",
            StationBlock::new,
            () -> BlockBehaviour.Properties.ofFullCopy(Blocks.CRAFTING_TABLE)
    );

    public static final DeferredItem<BlockItem> STATION_ITEM = ITEMS.registerSimpleBlockItem("station", STATION_BLOCK);

    public static final Supplier<BlockEntityType<StationBlockEntity>> STATION_BLOCK_ENTITY =
            BLOCK_ENTITIES.register("station", () -> new BlockEntityType<>(StationBlockEntity::new, STATION_BLOCK.get()));

    public static final DeferredHolder<MenuType<?>, MenuType<StationMenu>> STATION_MENU =
            MENUS.register("station", () -> IMenuTypeExtension.create(StationMenu::new));

    // ------------------------------------------------------------------ binario deviatore

    public static final DeferredBlock<Block> DEVIATION_RAIL = BLOCKS.registerBlock(
            "deviation_rail",
            DeviationRailBlock::new,
            () -> BlockBehaviour.Properties.ofFullCopy(Blocks.RAIL)
    );

    public static final DeferredItem<BlockItem> DEVIATION_RAIL_ITEM = ITEMS.registerSimpleBlockItem("deviation_rail", DEVIATION_RAIL);

    public static final DeferredHolder<MenuType<?>, MenuType<DeviationMenu>> DEVIATION_MENU =
            MENUS.register("deviation", () -> IMenuTypeExtension.create(DeviationMenu::new));

    // ------------------------------------------------------------------ binari veloci (da NETro)

    private static final List<DeferredItem<BlockItem>> RAIL_ITEMS = new ArrayList<>();

    // Alimentati normalmente (redstone)
    public static final DeferredBlock<Block> COPPER_RAIL = registerRailTier("copper_powered_rail", () -> LrwRailConfig.DATA.copper_speed, false);
    public static final DeferredBlock<Block> EMERALD_RAIL = registerRailTier("emerald_powered_rail", () -> LrwRailConfig.DATA.emerald_speed, false);
    public static final DeferredBlock<Block> DIAMOND_RAIL = registerRailTier("diamond_powered_rail", () -> LrwRailConfig.DATA.diamond_speed, false);
    public static final DeferredBlock<Block> NETHERITE_RAIL = registerRailTier("netherite_powered_rail", () -> LrwRailConfig.DATA.netherite_speed, false);

    // Sempre accesi
    public static final DeferredBlock<Block> SELF_COPPER_RAIL = registerRailTier("self_copper_powered_rail", () -> LrwRailConfig.DATA.copper_speed, true);
    public static final DeferredBlock<Block> SELF_EMERALD_RAIL = registerRailTier("self_emerald_powered_rail", () -> LrwRailConfig.DATA.emerald_speed, true);
    public static final DeferredBlock<Block> SELF_DIAMOND_RAIL = registerRailTier("self_diamond_powered_rail", () -> LrwRailConfig.DATA.diamond_speed, true);
    public static final DeferredBlock<Block> SELF_NETHERITE_RAIL = registerRailTier("self_netherite_powered_rail", () -> LrwRailConfig.DATA.netherite_speed, true);

    private static DeferredBlock<Block> registerRailTier(String name, Supplier<Double> speed, boolean alwaysPowered) {
        DeferredBlock<Block> block = BLOCKS.registerBlock(
                name,
                props -> new SuperPoweredRailBlock(props, speed, alwaysPowered),
                () -> BlockBehaviour.Properties.ofFullCopy(Blocks.POWERED_RAIL)
        );
        RAIL_ITEMS.add(ITEMS.registerSimpleBlockItem(name, block));
        return block;
    }

    // ------------------------------------------------------------------ merci: terminale e vagonetto

    public static final DeferredBlock<Block> CARGO_TERMINAL = BLOCKS.registerBlock(
            "cargo_terminal",
            CargoTerminalBlock::new,
            () -> BlockBehaviour.Properties.ofFullCopy(Blocks.BARREL)
    );

    public static final DeferredItem<BlockItem> CARGO_TERMINAL_ITEM = ITEMS.registerSimpleBlockItem("cargo_terminal", CARGO_TERMINAL);

    public static final Supplier<BlockEntityType<CargoTerminalBlockEntity>> CARGO_TERMINAL_BLOCK_ENTITY =
            BLOCK_ENTITIES.register("cargo_terminal", () -> new BlockEntityType<>(CargoTerminalBlockEntity::new, CARGO_TERMINAL.get()));

    public static final DeferredHolder<MenuType<?>, MenuType<CargoConfigMenu>> CARGO_CONFIG_MENU =
            MENUS.register("cargo_config", () -> IMenuTypeExtension.create(CargoConfigMenu::new));

    public static final DeferredHolder<EntityType<?>, EntityType<LrwCargoMinecart>> LRW_CARGO_MINECART =
            ENTITIES.registerEntityType(
                    "lrw_cargo_minecart",
                    LrwCargoMinecart::new,
                    MobCategory.MISC,
                    builder -> builder.sized(0.98F, 0.7F).clientTrackingRange(8)
            );

    /** Biglietti per tenere caricati i chunk dei vagonetti merci (restano validi anche dopo un riavvio). */
    public static final TicketController CARGO_TICKETS =
            new TicketController(Identifier.fromNamespaceAndPath(MOD_ID, "cargo_minecart"));

    // ------------------------------------------------------------------ vagonetto con destinazione

    public static final DeferredHolder<EntityType<?>, EntityType<LrwMinecart>> LRW_MINECART =
            ENTITIES.registerEntityType(
                    "lrw_minecart",
                    LrwMinecart::new,
                    MobCategory.MISC,
                    builder -> builder.sized(0.98F, 0.7F).clientTrackingRange(8)
            );

    public LandoRailWay(IEventBus modEventBus, ModContainer modContainer) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        ENTITIES.register(modEventBus);
        MENUS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);

        modContainer.registerConfig(ModConfig.Type.SYNCED, LrwConfig.SPEC);
        LrwRailConfig.load();

        modEventBus.addListener(this::addCreative);
        modEventBus.addListener(LrwNetwork::registerPayloads);
        modEventBus.addListener((RegisterTicketControllersEvent event) -> event.register(CARGO_TICKETS));
        modEventBus.addListener(this::registerCapabilities);
        // Renderer e schermate: vedi client/LrwClient (caricato solo sul client)
    }

    /** Tramogge e tubi di altre mod vedono l'inventario del terminale merci. */
    private void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Item.BLOCK, CARGO_TERMINAL_BLOCK_ENTITY.get(),
                (be, side) -> VanillaContainerWrapper.of(be));
    }

    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) {
            event.accept(STATION_ITEM);
            event.accept(DEVIATION_RAIL_ITEM);
            event.accept(CARGO_TERMINAL_ITEM);
            RAIL_ITEMS.forEach(event::accept);
        }
    }
}
