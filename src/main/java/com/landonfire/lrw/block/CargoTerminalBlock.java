package com.landonfire.lrw.block;

import com.landonfire.lrw.block.entity.CargoTerminalBlockEntity;
import com.landonfire.lrw.menu.CargoConfigMenu;
import com.landonfire.lrw.station.LrwDimension;
import com.landonfire.lrw.station.StationRecord;
import com.landonfire.lrw.station.StationRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Terminale merci (lancio/arrivo nello stesso blocco):
 * - accanto a un binario alimentato = lancio (impulso redstone -> parte un vagonetto merci);
 * - accanto a un binario attivatore = arrivo (assorbe i vagonetti merci in arrivo);
 * - clic destro: inventario da 54 slot; clic destro accovacciato: nome e destinazione;
 * - il comparatore legge quanto è pieno.
 */
public class CargoTerminalBlock extends Block implements EntityBlock {

    /** Orientamento: al piazzamento la texture di sopra resta allineata al giocatore. */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    public CargoTerminalBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CargoTerminalBlockEntity(pos, state);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && placer instanceof ServerPlayer player
                && level.getBlockEntity(pos) instanceof CargoTerminalBlockEntity be) {
            be.regenerateId();
            if (LrwDimension.of(level) == null) {
                player.sendSystemMessage(Component.translatable("msg.lrw.station.bad_dimension"));
                return;
            }
            openConfig(player, pos, be.getStationId());
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof CargoTerminalBlockEntity be) {
            if (LrwDimension.of(level) == null) {
                serverPlayer.sendSystemMessage(Component.translatable("msg.lrw.station.bad_dimension"));
            } else if (player.isSecondaryUseActive() || !StationRegistry.isRegistered(be.getStationId())) {
                openConfig(serverPlayer, pos, be.getStationId());
            } else {
                serverPlayer.openMenu(be);
            }
        }
        return InteractionResult.SUCCESS;
    }

    public static void openConfig(ServerPlayer player, BlockPos pos, UUID id) {
        StationRecord record = StationRegistry.get(id);
        boolean setup = record == null;
        CargoConfigMenu.Header header = new CargoConfigMenu.Header(
                pos,
                id,
                setup,
                setup ? "" : record.name,
                setup || StationRegistry.canEdit(player, record),
                setup ? null : StationRegistry.parse(record.cargoDestination),
                !setup && record.transit
        );
        player.openMenu(new SimpleMenuProvider(
                (containerId, inventory, p) -> new CargoConfigMenu(containerId, inventory, header),
                Component.translatable(setup ? "gui.lrw.cargo.title.setup" : "gui.lrw.cargo.title")
        ), header::write);
    }

    /** Impulso redstone: lancio sul fronte di salita. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, block, orientation, movedByPiston);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CargoTerminalBlockEntity be) {
            be.onRedstone(level.hasNeighborSignal(pos));
        }
    }

    // ------------------------------------------------------------------ comparatore

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos));
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return List.of(new ItemStack(this));
    }
}
