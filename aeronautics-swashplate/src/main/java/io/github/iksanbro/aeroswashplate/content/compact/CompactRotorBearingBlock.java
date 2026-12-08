package io.github.iksanbro.aeroswashplate.content.compact;

import com.simibubi.create.content.kinetics.base.IRotate;
import dev.ryanhcode.sable.api.block.BlockSubLevelCollisionShape;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.content.rotor.SwivelPropellerBearingBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.createmod.catnip.math.VoxelShaper;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Compact rotor bearing: a shaft runs straight through it along its axis and turns the rotor at the same time.
 * The rotor is built on the four other sides, which also pass the rotation on into the rotor.
 */
public class CompactRotorBearingBlock extends SwivelPropellerBearingBlock implements BlockSubLevelCollisionShape {
    /**
     * Once assembled, the hub is a block of the rotor and turns around the shaft: what stays here is the shaft,
     * thin enough that nothing turning around it ever touches it.
     */
    private static final VoxelShaper ASSEMBLED_SHAPE = VoxelShaper.forDirectional(box(5, 0, 5, 11, 16, 11), Direction.UP);

    /**
     * The swivel bearing cogwheel does not exist here: nothing connects to it.
     */
    private static final IRotate NO_COGWHEEL = new IRotate() {
        @Override
        public boolean hasShaftTowards(final LevelReader level, final BlockPos pos, final BlockState state, final Direction face) {
            return false;
        }

        @Override
        public Direction.Axis getRotationAxis(final BlockState state) {
            return state.getValue(FACING).getAxis();
        }
    };

    public CompactRotorBearingBlock(final Properties properties) {
        super(properties);
    }

    @Override
    public BlockState getStateForPlacement(final BlockPlaceContext context) {
        // the axis goes along the clicked face, like a shaft: placed on top of a shaft it continues it
        final Direction facing = context.getPlayer() != null && context.getPlayer().isShiftKeyDown()
                ? context.getClickedFace().getOpposite()
                : context.getClickedFace();
        return this.defaultBlockState().setValue(FACING, facing);
    }

    @Override
    protected VoxelShape getShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        return this.shape(state);
    }

    @Override
    public VoxelShape getSubLevelCollisionShape(final BlockGetter level, final BlockState state) {
        return this.shape(state);
    }

    private VoxelShape shape(final BlockState state) {
        return state.getValue(ASSEMBLED) ? this.assembledShape(state) : Shapes.block();
    }

    /**
     * @return what stays of the block in the body once the rotor is assembled
     */
    protected VoxelShape assembledShape(final BlockState state) {
        return ASSEMBLED_SHAPE.get(state.getValue(FACING));
    }

    @Override
    public boolean hasShaftTowards(final LevelReader level, final BlockPos pos, final BlockState state, final Direction face) {
        // the shaft goes straight through, assembled or not
        return face.getAxis() == state.getValue(FACING).getAxis();
    }

    @Override
    public IRotate getExtraKineticsRotationConfiguration() {
        return NO_COGWHEEL;
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Class<SwivelBearingBlockEntity> getBlockEntityClass() {
        return (Class) CompactRotorBearingBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends SwivelBearingBlockEntity> getBlockEntityType() {
        return AeroRegistry.COMPACT_ROTOR_BEARING_BE.get();
    }
}
