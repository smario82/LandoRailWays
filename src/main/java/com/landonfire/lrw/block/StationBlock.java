package com.landonfire.lrw.block;

import com.landonfire.lrw.block.entity.StationBlockEntity;
import com.landonfire.lrw.menu.StationMenu;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public class StationBlock extends Block implements EntityBlock {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    public StationBlock(Properties properties) {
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
        return new StationBlockEntity(pos, state);
    }

    /** Al piazzamento: nuovo id e GUI di registrazione per chi l'ha piazzata. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && placer instanceof ServerPlayer player
                && level.getBlockEntity(pos) instanceof StationBlockEntity be) {
            be.regenerateId();
            if (LrwDimension.of(level) == null) {
                player.sendSystemMessage(Component.translatable("msg.lrw.station.bad_dimension"));
                return;
            }
            openMenu(player, pos, be.getStationId());
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof StationBlockEntity be) {
            if (LrwDimension.of(level) == null) {
                serverPlayer.sendSystemMessage(Component.translatable("msg.lrw.station.bad_dimension"));
            } else {
                openMenu(serverPlayer, pos, be.getStationId());
            }
        }
        return InteractionResult.SUCCESS;
    }

    public static void openMenu(ServerPlayer player, BlockPos pos, UUID stationId) {
        StationRecord record = StationRegistry.get(stationId);
        boolean setup = record == null;
        StationMenu.Header header = new StationMenu.Header(
                pos,
                stationId,
                setup,
                setup ? "" : record.name,
                setup || StationRegistry.canEdit(player, record),
                StationRegistry.getLastDestination(stationId, player.getUUID()),
                !setup && record.transit
        );
        Component title = Component.translatable(setup ? "gui.lrw.station.title.setup" : "block.lrw.station");
        // La lista delle stazioni NON viaggia qui: la schermata la chiede appena si apre (pacchetti piccoli).
        player.openMenu(new SimpleMenuProvider(
                (containerId, playerInventory, p) -> new StationMenu(containerId, playerInventory, header),
                title
        ), header::write);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return List.of(new ItemStack(this));
    }
}
