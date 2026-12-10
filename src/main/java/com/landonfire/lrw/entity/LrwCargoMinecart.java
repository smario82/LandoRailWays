package com.landonfire.lrw.entity;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.block.entity.CargoTerminalBlockEntity;
import com.landonfire.lrw.block.entity.StationLike;
import com.landonfire.lrw.station.LrwDimension;
import com.landonfire.lrw.station.StationRails;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.HashSet;
import java.util.Set;

/**
 * Vagonetto merci LRW: 54 slot (come una doppia cassa), nessun passeggero, carica i chunk mentre viaggia.
 * - Viene lanciato da un terminale merci (impulso redstone) e va verso la destinazione del terminale.
 * - All'arrivo su un binario attivatore attaccato a un terminale merci gli trasferisce il contenuto;
 *   se il terminale è pieno resta fermo lì e scarica man mano che le tramogge liberano spazio.
 * - Se resta fermo 30 secondi lontano da un terminale smette di caricare i chunk e viene segnalato
 *   sulla mappa ("merci ferme").
 * - Se viene rotto lascia cadere il contenuto, ma non il vagonetto.
 */
public class LrwCargoMinecart extends Minecart implements LrwCart, Container {

    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int SIZE = 54;
    /** Tick fermo prima di essere considerato "bloccato" (30 secondi). */
    private static final int STALL_TICKS = 600;

    private final LrwTrip trip = new LrwTrip(this);
    private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);

    /** Chunk tenuti caricati da questo vagonetto (vedi chunkKey). */
    private final Set<Long> loadedChunks = new HashSet<>();
    private int stillTicks = 0;
    private boolean stalled = false;
    private boolean waitingAtTerminal = false;
    private boolean noRouteLogged = false;

    public LrwCargoMinecart(EntityType<? extends LrwCargoMinecart> type, Level level) {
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

    @Override
    public void notifyNoRoute() {
        if (!this.noRouteLogged) {
            this.noRouteLogged = true;
            LOGGER.info("[lrw] Vagonetto merci {}: nessun percorso conosciuto verso la destinazione", this.getUUID());
        }
    }

    /** Il viaggio non può continuare: il vagonetto si ferma e viene segnalato come bloccato. */
    @Override
    public void stopTrip(Component message) {
        this.setDeltaMovement(Vec3.ZERO);
        setStalled(true);
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    /** Niente passeggeri (né giocatori né animali). */
    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return false;
    }

    /** Disegna una cassa dentro il vagonetto, come quello vanilla. */
    @Override
    public BlockState getDefaultDisplayBlockState() {
        return Blocks.CHEST.defaultBlockState();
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
        if (this.trip.maxNodesExceeded() && !this.stalled) {
            stopTrip(Component.empty());
        }
        double moved = this.trip.tickTravel();
        updateStall(moved);
        updateChunkTickets();
    }

    /** @return true se il vagonetto è stato svuotato e ritirato. */
    private boolean checkArrival() {
        BlockPos pos = this.blockPosition();
        BlockState state = this.level().getBlockState(pos);
        if (!StationRails.isArrivalRail(state)) {
            pos = pos.below();
            state = this.level().getBlockState(pos);
            if (!StationRails.isArrivalRail(state)) {
                this.waitingAtTerminal = false;
                return false;
            }
        }
        BlockPos stationPos = StationRails.findAdjacentStation(this.level(), pos);
        if (stationPos == null || !(this.level().getBlockEntity(stationPos) instanceof StationLike station)) {
            this.waitingAtTerminal = false;
            return false;
        }
        // Non è la destinazione e il blocco ha anche la partenza: lo "trapassa" e prosegue
        LrwTransit.Result transit = LrwTransit.tryTransit(this, stationPos, station.getStationId());
        if (transit != LrwTransit.Result.NONE) {
            this.waitingAtTerminal = transit == LrwTransit.Result.WAITING;
            return false;
        }
        if (!(station instanceof CargoTerminalBlockEntity terminal)) {
            // Capolinea di una stazione passeggeri: qui non si scarica
            this.waitingAtTerminal = false;
            return false;
        }

        // Scarico (ogni tick: appena le tramogge liberano spazio, il resto passa)
        terminal.receiveFrom(this);
        if (this.isEmpty()) {
            releaseTickets();
            this.discard();
            return true;
        }
        this.waitingAtTerminal = true;
        this.setDeltaMovement(Vec3.ZERO);
        return false;
    }

    /** Fermo per 30 s lontano da un terminale: bloccato (niente più chunk caricati, segnalato sulla mappa). */
    private void updateStall(double moved) {
        if (this.waitingAtTerminal) {
            this.stillTicks = 0;
            if (this.stalled) setStalled(false);
            return;
        }
        if (moved < 0.01) {
            if (++this.stillTicks >= STALL_TICKS && !this.stalled) {
                setStalled(true);
            }
        } else {
            this.stillTicks = 0;
            if (this.stalled && !this.trip.maxNodesExceeded()) {
                setStalled(false); // qualcuno lo ha rimesso in moto
            }
        }
    }

    private void setStalled(boolean stalled) {
        this.stalled = stalled;
        if (stalled) {
            releaseTickets();
            LrwDimension dim = LrwDimension.of(this.level());
            CargoTracker.markStalled(this.getUUID(), dim == null ? "" : dim.code(), this.getBlockX(), this.getBlockZ());
        } else {
            CargoTracker.clear(this.getUUID());
        }
    }

    // ------------------------------------------------------------------ caricamento dei chunk

    /** Tiene caricati il chunk attuale e quello verso cui sta andando. */
    private void updateChunkTickets() {
        if (this.stalled || !(this.level() instanceof ServerLevel level)) return;
        Set<Long> wanted = new HashSet<>();
        wanted.add(chunkKey(this.blockPosition()));
        Vec3 v = this.getDeltaMovement();
        double h = Math.sqrt(v.x * v.x + v.z * v.z);
        if (h > 1.0E-3) {
            BlockPos ahead = BlockPos.containing(this.getX() + v.x / h * 16, this.getY(), this.getZ() + v.z / h * 16);
            wanted.add(chunkKey(ahead));
        }
        if (wanted.equals(this.loadedChunks)) return;

        for (long c : wanted) {
            if (!this.loadedChunks.contains(c)) {
                LandoRailWay.CARGO_TICKETS.forceChunk(level, this, chunkX(c), chunkZ(c), true, true);
            }
        }
        for (long c : this.loadedChunks) {
            if (!wanted.contains(c)) {
                LandoRailWay.CARGO_TICKETS.forceChunk(level, this, chunkX(c), chunkZ(c), false, true);
            }
        }
        this.loadedChunks.clear();
        this.loadedChunks.addAll(wanted);
    }

    // Chiave di un chunk (x nei 32 bit alti, z in quelli bassi): non dipende dall'API di ChunkPos
    private static long chunkKey(BlockPos pos) {
        return ((long) (pos.getX() >> 4) << 32) | ((pos.getZ() >> 4) & 0xFFFFFFFFL);
    }

    private static int chunkX(long key) {
        return (int) (key >> 32);
    }

    private static int chunkZ(long key) {
        return (int) key;
    }

    private void releaseTickets() {
        if (this.level() instanceof ServerLevel level) {
            for (long c : this.loadedChunks) {
                LandoRailWay.CARGO_TICKETS.forceChunk(level, this, chunkX(c), chunkZ(c), false, true);
            }
        }
        this.loadedChunks.clear();
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        if (!this.level().isClientSide()) {
            releaseTickets();
            CargoTracker.clear(this.getUUID());
        }
        super.remove(reason);
    }

    // ------------------------------------------------------------------ rotto: il contenuto cade, il vagonetto no

    @Override
    public void destroy(ServerLevel level, DamageSource source) {
        Containers.dropContents(level, this, this);
        this.discard();
    }

    @Override
    public ItemStack getPickResult() {
        return ItemStack.EMPTY;
    }

    // ------------------------------------------------------------------ Container (54 slot)

    @Override
    public int getContainerSize() {
        return SIZE;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : this.items) {
            if (!s.isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return this.items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        return ContainerHelper.removeItem(this.items, slot, amount);
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(this.items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        this.items.set(slot, stack);
    }

    @Override
    public void setChanged() {
    }

    @Override
    public boolean stillValid(Player player) {
        return !this.isRemoved() && this.distanceToSqr(player) <= 64.0;
    }

    @Override
    public void clearContent() {
        this.items.clear();
    }

    // ------------------------------------------------------------------ salvataggio

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        this.trip.save(output);
        ContainerHelper.saveAllItems(output, this.items);
        // Chunk caricati: dopo un riavvio i biglietti vengono ripristinati e il vagonetto deve poterli togliere
        StringBuilder sb = new StringBuilder();
        for (long c : this.loadedChunks) {
            if (sb.length() > 0) sb.append(',');
            sb.append(c);
        }
        output.putString("LrwTickets", sb.toString());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.trip.load(input);
        this.items.clear();
        ContainerHelper.loadAllItems(input, this.items);
        this.loadedChunks.clear();
        for (String part : input.getStringOr("LrwTickets", "").split(",")) {
            if (part.isEmpty()) continue;
            try {
                this.loadedChunks.add(Long.parseLong(part));
            } catch (NumberFormatException ignored) {
                // valore non valido: ignorato
            }
        }
    }
}
