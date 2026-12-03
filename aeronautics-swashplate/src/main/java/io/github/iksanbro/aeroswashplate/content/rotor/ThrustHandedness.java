package io.github.iksanbro.aeroswashplate.content.rotor;

import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.gui.AllIcons;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;

/**
 * Which way a rotor pushes for a given direction of rotation (same convention as the Aeronautics propeller bearing).
 * Counter-rotating rotors that should push the same way need opposite handedness.
 */
public enum ThrustHandedness implements INamedIconOptions {
    /**
     * Thrust along the bearing facing while spinning right-handed about it.
     */
    RIGHT_HANDED(AllIcons.I_REFRESH, "pull_when_clockwise", 1),
    LEFT_HANDED(AllIcons.I_ROTATE_CCW, "push_when_clockwise", -1);

    private final AllIcons icon;
    private final String translationKey;
    final int sign;

    ThrustHandedness(final AllIcons icon, final String name, final int sign) {
        this.icon = icon;
        this.translationKey = AeroSwashplate.MOD_ID + ".generic." + name;
        this.sign = sign;
    }

    @Override
    public AllIcons getIcon() {
        return this.icon;
    }

    @Override
    public String getTranslationKey() {
        return this.translationKey;
    }
}
