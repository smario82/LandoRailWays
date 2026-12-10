package com.landonfire.lrw.menu;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.block.CargoTerminalBlock;
import com.landonfire.lrw.network.CargoActionPayload;
import com.landonfire.lrw.network.LrwNetwork;
import com.landonfire.lrw.station.LrwDimension;
import com.landonfire.lrw.station.StationEntry;
import com.landonfire.lrw.station.StationRecord;
import com.landonfire.lrw.station.StationRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** Menu (senza slot) per nome e destinazione di un terminale merci. */
public class CargoConfigMenu extends AbstractContainerMenu {

    public record Header(BlockPos pos, UUID terminalId, boolean setup, String name, boolean canEdit,
                         @Nullable UUID destination, boolean transit) {

        public void write(FriendlyByteBuf buf) {
            buf.writeBlockPos(this.pos);
            buf.writeUUID(this.terminalId);
            buf.writeBoolean(this.setup);
            buf.writeUtf(this.name, StationRegistry.MAX_NAME * 4);
            buf.writeBoolean(this.canEdit);
            buf.writeBoolean(this.destination != null);
            if (this.destination != null) buf.writeUUID(this.destination);
            buf.writeBoolean(this.transit);
        }

        public static Header read(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            UUID id = buf.readUUID();
            boolean setup = buf.readBoolean();
            String name = buf.readUtf(StationRegistry.MAX_NAME * 4);
            boolean canEdit = buf.readBoolean();
            UUID dest = buf.readBoolean() ? buf.readUUID() : null;
            boolean transit = buf.readBoolean();
            return new Header(pos, id, setup, name, canEdit, dest, transit);
        }
    }

    private final Header header;
    private List<StationEntry> entries = List.of();
    private int listVersion = 0;

    public CargoConfigMenu(int containerId, Inventory inventory, FriendlyByteBuf extraData) {
        this(containerId, inventory, Header.read(extraData));
    }

    public CargoConfigMenu(int containerId, Inventory inventory, Header header) {
        super(LandoRailWay.CARGO_CONFIG_MENU.get(), containerId);
        this.header = header;
    }

    public Header getHeader() { return this.header; }

    public List<StationEntry> getEntries() { return this.entries; }

    public int getListVersion() { return this.listVersion; }

    public void applyList(List<StationEntry> list) {
        this.entries = List.copyOf(list);
        this.listVersion++;
    }

    // ------------------------------------------------------------------ server

    public void handleAction(ServerPlayer player, CargoActionPayload payload) {
        UUID id = this.header.terminalId();
        switch (payload.action()) {
            case CargoActionPayload.REFRESH -> LrwNetwork.sendCargoList(player, this);
            case CargoActionPayload.SAVE -> {
                String name = StationRegistry.sanitize(payload.name());
                UUID dest = StationRegistry.parse(payload.destination());
                StationRecord destRecord = StationRegistry.get(dest);
                if (destRecord != null && (!destRecord.isCargo() || dest.equals(id))) dest = null;

                StationRecord record = StationRegistry.get(id);
                if (record == null) {
                    // Prima registrazione
                    LrwDimension dim = LrwDimension.of(player.level());
                    if (dim == null || name.isEmpty()) return;
                    StationRegistry.register(id, name, player, this.header.pos(), dim, StationRecord.KIND_CARGO);
                    StationRegistry.setCargoDestination(id, dest);
                    StationRegistry.setTransit(id, payload.transit());
                    player.sendSystemMessage(Component.translatable("msg.lrw.cargo.registered", name), true);
                } else {
                    if (!StationRegistry.canEdit(player, record)) return;
                    if (!name.isEmpty() && !name.equals(record.name)) StationRegistry.rename(id, name);
                    StationRegistry.setCargoDestination(id, dest);
                    StationRegistry.setTransit(id, payload.transit());
                    player.sendSystemMessage(Component.translatable("msg.lrw.cargo.saved", record.name), true);
                }
                LrwNetwork.refreshOpenMenus(player.level().getServer());
                player.closeContainer();
            }
            default -> { }
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        BlockPos pos = this.header.pos();
        return player.level().getBlockState(pos).getBlock() instanceof CargoTerminalBlock
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0;
    }
}
