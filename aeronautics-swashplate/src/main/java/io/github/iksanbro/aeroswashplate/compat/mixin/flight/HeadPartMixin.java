package io.github.iksanbro.aeroswashplate.compat.mixin.flight;

import ace.flight.api.IFCCToolGunSelectionRedirect;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingStack;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

/**
 * The parts of a rotor head that are no thruster themselves for the mod Create: Flight Control. Its tool gun takes the ring that stands
 * for the head instead, see {@link RotorHeadMixin}.
 */
@Mixin({RotorMountBlockEntity.class, RepeaterRingBlockEntity.class})
public abstract class HeadPartMixin implements IFCCToolGunSelectionRedirect {
    @Override
    public @Nullable BlockPos getFCCToolGunSelectionAnchorPos() {
        RingBlockEntity ring = null;
        if ((Object) this instanceof final RingBlockEntity self) {
            ring = self;
        } else if ((Object) this instanceof final RotorMountBlockEntity mount) {
            final RingStack rings = mount.getRings();
            ring = rings != null ? rings.first() : null;
        }
        final RingBlockEntity head = ring != null ? ring.headRing() : null;
        return head != null ? head.getBlockPos() : null;
    }
}
