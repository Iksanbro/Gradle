package io.github.iksanbro.aeroswashplate.compat.mixin.gadgets;

import com.rieno.gadgetsandgizmos.lib.control.IDirectControlReceiver;
import io.github.iksanbro.aeroswashplate.compat.gadgets.GadgetsChannels;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Lets the controllers and computers of Create Aeronautics: Gadgets &amp; Gizmos set the inputs of the rings and of the analog
 * bearing directly, to any percentage. Only applied if that mod is there (see neoforge.mods.toml).
 */
@Mixin({SwashplateBlockEntity.class, InputRingBlockEntity.class, AnalogBearingBlockEntity.class})
public abstract class DirectControlReceiverMixin implements IDirectControlReceiver {
    @Override
    public void applyDirectControllerSignal(final String channel, final float value) {
        GadgetsChannels.give((PercentInputs) this, channel, value);
    }

    @Override
    public float minimumDirectControlSignal() {
        return -1.0F;
    }
}
