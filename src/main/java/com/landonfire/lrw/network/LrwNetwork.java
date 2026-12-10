package com.landonfire.lrw.network;

import com.landonfire.lrw.menu.CargoConfigMenu;
import com.landonfire.lrw.menu.DeviationMenu;
import com.landonfire.lrw.menu.StationMenu;
import com.landonfire.lrw.station.StationRegistry;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Registrazione dei pacchetti e piccoli helper di invio. */
public final class LrwNetwork {

    private LrwNetwork() {}

    /** Listener dell'event bus della mod (vedi costruttore di LandoRailWay). */
    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(StationActionPayload.TYPE, StationActionPayload.STREAM_CODEC, LrwNetwork::handleAction);
        registrar.playToServer(DeviationActionPayload.TYPE, DeviationActionPayload.STREAM_CODEC, LrwNetwork::handleDeviation);
        registrar.playToServer(MapRequestPayload.TYPE, MapRequestPayload.STREAM_CODEC, LrwNetwork::handleMapRequest);
        registrar.playToServer(MapDepartPayload.TYPE, MapDepartPayload.STREAM_CODEC, LrwNetwork::handleMapDepart);
        registrar.playToServer(CartsRequestPayload.TYPE, CartsRequestPayload.STREAM_CODEC, LrwNetwork::handleCartsRequest);
        registrar.playToClient(CartsPayload.TYPE, CartsPayload.STREAM_CODEC, LrwNetwork::handleCarts);
        registrar.playToClient(NetworkMapPayload.TYPE, NetworkMapPayload.STREAM_CODEC, LrwNetwork::handleMap);
        registrar.playToServer(CargoActionPayload.TYPE, CargoActionPayload.STREAM_CODEC, LrwNetwork::handleCargoAction);
        registrar.playToClient(StationListPayload.TYPE, StationListPayload.STREAM_CODEC, LrwNetwork::handleList);
    }

    // ---------------------------------------------------------------- server

    private static void handleAction(StationActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            // Accetta l'azione solo se il giocatore ha DAVVERO aperto quella GUI (e quindi è vicino al blocco)
            if (context.player() instanceof ServerPlayer player
                    && player.containerMenu instanceof StationMenu menu
                    && menu.containerId == payload.containerId()
                    && menu.stillValid(player)) {
                menu.handleAction(player, payload);
            }
        });
    }

    private static void handleDeviation(DeviationActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player
                    && player.containerMenu instanceof DeviationMenu menu
                    && menu.containerId == payload.containerId()
                    && menu.stillValid(player)) {
                menu.handleAction(player, payload);
            }
        });
    }

    private static void handleMapRequest(MapRequestPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                sendMap(player, payload.fromStation(), payload.toStation());
            }
        });
    }

    /**
     * "Parti" dalla mappa: valido solo se il giocatore è ancora vicino al blocco della stazione di partenza
     * (stesse regole della GUI della stazione).
     */
    private static void handleMapDepart(MapDepartPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            java.util.UUID from = StationRegistry.parse(payload.fromStation());
            java.util.UUID to = StationRegistry.parse(payload.toStation());
            com.landonfire.lrw.station.StationRecord r = StationRegistry.get(from);
            com.landonfire.lrw.station.LrwDimension dim = com.landonfire.lrw.station.LrwDimension.of(player.level());
            if (r == null || to == null || dim == null || !dim.code().equals(r.dim)) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("msg.lrw.depart.invalid"));
                return;
            }
            net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(r.x, r.y, r.z);
            boolean isStation = player.level().getBlockEntity(pos) instanceof com.landonfire.lrw.block.entity.StationBlockEntity be
                    && from.equals(be.getStationId());
            if (!isStation || player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("msg.lrw.map.too_far"));
                return;
            }
            com.landonfire.lrw.station.StationDeparture.depart(player, pos, from, to);
        });
    }

    private static void handleCartsRequest(CartsRequestPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                player.connection.send(new ClientboundCustomPayloadPacket(CartsPayload.build(player.level().getServer(), player)));
            }
        });
    }

    private static void handleCarts(CartsPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.landonfire.lrw.client.ClientMapHandler.carts(payload));
    }

    /** Manda la mappa al giocatore: il client apre (o aggiorna) la schermata della mappa. */
    public static void sendMap(ServerPlayer player, String focusFrom, String focusTo) {
        player.connection.send(new ClientboundCustomPayloadPacket(NetworkMapPayload.build(player, focusFrom, focusTo)));
    }

    private static void handleCargoAction(CargoActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player
                    && player.containerMenu instanceof CargoConfigMenu menu
                    && menu.containerId == payload.containerId()
                    && menu.stillValid(player)) {
                menu.handleAction(player, payload);
            }
        });
    }

    /** Lista dei terminali merci (separata da quella delle stazioni passeggeri). */
    public static void sendCargoList(ServerPlayer player, CargoConfigMenu menu) {
        var entries = StationRegistry.cargoEntriesFor(player, menu.getHeader().terminalId());
        player.connection.send(new ClientboundCustomPayloadPacket(new StationListPayload(menu.containerId, entries)));
    }

    public static void sendList(ServerPlayer player, StationMenu menu) {
        var entries = StationRegistry.entriesFor(player, menu.getHeader().stationId());
        player.connection.send(new ClientboundCustomPayloadPacket(new StationListPayload(menu.containerId, entries)));
    }

    /** Aggiorna la GUI di tutti i giocatori che hanno una stazione aperta (es. dopo una registrazione). */
    public static void refreshOpenMenus(MinecraftServer server) {
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (other.containerMenu instanceof StationMenu menu) {
                sendList(other, menu);
            } else if (other.containerMenu instanceof CargoConfigMenu cargo) {
                sendCargoList(other, cargo);
            }
        }
    }

    // ---------------------------------------------------------------- client

    private static void handleMap(NetworkMapPayload payload, IPayloadContext context) {
        // Eseguito solo sul client: la classe client viene caricata solo qui
        context.enqueueWork(() -> com.landonfire.lrw.client.ClientMapHandler.open(payload));
    }

    private static void handleList(StationListPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().containerMenu instanceof StationMenu menu
                    && menu.containerId == payload.containerId()) {
                menu.applyList(payload.entries());
            } else if (context.player().containerMenu instanceof CargoConfigMenu cargo
                    && cargo.containerId == payload.containerId()) {
                cargo.applyList(payload.entries());
            }
        });
    }
}
