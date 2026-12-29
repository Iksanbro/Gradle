package io.github.iksanbro.aeroswashplate.foundation;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * Side faces of a block that has an axis, counted in right-handed quarter turns about it. A block that is not the same
 * on all its side faces keeps in its state which of them is its first.
 */
public final class QuarterTurns {
    /**
     * Right-handed quarter turns about the axis from {@link #start}
     */
    public static final IntegerProperty TURN = IntegerProperty.create("turn", 0, 3);

    private QuarterTurns() {
    }

    private static Direction start(final Direction axis) {
        return axis.getAxis() == Direction.Axis.Y ? Direction.NORTH : Direction.UP;
    }

    /**
     * @return the direction a right-handed quarter turn about {@code axis} brings {@code direction} to
     */
    public static Direction next(final Direction axis, final Direction direction) {
        return Direction.fromDelta(
                axis.getStepY() * direction.getStepZ() - axis.getStepZ() * direction.getStepY(),
                axis.getStepZ() * direction.getStepX() - axis.getStepX() * direction.getStepZ(),
                axis.getStepX() * direction.getStepY() - axis.getStepY() * direction.getStepX());
    }

    /**
     * @return the side face {@code turns} (0..3) stands for
     */
    public static Direction side(final Direction axis, final int turns) {
        Direction side = start(axis);
        for (int i = 0; i < turns; i++) {
            side = next(axis, side);
        }
        return side;
    }

    /**
     * @param side a direction across the axis
     * @return the value of {@link #TURN} that stands for it
     */
    public static int turns(final Direction axis, final Direction side) {
        return between(axis, start(axis), side);
    }

    /**
     * @return the right-handed quarter turns about {@code axis} that bring {@code from} to {@code to}, both across the axis
     */
    public static int between(final Direction axis, final Direction from, final Direction to) {
        Direction direction = from;
        for (int turns = 0; turns < 3; turns++) {
            if (direction == to) {
                return turns;
            }
            direction = next(axis, direction);
        }
        return 3;
    }

    /**
     * @return the direction Sable's physics engine measures the angle of a joint from, on a block facing that way (it
     * completes the axis of the joint to a frame of three axes: this is the second one)
     */
    public static Direction jointZero(final Direction facing) {
        return switch (facing) {
            case EAST -> Direction.NORTH;
            case WEST -> Direction.SOUTH;
            default -> Direction.EAST;
        };
    }
}
