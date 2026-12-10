package com.landonfire.lrw.menu;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.block.DeviationBranch;
import com.landonfire.lrw.block.DeviationMode;
import com.landonfire.lrw.block.DeviationRailBlock;
import com.landonfire.lrw.network.DeviationActionPayload;
import com.landonfire.lrw.routing.NetworkScanner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Menu (senza slot) del binario deviatore. Lo stato vero sta nel blockstate:
 * la schermata lo legge direttamente dal mondo del client.
 */
public class DeviationMenu extends AbstractContainerMenu {

    private final BlockPos pos;

    public DeviationMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, extraData.readBlockPos());
    }

    public DeviationMenu(int containerId, Inventory playerInventory, BlockPos pos) {
        super(LandoRailWay.DEVIATION_MENU.get(), containerId);
        this.pos = pos.immutable();
    }

    public BlockPos getPos() {
        return this.pos;
    }

    public void handleAction(ServerPlayer player, DeviationActionPayload payload) {
        Level level = player.level();
        BlockState state = level.getBlockState(this.pos);
        if (!(state.getBlock() instanceof DeviationRailBlock)) return;

        BlockState updated;
        switch (payload.action()) {
            case DeviationActionPayload.SET_ENTRY, DeviationActionPayload.SET_EXIT -> {
                if (payload.value() < 0 || payload.value() > 3) return;
                Direction side = Direction.from2DDataValue(payload.value());
                DeviationMode mode = payload.action() == DeviationActionPayload.SET_ENTRY ? DeviationMode.ENTRY : DeviationMode.EXIT;
                updated = state.setValue(DeviationRailBlock.FACING, side).setValue(DeviationRailBlock.MODE, mode);
            }
            case DeviationActionPayload.SET_BRANCH -> {
                DeviationBranch[] branches = DeviationBranch.values();
                if (payload.value() < 0 || payload.value() >= branches.length) return;
                updated = state.setValue(DeviationRailBlock.BRANCH, branches[payload.value()]);
            }
            default -> {
                return;
            }
        }
        updated = DeviationRailBlock.withSyncedShape(updated);
        if (updated != state) {
            level.setBlock(this.pos, updated, Block.UPDATE_ALL);
            if (payload.action() != DeviationActionPayload.SET_BRANCH) {
                // Cambiano entrate/uscite: il grafo va ricostruito
                NetworkScanner.markDirty();
            }
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().getBlockState(this.pos).getBlock() instanceof DeviationRailBlock
                && player.distanceToSqr(this.pos.getX() + 0.5, this.pos.getY() + 0.5, this.pos.getZ() + 0.5) <= 64.0;
    }
}
