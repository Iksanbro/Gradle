package io.github.iksanbro.aeroswashplate.compat.mixin.controllers;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.rieno.gadgetsandgizmos.lib.control.ControllerDirectTargetReference;
import com.rieno.gadgetsandgizmos.lib.control.IDirectControlReceiver;
import io.github.iksanbro.aeroswashplate.compat.gadgets.GadgetsChannels;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A key of a controller of Create Aeronautics: Gadgets &amp; Gizmos that is linked to a whole block sends the name of the key, but
 * not the face that was chosen for it: see {@link GadgetsChannels}.
 */
@Mixin(targets = "com.rieno.gadgetsandgizmos.content.AnalogueContraptionControllerBlockEntity")
public abstract class ContraptionControllerMixin {
    @WrapOperation(method = "pushDirectTargetSignal",
            at = @At(value = "INVOKE", target = "Lcom/rieno/gadgetsandgizmos/lib/control/IDirectControlReceiver;applyDirectControllerSignal(Ljava/lang/String;F)V"),
            require = 0)
    private void aeroswashplate$sendKey(final IDirectControlReceiver receiver, final String channel, final float value, final Operation<Void> original,
                                        @Local(argsOnly = true) final ControllerDirectTargetReference target) {
        if (receiver instanceof final PercentInputs block) {
            GadgetsChannels.giveKey(block, target.face(), channel, value);
        } else {
            original.call(receiver, channel, value);
        }
    }
}
