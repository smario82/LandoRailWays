package com.landonfire.lrw.block.entity;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.LrwConfig;
import com.landonfire.lrw.block.CargoTerminalBlock;
import com.landonfire.lrw.entity.LrwCargoMinecart;
import com.landonfire.lrw.routing.NetworkGraph;
import com.landonfire.lrw.station.StationRails;
import com.landonfire.lrw.station.StationRecord;
import com.landonfire.lrw.station.StationRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

/**
 * Terminale merci: inventario da 54 slot (come una doppia cassa) usato dalle tramogge e letto dal comparatore.
 * - Lancio: con un impulso redstone carica il contenuto su un vagonetto merci e lo fa partire.
 * - Arrivo: riceve il contenuto dei vagonetti merci che arrivano dal binario attivatore.
 */
public class CargoTerminalBlockEntity extends BaseContainerBlockEntity implements StationLike {

    private NonNullList<ItemStack> items = NonNullList.withSize(LrwCargoMinecart.SIZE, ItemStack.EMPTY);
    private UUID stationId;
    private boolean wasPowered = false;

    public CargoTerminalBlockEntity(BlockPos pos, BlockState state) {
        super(LandoRailWay.CARGO_TERMINAL_BLOCK_ENTITY.get(), pos, state);
    }

    // ------------------------------------------------------------------ id

    @Override
    public UUID getStationId() {
        if (this.stationId == null) {
            this.stationId = UUID.randomUUID();
            this.setChanged();
        }
        return this.stationId;
    }

    public void regenerateId() {
        this.stationId = UUID.randomUUID();
        this.setChanged();
    }

    // ------------------------------------------------------------------ inventario

    @Override
    protected Component getDefaultName() {
        Level level = this.getLevel();
        StationRecord r = level != null && !level.isClientSide() ? StationRegistry.get(this.stationId) : null;
        return r != null ? Component.literal(r.name) : Component.translatable("block.lrw.cargo_terminal");
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return this.items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> items) {
        this.items = items;
    }

    @Override
    public int getContainerSize() {
        return LrwCargoMinecart.SIZE;
    }

    @Override
    protected AbstractContainerMenu createMenu(int containerId, Inventory inventory) {
        return ChestMenu.sixRows(containerId, inventory, this);
    }

    /** Sposta nel terminale tutto quello che ci sta dal contenitore (il vagonetto in arrivo). */
    public void receiveFrom(Container from) {
        boolean changed = false;
        for (int i = 0; i < from.getContainerSize(); i++) {
            ItemStack stack = from.getItem(i);
            if (stack.isEmpty()) continue;
            ItemStack rest = insert(stack.copy());
            if (rest.getCount() != stack.getCount()) {
                from.setItem(i, rest);
                changed = true;
            }
        }
        if (changed) this.setChanged();
    }

    /** Inserisce prima nelle pile uguali, poi negli slot vuoti. @return quello che non ci sta. */
    private ItemStack insert(ItemStack stack) {
        for (int i = 0; i < this.items.size() && !stack.isEmpty(); i++) {
            ItemStack slot = this.items.get(i);
            if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, stack)) {
                int max = Math.min(slot.getMaxStackSize(), this.getMaxStackSize());
                int move = Math.min(stack.getCount(), max - slot.getCount());
                if (move > 0) {
                    slot.grow(move);
                    stack.shrink(move);
                }
            }
        }
        for (int i = 0; i < this.items.size() && !stack.isEmpty(); i++) {
            if (this.items.get(i).isEmpty()) {
                int move = Math.min(stack.getCount(), Math.min(stack.getMaxStackSize(), this.getMaxStackSize()));
                this.items.set(i, stack.split(move));
            }
        }
        return stack;
    }

    // ------------------------------------------------------------------ lancio

    /** Chiamato quando cambiano i segnali vicini: lancia sul fronte di salita dell'impulso redstone. */
    public void onRedstone(boolean powered) {
        if (powered && !this.wasPowered) {
            launch();
        }
        if (powered != this.wasPowered) {
            this.wasPowered = powered;
            this.setChanged();
        }
    }

    /** Carica tutto il contenuto su un vagonetto merci e lo fa partire verso la destinazione del terminale. */
    public void launch() {
        if (!(this.getLevel() instanceof ServerLevel level) || this.isEmpty()) return;
        StationRecord record = StationRegistry.get(this.stationId);
        UUID destination = record == null ? null : StationRegistry.parse(record.cargoDestination);
        StationRecord dest = StationRegistry.get(destination);
        if (dest == null || !dest.isCargo()) return;

        BlockPos pos = this.getBlockPos();
        Direction dir = StationRails.findDeparture(level, pos);
        if (dir == null) return;
        BlockPos railPos = pos.relative(dir);
        if (!level.getEntitiesOfClass(AbstractMinecart.class, new AABB(railPos)).isEmpty()) return; // binario occupato

        LrwCargoMinecart cart = LandoRailWay.LRW_CARGO_MINECART.get().create(level, EntitySpawnReason.TRIGGERED);
        if (cart == null) return;
        cart.setPos(railPos.getX() + 0.5, railPos.getY() + 0.0625, railPos.getZ() + 0.5);
        cart.trip().setDestination(destination);
        cart.trip().setCurrentEdge(NetworkGraph.stationNodeId(this.getStationId().toString()), "departure");
        for (int i = 0; i < this.items.size(); i++) {
            cart.setItem(i, this.items.get(i));
            this.items.set(i, ItemStack.EMPTY);
        }
        this.setChanged();
        level.addFreshEntity(cart);
        double speed = LrwConfig.DEPARTURE_SPEED.get();
        cart.setDeltaMovement(dir.getStepX() * speed, 0.0, dir.getStepZ() * speed);
    }

    // ------------------------------------------------------------------ salvataggio

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, this.items);
        if (this.stationId != null) {
            output.putString("StationId", this.stationId.toString());
        }
        output.putBoolean("WasPowered", this.wasPowered);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.items = NonNullList.withSize(this.getContainerSize(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(input, this.items);
        this.stationId = StationRegistry.parse(input.getStringOr("StationId", ""));
        this.wasPowered = input.getBooleanOr("WasPowered", false);
    }

    /** Blocco davvero rimosso -> il terminale esce dall'elenco (lo scaricamento del chunk non conta). */
    @Override
    public void setRemoved() {
        super.setRemoved();
        Level lvl = this.getLevel();
        if (lvl != null && !lvl.isClientSide() && this.stationId != null && lvl.hasChunkAt(this.getBlockPos())
                && !(lvl.getBlockState(this.getBlockPos()).getBlock() instanceof CargoTerminalBlock)) {
            StationRegistry.remove(this.stationId);
        }
    }
}
