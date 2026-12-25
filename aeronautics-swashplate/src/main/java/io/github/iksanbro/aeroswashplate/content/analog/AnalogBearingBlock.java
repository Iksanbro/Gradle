package io.github.iksanbro.aeroswashplate.content.analog;

import com.simibubi.create.content.kinetics.base.IRotate;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.foundation.AeroBearing;
import io.github.iksanbro.aeroswashplate.foundation.NoCogwheel;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import io.github.iksanbro.aeroswashplate.foundation.QuarterTurns;
import net.createmod.catnip.math.VoxelShaper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Compact analog swivel bearing: turns what is on it by the difference of the redstone signals on two opposite faces,
 * towards the stronger one.
 * <p>
 * Which way that is, is told by a mark on the plate: without signals it stands at the {@link #mark rest mark} of the
 * casing, and it turns towards the face with the stronger signal. The two faces to the left and to the right of the rest
 * mark take the signals, the face with the mark and the one behind it have the settings.
 */
public class AnalogBearingBlock extends SwivelBearingBlock implements AeroBearing {
    /**
     * Where the rest mark is, counted about the facing
     */
    public static final IntegerProperty TURN = QuarterTurns.TURN;

    /**
     * What holds on to a side face of the bearing (a lever, a torch, redstone on a slab) stays there once the bearing is
     * assembled and its casing is lower: only the end with the plate is open.
     */
    private static final VoxelShaper ASSEMBLED_SUPPORT = VoxelShaper.forDirectional(
            Shapes.join(Shapes.block(), box(1, 15, 1, 15, 16, 15), BooleanOp.ONLY_FIRST), Direction.UP);

    public AnalogBearingBlock(final Properties properties) {
        super(properties);
        this.registerDefaultState(this.defaultBlockState().setValue(TURN, 0));
    }

    @Override
    protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder.add(TURN));
    }

    // ------------------------------------------------------------------------------------------------------------
    // faces
    // ------------------------------------------------------------------------------------------------------------

    /**
     * @return the side face with the rest mark, where the mark of the plate stands without signals
     */
    public static Direction mark(final BlockState state) {
        return QuarterTurns.side(state.getValue(FACING), state.getValue(TURN));
    }

    /**
     * @param mark a direction across the facing
     */
    public static BlockState withMark(final BlockState state, final Direction facing, final Direction mark) {
        return state.setValue(FACING, facing).setValue(TURN, QuarterTurns.turns(facing, mark));
    }

    /**
     * @return the face whose signal turns the plate by a positive angle (right-handed about the facing)
     */
    public static Direction positiveSide(final BlockState state) {
        return QuarterTurns.next(state.getValue(FACING), mark(state));
    }

    /**
     * @return whether this is one of the two faces that take a signal
     */
    public static boolean isInput(final BlockState state, final Direction side) {
        return side.getAxis() == positiveSide(state).getAxis();
    }

    /**
     * @return whether this is one of the two side faces between those that take a signal
     */
    public static boolean isPanel(final BlockState state, final Direction side) {
        return side.getAxis() == mark(state).getAxis();
    }

    // ------------------------------------------------------------------------------------------------------------
    // placing and turning the block
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public BlockState getStateForPlacement(final BlockPlaceContext context) {
        // it faces away from what it is placed on, like the other bearings of this mod: on the floor, a wall, the ceiling
        final Direction clicked = context.getClickedFace();
        final Direction facing = context.getPlayer() != null && context.getPlayer().isShiftKeyDown() ? clicked.getOpposite() : clicked;
        // the mark away from the player (up on a wall): the signals come from the left and from the right
        final Direction mark = facing.getAxis() == Direction.Axis.Y ? context.getHorizontalDirection() : Direction.UP;
        return withMark(this.defaultBlockState(), facing, mark);
    }

    @Override
    public BlockState getRotatedBlockState(final BlockState state, final Direction targetedFace) {
        final Direction.Axis axis = targetedFace.getAxis();
        return withMark(state, state.getValue(FACING).getClockWise(axis), mark(state).getClockWise(axis));
    }

    @Override
    public BlockState rotate(final BlockState state, final Rotation rotation) {
        return withMark(state, rotation.rotate(state.getValue(FACING)), rotation.rotate(mark(state)));
    }

    @Override
    public BlockState mirror(final BlockState state, final Mirror mirror) {
        return withMark(state, mirror.mirror(state.getValue(FACING)), mirror.mirror(mark(state)));
    }

    @Override
    public InteractionResult onWrenched(final BlockState state, final UseOnContext context) {
        final InteractionResult result = super.onWrenched(state, context);
        PercentInputs.wrenched(context.getLevel(), context.getClickedPos());
        return result;
    }

    // ------------------------------------------------------------------------------------------------------------

    @Override
    protected ItemInteractionResult useItemOn(final ItemStack stack, final BlockState state, final Level level, final BlockPos pos,
                                              final Player player, final InteractionHand hand, final BlockHitResult hit) {
        // (like a swivel bearing, without its help to place cogwheels)
        if (!player.mayBuild() || player.isShiftKeyDown()) {
            return ItemInteractionResult.FAIL;
        }
        if (!player.getItemInHand(hand).isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            this.withBlockEntityDo(level, pos, bearing -> bearing.assembleNextTick = true);
        }
        return ItemInteractionResult.SUCCESS;
    }

    /**
     * Redstone wire next to one of the two input faces turns to it.
     *
     * @param direction from the wire to this block
     */
    @Override
    public boolean canConnectRedstone(final BlockState state, final BlockGetter level, final BlockPos pos, final @Nullable Direction direction) {
        return direction != null && isInput(state, direction.getOpposite());
    }

    @Override
    protected VoxelShape getBlockSupportShape(final BlockState state, final BlockGetter level, final BlockPos pos) {
        return state.getValue(ASSEMBLED) ? ASSEMBLED_SUPPORT.get(state.getValue(FACING)) : Shapes.block();
    }

    @Override
    public IRotate getExtraKineticsRotationConfiguration() {
        return NoCogwheel.INSTANCE;
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Class<SwivelBearingBlockEntity> getBlockEntityClass() {
        return (Class) AnalogBearingBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends SwivelBearingBlockEntity> getBlockEntityType() {
        return AeroRegistry.COMPACT_ANALOG_BEARING_BE.get();
    }
}
