package com.landonfire.lrw.routing;

import com.landonfire.lrw.LrwConfig;
import com.landonfire.lrw.block.DeviationMode;
import com.landonfire.lrw.block.DeviationRailBlock;
import com.landonfire.lrw.block.entity.StationLike;
import com.landonfire.lrw.routing.NetworkGraph.EdgeRecord;
import com.landonfire.lrw.routing.NetworkGraph.EdgeStatus;
import com.landonfire.lrw.routing.NetworkGraph.NodeRecord;
import com.landonfire.lrw.routing.NetworkGraph.NodeType;
import com.landonfire.lrw.station.LrwDimension;
import com.landonfire.lrw.station.StationRails;
import com.landonfire.lrw.station.StationRecord;
import com.landonfire.lrw.station.StationRegistry;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Esploratore dei binari. Ricostruisce l'intero grafo della rete un po' per tick (budget di passi),
 * partendo dalle partenze delle stazioni e dalle uscite dei deviatori conosciuti.
 * I deviatori incontrati lungo i binari vengono aggiunti e scansionati a loro volta.
 */
public final class NetworkScanner {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** Attesa (tick) dopo una modifica prima di ricostruire: raggruppa più modifiche ravvicinate. */
    private static final int DEBOUNCE_TICKS = 40;
    /** Attesa dopo una modifica ai binari: più lunga, perché mentre si costruisce si posano molti binari. */
    public static final int RAIL_DEBOUNCE_TICKS = 100;
    /** Attesa all'avvio del server prima della scansione che ricrea i blocchi sorvegliati. */
    public static final int STARTUP_DEBOUNCE_TICKS = 200;

    /** Firma di un blocco sorvegliato senza binario (o con un blocco che non è un binario normale). */
    static final byte NO_RAIL = -1;
    /** Firma di un blocco portale del Nether (accendere/rompere un portale cambia la rete). */
    static final byte PORTAL_BLOCK = -3;

    private static int dirtyCountdown = -1;
    private static boolean rescanAfter = false;
    @Nullable
    private static Job job = null;
    private static final Set<UUID> notifyPlayers = new HashSet<>();
    /** Deviatori piazzati dopo l'ultima scansione (semi aggiuntivi per la prossima). */
    private static final Set<String> pendingDeviations = new LinkedHashSet<>();

    private NetworkScanner() {}

    // ------------------------------------------------------------------ API

    /** Qualcosa nella rete è cambiato: ricostruzione fra poco. */
    public static void markDirty() {
        markDirty(DEBOUNCE_TICKS);
    }

    /** Ricostruzione fra {@code ticks} tick; ogni nuova modifica fa ripartire l'attesa. */
    public static void markDirty(int ticks) {
        dirtyCountdown = Math.max(dirtyCountdown, ticks);
    }

    /** Firma di un blocco: forma del binario normale, oppure NO_RAIL. */
    public static byte signature(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof BaseRailBlock rail && !(state.getBlock() instanceof DeviationRailBlock)) {
            return (byte) rail.getRailDirection(state, level, pos, null).ordinal();
        }
        return state.is(Blocks.NETHER_PORTAL) ? PORTAL_BLOCK : NO_RAIL;
    }

    /** Un deviatore è stato piazzato: lo ricordiamo come punto di partenza e ricostruiamo. */
    public static void deviationPlaced(ServerLevel level, BlockPos pos) {
        LrwDimension dim = LrwDimension.of(level);
        if (dim == null) return;
        pendingDeviations.add(dim.code() + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ());
        markDirty();
    }

    public static void requestRebuild(MinecraftServer server, @Nullable ServerPlayer requester) {
        if (requester != null) notifyPlayers.add(requester.getUUID());
        if (job == null) {
            job = new Job(server);
        } else {
            rescanAfter = true;
        }
    }

    public static boolean isRunning() {
        return job != null;
    }

    public static void reset() {
        job = null;
        dirtyCountdown = -1;
        rescanAfter = false;
        notifyPlayers.clear();
        pendingDeviations.clear();
    }

    /** Da chiamare a ogni tick del server. */
    public static void tick(MinecraftServer server) {
        if (dirtyCountdown >= 0 && --dirtyCountdown < 0) {
            requestRebuild(server, null);
        }
        if (job == null) return;

        if (job.run(LrwConfig.SCAN_STEPS_PER_TICK.get())) {
            NetworkGraph.replace(job.result, job.watch);
            int nodes = job.result.nodes.size();
            int edges = job.result.edges.size();
            long errors = job.result.edges.stream()
                    .filter(e -> e.status != EdgeStatus.OK && e.status != EdgeStatus.NOT_CONNECTED).count();
            LOGGER.info("[lrw] Rete ricostruita: {} nodi, {} tratti, {} problemi", nodes, edges, errors);
            for (UUID id : notifyPlayers) {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p != null) {
                    p.sendSystemMessage(Component.translatable("msg.lrw.network.rebuilt", nodes, edges, errors));
                }
            }
            notifyPlayers.clear();
            job = null;
            if (rescanAfter) {
                rescanAfter = false;
                job = new Job(server);
            }
        }
    }

    // ------------------------------------------------------------------ geometria dei binari

    /** I due lati collegati da una forma di binario. */
    static Direction[] ends(RailShape shape) {
        return switch (shape) {
            case NORTH_SOUTH, ASCENDING_NORTH, ASCENDING_SOUTH -> new Direction[]{Direction.NORTH, Direction.SOUTH};
            case EAST_WEST, ASCENDING_EAST, ASCENDING_WEST -> new Direction[]{Direction.EAST, Direction.WEST};
            case SOUTH_EAST -> new Direction[]{Direction.SOUTH, Direction.EAST};
            case SOUTH_WEST -> new Direction[]{Direction.SOUTH, Direction.WEST};
            case NORTH_WEST -> new Direction[]{Direction.NORTH, Direction.WEST};
            case NORTH_EAST -> new Direction[]{Direction.NORTH, Direction.EAST};
        };
    }

    /** true se la forma sale (+1 in altezza) verso il lato indicato. */
    static boolean ascendsToward(RailShape shape, Direction side) {
        return switch (shape) {
            case ASCENDING_NORTH -> side == Direction.NORTH;
            case ASCENDING_SOUTH -> side == Direction.SOUTH;
            case ASCENDING_EAST -> side == Direction.EAST;
            case ASCENDING_WEST -> side == Direction.WEST;
            default -> false;
        };
    }

    /** Lati di ENTRATA di un deviatore, in base a modo e lato speciale. */
    static boolean isDeviationInput(BlockState state, Direction side) {
        Direction special = state.getValue(DeviationRailBlock.FACING);
        boolean entryMode = state.getValue(DeviationRailBlock.MODE) == DeviationMode.ENTRY;
        return entryMode == (side == special);
    }

    // ------------------------------------------------------------------ lavoro di scansione

    private record Start(ServerLevel level, String from, String fromSide, BlockPos pos,
                         @Nullable Direction enteredFrom, @Nullable Direction leaveDeviationTo) {}

    private static final class Job {
        final NetworkGraph.Data result = new NetworkGraph.Data();
        final Deque<Start> queue = new ArrayDeque<>();
        final Map<String, Long2ByteOpenHashMap> watch = new HashMap<>();
        @Nullable
        Walker walker;

        void watch(ServerLevel level, BlockPos pos) {
            LrwDimension dim = LrwDimension.of(level);
            if (dim == null) return;
            this.watch.computeIfAbsent(dim.code(), k -> new Long2ByteOpenHashMap()).put(pos.asLong(), signature(level, pos));
        }

        Job(MinecraftServer server) {
            // 1) stazioni: nodo + partenza (se c'è)
            for (StationRecord r : StationRegistry.all()) {
                LrwDimension dim = LrwDimension.fromCode(r.dim);
                ServerLevel level = dim == null ? null : dim.level(server);
                if (level == null) continue;
                BlockPos pos = new BlockPos(r.x, r.y, r.z);
                NodeRecord node = new NodeRecord();
                node.id = NetworkGraph.stationNodeId(r.id);
                node.type = NodeType.STATION;
                node.dim = r.dim;
                node.x = r.x;
                node.y = r.y;
                node.z = r.z;
                node.stationId = r.id;
                node.transit = r.transit;
                result.nodes.put(node.id, node);

                Direction dir = StationRails.findDeparture(level, pos);
                if (dir != null) {
                    queue.add(new Start(level, node.id, "departure", pos.relative(dir), dir.getOpposite(), null));
                } else {
                    // Stazione senza partenza: quando qualcuno posa il binario alimentato, riscansioniamo
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        watch(level, pos.relative(d));
                    }
                }
            }
            // 2) deviatori già noti + piazzati di recente
            for (NodeRecord n : NetworkGraph.get().nodes.values()) {
                if (n.type == NodeType.DEVIATION) {
                    seedDeviation(server, n.dim, n.x, n.y, n.z);
                }
            }
            for (String key : pendingDeviations) {
                String[] p = key.split("\\|");
                seedDeviation(server, p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
            }
            pendingDeviations.clear();
        }

        private void seedDeviation(MinecraftServer server, String dimCode, int x, int y, int z) {
            LrwDimension dim = LrwDimension.fromCode(dimCode);
            ServerLevel level = dim == null ? null : dim.level(server);
            if (level != null) addDeviation(level, new BlockPos(x, y, z));
        }

        /** Aggiunge un deviatore (se c'è davvero) e mette in coda le sue uscite. */
        @Nullable
        String addDeviation(ServerLevel level, BlockPos pos) {
            LrwDimension dim = LrwDimension.of(level);
            if (dim == null) return null;
            String id = NetworkGraph.deviationId(dim.code(), pos.getX(), pos.getY(), pos.getZ());
            if (result.nodes.containsKey(id)) return id;
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof DeviationRailBlock)) return null;

            NodeRecord node = new NodeRecord();
            node.id = id;
            node.type = NodeType.DEVIATION;
            node.dim = dim.code();
            node.x = pos.getX();
            node.y = pos.getY();
            node.z = pos.getZ();
            node.facing = state.getValue(DeviationRailBlock.FACING).getSerializedName();
            node.mode = state.getValue(DeviationRailBlock.MODE).getSerializedName();
            result.nodes.put(id, node);

            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (!isDeviationInput(state, side)) {
                    queue.add(new Start(level, id, side.getSerializedName(), pos, null, side));
                }
            }
            return id;
        }

        /** @return true quando tutta la rete è stata scansionata. */
        boolean run(int budget) {
            while (budget-- > 0) {
                if (this.walker == null) {
                    Start next = this.queue.poll();
                    if (next == null) {
                        // Finiti i binari "normali": collega i portali e aggiungi le loro uscite
                        if (finishPortals()) continue;
                        return true;
                    }
                    this.walker = new Walker(this, next);
                }
                EdgeRecord done = this.walker.step();
                if (done != null) {
                    // Un'"uscita" di portale che porta contromano era in realtà un'entrata: la scartiamo
                    boolean wrongPortalExit = done.status == EdgeStatus.WRONG_WAY
                            && done.fromSide != null && done.fromSide.startsWith("rail:");
                    if (!wrongPortalExit) {
                        this.result.edges.add(done);
                    }
                    this.walker = null;
                }
            }
            return false;
        }

        // ---------------------------------------------------------- portali

        /** Portale -> binari da cui i vagonetti ENTRANO (non vanno usati come uscite). */
        final Map<String, Set<BlockPos>> portalEntries = new HashMap<>();
        final Map<String, LrwPortals.PortalShape> portalShapes = new HashMap<>();
        final Map<String, ServerLevel> portalLevels = new HashMap<>();
        final Set<String> portalsLinked = new HashSet<>();
        final Set<String> portalsExited = new HashSet<>();
        /** Lato di marcia: +1 sinistra, -1 destra, 0 = non ancora deciso. */
        int trafficHand = 0;

        /**
         * Decide il lato di marcia (config, oppure dalla maggioranza delle entrate già trovate seguendo la rete)
         * e segna come contromano le entrate dal lato sbagliato.
         */
        private void decideTrafficHand() {
            switch (LrwConfig.TRAFFIC_SIDE.get()) {
                case LEFT -> this.trafficHand = 1;
                case RIGHT -> this.trafficHand = -1;
                default -> {
                    int votes = 0;
                    for (Map.Entry<String, Set<BlockPos>> e : this.portalEntries.entrySet()) {
                        LrwPortals.PortalShape shape = this.portalShapes.get(e.getKey());
                        for (BlockPos rail : e.getValue()) votes += shape.hand(rail, false);
                    }
                    this.trafficHand = votes < 0 ? -1 : 1;
                }
            }
            for (EdgeRecord e : this.result.edges) {
                if (e.status != EdgeStatus.OK || e.toSide == null || !e.toSide.startsWith("entry:")) continue;
                LrwPortals.PortalShape shape = this.portalShapes.get(e.to);
                BlockPos rail = parseEntry(e.toSide);
                if (shape != null && rail != null && shape.hand(rail, false) == -this.trafficHand) {
                    e.status = EdgeStatus.WRONG_WAY;
                    Set<BlockPos> entries = this.portalEntries.get(e.to);
                    if (entries != null) entries.remove(rail);
                }
            }
        }

        @Nullable
        private static BlockPos parseEntry(String side) {
            try {
                String[] xyz = side.substring(6).split(",");
                return new BlockPos(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2]));
            } catch (RuntimeException e) {
                return null;
            }
        }

        /** Registra il portale che contiene {@code portalBlock}; {@code entryRail} = binario da cui si entra. */
        @Nullable
        String addPortal(ServerLevel level, BlockPos portalBlock, @Nullable BlockPos entryRail) {
            LrwPortals.PortalShape shape = LrwPortals.scan(level, portalBlock);
            LrwDimension dim = LrwDimension.of(level);
            if (shape == null || dim == null) return null;
            String id = shape.id();
            if (!this.result.nodes.containsKey(id)) {
                NodeRecord node = new NodeRecord();
                node.id = id;
                node.type = NodeType.PORTAL;
                node.dim = dim.code();
                BlockPos ref = shape.bottomRow().isEmpty() ? portalBlock : shape.bottomRow().get(0);
                node.x = ref.getX();
                node.y = ref.getY();
                node.z = ref.getZ();
                this.result.nodes.put(id, node);
                this.portalShapes.put(id, shape);
                this.portalLevels.put(id, level);
                // Accendere/spegnere il portale cambia la rete
                for (BlockPos b : shape.bottomRow()) watch(level, b);
            }
            if (entryRail != null) {
                this.portalEntries.computeIfAbsent(id, k -> new HashSet<>()).add(entryRail.immutable());
            }
            return id;
        }

        /** @return true se ha aggiunto altro lavoro (nuovi portali o nuove uscite da scansionare). */
        private boolean finishPortals() {
            if (this.trafficHand == 0 && !this.portalShapes.isEmpty()) {
                decideTrafficHand();
            }
            boolean added = false;
            for (String id : new ArrayList<>(this.portalShapes.keySet())) {
                LrwPortals.PortalShape shape = this.portalShapes.get(id);
                ServerLevel level = this.portalLevels.get(id);

                // 1) collegamento con il portale dell'altra dimensione
                if (this.portalsLinked.add(id)) {
                    EdgeRecord link = new EdgeRecord();
                    link.from = id;
                    link.fromSide = "teleport";
                    link.length = 1;
                    BlockPos other = LrwPortals.findLinked(level, shape);
                    ServerLevel otherLevel = LrwPortals.otherLevel(level);
                    String otherId = other == null || otherLevel == null ? null : addPortal(otherLevel, other, null);
                    if (otherId != null) {
                        this.result.nodes.get(id).linked = otherId;
                        link.to = otherId;
                        link.toSide = "teleport";
                        link.status = EdgeStatus.OK;
                        link.endX = other.getX();
                        link.endY = other.getY();
                        link.endZ = other.getZ();
                    } else {
                        link.status = EdgeStatus.PORTAL;
                        link.endX = this.result.nodes.get(id).x;
                        link.endY = this.result.nodes.get(id).y;
                        link.endZ = this.result.nodes.get(id).z;
                    }
                    this.result.edges.add(link);
                    added = true;
                }

                // 2) uscite: binari dritti attaccati alla fila bassa che non sono entrate
                if (this.portalsExited.add(id)) {
                    Set<BlockPos> entries = this.portalEntries.getOrDefault(id, Set.of());
                    for (BlockPos b : shape.bottomRow()) {
                        for (Direction face : shape.faces()) {
                            BlockPos rail = b.relative(face);
                            watch(level, rail);
                            // Uscita = binario dal lato di marcia per chi esce (al centro: se non è un'entrata)
                            int hand = shape.hand(rail, true);
                            boolean isExit = hand == 0 ? !entries.contains(rail) : hand == this.trafficHand;
                            if (isExit && LrwPortals.isStraightRail(level, rail, face)) {
                                this.queue.add(new Start(level, id, LrwPortals.exitSide(rail, face), rail, face.getOpposite(), null));
                                added = true;
                            }
                        }
                    }
                }
            }
            return added;
        }
    }

    // ------------------------------------------------------------------ segue un singolo tratto

    private static final class Walker {
        final Job job;
        final ServerLevel level;
        final EdgeRecord edge = new EdgeRecord();
        final Set<BlockPos> visited = new HashSet<>();
        final int maxLength = LrwConfig.MAX_SEGMENT_LENGTH.get();
        final boolean fromDeviation;

        BlockPos pos;
        Direction enteredFrom;
        boolean cameDown = false;
        /** Solo all'inizio da un deviatore: lato da cui uscire. */
        @Nullable
        Direction pendingLeave;

        Walker(Job job, Start start) {
            this.job = job;
            this.level = start.level();
            this.edge.from = start.from();
            this.edge.fromSide = start.fromSide();
            this.pos = start.pos();
            this.enteredFrom = start.enteredFrom();
            this.pendingLeave = start.leaveDeviationTo();
            this.fromDeviation = this.pendingLeave != null;
            this.visited.add(this.pos);
            addPoint(this.pos);
        }

        /** Un passo: @return l'arco completato, oppure null se il tratto continua. */
        @Nullable
        EdgeRecord step() {
            if (this.pendingLeave != null) {
                Direction leave = this.pendingLeave;
                this.pendingLeave = null;
                return moveTo(this.pos, leave, false);
            }

            this.job.watch(this.level, this.pos);
            BlockState state = this.level.getBlockState(this.pos);
            if (!(state.getBlock() instanceof BaseRailBlock rail)) {
                return finish(EdgeStatus.DEAD_END, this.pos);
            }
            RailShape shape = rail.getRailDirection(state, this.level, this.pos, null);
            Direction[] ends = ends(shape);
            boolean connects = (ends[0] == this.enteredFrom || ends[1] == this.enteredFrom)
                    && ascendsToward(shape, this.enteredFrom) == this.cameDown;
            if (!connects) {
                // Il primo binario dopo un deviatore che non punta verso di lui = lato non usato
                boolean firstBlock = this.fromDeviation && this.edge.length == 1;
                return finish(firstBlock ? EdgeStatus.NOT_CONNECTED : EdgeStatus.DEAD_END, this.pos);
            }
            Direction out = ends[0] == this.enteredFrom ? ends[1] : ends[0];
            return moveTo(this.pos, out, ascendsToward(shape, out));
        }

        @Nullable
        private EdgeRecord moveTo(BlockPos from, Direction dir, boolean up) {
            // Forma del tracciato per la mappa: un punto a ogni cambio di direzione
            if (dir != this.lastDir) {
                addPoint(from);
                this.lastDir = dir;
            }
            BlockPos next = from.relative(dir);
            if (up) next = next.above();
            this.edge.length++;
            if (this.edge.length > this.maxLength) {
                return finish(EdgeStatus.TOO_LONG, next);
            }

            BlockPos cand;
            boolean down;
            if (BaseRailBlock.isRail(this.level, next)) {
                cand = next;
                down = false;
            } else if (BaseRailBlock.isRail(this.level, next.below())) {
                cand = next.below();
                down = true;
            } else {
                // Qui il binario finisce: se qualcuno ci posa un binario, la rete va riscansionata
                this.job.watch(this.level, next);
                this.job.watch(this.level, next.below());
                if (this.level.getBlockState(next).is(Blocks.NETHER_PORTAL)) {
                    // Entrata in un portale: il tratto arriva al nodo "portale"
                    String portal = this.job.addPortal(this.level, next, from);
                    if (portal != null) {
                        this.edge.to = portal;
                        this.edge.toSide = "entry:" + from.getX() + "," + from.getY() + "," + from.getZ();
                        // Se il lato di marcia è già noto, un'entrata dal lato sbagliato è contromano
                        boolean wrongSide = this.job.trafficHand != 0
                                && this.job.portalShapes.get(portal).hand(from, false) == -this.job.trafficHand;
                        if (wrongSide) {
                            this.job.portalEntries.getOrDefault(portal, new HashSet<>()).remove(from);
                        }
                        return finish(wrongSide ? EdgeStatus.WRONG_WAY : EdgeStatus.OK, next);
                    }
                }
                EdgeStatus status = this.fromDeviation && this.edge.length == 1 ? EdgeStatus.NOT_CONNECTED : EdgeStatus.DEAD_END;
                return finish(status, next);
            }

            Direction entry = dir.getOpposite();
            BlockState cs = this.level.getBlockState(cand);

            // Arrivo a un deviatore
            if (cs.getBlock() instanceof DeviationRailBlock) {
                if (down) return finish(EdgeStatus.DEAD_END, cand);
                String target = this.job.addDeviation(this.level, cand);
                this.edge.to = target;
                this.edge.toSide = entry.getSerializedName();
                return finish(isDeviationInput(cs, entry) ? EdgeStatus.OK : EdgeStatus.WRONG_WAY, cand);
            }

            // Arrivo a una stazione (binario attivatore attaccato) o contro una partenza
            BlockPos stationPos = StationRails.findAdjacentStation(this.level, cand);
            if (stationPos != null) {
                String stationNode = null;
                if (this.level.getBlockEntity(stationPos) instanceof StationLike be
                        && StationRegistry.isRegistered(be.getStationId())) {
                    stationNode = NetworkGraph.stationNodeId(be.getStationId().toString());
                }
                if (StationRails.isArrivalRail(cs)) {
                    this.edge.to = stationNode;
                    this.edge.toSide = "arrival";
                    return finish(stationNode != null ? EdgeStatus.OK : EdgeStatus.DEAD_END, cand);
                }
                Direction dep = StationRails.findDeparture(this.level, stationPos);
                if (dep != null && stationPos.relative(dep).equals(cand)) {
                    this.edge.to = stationNode;
                    this.edge.toSide = "departure";
                    return finish(EdgeStatus.WRONG_WAY, cand);
                }
            }

            if (!this.visited.add(cand)) {
                return finish(EdgeStatus.LOOP, cand);
            }
            this.pos = cand;
            this.enteredFrom = entry;
            this.cameDown = down;
            return null;
        }

        // ---------------------------------------------------------- forma del tracciato

        private final List<int[]> points = new ArrayList<>();
        @Nullable
        private Direction lastDir;

        private void addPoint(BlockPos p) {
            int[] last = this.points.isEmpty() ? null : this.points.get(this.points.size() - 1);
            if (last == null || last[0] != p.getX() || last[1] != p.getZ()) {
                this.points.add(new int[]{p.getX(), p.getZ()});
            }
        }

        /** Semplifica la linea (Ramer-Douglas-Peucker): i binari "a scaletta" diventano una diagonale. */
        private static void simplify(List<int[]> pts, int from, int to, double eps, boolean[] keep) {
            if (to <= from + 1) return;
            double ax = pts.get(from)[0], az = pts.get(from)[1];
            double bx = pts.get(to)[0], bz = pts.get(to)[1];
            double len = Math.hypot(bx - ax, bz - az);
            int best = -1;
            double bestD = eps;
            for (int i = from + 1; i < to; i++) {
                double px = pts.get(i)[0], pz = pts.get(i)[1];
                double d = len < 1.0E-6 ? Math.hypot(px - ax, pz - az)
                        : Math.abs((bx - ax) * (az - pz) - (ax - px) * (bz - az)) / len;
                if (d > bestD) {
                    bestD = d;
                    best = i;
                }
            }
            if (best >= 0) {
                keep[best] = true;
                simplify(pts, from, best, eps, keep);
                simplify(pts, best, to, eps, keep);
            }
        }

        private EdgeRecord finish(EdgeStatus status, BlockPos at) {
            addPoint(at);
            boolean[] keep = new boolean[this.points.size()];
            if (keep.length > 0) {
                keep[0] = true;
                keep[keep.length - 1] = true;
                simplify(this.points, 0, keep.length - 1, 1.0, keep);
            }
            List<Integer> flat = new ArrayList<>();
            for (int i = 0; i < keep.length; i++) {
                if (keep[i]) {
                    flat.add(this.points.get(i)[0]);
                    flat.add(this.points.get(i)[1]);
                }
            }
            this.edge.path = flat.stream().mapToInt(Integer::intValue).toArray();
            this.edge.status = status;
            this.edge.endX = at.getX();
            this.edge.endY = at.getY();
            this.edge.endZ = at.getZ();
            return this.edge;
        }
    }
}
