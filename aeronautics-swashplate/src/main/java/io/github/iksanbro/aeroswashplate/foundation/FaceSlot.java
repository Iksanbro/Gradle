package io.github.iksanbro.aeroswashplate.foundation;

import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A value box on side faces of a block, placed by its distance along an axis of the block (from one end of it) and across
 * the face, so it lands on the same part of the block however the block is turned.
 */
public abstract class FaceSlot extends ValueBoxTransform.Sided {
    private final double along;
    private final double across;
    private final float size;

    /**
     * @param along  pixels from the end of the axis that {@link #axis} points away from
     * @param across pixels across the face
     */
    protected FaceSlot(final double along, final double across, final float scale) {
        this.along = along;
        this.across = across;
        this.size = scale;
        // Create reads the field, which it fills from getScale() before this constructor has run
        this.scale = scale;
    }

    /**
     * @return the direction the distance along the block is measured in
     */
    protected abstract Direction axis(BlockState state);

    /**
     * @return whether the block has this slot on that face
     */
    public abstract boolean isOn(BlockState state, Direction side);

    @Override
    protected boolean isSideActive(final BlockState state, final Direction direction) {
        return this.isOn(state, direction);
    }

    @Override
    protected Vec3 getSouthLocation() {
        return new Vec3(0.5, 0.5, 1.0);
    }

    @Override
    public Vec3 getLocalOffset(final LevelAccessor level, final BlockPos pos, final BlockState state) {
        final Vec3 a = Vec3.atLowerCornerOf(this.axis(state).getNormal());
        final Vec3 n = Vec3.atLowerCornerOf(this.getSide().getNormal());
        final Vec3 b = a.cross(n);
        return new Vec3(0.5, 0.5, 0.5)
                .add(n.scale(7.75 / 16.0))
                .add(a.scale((this.along - 8.0) / 16.0))
                .add(b.scale((this.across - 8.0) / 16.0));
    }

    @Override
    public float getScale() {
        return this.size;
    }
}
