package com.landonfire.lrw.network;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.routing.NetworkGraph;
import com.landonfire.lrw.routing.NetworkGraph.EdgeRecord;
import com.landonfire.lrw.routing.NetworkGraph.EdgeStatus;
import com.landonfire.lrw.routing.NetworkGraph.NodeRecord;
import com.landonfire.lrw.routing.NetworkGraph.NodeType;
import com.landonfire.lrw.routing.NetworkScanner;
import com.landonfire.lrw.station.StationRecord;
import com.landonfire.lrw.station.StationRegistry;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Server -> client: tutto il grafo della rete, per la mappa sinottica. */
public record NetworkMapPayload(List<MapNode> nodes, List<MapEdge> edges, boolean scanning,
                                String focusFrom, String focusTo, List<StalledCart> stalled) implements CustomPacketPayload {

    /** Vagonetto merci bloccato (fermo da 30 s lontano da un terminale). */
    public record StalledCart(String dim, int x, int z) {}

    public static final byte STATION = 0;
    public static final byte DEVIATION = 1;
    public static final byte PORTAL = 2;
    public static final byte CARGO = 3;

    /** Stazione passeggeri o terminale merci (entrambi capolinea, selezionabili per i percorsi). */
    public static boolean isStationType(byte type) {
        return type == STATION || type == CARGO;
    }

    /** Deviatori: diramazione (entrata unica) o confluenza (uscita unica). */
    public static final byte MODE_NONE = 0;
    public static final byte MODE_SPLIT = 1;
    public static final byte MODE_MERGE = 2;

    /**
     * label = nome della stazione come lo vede il giocatore (soprannome se c'è); linked = indice del portale
     * gemello o -1; mode = MODE_*; facing = lato speciale del deviatore (Direction.get2DDataValue) o -1.
     */
    public record MapNode(String id, byte type, String dim, int x, int y, int z, String label, int linked,
                          byte mode, byte facing, boolean transit) {}

    /** to = indice del nodo di arrivo o -1; status = EdgeStatus.ordinal(). */
    public record MapEdge(int from, int to, byte status, int length, int endX, int endY, int endZ, int[] path) {

        public EdgeStatus statusEnum() {
            EdgeStatus[] all = EdgeStatus.values();
            return this.status >= 0 && this.status < all.length ? all[this.status] : EdgeStatus.DEAD_END;
        }
    }

    public static final Type<NetworkMapPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(LandoRailWay.MOD_ID, "network_map"));

    public static final StreamCodec<FriendlyByteBuf, NetworkMapPayload> STREAM_CODEC =
            StreamCodec.ofMember(NetworkMapPayload::write, NetworkMapPayload::read);

    // ------------------------------------------------------------------ costruzione (server)

    /** focusFrom/focusTo: UUID delle stazioni del percorso da evidenziare all'apertura (o ""). */
    public static NetworkMapPayload build(ServerPlayer player, String focusFrom, String focusTo) {
        NetworkGraph.Data g = NetworkGraph.get();
        Map<String, Integer> index = new HashMap<>();
        List<NodeRecord> ordered = new ArrayList<>(g.nodes.values());
        for (int i = 0; i < ordered.size(); i++) index.put(ordered.get(i).id, i);

        List<MapNode> nodes = new ArrayList<>(ordered.size());
        for (NodeRecord n : ordered) {
            byte type = n.type == NodeType.STATION ? STATION : n.type == NodeType.PORTAL ? PORTAL : DEVIATION;
            String label = "";
            if (n.type == NodeType.STATION) {
                StationRecord r = StationRegistry.get(StationRegistry.parse(n.stationId));
                label = r == null ? "?" : StationRegistry.displayName(r, player.getUUID());
                if (r != null && r.isCargo()) type = CARGO;
            }
            int linked = n.linked == null ? -1 : index.getOrDefault(n.linked, -1);
            byte mode = MODE_NONE;
            byte facing = -1;
            if (n.type == NodeType.DEVIATION) {
                mode = "out".equals(n.mode) ? MODE_MERGE : MODE_SPLIT;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    if (d.getSerializedName().equals(n.facing)) facing = (byte) d.get2DDataValue();
                }
            }
            nodes.add(new MapNode(n.id, type, n.dim == null ? "" : n.dim, n.x, n.y, n.z, label, linked, mode, facing, n.transit));
        }

        List<MapEdge> edges = new ArrayList<>();
        for (EdgeRecord e : g.edges) {
            if (e.status == EdgeStatus.NOT_CONNECTED) continue;
            Integer from = index.get(e.from);
            if (from == null) continue;
            int to = e.to == null ? -1 : index.getOrDefault(e.to, -1);
            edges.add(new MapEdge(from, to, (byte) e.status.ordinal(), e.length, e.endX, e.endY, e.endZ,
                    e.path == null ? new int[0] : e.path));
        }
        List<StalledCart> stalled = new ArrayList<>();
        for (com.landonfire.lrw.entity.CargoTracker.Stalled s : com.landonfire.lrw.entity.CargoTracker.all()) {
            stalled.add(new StalledCart(s.dim(), s.x(), s.z()));
        }
        return new NetworkMapPayload(nodes, edges, NetworkScanner.isRunning(), focusFrom, focusTo, stalled);
    }

    // ------------------------------------------------------------------ rete

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.nodes.size());
        for (MapNode n : this.nodes) {
            buf.writeUtf(n.id(), 256);
            buf.writeByte(n.type());
            buf.writeUtf(n.dim(), 32);
            buf.writeVarInt(n.x());
            buf.writeVarInt(n.y());
            buf.writeVarInt(n.z());
            buf.writeUtf(n.label(), 256);
            buf.writeVarInt(n.linked());
            buf.writeByte(n.mode());
            buf.writeByte(n.facing());
            buf.writeBoolean(n.transit());
        }
        buf.writeVarInt(this.edges.size());
        for (MapEdge e : this.edges) {
            buf.writeVarInt(e.from());
            buf.writeVarInt(e.to());
            buf.writeByte(e.status());
            buf.writeVarInt(e.length());
            buf.writeVarInt(e.endX());
            buf.writeVarInt(e.endY());
            buf.writeVarInt(e.endZ());
            buf.writeVarIntArray(e.path());
        }
        buf.writeBoolean(this.scanning);
        buf.writeUtf(this.focusFrom, 64);
        buf.writeUtf(this.focusTo, 64);
        buf.writeVarInt(this.stalled.size());
        for (StalledCart c : this.stalled) {
            buf.writeUtf(c.dim(), 32);
            buf.writeVarInt(c.x());
            buf.writeVarInt(c.z());
        }
    }

    public static NetworkMapPayload read(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        List<MapNode> nodes = new ArrayList<>(Math.min(n, 65536));
        for (int i = 0; i < n; i++) {
            nodes.add(new MapNode(buf.readUtf(256), buf.readByte(), buf.readUtf(32),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(256), buf.readVarInt(),
                    buf.readByte(), buf.readByte(), buf.readBoolean()));
        }
        int m = buf.readVarInt();
        List<MapEdge> edges = new ArrayList<>(Math.min(m, 65536));
        for (int i = 0; i < m; i++) {
            edges.add(new MapEdge(buf.readVarInt(), buf.readVarInt(), buf.readByte(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarIntArray()));
        }
        boolean scanning = buf.readBoolean();
        String focusFrom = buf.readUtf(64);
        String focusTo = buf.readUtf(64);
        int k = buf.readVarInt();
        List<StalledCart> stalled = new ArrayList<>(Math.min(k, 4096));
        for (int i = 0; i < k; i++) {
            stalled.add(new StalledCart(buf.readUtf(32), buf.readVarInt(), buf.readVarInt()));
        }
        return new NetworkMapPayload(nodes, edges, scanning, focusFrom, focusTo, stalled);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
