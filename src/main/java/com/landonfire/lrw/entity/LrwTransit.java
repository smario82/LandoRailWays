package com.landonfire.lrw.entity;

import com.landonfire.lrw.LrwConfig;
import com.landonfire.lrw.routing.NetworkGraph;
import com.landonfire.lrw.station.StationRails;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Stazioni e terminali "di transito" (casella nella GUI, spenta di default): se il blocco ha sia l'arrivo
 * (attivatore) sia la partenza (binario alimentato), un vagonetto che NON è diretto lì "trapassa" il blocco: dall'attivatore
 * viene spostato sul binario di partenza e riparte nella sua direzione, alla stessa velocità.
 */
public final class LrwTransit {

    private LrwTransit() {}

    public enum Result {
        /** Non è un transito (è la destinazione, oppure il blocco non ha partenza: capolinea). */
        NONE,
        /** Il vagonetto ha trapassato il blocco ed è ripartito. */
        PASSED,
        /** Transito, ma il binario di partenza è occupato: il vagonetto aspetta fermo. */
        WAITING
    }

    public static Result tryTransit(LrwCart cart, BlockPos stationPos, UUID stationId) {
        AbstractMinecart minecart = cart.asMinecart();
        if (stationId.equals(cart.getDestination())) return Result.NONE;
        if (!com.landonfire.lrw.station.StationRegistry.isTransit(stationId)) return Result.NONE;
        Direction dir = StationRails.findDeparture(minecart.level(), stationPos);
        if (dir == null) return Result.NONE;

        BlockPos railPos = stationPos.relative(dir);
        boolean occupied = !minecart.level().getEntitiesOfClass(AbstractMinecart.class, new AABB(railPos),
                other -> other != minecart).isEmpty();
        if (occupied) {
            minecart.setDeltaMovement(Vec3.ZERO);
            return Result.WAITING;
        }

        Vec3 v = minecart.getDeltaMovement();
        double speed = Math.max(Math.sqrt(v.x * v.x + v.z * v.z), LrwConfig.DEPARTURE_SPEED.get());
        minecart.setPos(railPos.getX() + 0.5, railPos.getY() + 0.0625, railPos.getZ() + 0.5);
        minecart.setDeltaMovement(dir.getStepX() * speed, 0.0, dir.getStepZ() * speed);
        cart.trip().setCurrentEdge(NetworkGraph.stationNodeId(stationId.toString()), "departure");
        return Result.PASSED;
    }
}
