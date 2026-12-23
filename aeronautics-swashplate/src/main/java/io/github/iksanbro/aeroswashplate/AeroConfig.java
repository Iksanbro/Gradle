package io.github.iksanbro.aeroswashplate;

import io.github.iksanbro.aeroswashplate.content.rotor.BladeElementModel;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server config ({@code serverconfig/aeroswashplate-server.toml}).
 */
public final class AeroConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.DoubleValue LIFT_PER_SPEED;
    public static final ModConfigSpec.DoubleValue PROFILE_DRAG;
    public static final ModConfigSpec.DoubleValue INDUCED_DRAG;
    public static final ModConfigSpec.DoubleValue IN_PLANE_FACTOR;
    public static final ModConfigSpec.DoubleValue FLAPPING;
    public static final ModConfigSpec.DoubleValue GYROSCOPE;
    public static final ModConfigSpec.IntValue MAX_BLADE_ELEMENTS;
    public static final ModConfigSpec.DoubleValue THRUST_STROKE;

    public static final ModConfigSpec.DoubleValue PROPELLER_BEARING_STRESS;
    public static final ModConfigSpec.DoubleValue PITCH_BEARING_STRESS;
    public static final ModConfigSpec.DoubleValue COMPACT_BEARING_STRESS;
    public static final ModConfigSpec.DoubleValue UPPER_RING_STRESS;

    static {
        final ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment("Blade element aerodynamics of rotors. Only symmetric sails (Simulated) are blades: a symmetric",
                "profile makes no lift without pitch and pushes the other way with negative pitch (reverse thrust).").push("rotor");
        LIFT_PER_SPEED = builder
                .comment("Force produced by one sail at 10 degrees angle of attack, per m/s of its speed through the air, in air of",
                        "sea level. It is proportional to the angle, up to 45 degrees. Thinner air (Sable's air pressure, taken at",
                        "the highest rotor of the craft) scales it down.",
                        "The default makes a rotor roughly as strong as an Aeronautics propeller bearing of the same size.")
                .defineInRange("lift_per_speed", 3.8, 0.0, 1000.0);
        PROFILE_DRAG = builder
                .comment("Drag of a sail at zero angle of attack, relative to its lift at 10 degrees.")
                .defineInRange("profile_drag", 0.02, 0.0, 10.0);
        INDUCED_DRAG = builder
                .comment("Additional drag, multiplied by sin^2 of the angle of attack. A sail across the flow (beyond 45 to 75 degrees)",
                        "is pushed squarely, like any plate: at least 2 there.")
                .defineInRange("induced_drag", 1.0, 0.0, 10.0);
        IN_PLANE_FACTOR = builder
                .comment("Multiplier of the aerodynamic force in the rotor plane (drag torque).",
                        "1 is physical: the rotor drags on the air, its bearing pushes back on the aircraft and",
                        "a single rotor makes the aircraft spin (use a tail rotor or counter rotating rotors),",
                        "and unlocked rotors can autorotate. 0 removes the torque reaction completely.")
                .defineInRange("in_plane_factor", 1.0, 0.0, 2.0);
        FLAPPING = builder
                .comment("How much of the cyclic blade pitch tilts the thrust, like the flapping blades of a real helicopter:",
                        "the blades rise where they have more pitch, the rotor disk tilts away from that side and the thrust",
                        "tilts with it. Works for any blades: swashplate pitch, blade pitch bearings or blades turned by hand.",
                        "1: the blade tilt steers the thrust directly. 0: a rigid rotor, the cyclic pitch only makes a",
                        "tilting moment and the whole aircraft has to tilt to change the thrust direction.")
                .defineInRange("flapping", 1.0, 0.0, 1.0);
        GYROSCOPE = builder
                .comment("How strongly the blades of a rotor mount act as a gyroscope, relative to their mass.",
                        "The disk of the blades keeps its plane when something tilts the craft, and their centrifugal force pulls",
                        "the craft after it, by the square of the speed: the faster the rotor the steadier the craft, and the",
                        "better it answers cyclic pitch. Sails are very light for the force they make: 1 is their real mass, the",
                        "default gives a rotor at 128 RPM the proportions of a real helicopter's (Lock number about 8).",
                        "0: no gyroscope.")
                .defineInRange("gyroscope", 9.0, 0.0, 100.0);
        MAX_BLADE_ELEMENTS = builder
                .comment("Maximum number of sails evaluated per rotor (performance limit).")
                .defineInRange("max_blade_elements", 1024, 1, 65536);
        builder.pop();

        builder.comment("Rings of the swashplate").push("rings");
        THRUST_STROKE = builder
                .comment("Time the thrust ring takes from no signal to a full one [s], whatever pitch that is: the thrust changes evenly",
                        "instead of jumping with the signal. A slow shaft moves it slower still. 0: as quickly as the shaft can.")
                .defineInRange("thrust_stroke", 1.0, 0.0, 60.0);
        builder.pop();

        builder.comment("Stress impact per RPM").push("stress");
        PROPELLER_BEARING_STRESS = builder
                .comment("Stress impact of the Swivel Propeller Bearing cogwheel")
                .defineInRange("swivel_propeller_bearing", 8.0, 0.0, 1024.0);
        COMPACT_BEARING_STRESS = builder
                .comment("Stress impact of the Compact Rotor Bearing (on its shaft)")
                .defineInRange("compact_rotor_bearing", 8.0, 0.0, 1024.0);
        PITCH_BEARING_STRESS = builder
                .comment("Stress impact of the Blade Pitch Bearing cogwheel")
                .defineInRange("blade_pitch_bearing", 2.0, 0.0, 1024.0);
        UPPER_RING_STRESS = builder
                .comment("Stress impact of the swashplate upper ring (it is moved by its shaft)")
                .defineInRange("swashplate_upper_ring", 2.0, 0.0, 1024.0);
        builder.pop();

        SPEC = builder.build();
    }

    private AeroConfig() {
    }

    /**
     * @return the current blade element model coefficients, or defaults if the config is not loaded yet
     */
    public static BladeElementModel.Params bladeParams() {
        if (!SPEC.isLoaded()) {
            return new BladeElementModel.Params(3.8, 0.02, 1.0, 1.0);
        }
        return new BladeElementModel.Params(
                LIFT_PER_SPEED.get(),
                PROFILE_DRAG.get(),
                INDUCED_DRAG.get(),
                IN_PLANE_FACTOR.get()
        );
    }

    public static double flapping() {
        return SPEC.isLoaded() ? FLAPPING.get() : 1.0;
    }

    public static double gyroscope() {
        return SPEC.isLoaded() ? GYROSCOPE.get() : 9.0;
    }

    /**
     * @return time the thrust ring takes for its full stroke [ticks], 0 for as quickly as its shaft can
     */
    public static double thrustStrokeTicks() {
        return 20.0 * (SPEC.isLoaded() ? THRUST_STROKE.get() : 1.0);
    }

    public static int maxBladeElements() {
        return SPEC.isLoaded() ? MAX_BLADE_ELEMENTS.get() : 1024;
    }

    public static double stress(final ModConfigSpec.DoubleValue value, final double fallback) {
        return SPEC.isLoaded() ? value.get() : fallback;
    }
}
