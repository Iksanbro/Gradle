package io.github.iksanbro.aeroswashplate.mixin;

import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = SwivelBearingBlockEntity.class, remap = false)
public interface SwivelBearingBlockEntityAccessor {

    @Accessor("targetAngleDegrees")
    double aeroswashplate$getTargetAngle();

    @Accessor("targetAngleDegrees")
    void aeroswashplate$setTargetAngle(double angle);

    /**
     * The target angle of the last tick, which the servo goal moves on from within a tick
     */
    @Accessor("lastTargetAngleDegrees")
    void aeroswashplate$setLastTargetAngle(double angle);

    /**
     * @return the rotary constraint of the bearing, if it is assembled
     */
    @Accessor("handle")
    dev.ryanhcode.sable.api.physics.constraint.RotaryConstraintHandle aeroswashplate$getHandle();

    @Accessor("lockedDefaultOption")
    ScrollOptionBehaviour<SwivelBearingBlockEntity.LockingSetting> aeroswashplate$getLockedDefaultOption();

    /**
     * Creates the rotary constraint between the bearing and its sub-level, {@code childPoint} being the point on the
     * bearing axis in front of the bearing, in the coordinates of the sub-level.
     */
    @Invoker("attachConstraints")
    void aeroswashplate$attachConstraints(ServerSubLevel subLevel, Vector3d childPoint);
}
