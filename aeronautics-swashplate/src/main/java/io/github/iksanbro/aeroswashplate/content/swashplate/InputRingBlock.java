package io.github.iksanbro.aeroswashplate.content.swashplate;

import io.github.iksanbro.aeroswashplate.foundation.QuarterTurns;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A ring that takes redstone signals on two opposite side faces, marked "+" and "−": what counts is the difference
 * (see {@link InputRingBlockEntity}). The two faces between them take none.
 */
public abstract class InputRingBlock<T extends InputRingBlockEntity> extends AbstractRingBlock<T> {
    /**
     * Which side face is the "+", counted about the positive axis: it stays where it is when the casing turns to the rotor
     */
    public static final IntegerProperty TURN = QuarterTurns.TURN;

    protected InputRingBlock(final Properties properties, final VoxelShape shapeTowardsUp) {
        super(properties, shapeTowardsUp);
        this.registerDefaultState(this.defaultBlockState().setValue(TURN, 0));
    }

    @Override
    protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(TURN);
    }

    private static Direction positiveAxis(final BlockState state) {
        return Direction.fromAxisAndDirection(state.getValue(AXIS), Direction.AxisDirection.POSITIVE);
    }

    /**
     * @return the side face that takes the "+" signal
     */
    public static Direction plusSide(final BlockState state) {
        return QuarterTurns.side(positiveAxis(state), state.getValue(TURN));
    }

    /**
     * @return the side face that takes the "+" or the "−" signal
     */
    public static Direction inputSide(final BlockState state, final boolean plus) {
        return plus ? plusSide(state) : plusSide(state).getOpposite();
    }

    /**
     * @param side a side face, across the axis
     */
    public static BlockState withPlusSide(final BlockState state, final Direction side) {
        return state.setValue(TURN, QuarterTurns.turns(positiveAxis(state), side));
    }

    /**
     * The "+" to the right of the player and the "−" to the left (on a shaft that runs to the right: ahead and behind).
     */
    @Override
    public BlockState getStateForPlacement(final BlockPlaceContext context) {
        final BlockState state = super.getStateForPlacement(context);
        final Direction ahead = context.getHorizontalDirection();
        final Direction right = ahead.getClockWise();
        return withPlusSide(state, right.getAxis() != state.getValue(AXIS) ? right : ahead);
    }

    @Override
    public BlockState rotate(final BlockState state, final Rotation rotation) {
        return withPlusSide(super.rotate(state, rotation), rotation.rotate(plusSide(state)));
    }

    @Override
    protected BlockState mirror(final BlockState state, final Mirror mirror) {
        return withPlusSide(super.mirror(state, mirror), mirror.mirror(plusSide(state)));
    }

    /**
     * The wrench moves the "+" to the side face it is used on, or swaps "+" and "−" if it is there already: in a stack
     * of rings and rotors the side faces are all one gets at. On an end of the ring it turns the two about the shaft.
     */
    @Override
    public BlockState getRotatedBlockState(final BlockState state, final Direction targetedFace) {
        final Direction plus = plusSide(state);
        if (targetedFace.getAxis() == state.getValue(AXIS)) {
            return withPlusSide(state, plus.getClockWise(targetedFace.getAxis()));
        }
        return withPlusSide(state, targetedFace == plus ? plus.getOpposite() : targetedFace);
    }

    @Override
    public InteractionResult onWrenched(final BlockState state, final UseOnContext context) {
        final InteractionResult result = super.onWrenched(state, context);
        if (!context.getLevel().isClientSide) {
            this.withBlockEntityDo(context.getLevel(), context.getClickedPos(), InputRingBlockEntity::inputsChosen);
        }
        return result;
    }
}
