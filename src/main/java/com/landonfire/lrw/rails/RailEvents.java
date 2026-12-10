package com.landonfire.lrw.rails;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.block.SuperPoweredRailBlock;
import com.landonfire.lrw.entity.LrwMinecart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Comportamento dei binari veloci e tachimetro (portati da NETro). */
@EventBusSubscriber(modid = LandoRailWay.MOD_ID)
public final class RailEvents {

    private RailEvents() {}

    /** Passo massimo dello spostamento extra: meno di mezzo blocco, così nessun blocco viene saltato. */
    private static final double SUB_STEP = 0.45;

    /**
     * Su un binario veloce acceso il vagonetto avanza più in fretta (in salita resta alla velocità normale).
     * Lo spostamento extra si fa a piccoli passi lungo il binario e SOLO sopra binari veloci accesi e dritti:
     * appena il blocco successivo è qualcos'altro (binario normale, curva, salita, deviatore, attivatore,
     * fine del binario...) lo spostamento extra si ferma al bordo del blocco. Da lì il vagonetto prosegue a
     * velocità normale, quindi curve, deviatori, stazioni e portali vengono sempre "visti".
     */
    @SubscribeEvent
    public static void onMinecartTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof AbstractMinecart cart) || cart.level().isClientSide() || cart.isRemoved()) {
            return;
        }
        Level level = cart.level();
        BlockPos pos = cart.blockPosition();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof SuperPoweredRailBlock)) {
            pos = pos.below();
            state = level.getBlockState(pos);
        }
        if (!(state.getBlock() instanceof SuperPoweredRailBlock superRail) || !state.getValue(SuperPoweredRailBlock.POWERED)) {
            return;
        }
        Vec3 motion = cart.getDeltaMovement();
        if (motion.horizontalDistance() <= 0.005) return;

        RailShape shape = state.getValue(SuperPoweredRailBlock.SHAPE);
        Direction travel = travelDirection(shape, motion);
        // Velocità "vera" sempre normale: niente slancio da smaltire quando il binario veloce finisce
        cart.setDeltaMovement(travel.getStepX() * 0.4, motion.y, travel.getStepZ() * 0.4);
        if (shape.isSlope()) return;

        double extra = superRail.getCustomMaxSpeed() - 0.4;
        BlockPos current = pos;
        while (extra > 1.0E-4 && !cart.isRemoved()) {
            double step = Math.min(extra, SUB_STEP);
            double nx = cart.getX() + travel.getStepX() * step;
            double nz = cart.getZ() + travel.getStepZ() * step;
            BlockPos target = BlockPos.containing(nx, current.getY() + 0.5, nz);
            if (!target.equals(current)) {
                if (!isFastStraight(level, target, travel.getAxis())) {
                    // Fermo al bordo del blocco: da qui in poi si va a velocità normale
                    double toEdge = distanceToEdge(cart, current, travel);
                    if (toEdge > 1.0E-3) {
                        cart.move(MoverType.SELF, new Vec3(travel.getStepX() * toEdge, 0, travel.getStepZ() * toEdge));
                    }
                    break;
                }
                current = target;
            }
            cart.move(MoverType.SELF, new Vec3(travel.getStepX() * step, 0, travel.getStepZ() * step));
            extra -= step;
        }
    }

    /** Verso di marcia sull'asse del binario (dal segno del movimento). */
    private static Direction travelDirection(RailShape shape, Vec3 motion) {
        boolean xAxis = switch (shape) {
            case EAST_WEST, ASCENDING_EAST, ASCENDING_WEST -> true;
            case NORTH_SOUTH, ASCENDING_NORTH, ASCENDING_SOUTH -> false;
            default -> Math.abs(motion.x) >= Math.abs(motion.z);
        };
        if (xAxis) return motion.x >= 0 ? Direction.EAST : Direction.WEST;
        return motion.z >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** Binario veloce, acceso, in piano e dritto sullo stesso asse: lì lo spostamento extra può continuare. */
    private static boolean isFastStraight(Level level, BlockPos pos, Direction.Axis axis) {
        BlockState s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof SuperPoweredRailBlock) || !s.getValue(SuperPoweredRailBlock.POWERED)) return false;
        RailShape shape = s.getValue(SuperPoweredRailBlock.SHAPE);
        return axis == Direction.Axis.X ? shape == RailShape.EAST_WEST : shape == RailShape.NORTH_SOUTH;
    }

    /** Quanto manca (lungo il verso di marcia) al bordo del blocco attuale, meno un piccolo margine. */
    private static double distanceToEdge(AbstractMinecart cart, BlockPos block, Direction travel) {
        double margin = 0.05;
        return switch (travel) {
            case EAST -> Math.max(0, block.getX() + 1 - margin - cart.getX());
            case WEST -> Math.max(0, cart.getX() - (block.getX() + margin));
            case SOUTH -> Math.max(0, block.getZ() + 1 - margin - cart.getZ());
            case NORTH -> Math.max(0, cart.getZ() - (block.getZ() + margin));
            default -> 0;
        };
    }

    /**
     * Tachimetro per i vagonetti NON LRW (sui vagonetti LRW la velocità è già nelle informazioni di viaggio).
     * Si spegne/accende con /lrw tachimetro.
     */
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!(player.getVehicle() instanceof AbstractMinecart cart) || cart instanceof LrwMinecart) return;
        if (player.getPersistentData().getBooleanOr(RailCommands.SPEEDOMETER_TAG, false)) return;
        if (player.tickCount % 5 != 0) return;

        double dx = cart.getX() - cart.xo;
        double dz = cart.getZ() - cart.zo;
        double blocksPerTick = Math.sqrt(dx * dx + dz * dz);
        player.sendSystemMessage(Component.translatable("hud.lrw.speedometer",
                String.format(java.util.Locale.ROOT, "%.1f", blocksPerTick * 20.0),
                String.format(java.util.Locale.ROOT, "%.0f", blocksPerTick * 1200.0)), true);
    }
}
