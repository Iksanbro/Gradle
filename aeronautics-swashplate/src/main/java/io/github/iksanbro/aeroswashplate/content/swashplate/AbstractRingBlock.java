package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import io.github.iksanbro.aeroswashplate.content.linkage.MovingBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A ring of the swashplate: a shaft runs straight through it along its axis.
 */
public abstract class AbstractRingBlock<T extends RingBlockEntity> extends RotatedPillarKineticBlock implements IBE<T>, BlockSubLevelAssemblyListener {

    protected AbstractRingBlock(final Properties properties) {
        super(properties);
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

    // assembly into sub-levels moves the ring: keep its links

    @Override
    public void beforeMove(final ServerLevel oldLevel, final ServerLevel newLevel, final BlockState state,
                           final BlockPos oldPos, final BlockPos newPos) {
        MovingBlocks.start(oldLevel, oldPos);
    }

    @Override
    public void afterMove(final ServerLevel oldLevel, final ServerLevel newLevel, final BlockState state,
                          final BlockPos oldPos, final BlockPos newPos) {
        // the old place is cleared after every block has moved, see MovingBlocks
    }
}
