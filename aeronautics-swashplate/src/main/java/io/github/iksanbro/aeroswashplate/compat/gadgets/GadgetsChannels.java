package io.github.iksanbro.aeroswashplate.compat.gadgets;

import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

/**
 * What the channels of the controllers of Create Aeronautics: Gadgets &amp; Gizmos mean on the blocks of this mod.
 * <p>
 * A key of a controller that is linked to the whole block sends on the channel of that key, and only its name tells what the
 * player wants ({@link #giveKey}). The graphs of the controllers send on the channel of a face ({@link #faceOf}), so on a face
 * with an input it moves that input, like redstone there would ({@link #give}). What comes through a face that was linked
 * with the linker is in {@link LinkerFaces}.
 * <p>
 * No class of the other mod is needed here.
 */
public final class GadgetsChannels {
    /**
     * The library of the mod, which its controllers use to talk to blocks
     */
    public static final String MOD_ID = "gadgetsngizmos";
    /**
     * What the controllers of ships send while their stabilizer is on: not a direction
     */
    private static final String STABILIZER = "stabilize";
    /**
     * A value above 1 is a redstone signal
     */
    private static final double REDSTONE = PercentInputs.FULL_SIGNAL;

    private GadgetsChannels() {
    }

    /**
     * A controller sends something else on a channel.
     *
     * @param value part of a full signal, -1..1 (with a negative one the opposite input gets it), 0 when it lets go
     */
    public static void give(final PercentInputs block, final String channel, final float value) {
        final Direction face = faceOf(channel);
        final int input = face != null ? block.inputOn(face) : -1;
        block.give(MOD_ID + ":" + channel, input >= 0 ? input : inputOf(block, channel), level(value));
    }

    /**
     * A key of a controller that is linked to the whole block sends something else.
     *
     * @param face the face that was chosen for the key, if any
     */
    public static void giveKey(final PercentInputs block, final @Nullable Direction face, final String channel, final float value) {
        block.give(MOD_ID + ":" + channel, face != null ? block.inputOn(face) : inputOf(block, channel), level(value));
    }

    static double level(final double value) {
        final double size = Math.abs(value);
        if (!Double.isFinite(size)) {
            return 0.0;
        }
        return size <= 1.0 ? value : Math.copySign(Math.min(1.0, size / REDSTONE), value);
    }

    /**
     * @return the input of a block that the key of a channel stands for, -1 if it means nothing there
     */
    public static int inputOf(final PercentInputs block, final String channel) {
        if (channel.equals(STABILIZER)) {
            return -1;
        }
        final Meaning meaning = Meaning.of(channel);
        return switch (block) {
            case final SwashplateBlockEntity ring -> ring.inputOn(switch (meaning) {
                case LESS -> Direction.SOUTH;
                case LEFT -> Direction.WEST;
                case RIGHT -> Direction.EAST;
                default -> Direction.NORTH;
            });
            case final RepeaterRingBlockEntity ring when meaning == Meaning.LEFT || meaning == Meaning.RIGHT ->
                    // (which way the craft turns is only known while its rotors spin)
                    meaning == Meaning.LEFT == ring.getPlusTurn() >= 0 ? InputRingBlockEntity.PLUS : InputRingBlockEntity.MINUS;
            case final InputRingBlockEntity ring -> switch (meaning) {
                case MORE -> InputRingBlockEntity.PLUS;
                case LESS -> InputRingBlockEntity.MINUS;
                default -> -1;
            };
            // seen from its front, a positive angle is counterclockwise
            case final AnalogBearingBlockEntity bearing -> meaning == Meaning.RIGHT || meaning == Meaning.LESS ? 1 : 0;
            default -> -1;
        };
    }

    /**
     * @return the face a controller sends for on this channel, if it is linked to a face
     */
    public static @Nullable Direction faceOf(final String channel) {
        return switch (channel) {
            case "yaw_left" -> Direction.NORTH;
            case "yaw_right" -> Direction.SOUTH;
            case "roll_left" -> Direction.WEST;
            case "roll_right" -> Direction.EAST;
            case "pitch_up" -> Direction.UP;
            case "pitch_down" -> Direction.DOWN;
            default -> null;
        };
    }

    private enum Meaning {
        MORE, LESS, LEFT, RIGHT;

        /**
         * (The keys and the computer of the mod can also send on channels with names of their own: they just give more.)
         */
        static Meaning of(final String channel) {
            return channel.endsWith("_left") ? LEFT : channel.endsWith("_right") ? RIGHT : channel.endsWith("_down") ? LESS : MORE;
        }
    }
}
