package io.github.iksanbro.aeroswashplate.foundation;

import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.IRotate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Simulated's swivel bearing has a cogwheel around it that turns it. The bearings of this mod that are turned by something
 * else do not have it: nothing connects to it.
 */
public final class NoCogwheel implements IRotate {
    public static final IRotate INSTANCE = new NoCogwheel();

    private NoCogwheel() {
    }

    @Override
    public boolean hasShaftTowards(final LevelReader level, final BlockPos pos, final BlockState state, final Direction face) {
        return false;
    }

    @Override
    public Direction.Axis getRotationAxis(final BlockState state) {
        return state.getValue(DirectionalKineticBlock.FACING).getAxis();
    }
}
