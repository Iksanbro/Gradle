package io.github.iksanbro.aeroswashplate.content.mount;

import com.simibubi.create.content.kinetics.base.IRotate;
import dev.ryanhcode.sable.api.block.BlockSubLevelCollisionShape;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.content.linkage.MovingBlocks;
import io.github.iksanbro.aeroswashplate.foundation.AeroBearing;
import io.github.iksanbro.aeroswashplate.foundation.NoCogwheel;
import net.createmod.catnip.math.VoxelShaper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Rotor mount: a shaft runs straight through it and turns its hub; the four other sides are free bearings for blades.
 * Once assembled, the casing core with the shaft stays in the body; only the hub around it (the corner posts and the
 * four bearing plates) turns with the rotor.
 */
public class RotorMountBlock extends SwivelBearingBlock implements AeroBearing, BlockSubLevelCollisionShape {
    /**
     * The core: narrow enough that the turning corner posts and plates never reach it
     */
    private static final VoxelShaper CORE = VoxelShaper.forDirectional(box(3, 0, 3, 13, 16, 13), Direction.UP);

    public RotorMountBlock(final Properties properties) {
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
        return shape(state);
    }

    @Override
    public VoxelShape getSubLevelCollisionShape(final BlockGetter level, final BlockState state) {
        return shape(state);
    }

    private static VoxelShape shape(final BlockState state) {
        return state.getValue(ASSEMBLED) ? CORE.get(state.getValue(FACING)) : Shapes.block();
    }

    @Override
    public void afterMove(final ServerLevel originLevel, final ServerLevel resultingLevel, final BlockState newState, final BlockPos oldPos,
                          final BlockPos newPos) {
        super.afterMove(originLevel, resultingLevel, newState, oldPos, newPos);
        // (a craft that landed facing another way and is put back there)
        if (resultingLevel.getBlockEntity(newPos) instanceof final RotorMountBlockEntity mount) {
            mount.turn(MovingBlocks.turn());
        }
    }

    @Override
    public boolean hasShaftTowards(final LevelReader level, final BlockPos pos, final BlockState state, final Direction face) {
        // the shaft goes straight through, assembled or not
        return face.getAxis() == state.getValue(FACING).getAxis();
    }

    @Override
    public IRotate getExtraKineticsRotationConfiguration() {
        return NoCogwheel.INSTANCE;
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Class<SwivelBearingBlockEntity> getBlockEntityClass() {
        return (Class) RotorMountBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends SwivelBearingBlockEntity> getBlockEntityType() {
        return AeroRegistry.ROTOR_MOUNT_BE.get();
    }
}
