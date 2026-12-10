package com.landonfire.lrw.entity;

import com.landonfire.lrw.LrwConfig;
import com.landonfire.lrw.block.entity.StationLike;
import com.landonfire.lrw.routing.NetworkGraph;
import com.landonfire.lrw.routing.Router;
import com.landonfire.lrw.station.StationRails;
import com.landonfire.lrw.station.StationRecord;
import com.landonfire.lrw.station.StationRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Vagonetto passeggeri LRW: porta con sé l'UUID della stazione di destinazione.
 * - Viene generato dal blocco stazione sul binario di partenza.
 * - Quando arriva su un binario attivatore attaccato a una stazione viene ritirato (nessun oggetto lasciato).
 * - Se viene rotto o resta vuoto troppo a lungo sparisce, sempre senza lasciare oggetti.
 * La logica di viaggio (deviatori, portali, tratto attuale) sta in {@link LrwTrip}.
 */
public class LrwMinecart extends Minecart implements LrwCart {

    private final LrwTrip trip = new LrwTrip(this);
    private int emptyTicks = 0;
    private boolean noRouteNotified = false;

    // Informazioni di viaggio (barra delle azioni)
    private double windowDistance = 0;
    private int infoTicks = 0;

    public LrwMinecart(EntityType<? extends LrwMinecart> type, Level level) {
        super(type, level);
    }

    // ------------------------------------------------------------------ LrwCart

    @Override
    public AbstractMinecart asMinecart() {
        return this;
    }

    @Override
    public LrwTrip trip() {
        return this.trip;
    }

    public void setDestination(@Nullable UUID destination) {
        this.trip.setDestination(destination);
    }

    /** Avvisa i passeggeri (una volta per viaggio) che il percorso non è conosciuto. */
    @Override
    public void notifyNoRoute() {
        if (this.noRouteNotified) return;
        this.noRouteNotified = true;
        for (Entity passenger : this.getPassengers()) {
            if (passenger instanceof ServerPlayer player) {
                player.sendSystemMessage(Component.translatable("msg.lrw.cart.no_route"));
            }
        }
    }

    /** Interrompe il viaggio: messaggio ai passeggeri, li fa scendere e ritira il vagonetto. */
    @Override
    public void stopTrip(Component message) {
        for (Entity passenger : this.getPassengers()) {
            if (passenger instanceof ServerPlayer player) {
                player.sendSystemMessage(message);
            }
        }
        this.ejectPassengers();
        this.discard();
    }

    /** Il teletrasporto dei vagonetti LRW lo gestisce la mod, non il gioco. */
    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    // ------------------------------------------------------------------ logica

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide() || this.isRemoved()) {
            return;
        }
        if (checkArrival()) {
            return;
        }
        if (this.trip.checkPortal()) {
            return;
        }
        this.trip.updateDeviation();
        if (this.trip.maxNodesExceeded()) {
            stopTrip(Component.translatable("msg.lrw.cart.too_many_nodes", LrwConfig.MAX_NODES.get()));
            return;
        }
        updateTripInfo();
        checkEmptyTimeout();
    }

    /** Ogni mezzo secondo: destinazione, blocchi mancanti e velocità nella barra delle azioni. */
    private void updateTripInfo() {
        this.windowDistance += this.trip.tickTravel();
        if (++this.infoTicks < 10) return;

        double blocksPerSecond = this.windowDistance * 2.0; // 10 tick = mezzo secondo
        this.infoTicks = 0;
        this.windowDistance = 0;
        if (this.getPassengers().isEmpty()) return;

        String speedS = String.format(Locale.ROOT, "%.1f", blocksPerSecond);
        String speedM = String.valueOf(Math.round(blocksPerSecond * 60.0));
        UUID destination = this.trip.getDestination();
        StationRecord dest = StationRegistry.get(destination);
        NetworkGraph.EdgeRecord edge = this.trip.currentEdge();
        NetworkGraph.NodeRecord next = edge == null || edge.to == null ? null : NetworkGraph.get().nodes.get(edge.to);
        Integer rest = next == null || destination == null ? null : Router.tableFor(destination.toString()).distance(next.id);

        for (Entity passenger : this.getPassengers()) {
            if (!(passenger instanceof ServerPlayer player)) continue;
            String destName = dest == null ? "?" : StationRegistry.displayName(dest, player.getUUID());
            Component msg;
            if (next != null && rest != null) {
                int toNext = (int) Math.max(0, Math.round(edge.length - this.trip.traveledOnEdge()));
                if (next.type == NetworkGraph.NodeType.STATION) {
                    // Il prossimo nodo è una stazione (di solito la destinazione): nome e distanza
                    StationRecord r = StationRegistry.get(StationRegistry.parse(next.stationId));
                    String name = r == null ? "?" : StationRegistry.displayName(r, player.getUUID());
                    msg = Component.translatable("msg.lrw.trip.full_station", destName, toNext + rest, name, toNext, speedS, speedM);
                } else {
                    msg = Component.translatable("msg.lrw.trip.full", destName, toNext + rest, speedS, speedM);
                }
            } else {
                msg = Component.translatable("msg.lrw.trip.basic", destName, speedS, speedM);
            }
            player.sendSystemMessage(msg, true);
        }
    }

    /** @return true se il vagonetto è arrivato ed è stato ritirato. */
    private boolean checkArrival() {
        BlockPos pos = this.blockPosition();
        BlockState state = this.level().getBlockState(pos);
        if (!StationRails.isArrivalRail(state)) {
            pos = pos.below();
            state = this.level().getBlockState(pos);
            if (!StationRails.isArrivalRail(state)) {
                return false;
            }
        }
        BlockPos stationPos = StationRails.findAdjacentStation(this.level(), pos);
        if (stationPos == null) {
            return false;
        }
        StationRecord arrivedAt = null;
        if (this.level().getBlockEntity(stationPos) instanceof StationLike be) {
            // Non è la destinazione e il blocco ha anche la partenza: lo "trapassa" e prosegue
            if (LrwTransit.tryTransit(this, stationPos, be.getStationId()) != LrwTransit.Result.NONE) {
                return true;
            }
            arrivedAt = StationRegistry.get(be.getStationId());
        }
        retire(arrivedAt);
        return true;
    }

    private void retire(@Nullable StationRecord arrivedAt) {
        List<Entity> passengers = new ArrayList<>(this.getPassengers());
        this.ejectPassengers();
        UUID destination = this.trip.getDestination();
        for (Entity passenger : passengers) {
            if (passenger instanceof ServerPlayer player && arrivedAt != null) {
                String here = StationRegistry.displayName(arrivedAt, player.getUUID());
                boolean onTarget = destination != null && destination.toString().equals(arrivedAt.id);
                player.sendSystemMessage(Component.translatable(
                        onTarget ? "msg.lrw.cart.arrived" : "msg.lrw.cart.terminus", here), true);
            }
        }
        this.discard();
    }

    private void checkEmptyTimeout() {
        int timeoutTicks = LrwConfig.EMPTY_CART_TIMEOUT.get() * 20;
        if (timeoutTicks <= 0) return;
        if (this.getPassengers().isEmpty()) {
            if (++this.emptyTicks >= timeoutTicks) {
                this.discard();
            }
        } else {
            this.emptyTicks = 0;
        }
    }

    // ------------------------------------------------------------------ niente oggetti in giro

    /** Rotto da un giocatore/esplosione: sparisce senza lasciare il vagonetto. */
    @Override
    public void destroy(ServerLevel level, DamageSource source) {
        this.ejectPassengers();
        this.discard();
    }

    @Override
    public ItemStack getPickResult() {
        return ItemStack.EMPTY;
    }

    // ------------------------------------------------------------------ salvataggio

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        this.trip.save(output);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.trip.load(input);
    }
}
