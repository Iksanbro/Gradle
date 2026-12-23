package io.github.iksanbro.aeroswashplate.content.analog;

import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.foundation.FaceSlot;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.BiPredicate;

/**
 * A value box on the casing of an analog bearing: a setting on the two faces with panels, or a frequency on one of the
 * faces that take a signal.
 */
final class AnalogBearingSlot extends FaceSlot {
    private final BiPredicate<BlockState, Direction> faces;

    private AnalogBearingSlot(final double along, final double across, final float scale, final BiPredicate<BlockState, Direction> faces) {
        super(along, across, scale);
        this.faces = faces;
    }

    static AnalogBearingSlot panel(final double along, final double across, final float scale) {
        return new AnalogBearingSlot(along, across, scale, AnalogBearingBlock::isPanel);
    }

    /**
     * @param positive on the face whose signal turns the plate by a positive angle, or on the opposite one
     */
    static AnalogBearingSlot input(final double along, final double across, final float scale, final boolean positive) {
        return new AnalogBearingSlot(along, across, scale, (state, side) -> {
            final Direction input = AnalogBearingBlock.positiveSide(state);
            return side == (positive ? input : input.getOpposite());
        });
    }

    @Override
    protected Direction axis(final BlockState state) {
        return state.getValue(SwivelBearingBlock.FACING);
    }

    @Override
    public boolean isOn(final BlockState state, final Direction side) {
        return state.getBlock() instanceof AnalogBearingBlock && this.faces.test(state, side);
    }
}
