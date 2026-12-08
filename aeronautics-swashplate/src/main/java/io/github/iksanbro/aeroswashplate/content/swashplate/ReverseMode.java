package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.gui.AllIcons;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;

/**
 * Reverse switch of the repeater ring.
 */
public enum ReverseMode implements INamedIconOptions {
    /**
     * The shaft passes straight through, both rotors turn the same way.
     */
    OFF(AllIcons.I_REFRESH, "reverse_off"),
    /**
     * The shaft beyond the ring turns the other way and the rotor there is a mirror image of the other one.
     */
    ON(AllIcons.I_FLIP, "reverse_on");

    private final AllIcons icon;
    private final String translationKey;

    ReverseMode(final AllIcons icon, final String name) {
        this.icon = icon;
        this.translationKey = AeroSwashplate.MOD_ID + ".generic." + name;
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
