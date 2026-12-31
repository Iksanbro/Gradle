package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import io.github.iksanbro.aeroswashplate.content.linkage.MovingBlocks;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import net.createmod.catnip.math.VoxelShaper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * A ring of the swashplate: a shaft runs straight through it along its axis. The block is not symmetric: its casing
 * and its ring sit on given ends, so it also knows which end faces the rotor ({@link #INVERTED}: the negative end).
 */
public abstract class AbstractRingBlock<T extends RingBlockEntity> extends RotatedPillarKineticBlock implements IBE<T>, BlockSubLevelAssemblyListener {
    /**
     * The rotor is on the negative end of the axis (for example under the ring)
     */
    public static final BooleanProperty INVERTED = BooleanProperty.create("inverted");

    private final VoxelShaper shape;

    /**
     * @param shapeTowardsUp the outline of the block with its rotor side up
     */
    protected AbstractRingBlock(final Properties properties, final VoxelShape shapeTowardsUp) {
        super(properties);
        this.registerDefaultState(this.defaultBlockState().setValue(INVERTED, false));
        this.shape = VoxelShaper.forDirectional(shapeTowardsUp, Direction.UP);
    }

    @Override
    protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(INVERTED);
    }

    /**
     * @return the end of the block that faces the rotor
     */
    public static Direction rotorSide(final BlockState state) {
        final Direction.Axis axis = state.hasProperty(AXIS) ? state.getValue(AXIS) : Direction.Axis.Y;
        final boolean inverted = state.hasProperty(INVERTED) && state.getValue(INVERTED);
        return Direction.fromAxisAndDirection(axis, inverted ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE);
    }

    public static BlockState withRotorSide(final BlockState state, final Direction side) {
        return state.setValue(AXIS, side.getAxis()).setValue(INVERTED, side.getAxisDirection() == Direction.AxisDirection.NEGATIVE);
    }

    /**
     * Placed like the rotor mount: the shaft runs along the face clicked on, so a ring clicked onto the top of a block is
     * vertical (its ring lies flat) and one clicked onto a side is horizontal; the rotor is expected further on, away
     * from the clicked block. Sneaking takes the direction the player looks in instead. Once the ring finds its rotor
     * it turns its casing to it by itself.
     */
    @Override
    public BlockState getStateForPlacement(final BlockPlaceContext context) {
        final Direction side = context.getPlayer() != null && context.getPlayer().isShiftKeyDown()
                ? context.getNearestLookingDirection()
                : context.getClickedFace();
        return withRotorSide(this.defaultBlockState(), side);
    }

    @Override
    protected VoxelShape getShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        return this.shape.get(rotorSide(state));
    }

    @Override
    public BlockState rotate(final BlockState state, final Rotation rotation) {
        return withRotorSide(state, rotation.rotate(rotorSide(state)));
    }

    @Override
    protected BlockState mirror(final BlockState state, final Mirror mirror) {
        return withRotorSide(state, mirror.mirror(rotorSide(state)));
    }

    @Override
    public InteractionResult onWrenched(final BlockState state, final UseOnContext context) {
        final InteractionResult result = super.onWrenched(state, context);
        PercentInputs.wrenched(context.getLevel(), context.getClickedPos());
        return result;
    }

    @Override
    public Direction.Axis getRotationAxis(final BlockState state) {
        return state.getValue(AXIS);
    }

    @Override
    public boolean hasShaftTowards(final LevelReader world, final BlockPos pos, final BlockState state, final Direction face) {
        return face.getAxis() == state.getValue(AXIS);
    }

    @Override
    public void onRemove(final BlockState state, final Level level, final BlockPos pos, final BlockState newState, final boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide && !MovingBlocks.consume(level, pos)) {
            this.withBlockEntityDo(level, pos, RingBlockEntity::onBroken);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /**
     * A ring that has just been copied into or out of a sub-level drops nothing at its old place, see
     * {@link io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlock#getDrops}.
     */
    @Override
    protected List<ItemStack> getDrops(final BlockState state, final LootParams.Builder params) {
        final Vec3 origin = params.getOptionalParameter(LootContextParams.ORIGIN);
        if (origin != null && MovingBlocks.isLeaving(params.getLevel(), BlockPos.containing(origin))) {
            return List.of();
        }
        return super.getDrops(state, params);
    }

    // assembly into sub-levels moves the ring: keep its links

    @Override
    public void beforeMove(final ServerLevel oldLevel, final ServerLevel newLevel, final BlockState state,
                           final BlockPos oldPos, final BlockPos newPos) {
        MovingBlocks.leaving(oldLevel, oldPos);
    }

    @Override
    public void afterMove(final ServerLevel oldLevel, final ServerLevel newLevel, final BlockState state,
                          final BlockPos oldPos, final BlockPos newPos) {
        // the old place is cleared after every block has moved, see MovingBlocks
    }
}
