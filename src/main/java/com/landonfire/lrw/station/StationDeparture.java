package com.landonfire.lrw.station;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.LrwConfig;
import com.landonfire.lrw.entity.LrwMinecart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

/** Generazione del vagonetto sul binario di partenza. Solo lato server. */
public final class StationDeparture {

    private StationDeparture() {}

    /**
     * Genera un vagonetto LRW con la destinazione, ci fa salire il giocatore e lo spinge via dalla stazione.
     * @return true se la partenza è riuscita (il messaggio di errore, se serve, è già stato inviato).
     */
    public static boolean depart(ServerPlayer player, BlockPos stationPos, UUID fromStation, UUID destination) {
        ServerLevel level = (ServerLevel) player.level();
        StationRecord from = StationRegistry.get(fromStation);
        StationRecord to = StationRegistry.get(destination);
        if (from == null || to == null || fromStation.equals(destination) || from.isCargo() || to.isCargo()) {
            player.sendSystemMessage(Component.translatable("msg.lrw.depart.invalid"));
            return false;
        }

        Direction dir = StationRails.findDeparture(level, stationPos);
        if (dir == null) {
            player.sendSystemMessage(Component.translatable("msg.lrw.depart.no_rail"));
            return false;
        }

        BlockPos railPos = stationPos.relative(dir);
        if (!level.getEntitiesOfClass(net.minecraft.world.entity.vehicle.minecart.AbstractMinecart.class, new AABB(railPos)).isEmpty()) {
            player.sendSystemMessage(Component.translatable("msg.lrw.depart.occupied"));
            return false;
        }

        LrwMinecart cart = LandoRailWay.LRW_MINECART.get().create(level, EntitySpawnReason.TRIGGERED);
        if (cart == null) {
            return false;
        }
        cart.setPos(railPos.getX() + 0.5, railPos.getY() + 0.0625, railPos.getZ() + 0.5);
        cart.setDestination(destination);
        cart.trip().setCurrentEdge(com.landonfire.lrw.routing.NetworkGraph.stationNodeId(fromStation.toString()), "departure");
        level.addFreshEntity(cart);

        if (player.isPassenger()) {
            player.stopRiding();
        }
        player.startRiding(cart);

        double speed = LrwConfig.DEPARTURE_SPEED.get();
        cart.setDeltaMovement(dir.getStepX() * speed, 0.0, dir.getStepZ() * speed);

        StationRegistry.setLastDestination(fromStation, player.getUUID(), destination);
        player.sendSystemMessage(Component.translatable("msg.lrw.depart.ok",
                StationRegistry.displayName(to, player.getUUID())));
        return true;
    }
}
