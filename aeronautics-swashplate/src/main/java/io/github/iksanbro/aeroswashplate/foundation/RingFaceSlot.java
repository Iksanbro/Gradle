package io.github.iksanbro.aeroswashplate.foundation;

import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import io.github.iksanbro.aeroswashplate.content.swashplate.AbstractRingBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * A value box on the side faces of a ring of the swashplate, on one of its casings.
 */
public class RingFaceSlot extends FaceSlot {
    private final @Nullable Direction fixedSide;

    /**
     * @param along  pixels from the end of the axis away from the rotor
     * @param across pixels across the face
     * @param fixed  the only face this slot is on, or {@code null} for every side face (the one looked at)
     */
    public RingFaceSlot(final double along, final double across, final float scale, @Nullable final Direction fixed) {
        super(along, across, scale);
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

    @Override
    protected Direction axis(final BlockState state) {
        return AbstractRingBlock.rotorSide(state);
    }

    @Override
    public boolean isOn(final BlockState state, final Direction side) {
        return (this.fixedSide == null || side == this.fixedSide)
                && (!state.hasProperty(RotatedPillarKineticBlock.AXIS) || side.getAxis() != state.getValue(RotatedPillarKineticBlock.AXIS));
    }
}
