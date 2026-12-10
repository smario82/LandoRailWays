package com.landonfire.lrw.block;

import com.landonfire.lrw.entity.LrwCart;
import com.landonfire.lrw.menu.DeviationMenu;
import com.landonfire.lrw.routing.DeviationRouting;
import com.landonfire.lrw.routing.NetworkScanner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Binario deviatore: nodo della rete con un "lato speciale" (FACING).
 * - MODE=ENTRY (diramazione): si entra solo dal lato speciale ed esce da uno degli altri 3.
 * - MODE=EXIT (confluenza): si entra da uno degli altri 3 e si esce dal lato speciale.
 * La forma del binario viene scelta PER OGNI VAGONETTO in getRailDirection(); BRANCH serve
 * per l'aspetto (ultima strada usata) e come uscita di default.
 * SHAPE è tenuto allineato solo per il codice vanilla che lo legge: la verità sono FACING/MODE/BRANCH.
 */
public class DeviationRailBlock extends BaseRailBlock {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DeviationMode> MODE = EnumProperty.create("mode", DeviationMode.class);
    public static final EnumProperty<DeviationBranch> BRANCH = EnumProperty.create("branch", DeviationBranch.class);
    public static final EnumProperty<RailShape> SHAPE = EnumProperty.create("shape", RailShape.class, s -> !s.isSlope());

    public DeviationRailBlock(Properties properties) {
        super(false, properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(MODE, DeviationMode.ENTRY)
                .setValue(BRANCH, DeviationBranch.STRAIGHT)
                .setValue(SHAPE, RailShape.NORTH_SOUTH)
                .setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, MODE, BRANCH, SHAPE, WATERLOGGED);
    }

    @SuppressWarnings("deprecation")
    @Override
    public Property<RailShape> getShapeProperty() {
        return SHAPE;
    }

    // ------------------------------------------------------------------ geometria

    /** Forma (in piano) del binario che collega due lati diversi. */
    public static RailShape shapeBetween(Direction a, Direction b) {
        boolean n = a == Direction.NORTH || b == Direction.NORTH;
        boolean s = a == Direction.SOUTH || b == Direction.SOUTH;
        boolean e = a == Direction.EAST || b == Direction.EAST;
        boolean w = a == Direction.WEST || b == Direction.WEST;
        if (n && s) return RailShape.NORTH_SOUTH;
        if (e && w) return RailShape.EAST_WEST;
        if (n && e) return RailShape.NORTH_EAST;
        if (n && w) return RailShape.NORTH_WEST;
        if (s && e) return RailShape.SOUTH_EAST;
        return RailShape.SOUTH_WEST;
    }

    /** Lo stato con la forma allineata a FACING + BRANCH. */
    public static BlockState withSyncedShape(BlockState state) {
        Direction special = state.getValue(FACING);
        Direction other = state.getValue(BRANCH).side(special);
        return state.setValue(SHAPE, shapeBetween(special, other));
    }

    /**
     * Decide il percorso per un vagonetto che entra dal lato {@code incoming}.
     * @return {lato di entrata, lato di uscita}
     */
    public static Direction[] route(BlockState state, BlockGetter level, BlockPos pos, Direction incoming, @Nullable LrwCart cart) {
        Direction special = state.getValue(FACING);
        boolean entryMode = state.getValue(MODE) == DeviationMode.ENTRY;
        Direction defaultOther = state.getValue(BRANCH).side(special);

        if (entryMode) {
            if (incoming == special) {
                // Diramazione: qui si sceglie la strada (fase c3: Dijkstra)
                Direction exit = DeviationRouting.chooseExit(state, level, pos, cart, defaultOther);
                return new Direction[]{incoming, exit};
            }
            // Contromano: entra da un'uscita -> lo mandiamo verso il lato speciale
            return new Direction[]{incoming, special};
        }
        if (incoming != special) {
            // Confluenza: da qualunque entrata si va al lato speciale
            return new Direction[]{incoming, special};
        }
        // Contromano: entra dall'unica uscita -> ramo di default
        return new Direction[]{incoming, defaultOther};
    }

    /** NeoForge: la forma del binario VISTA DA QUESTO VAGONETTO. */
    @Override
    public RailShape getRailDirection(BlockState state, BlockGetter level, BlockPos pos, @Nullable AbstractMinecart cart) {
        if (!(state.getBlock() instanceof DeviationRailBlock)) {
            return RailShape.NORTH_SOUTH;
        }
        if (cart instanceof LrwCart lrw) {
            RailShape decided = lrw.trip().getDeviationShape(pos);
            if (decided != null) {
                return decided;
            }
            Direction incoming = incomingSide(cart, pos);
            if (incoming != null) {
                Direction[] path = route(state, level, pos, incoming, lrw);
                RailShape shape = shapeBetween(path[0], path[1]);
                lrw.trip().setDeviationDecision(pos, shape, path[0], path[1]);
                return shape;
            }
        }
        // Vagonetti vanilla (o fermi): si comportano come uno scambio fisso sul ramo mostrato
        Direction special = state.getValue(FACING);
        return shapeBetween(special, state.getValue(BRANCH).side(special));
    }

    /** Da quale lato sta entrando il vagonetto: dal movimento, oppure dalla posizione se è fermo. */
    @Nullable
    private static Direction incomingSide(AbstractMinecart cart, BlockPos pos) {
        Vec3 v = cart.getDeltaMovement();
        if (Math.abs(v.x) > 1.0E-3 || Math.abs(v.z) > 1.0E-3) {
            if (Math.abs(v.x) > Math.abs(v.z)) {
                return v.x > 0 ? Direction.WEST : Direction.EAST;
            }
            return v.z > 0 ? Direction.NORTH : Direction.SOUTH;
        }
        double dx = cart.getX() - (pos.getX() + 0.5);
        double dz = cart.getZ() - (pos.getZ() + 0.5);
        if (Math.abs(dx) < 0.05 && Math.abs(dz) < 0.05) {
            return null;
        }
        if (Math.abs(dx) > Math.abs(dz)) {
            return dx > 0 ? Direction.EAST : Direction.WEST;
        }
        return dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** Aggiorna l'aspetto dello scambio sulla strada appena presa (solo server). */
    public static void showRoute(Level level, BlockPos pos, Direction in, Direction out) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof DeviationRailBlock)) return;
        Direction special = state.getValue(FACING);
        Direction other = in == special ? out : in;
        if (other == special) return;
        DeviationBranch branch = DeviationBranch.of(special, other);
        if (state.getValue(BRANCH) != branch) {
            level.setBlock(pos, withSyncedShape(state.setValue(BRANCH, branch)), Block.UPDATE_CLIENTS);
        }
    }

    // ------------------------------------------------------------------ niente modifiche automatiche vanilla

    /** I binari vanilla vicini NON possono cambiare la forma di questo binario. */
    @Override
    public boolean isValidRailShape(RailShape shape) {
        return false;
    }

    @Override
    public boolean isFlexibleRail(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }

    @Override
    public boolean canMakeSlopes(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }

    /** Vanilla ricalcola la forma al piazzamento e ai cambi vicini: qui la forma la decidiamo noi. */
    @Override
    protected BlockState updateDir(Level level, BlockPos pos, BlockState state, boolean first) {
        return state;
    }

    // ------------------------------------------------------------------ piazzamento e GUI

    /** Prima ipotesi: il lato verso il giocatore è l'unica entrata, ramo dritto. Si corregge dalla GUI. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState base = super.getStateForPlacement(context);
        if (base == null) base = this.defaultBlockState();
        return withSyncedShape(base
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(MODE, DeviationMode.ENTRY)
                .setValue(BRANCH, DeviationBranch.STRAIGHT));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            serverPlayer.openMenu(new SimpleMenuProvider(
                    (containerId, inventory, p) -> new DeviationMenu(containerId, inventory, pos),
                    Component.translatable("gui.lrw.deviation.title")
            ), buf -> buf.writeBlockPos(pos));
        }
        return InteractionResult.SUCCESS;
    }

    /** Nuovo deviatore: entra nella rete alla prossima scansione. */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level instanceof ServerLevel serverLevel && !oldState.is(this)) {
            NetworkScanner.deviationPlaced(serverLevel, pos);
        }
    }

    /** Deviatore rimosso: il grafo va ricostruito. */
    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
        if (!level.getBlockState(pos).is(this)) {
            NetworkScanner.markDirty();
        }
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return withSyncedShape(state.setValue(FACING, rotation.rotate(state.getValue(FACING))));
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return List.of(new ItemStack(this));
    }
}
