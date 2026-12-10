package com.landonfire.lrw.menu;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.block.StationBlock;
import com.landonfire.lrw.network.LrwNetwork;
import com.landonfire.lrw.network.StationActionPayload;
import com.landonfire.lrw.station.LrwDimension;
import com.landonfire.lrw.station.StationDeparture;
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

/**
 * Menu (senza slot) del blocco stazione. Serve a:
 * - tenere aperta la GUI solo finché il giocatore è vicino al blocco (stillValid);
 * - ricevere e validare sul server le azioni fatte nella GUI.
 */
public class StationMenu extends AbstractContainerMenu {

    /** Dati inviati all'apertura (piccoli): la lista stazioni arriva dopo con StationListPayload. */
    public record Header(BlockPos pos, UUID stationId, boolean setup, String thisName, boolean canEdit,
                         @Nullable UUID lastDestination, boolean transit) {

        public void write(FriendlyByteBuf buf) {
            buf.writeBlockPos(this.pos);
            buf.writeUUID(this.stationId);
            buf.writeBoolean(this.setup);
            buf.writeUtf(this.thisName, StationRegistry.MAX_NAME * 4);
            buf.writeBoolean(this.canEdit);
            buf.writeBoolean(this.lastDestination != null);
            if (this.lastDestination != null) buf.writeUUID(this.lastDestination);
            buf.writeBoolean(this.transit);
        }

        public static Header read(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            UUID id = buf.readUUID();
            boolean setup = buf.readBoolean();
            String name = buf.readUtf(StationRegistry.MAX_NAME * 4);
            boolean canEdit = buf.readBoolean();
            UUID last = buf.readBoolean() ? buf.readUUID() : null;
            boolean transit = buf.readBoolean();
            return new Header(pos, id, setup, name, canEdit, last, transit);
        }
    }

    private final Header header;
    /** Solo lato client: ultima lista ricevuta dal server. */
    private List<StationEntry> entries = List.of();
    /** Cresce a ogni lista ricevuta: la schermata lo usa per accorgersi degli aggiornamenti. */
    private int listVersion = 0;

    /** Costruttore lato client: legge i dati scritti in StationBlock.openMenu(). */
    public StationMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, Header.read(extraData));
    }

    public StationMenu(int containerId, Inventory playerInventory, Header header) {
        super(LandoRailWay.STATION_MENU.get(), containerId);
        this.header = header;
    }

    public Header getHeader() { return this.header; }

    public List<StationEntry> getEntries() { return this.entries; }

    public int getListVersion() { return this.listVersion; }

    /** Client: arrivata una nuova lista dal server. */
    public void applyList(List<StationEntry> list) {
        this.entries = List.copyOf(list);
        this.listVersion++;
    }

    // ------------------------------------------------------------------ server

    public void handleAction(ServerPlayer player, StationActionPayload payload) {
        UUID stationId = this.header.stationId();
        switch (payload.action()) {
            case StationActionPayload.REFRESH -> LrwNetwork.sendList(player, this);

            case StationActionPayload.REGISTER -> {
                if (StationRegistry.isRegistered(stationId)) return;
                LrwDimension dim = LrwDimension.of(player.level());
                String name = StationRegistry.sanitize(payload.text());
                if (dim == null || name.isEmpty()) return;
                StationRegistry.register(stationId, name, player, this.header.pos(), dim);
                player.sendSystemMessage(Component.translatable("msg.lrw.station.registered", name), true);
                LrwNetwork.refreshOpenMenus(player.level().getServer());
                // Riapre subito la GUI in modalità "partenza"
                StationBlock.openMenu(player, this.header.pos(), stationId);
            }

            case StationActionPayload.SET_NICKNAME -> {
                UUID target = StationRegistry.parse(payload.uuid());
                if (target == null) return;
                StationRegistry.setNickname(target, player.getUUID(), payload.text());
                LrwNetwork.sendList(player, this);
            }

            case StationActionPayload.RENAME -> {
                StationRecord record = StationRegistry.get(stationId);
                if (!StationRegistry.canEdit(player, record)) return;
                if (StationRegistry.rename(stationId, payload.text())) {
                    LrwNetwork.refreshOpenMenus(player.level().getServer());
                }
            }

            case StationActionPayload.SET_TRANSIT -> {
                StationRecord record = StationRegistry.get(stationId);
                if (!StationRegistry.canEdit(player, record)) return;
                StationRegistry.setTransit(stationId, "1".equals(payload.text()));
            }

            case StationActionPayload.DEPART -> {
                UUID dest = StationRegistry.parse(payload.uuid());
                if (dest == null) return;
                if (StationDeparture.depart(player, this.header.pos(), stationId, dest)) {
                    player.closeContainer();
                }
            }

            default -> { }
        }
    }

    // ------------------------------------------------------------------ vanilla

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        BlockPos pos = this.header.pos();
        return player.level().getBlockState(pos).getBlock() instanceof StationBlock
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0;
    }
}
