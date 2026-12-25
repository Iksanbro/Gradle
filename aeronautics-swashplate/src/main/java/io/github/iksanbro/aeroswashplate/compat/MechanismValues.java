package io.github.iksanbro.aeroswashplate.compat;

import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.DoubleSupplier;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * What the computers of other mods can read and set on the blocks of this mod, by name.
 * <p>
 * What they set is in percent of a full signal, -100 to 100: one value for the two inputs of a block that work against each
 * other. The strongest signal of an input counts, whoever gives it ({@link PercentInputs}), and what is read back is what
 * the block does with all of them.
 */
public final class MechanismValues {
    private MechanismValues() {
    }

    /**
     * A value of a block
     */
    public static final class Value {
        private final String id;
        private final DoubleSupplier read;
        private final @Nullable PercentInputs block;
        private final int input;

        private Value(final String id, final DoubleSupplier read, @Nullable final PercentInputs block, final int input) {
            this.id = id;
            this.read = read;
            this.block = block;
            this.input = input;
        }

        public String id() {
            return this.id;
        }

        public double get() {
            return this.read.getAsDouble();
        }

        public boolean isSettable() {
            return this.block != null;
        }

        /**
         * @param source  who sets it: the id of its mod, a colon and a name. What it set stays until it sets something else.
         * @param percent -100..100
         */
        public void set(final String source, final double percent) {
            if (this.block != null) {
                this.block.give(source + "/" + this.id, this.input, Math.max(-1.0, Math.min(1.0, percent / 100.0)));
            }
        }
    }

    /**
     * @return the values of a block, none for one of another mod
     */
    public static Map<String, Value> of(final BlockEntity block) {
        final Map<String, Value> values = new LinkedHashMap<>();
        switch (block) {
            case final SwashplateBlockEntity ring -> {
                for (final Direction side : ring.sides()) {
                    if (side.getAxisDirection() == Direction.AxisDirection.POSITIVE) {
                        percent(values, "tilt_" + side.getName() + "_percent", ring, ring.inputOn(side));
                    }
                }
                read(values, "tilt_pitch_degrees", () -> ring.getState().cyclicDeg().length());
            }
            case final UpperRingBlockEntity ring -> {
                percent(values, "thrust_percent", ring, InputRingBlockEntity.PLUS);
                read(values, "pitch_degrees", ring::getCollectiveDegrees);
                read(values, "wanted_pitch_degrees", ring::getTargetDegrees);
            }
            case final RepeaterRingBlockEntity ring -> {
                percent(values, "turn_percent", ring, InputRingBlockEntity.PLUS);
                read(values, "pitch_difference_degrees", ring::getDifferentialDegrees);
                read(values, "wanted_pitch_difference_degrees", ring::getTargetDegrees);
            }
            case final AnalogBearingBlockEntity bearing -> {
                percent(values, "turn_percent", bearing, 0);
                read(values, "angle_degrees", bearing::getAngle);
                read(values, "wanted_angle_degrees", bearing::wantedAngle);
            }
            case final RotorBlockEntity rotor -> {
                read(values, "speed_rpm", rotor::getRotorRpm);
                read(values, "thrust_pn", rotor::getRotorThrust);
                read(values, "torque_pn_m", rotor::getAxialTorque);
                read(values, "air_density_percent", () -> 100.0 * rotor.getAirDensity());
                read(values, "sails", rotor::getWorkingSails);
            }
            default -> {
            }
        }
        return values;
    }

    private static void percent(final Map<String, Value> values, final String id, final PercentInputs block, final int input) {
        values.put(id, new Value(id, () -> 100.0 * (block.levelOf(input) - block.levelOf(block.opposite(input))), block, input));
    }

    private static void read(final Map<String, Value> values, final String id, final DoubleSupplier read) {
        values.put(id, new Value(id, read, null, -1));
    }
}
