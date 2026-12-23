package io.github.iksanbro.aeroswashplate.foundation;

import io.github.iksanbro.aeroswashplate.content.swashplate.AbstractRingBlock;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A slot on one of the two faces of a ring that take a signal, "plus" or "minus".
 */
public final class RingInputSlot extends FaceSlot {
    private final boolean plus;

    /**
     * @param along  pixels from the end of the axis away from the rotor
     * @param across pixels across the face
     */
    public RingInputSlot(final double along, final double across, final float scale, final boolean plus) {
        super(along, across, scale);
        this.plus = plus;
    }

    @Override
    protected Direction axis(final BlockState state) {
        return AbstractRingBlock.rotorSide(state);
    }

    @Override
    public boolean isOn(final BlockState state, final Direction side) {
        return state.getBlock() instanceof InputRingBlock<?> && side == InputRingBlock.inputSide(state, this.plus);
    }
}
