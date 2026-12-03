package io.github.iksanbro.aeroswashplate.foundation;

import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.function.BiPredicate;

/**
 * A value box on a set of block faces, at a fixed position on the face (given in pixels for the south face).
 */
public class FaceSlot extends ValueBoxTransform.Sided {
    private final BiPredicate<BlockState, Direction> sides;
    private final Vec3 southLocation;
    private final float scale;

    public FaceSlot(final BiPredicate<BlockState, Direction> sides, final double x, final double y, final float scale) {
        this.sides = sides;
        this.southLocation = VecHelper.voxelSpace(x, y, 15.75);
        this.scale = scale;
    }

    @Override
    protected Vec3 getSouthLocation() {
        return this.southLocation;
    }

    @Override
    protected boolean isSideActive(final BlockState state, final Direction direction) {
        return this.sides.test(state, direction);
    }

    @Override
    public float getScale() {
        return this.scale;
    }
}
