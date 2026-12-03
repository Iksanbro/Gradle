package io.github.iksanbro.aeroswashplate.mixin;

import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = SwivelBearingBlockEntity.class, remap = false)
public interface SwivelBearingBlockEntityAccessor {

    @Accessor("targetAngleDegrees")
    double aeroswashplate$getTargetAngle();

    @Accessor("targetAngleDegrees")
    void aeroswashplate$setTargetAngle(double angle);

    @Accessor("lockedDefaultOption")
    ScrollOptionBehaviour<SwivelBearingBlockEntity.LockingSetting> aeroswashplate$getLockedDefaultOption();
}
