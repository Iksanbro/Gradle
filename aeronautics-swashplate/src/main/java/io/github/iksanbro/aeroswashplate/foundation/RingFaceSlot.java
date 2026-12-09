package io.github.iksanbro.aeroswashplate.foundation;

import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import io.github.iksanbro.aeroswashplate.content.swashplate.AbstractRingBlock;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * A value box on the side faces of a block with an axis (a ring of the swashplate), placed by its distance along the
 * axis (from the end away from the rotor) and across the face, so it lands on the same part of the block (a casing)
 * however the block is turned.
 */
public class RingFaceSlot extends ValueBoxTransform.Sided {
    private final double along;
    private final double across;
    private final float size;
    private final @Nullable Direction fixedSide;

    /**
     * @param along  pixels from the end of the axis away from the rotor
     * @param across pixels across the face
     * @param fixed  the only face this slot is on, or {@code null} for every side face (the one looked at)
     */
    public RingFaceSlot(final double along, final double across, final float scale, @Nullable final Direction fixed) {
        this.along = along;
        this.across = across;
        this.size = scale;
        // Create reads the field, which it fills from getScale() before this constructor has run
        this.scale = scale;
        this.fixedSide = fixed;
        if (fixed != null) {
            this.direction = fixed;
        }
    }

    @Override
    public Sided fromSide(final Direction side) {
        if (this.fixedSide == null) {
            this.direction = side;
        }
        return this;
    }

    public @Nullable Direction fixedSide() {
        return this.fixedSide;
    }

    @Override
    protected Vec3 getSouthLocation() {
        return new Vec3(0.5, 0.5, 1.0);
    }

    @Override
    public Vec3 getLocalOffset(final LevelAccessor level, final BlockPos pos, final BlockState state) {
        final Direction side = this.getSide();
        // along: from the end away from the rotor, so a slot stays on the same casing however the block is turned
        final Direction towardsRotor = AbstractRingBlock.rotorSide(state);
        final Vec3 a = Vec3.atLowerCornerOf(towardsRotor.getNormal());
        final Vec3 n = Vec3.atLowerCornerOf(side.getNormal());
        final Vec3 b = a.cross(n);
        return new Vec3(0.5, 0.5, 0.5)
                .add(n.scale(7.75 / 16.0))
                .add(a.scale((this.along - 8.0) / 16.0))
                .add(b.scale((this.across - 8.0) / 16.0));
    }

    @Override
    protected boolean isSideActive(final BlockState state, final Direction direction) {
        if (this.fixedSide != null && direction != this.fixedSide) {
            return false;
        }
        return !state.hasProperty(RotatedPillarKineticBlock.AXIS) || direction.getAxis() != state.getValue(RotatedPillarKineticBlock.AXIS);
    }

    @Override
    public float getScale() {
        return this.size;
    }
}
