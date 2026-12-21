package io.github.iksanbro.aeroswashplate.content.rotor;

import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.server.level.ServerLevel;

/**
 * Runs the rotor aerodynamics once per Sable physics sub-step, after the sub-levels queued their own forces and
 * before the queued forces are handed to the physics engine.
 */
public final class RotorAerodynamics {
    private static long lastErrorLog;

    private RotorAerodynamics() {
    }

    public static void postPhysicsTick(final SubLevelPhysicsSystem physicsSystem, final double timeStep) {
        final ServerLevel level = physicsSystem.getLevel();
        if (level == null) {
            return;
        }
        for (final SwivelPropellerBearingBlockEntity bearing : RotorRegistry.bearings(level)) {
            try {
                bearing.afterPhysicsStep(timeStep);
            } catch (final RuntimeException e) {
                final long now = System.currentTimeMillis();
                if (now - lastErrorLog > 10_000) {
                    lastErrorLog = now;
                    AeroSwashplate.LOGGER.error("Rotor at {} failed to place its blades", bearing.getBlockPos(), e);
                }
            }
        }
    }

    public static void prePhysicsTick(final SubLevelPhysicsSystem physicsSystem, final double timeStep) {
        final ServerLevel level = physicsSystem.getLevel();
        if (level == null) {
            return;
        }

        for (final SwivelPropellerBearingBlockEntity bearing : RotorRegistry.bearings(level)) {
            try {
                bearing.applyAerodynamics(timeStep);
            } catch (final RuntimeException e) {
                // never take the whole physics tick down because of one rotor
                final long now = System.currentTimeMillis();
                if (now - lastErrorLog > 10_000) {
                    lastErrorLog = now;
                    AeroSwashplate.LOGGER.error("Rotor at {} failed to compute its aerodynamics", bearing.getBlockPos(), e);
                }
            }
        }
    }
}
