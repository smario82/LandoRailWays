package com.landonfire.lrw.station;

import com.landonfire.lrw.block.StationBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import org.jetbrains.annotations.Nullable;

/**
 * Regole dei binari attorno al blocco stazione:
 * - PARTENZA: un binario alimentato (vanilla o di altre mod, es. NETro) attaccato a un lato della stazione,
 *   dritto e in piano, in direzione "lontano dalla stazione".
 * - ARRIVO: un binario attivatore attaccato a un altro lato della stazione.
 */
public final class StationRails {

    private StationRails() {}

    public static boolean isDepartureRail(BlockState state) {
        return state.getBlock() instanceof PoweredRailBlock && !state.is(Blocks.ACTIVATOR_RAIL);
    }

    public static boolean isArrivalRail(BlockState state) {
        return state.is(Blocks.ACTIVATOR_RAIL);
    }

    /** @return la direzione stazione -> binario di partenza, oppure null se non c'è un binario valido. */
    @Nullable
    public static Direction findDeparture(Level level, BlockPos station) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState s = level.getBlockState(station.relative(d));
            if (isDepartureRail(s) && isStraightAlong(level, station.relative(d), s, d)) {
                return d;
            }
        }
        return null;
    }

    /** @return la posizione di un blocco stazione attaccato di lato al binario, oppure null. */
    @Nullable
    public static BlockPos findAdjacentStation(Level level, BlockPos railPos) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos p = railPos.relative(d);
            if (level.getBlockState(p).getBlock() instanceof StationBlock
                    || level.getBlockState(p).getBlock() instanceof com.landonfire.lrw.block.CargoTerminalBlock) {
                return p;
            }
        }
        return null;
    }

    private static boolean isStraightAlong(Level level, BlockPos pos, BlockState state, Direction d) {
        if (!(state.getBlock() instanceof BaseRailBlock rail)) return false;
        RailShape shape = rail.getRailShape(state, level, pos, null);
        return d.getAxis() == Direction.Axis.X ? shape == RailShape.EAST_WEST : shape == RailShape.NORTH_SOUTH;
    }
}
