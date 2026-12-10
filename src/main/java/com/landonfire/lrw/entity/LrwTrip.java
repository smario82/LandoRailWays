package com.landonfire.lrw.entity;

import com.landonfire.lrw.LrwConfig;
import com.landonfire.lrw.block.DeviationRailBlock;
import com.landonfire.lrw.routing.LrwPortals;
import com.landonfire.lrw.routing.NetworkGraph;
import com.landonfire.lrw.station.LrwDimension;
import com.landonfire.lrw.station.StationRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Stato e logica di viaggio comuni ai vagonetti LRW (passeggeri e merci):
 * destinazione, decisioni sui deviatori, conteggio dei nodi, tratto attuale con strada percorsa,
 * portali. Ogni vagonetto ne ha uno e lo richiama dal proprio tick().
 */
public final class LrwTrip {

    private final LrwCart owner;

    @Nullable
    private UUID destination;

    // Decisione presa sul deviatore che il vagonetto sta attraversando (non salvata: si ricalcola)
    @Nullable
    private BlockPos deviationPos;
    @Nullable
    private RailShape deviationShape;
    @Nullable
    private Direction deviationIn;
    @Nullable
    private Direction deviationOut;
    private boolean deviationShown;

    /** Deviatori attraversati in questo viaggio (limite: maxNodes nella config). */
    private int nodesPassed = 0;
    @Nullable
    private BlockPos lastCountedNode;

    // Tratto attuale e strada percorsa (non salvati)
    @Nullable
    private NetworkGraph.EdgeRecord currentEdge;
    private double traveledOnEdge = 0;
    @Nullable
    private Vec3 lastPos;

    /** Tick di attesa dopo un teletrasporto, per non rientrare subito nel portale. */
    private int portalCooldown = 0;

    public LrwTrip(LrwCart owner) {
        this.owner = owner;
    }

    private AbstractMinecart cart() {
        return this.owner.asMinecart();
    }

    // ------------------------------------------------------------------ destinazione

    @Nullable
    public UUID getDestination() {
        return this.destination;
    }

    public void setDestination(@Nullable UUID destination) {
        this.destination = destination;
    }

    // ------------------------------------------------------------------ deviatori

    /** @return la forma già decisa per il deviatore in {@code pos}, oppure null se non ancora decisa. */
    @Nullable
    public RailShape getDeviationShape(BlockPos pos) {
        return pos.equals(this.deviationPos) ? this.deviationShape : null;
    }

    /** Memorizza la decisione all'ingresso: resta fissa finché il vagonetto non esce dal deviatore. */
    public void setDeviationDecision(BlockPos pos, RailShape shape, Direction in, Direction out) {
        this.deviationPos = pos.immutable();
        this.deviationShape = shape;
        this.deviationIn = in;
        this.deviationOut = out;
        this.deviationShown = false;
        if (!cart().level().isClientSide() && !pos.equals(this.lastCountedNode)) {
            this.lastCountedNode = pos.immutable();
            this.nodesPassed++;
            LrwDimension dim = LrwDimension.of(cart().level());
            if (dim != null) {
                setCurrentEdge(NetworkGraph.deviationId(dim.code(), pos.getX(), pos.getY(), pos.getZ()), out.getSerializedName());
            }
        }
    }

    /** Ogni tick: dimentica il deviatore appena lasciato e aggiorna l'aspetto dello scambio. */
    public void updateDeviation() {
        if (this.deviationPos == null) return;
        BlockPos here = cart().blockPosition();
        boolean onIt = here.equals(this.deviationPos) || here.below().equals(this.deviationPos);
        if (!onIt) {
            this.deviationPos = null;
            this.deviationShape = null;
            this.deviationIn = null;
            this.deviationOut = null;
            return;
        }
        if (!this.deviationShown && this.deviationIn != null && this.deviationOut != null) {
            this.deviationShown = true;
            DeviationRailBlock.showRoute(cart().level(), this.deviationPos, this.deviationIn, this.deviationOut);
        }
    }

    public boolean maxNodesExceeded() {
        return this.nodesPassed > LrwConfig.MAX_NODES.get();
    }

    // ------------------------------------------------------------------ tratto attuale

    /** Il vagonetto ha appena imboccato il tratto che esce da {@code nodeId} dal lato {@code side}. */
    public void setCurrentEdge(String nodeId, String side) {
        this.currentEdge = null;
        this.traveledOnEdge = 0;
        for (NetworkGraph.EdgeRecord e : NetworkGraph.get().edges) {
            if (nodeId.equals(e.from) && side.equals(e.fromSide)) {
                this.currentEdge = e;
                break;
            }
        }
    }

    @Nullable
    public NetworkGraph.EdgeRecord currentEdge() {
        return this.currentEdge;
    }

    public double traveledOnEdge() {
        return this.traveledOnEdge;
    }

    /**
     * Ogni tick: spostamento reale dall'ultimo tick (come il tachimetro di NETro, compresa la spinta dei
     * binari veloci). Il teletrasporto dei portali crea un vagonetto nuovo, quindi non serve filtrare.
     * @return blocchi percorsi in questo tick
     */
    public double tickTravel() {
        Vec3 p = cart().position();
        double d = 0;
        if (this.lastPos != null) {
            double dx = p.x - this.lastPos.x, dz = p.z - this.lastPos.z;
            d = Math.sqrt(dx * dx + dz * dz);
            this.traveledOnEdge += d;
        }
        this.lastPos = p;
        return d;
    }

    // ------------------------------------------------------------------ portali

    public void startPortalCooldown() {
        this.portalCooldown = 20;
    }

    /** @return true se il vagonetto è entrato in un portale (ed è stato spostato o fermato). */
    public boolean checkPortal() {
        if (this.portalCooldown > 0) {
            this.portalCooldown--;
            return false;
        }
        if (!(cart().level() instanceof ServerLevel serverLevel)) return false;

        BlockPos portal = null;
        BlockPos here = cart().blockPosition();
        if (serverLevel.getBlockState(here).is(Blocks.NETHER_PORTAL)) {
            portal = here;
        } else {
            Vec3 v = cart().getDeltaMovement();
            double h = Math.sqrt(v.x * v.x + v.z * v.z);
            if (h > 1.0E-3) {
                // Guarda poco più avanti, nella direzione di marcia
                BlockPos ahead = BlockPos.containing(cart().getX() + v.x / h * 0.6, cart().getY() + 0.1, cart().getZ() + v.z / h * 0.6);
                if (serverLevel.getBlockState(ahead).is(Blocks.NETHER_PORTAL)) {
                    portal = ahead;
                }
            }
        }
        return portal != null && LrwPortals.teleport(this.owner, serverLevel, portal);
    }

    // ------------------------------------------------------------------ salvataggio

    public void save(ValueOutput output) {
        if (this.destination != null) {
            output.putString("LrwDestination", this.destination.toString());
        }
        output.putInt("LrwNodesPassed", this.nodesPassed);
    }

    public void load(ValueInput input) {
        this.destination = StationRegistry.parse(input.getStringOr("LrwDestination", ""));
        this.nodesPassed = input.getIntOr("LrwNodesPassed", 0);
    }
}
