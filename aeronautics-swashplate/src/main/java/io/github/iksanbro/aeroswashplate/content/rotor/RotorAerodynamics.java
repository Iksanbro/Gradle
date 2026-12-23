package io.github.iksanbro.aeroswashplate.content.rotor;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.foundation.HullTurning;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import net.minecraft.server.level.ServerLevel;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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
        HullTurning.watch(level, timeStep);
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

        final List<SwivelPropellerBearingBlockEntity> bearings = RotorRegistry.bearings(level);
        holdAngles(bearings, timeStep);
        for (final SwivelPropellerBearingBlockEntity bearing : bearings) {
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
        turnHulls(bearings, timeStep);
    }

    /**
     * Every craft with a rotor on it, once, after all rotors have pushed it (see {@link HullTurning}).
     */
    private static void turnHulls(final List<SwivelPropellerBearingBlockEntity> bearings, final double timeStep) {
        Set<ServerSubLevel> crafts = null;
        for (final SwivelPropellerBearingBlockEntity bearing : bearings) {
            if (!bearing.isRemoved() && Sable.HELPER.getContaining(bearing) instanceof final ServerSubLevel craft && !craft.isRemoved()) {
                if (crafts == null) {
                    crafts = new LinkedHashSet<>();
                }
                crafts.add(craft);
            }
        }
        if (crafts != null) {
            for (final ServerSubLevel craft : crafts) {
                HullTurning.prepare(craft, timeStep);
            }
        }
    }

    /**
     * Tilt rings that hold the angle of their craft set their cyclic pitch for this step, before any rotor reads it.
     */
    private static void holdAngles(final List<SwivelPropellerBearingBlockEntity> bearings, final double timeStep) {
        Set<SwashplateBlockEntity> rings = null;
        for (final SwivelPropellerBearingBlockEntity bearing : bearings) {
            // Only on crafts: the chunk of a rotor in the world may just have been unloaded, and looking for its ring there
            // would load it again, in every step
            if (bearing.isRemoved() || !(Sable.HELPER.getContaining(bearing) instanceof final ServerSubLevel craft) || craft.isRemoved()) {
                continue;
            }
            final SwashplateBlockEntity ring = bearing.getHoldingRing();
            if (ring != null) {
                if (rings == null) {
                    rings = new LinkedHashSet<>();
                }
                rings.add(ring);
            }
        }
        if (rings == null) {
            return;
        }
        for (final SwashplateBlockEntity ring : rings) {
            try {
                ring.holdAngle(rings, bearings, timeStep);
            } catch (final RuntimeException e) {
                final long now = System.currentTimeMillis();
                if (now - lastErrorLog > 10_000) {
                    lastErrorLog = now;
                    AeroSwashplate.LOGGER.error("The tilt ring at {} failed to hold its angle", ring.getBlockPos(), e);
                }
            }
        }
    }
}
