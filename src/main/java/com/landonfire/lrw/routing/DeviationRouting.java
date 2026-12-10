package com.landonfire.lrw.routing;

import com.landonfire.lrw.entity.LrwCart;
import com.landonfire.lrw.station.LrwDimension;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Punto unico in cui una diramazione sceglie l'uscita per un vagonetto LRW:
 * legge la destinazione del vagonetto e la tabella calcolata da {@link Router}.
 * Se non c'è un percorso conosciuto (o la tabella è vecchia) usa l'uscita di default della GUI.
 */
public final class DeviationRouting {

    private DeviationRouting() {}

    public static Direction chooseExit(BlockState state, BlockGetter level, BlockPos pos,
                                       @Nullable LrwCart cart, Direction defaultExit) {
        // Sul client (o per vagonetti senza destinazione) vale lo scambio come impostato
        if (cart == null || !(level instanceof ServerLevel serverLevel)) {
            return defaultExit;
        }
        UUID destination = cart.getDestination();
        LrwDimension dim = LrwDimension.of(serverLevel);
        if (destination == null || dim == null) {
            return defaultExit;
        }

        String node = NetworkGraph.deviationId(dim.code(), pos.getX(), pos.getY(), pos.getZ());
        Direction exit = sideByName(Router.tableFor(destination.toString()).nextSide(node));

        // Nessun percorso, oppure il deviatore è stato cambiato dopo l'ultima scansione
        if (exit == null || NetworkScanner.isDeviationInput(state, exit)) {
            cart.notifyNoRoute();
            return defaultExit;
        }
        return exit;
    }

    @Nullable
    private static Direction sideByName(@Nullable String name) {
        if (name == null) return null;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (d.getSerializedName().equals(name)) return d;
        }
        return null;
    }
}
