package com.landonfire.lrw.routing;

import com.landonfire.lrw.LrwConfig;
import com.landonfire.lrw.entity.LrwCart;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import com.landonfire.lrw.routing.NetworkGraph.EdgeRecord;
import com.landonfire.lrw.routing.NetworkGraph.EdgeStatus;
import com.landonfire.lrw.routing.NetworkGraph.NodeRecord;
import com.landonfire.lrw.station.LrwDimension;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Fase d: portali del Nether come nodi della rete e teletrasporto dei vagonetti LRW.
 *
 * Regole di costruzione:
 * - la fila più bassa di blocchi portale deve essere all'altezza dei binari (ossidiana del telaio
 *   interrata di un blocco);
 * - i binari arrivano e ripartono DRITTI, perpendicolari al portale, attaccati alla fila più bassa;
 * - il portale dall'altra parte deve esistere già (la mod non ne crea di nuovi).
 */
public final class LrwPortals {

    /** Limite di blocchi portale esaminati (il portale vanilla più grande è 21x21). */
    private static final int MAX_PORTAL_BLOCKS = 512;

    private LrwPortals() {}

    // ------------------------------------------------------------------ forma del portale

    /** Un portale: tutti i suoi blocchi, l'asse e la fila più bassa. */
    public record PortalShape(String id, Direction.Axis axis, List<BlockPos> bottomRow) {

        /** I due lati da cui i binari possono arrivare/partire. */
        public Direction[] faces() {
            return this.axis == Direction.Axis.X
                    ? new Direction[]{Direction.NORTH, Direction.SOUTH}
                    : new Direction[]{Direction.EAST, Direction.WEST};
        }

        /**
         * Da che parte sta un binario attaccato al portale, per chi viaggia:
         * +1 = a SINISTRA, -1 = a DESTRA, 0 = al centro (o binario non attaccato al portale).
         * {@code exiting}=true: chi esce dal portale su quel binario; false: chi ci entra.
         */
        public int hand(BlockPos rail, boolean exiting) {
            for (Direction face : faces()) {
                BlockPos bottom = rail.relative(face.getOpposite());
                if (!this.bottomRow.contains(bottom)) continue;
                Direction travel = exiting ? face : face.getOpposite();
                Direction left = travel.getCounterClockWise();
                int minA = Integer.MAX_VALUE, maxA = Integer.MIN_VALUE;
                for (BlockPos b : this.bottomRow) {
                    int a = this.axis == Direction.Axis.X ? b.getX() : b.getZ();
                    minA = Math.min(minA, a);
                    maxA = Math.max(maxA, a);
                }
                // Posizione rispetto al centro, in mezzi blocchi per restare negli interi
                int offset2 = 2 * (this.axis == Direction.Axis.X ? bottom.getX() : bottom.getZ()) - (minA + maxA);
                int step = this.axis == Direction.Axis.X ? left.getStepX() : left.getStepZ();
                return Integer.signum(offset2 * step);
            }
            return 0;
        }

        /** Posizioni (davanti e dietro la fila più bassa) dove può stare un binario di entrata/uscita. */
        public List<BlockPos> railSpots() {
            List<BlockPos> spots = new ArrayList<>();
            for (BlockPos b : this.bottomRow) {
                for (Direction f : faces()) spots.add(b.relative(f));
            }
            return spots;
        }
    }

    public static String portalId(String dimCode, BlockPos min) {
        return "portal@" + dimCode + ":" + min.getX() + "," + min.getY() + "," + min.getZ();
    }

    /** Trova tutti i blocchi del portale che contiene {@code start}. */
    @Nullable
    public static PortalShape scan(ServerLevel level, BlockPos start) {
        LrwDimension dim = LrwDimension.of(level);
        BlockState first = level.getBlockState(start);
        if (dim == null || !first.is(Blocks.NETHER_PORTAL)) return null;

        Direction.Axis axis = first.getValue(BlockStateProperties.HORIZONTAL_AXIS);
        Set<BlockPos> seen = new HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start.immutable());
        seen.add(start.immutable());
        int minX = start.getX(), minY = start.getY(), minZ = start.getZ();

        while (!queue.isEmpty() && seen.size() < MAX_PORTAL_BLOCKS) {
            BlockPos p = queue.poll();
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (!seen.contains(n) && level.getBlockState(n).is(Blocks.NETHER_PORTAL)) {
                    seen.add(n);
                    queue.add(n);
                }
            }
        }
        List<BlockPos> bottom = new ArrayList<>();
        for (BlockPos p : seen) {
            if (p.getY() == minY) bottom.add(p);
        }
        return new PortalShape(portalId(dim.code(), new BlockPos(minX, minY, minZ)), axis, bottom);
    }

    /** Il binario in {@code pos} è dritto e perpendicolare al portale (quindi può entrare/uscire)? */
    public static boolean isStraightRail(ServerLevel level, BlockPos pos, Direction face) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof BaseRailBlock rail)) return false;
        RailShape shape = rail.getRailDirection(state, level, pos, null);
        return face.getAxis() == Direction.Axis.X ? shape == RailShape.EAST_WEST : shape == RailShape.NORTH_SOUTH;
    }

    // ------------------------------------------------------------------ collegamento fra dimensioni

    @Nullable
    public static ServerLevel otherLevel(ServerLevel level) {
        LrwDimension dim = LrwDimension.of(level);
        if (dim == null) return null;
        LrwDimension other = dim == LrwDimension.OVERWORLD ? LrwDimension.NETHER : LrwDimension.OVERWORLD;
        return other.level(level.getServer());
    }

    /** Il portale collegato nell'altra dimensione, cercato come fa il gioco (senza crearne uno nuovo). */
    @Nullable
    public static BlockPos findLinked(ServerLevel level, PortalShape shape) {
        ServerLevel other = otherLevel(level);
        if (other == null || shape.bottomRow().isEmpty()) return null;
        BlockPos ref = shape.bottomRow().get(0);
        boolean toNether = LrwDimension.of(other) == LrwDimension.NETHER;
        double scale = toNether ? 1.0 / 8.0 : 8.0;
        BlockPos target = BlockPos.containing(ref.getX() * scale, ref.getY(), ref.getZ() * scale);
        Optional<BlockPos> found = other.getPortalForcer().findClosestPortalPosition(target, toNether, other.getWorldBorder());
        return found.orElse(null);
    }

    // ------------------------------------------------------------------ id delle uscite

    /** "rail:x,y,z:direzione" = uscita dal portale sul binario in x,y,z, viaggiando verso direzione. */
    public static String exitSide(BlockPos rail, Direction travel) {
        return "rail:" + rail.getX() + "," + rail.getY() + "," + rail.getZ() + ":" + travel.getSerializedName();
    }

    private record Exit(BlockPos rail, Direction travel) {}

    @Nullable
    private static Exit parseExit(@Nullable String side) {
        if (side == null || !side.startsWith("rail:")) return null;
        try {
            String[] parts = side.substring(5).split(":");
            String[] xyz = parts[0].split(",");
            BlockPos pos = new BlockPos(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2]));
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (d.getSerializedName().equals(parts[1])) return new Exit(pos, d);
            }
        } catch (RuntimeException ignored) {
            // id malformato
        }
        return null;
    }

    // ------------------------------------------------------------------ teletrasporto

    /**
     * Il vagonetto ha toccato il portale in {@code portalPos}: lo porta (con i passeggeri) sul binario
     * d'uscita del portale collegato, scelto in base alla destinazione.
     * @return true se il vagonetto è stato spostato o ritirato (non va più usato).
     */
    public static boolean teleport(LrwCart lrwCart, ServerLevel level, BlockPos portalPos) {
        AbstractMinecart minecart = lrwCart.asMinecart();
        PortalShape shape = scan(level, portalPos);
        NodeRecord node = shape == null ? null : NetworkGraph.get().nodes.get(shape.id());
        NodeRecord linked = node == null || node.linked == null ? null : NetworkGraph.get().nodes.get(node.linked);
        LrwDimension linkedDim = linked == null ? null : LrwDimension.fromCode(linked.dim);
        ServerLevel target = linkedDim == null ? null : linkedDim.level(level.getServer());
        if (target == null) {
            lrwCart.stopTrip(Component.translatable("msg.lrw.portal.not_linked"));
            return true;
        }

        // Uscita: quella del percorso calcolato, altrimenti la prima conosciuta
        Exit exit = null;
        UUID destination = lrwCart.getDestination();
        if (destination != null) {
            exit = parseExit(Router.tableFor(destination.toString()).nextSide(linked.id));
        }
        if (exit == null) {
            lrwCart.notifyNoRoute();
            for (EdgeRecord e : NetworkGraph.get().edges) {
                if (linked.id.equals(e.from) && e.status == EdgeStatus.OK) {
                    exit = parseExit(e.fromSide);
                    if (exit != null) break;
                }
            }
        }
        if (exit == null || !(target.getBlockState(exit.rail()).getBlock() instanceof BaseRailBlock)) {
            lrwCart.stopTrip(Component.translatable("msg.lrw.portal.no_exit"));
            return true;
        }

        Vec3 v = minecart.getDeltaMovement();
        double speed = Math.max(Math.sqrt(v.x * v.x + v.z * v.z), LrwConfig.DEPARTURE_SPEED.get());
        Vec3 motion = new Vec3(exit.travel().getStepX() * speed, 0.0, exit.travel().getStepZ() * speed);
        Vec3 position = new Vec3(exit.rail().getX() + 0.5, exit.rail().getY() + 0.0625, exit.rail().getZ() + 0.5);

        // Rotazione RELATIVA: il passeggero gira di quanto cambia la direzione di marcia
        // (chi guardava avanti continua a guardare avanti)
        Direction entryTravel = horizontalDirection(v, exit.travel());
        float deltaYaw = exit.travel().toYRot() - entryTravel.toYRot();
        Set<Relative> relativeRotation = EnumSet.of(Relative.Y_ROT, Relative.X_ROT);

        List<Entity> passengers = new ArrayList<>(minecart.getPassengers());
        Entity moved = minecart.teleport(new TeleportTransition(target, position, motion, deltaYaw, 0.0F, relativeRotation,
                TeleportTransition.PLAY_PORTAL_SOUND.then(TeleportTransition.PLACE_PORTAL_TICKET)));
        if (moved == null) {
            return true;
        }
        moved.setDeltaMovement(motion);
        if (moved instanceof LrwCart newCart) {
            newCart.trip().startPortalCooldown();
            newCart.trip().setCurrentEdge(linked.id, exitSide(exit.rail(), exit.travel()));
        }

        // Se il gioco non ha portato con sé i passeggeri, li portiamo noi e li rimettiamo a bordo
        for (Entity p : passengers) {
            if (p.isRemoved() || p.getVehicle() == moved) continue;
            p.stopRiding();
            Entity arrived = p.teleport(new TeleportTransition(target, position, Vec3.ZERO, deltaYaw, 0.0F, relativeRotation,
                    TeleportTransition.DO_NOTHING));
            if (arrived != null) {
                arrived.startRiding(moved, true, true);
            }
        }
        return true;
    }

    /** Direzione orizzontale prevalente del movimento (o {@code fallback} se il vagonetto è fermo). */
    private static Direction horizontalDirection(Vec3 v, Direction fallback) {
        if (Math.abs(v.x) < 1.0E-3 && Math.abs(v.z) < 1.0E-3) return fallback;
        if (Math.abs(v.x) > Math.abs(v.z)) return v.x > 0 ? Direction.EAST : Direction.WEST;
        return v.z > 0 ? Direction.SOUTH : Direction.NORTH;
    }
}
