package io.github.iksanbro.aeroswashplate;

import io.github.iksanbro.aeroswashplate.content.rotor.BladeElementModel;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server config ({@code serverconfig/aeroswashplate-server.toml}).
 */
public final class AeroConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.DoubleValue LIFT_PER_SPEED;
    public static final ModConfigSpec.DoubleValue BASE_PITCH;
    public static final ModConfigSpec.DoubleValue PROFILE_DRAG;
    public static final ModConfigSpec.DoubleValue INDUCED_DRAG;
    public static final ModConfigSpec.DoubleValue IN_PLANE_FACTOR;
    public static final ModConfigSpec.DoubleValue FLAPPING;
    public static final ModConfigSpec.IntValue MAX_BLADE_ELEMENTS;

    public static final ModConfigSpec.DoubleValue PROPELLER_BEARING_STRESS;
    public static final ModConfigSpec.DoubleValue PITCH_BEARING_STRESS;
    public static final ModConfigSpec.DoubleValue COMPACT_BEARING_STRESS;
    public static final ModConfigSpec.DoubleValue UPPER_RING_STRESS;

    static {
        final ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment("Blade element aerodynamics of rotors built on a Swivel Propeller Bearing").push("rotor");
        LIFT_PER_SPEED = builder
                .comment("Force produced by one sail at the base pitch, per m/s of its speed through the air, in air of sea level.",
                        "Thinner air (Sable's air pressure, taken at the craft) scales it down.",
                        "The default makes a rotor roughly as strong as an Aeronautics propeller bearing of the same size.")
                .defineInRange("lift_per_speed", 3.8, 0.0, 1000.0);
        BASE_PITCH = builder
                .comment("Virtual pitch [degrees] of a sail lying flat in the rotor disk.",
                        "Create sails are built flat, so this is what makes a flat rotor push air like a propeller.",
                        "Physical blade pitch (rotated sails) and swashplate pitch are added on top of it.",
                        "Set to 0 for fully physical blades: then only blades that are really rotated make thrust.")
                .defineInRange("base_pitch", 10.0, -45.0, 45.0);
        PROFILE_DRAG = builder
                .comment("Drag of a sail at zero angle of attack, relative to the lift at base pitch.")
                .defineInRange("profile_drag", 0.02, 0.0, 10.0);
        INDUCED_DRAG = builder
                .comment("Additional drag, multiplied by sin^2 of the angle of attack.")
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
        MAX_BLADE_ELEMENTS = builder
                .comment("Maximum number of sails evaluated per rotor (performance limit).")
                .defineInRange("max_blade_elements", 1024, 1, 65536);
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
            return new BladeElementModel.Params(3.8, Math.toRadians(10.0), 0.02, 1.0, 1.0);
        }
        return new BladeElementModel.Params(
                LIFT_PER_SPEED.get(),
                Math.toRadians(BASE_PITCH.get()),
                PROFILE_DRAG.get(),
                INDUCED_DRAG.get(),
                IN_PLANE_FACTOR.get()
        );
    }

    public static double flapping() {
        return SPEC.isLoaded() ? FLAPPING.get() : 1.0;
    }

    public static int maxBladeElements() {
        return SPEC.isLoaded() ? MAX_BLADE_ELEMENTS.get() : 1024;
    }

    public static double stress(final ModConfigSpec.DoubleValue value, final double fallback) {
        return SPEC.isLoaded() ? value.get() : fallback;
    }
}
