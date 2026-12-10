package com.landonfire.lrw.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Supplier;

/** Binario alimentato veloce (da NETro): velocità massima configurabile, eventualmente sempre acceso. */
public class SuperPoweredRailBlock extends PoweredRailBlock {

    private final Supplier<Double> speedSupplier;
    private final boolean alwaysPowered;

    public SuperPoweredRailBlock(Properties properties, Supplier<Double> speedSupplier, boolean alwaysPowered) {
        super(properties, true);
        this.speedSupplier = speedSupplier;
        this.alwaysPowered = alwaysPowered;

        if (alwaysPowered) {
            this.registerDefaultState(this.defaultBlockState().setValue(POWERED, true));
        }
    }

    public float getCustomMaxSpeed() {
        return this.speedSupplier.get().floatValue();
    }

    @Override
    protected void updateState(BlockState state, Level level, BlockPos pos, Block neighborBlock) {
        if (this.alwaysPowered) {
            if (!state.getValue(POWERED)) {
                level.setBlock(pos, state.setValue(POWERED, true), 3);
            }
            return;
        }
        super.updateState(state, level, pos, neighborBlock);
    }

    @Override
    protected java.util.List<net.minecraft.world.item.ItemStack> getDrops(
            BlockState state,
            net.minecraft.world.level.storage.loot.LootParams.Builder params) {
        return java.util.List.of(new net.minecraft.world.item.ItemStack(this));
    }
}

