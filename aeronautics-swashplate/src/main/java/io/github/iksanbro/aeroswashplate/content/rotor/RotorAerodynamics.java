package io.github.iksanbro.aeroswashplate.content.rotor;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.HullTurning;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runs the rotor aerodynamics once per Sable physics sub-step, after the sub-levels queued their own forces and
 * before the queued forces are handed to the physics engine.
 */
public final class RotorAerodynamics {
    private static final String AERODYNAMICS_FAILED = "Rotor at {} failed to compute its aerodynamics";
    private static long lastErrorLog;

    private RotorAerodynamics() {
    }

    public static void postPhysicsTick(final SubLevelPhysicsSystem physicsSystem, final double timeStep) {
        final ServerLevel level = physicsSystem.getLevel();
        if (level == null) {
            return;
        }
        HullTurning.watch(level, timeStep);
        for (final RotorBlockEntity bearing : RotorRegistry.bearings(level)) {
            try {
                bearing.afterPhysicsStep(timeStep);
            } catch (final RuntimeException e) {
                report("Rotor at {} failed to place its blades", bearing.getBlockPos(), e);
            }
        }
    }

    public static void prePhysicsTick(final SubLevelPhysicsSystem physicsSystem, final double timeStep) {
        final ServerLevel level = physicsSystem.getLevel();
        if (level == null) {
            return;
        }

        RotorColliders.update(level);
        final List<RotorBlockEntity> bearings = RotorRegistry.bearings(level);
        // (computers first: a tilt ring that holds the angle of a craft leaves that to one that flies it somewhere)
        followComputers(level, bearings, timeStep);
        holdAngles(bearings, timeStep);
        shareAir(bearings);
        final List<RotorBlockEntity> measured = new ArrayList<>(bearings.size());
        for (final RotorBlockEntity bearing : bearings) {
            try {
                bearing.measureBlades(timeStep);
                measured.add(bearing);
            } catch (final RuntimeException e) {
                report(AERODYNAMICS_FAILED, bearing.getBlockPos(), e);
            }
        }
        sharePitch(measured);
        for (final RotorBlockEntity bearing : measured) {
            try {
                bearing.pushCraft(timeStep);
            } catch (final RuntimeException e) {
                report(AERODYNAMICS_FAILED, bearing.getBlockPos(), e);
            }
        }
        turnHulls(level, bearings, timeStep);
    }

    /**
     * One rotor never takes the whole physics tick down, and does not fill the log either.
     */
    private static void report(final String message, final BlockPos pos, final RuntimeException e) {
        final long now = System.currentTimeMillis();
        if (now - lastErrorLog > 10_000) {
            lastErrorLog = now;
            AeroSwashplate.LOGGER.error(message, pos, e);
        }
    }

    /**
     * Air that streams through the rotors of a craft works through their pitch ({@link BladeElementModel#throughFlow}): through
     * that of all together which push along the same line. A coaxial pair turns its craft by giving one rotor more pitch and the
     * other one less. If each went by its own pitch, a craft without collective pitch would be held by that when it falls,
     * and the thrust jumped whenever the pitch of one of them went through zero.
     */
    private static void sharePitch(final List<RotorBlockEntity> bearings) {
        // for each craft, along each of its axes: pitch times weight, and the weights
        final Map<SubLevel, double[]> crafts = new IdentityHashMap<>();
        for (final RotorBlockEntity bearing : bearings) {
            final SubLevel craft = Sable.HELPER.getContaining(bearing);
            final double weight = bearing.getLiftWeight();
            if (craft != null && weight > 0.0) {
                final Direction facing = bearing.getBlockState().getValue(SwivelBearingBlock.FACING);
                final double[] sums = crafts.computeIfAbsent(craft, key -> new double[6]);
                sums[2 * facing.getAxis().ordinal()] += facing.getAxisDirection().getStep() * weight * bearing.getSharedPitch();
                sums[2 * facing.getAxis().ordinal() + 1] += weight;
            }
        }
        if (crafts.isEmpty()) {
            return;
        }
        for (final RotorBlockEntity bearing : bearings) {
            final SubLevel craft = Sable.HELPER.getContaining(bearing);
            final double[] sums = craft != null ? crafts.get(craft) : null;
            if (sums != null) {
                final Direction facing = bearing.getBlockState().getValue(SwivelBearingBlock.FACING);
                final double weight = sums[2 * facing.getAxis().ordinal() + 1];
                if (weight > 0.0) {
                    bearing.setCraftPitch(facing.getAxisDirection().getStep() * sums[2 * facing.getAxis().ordinal()] / weight);
                }
            }
        }
    }

    /**
     * Gives every rotor the air it works in. Sable's atmosphere is only a few hundred blocks high, and in its last forty blocks
     * the air thins out quickly. So all rotors of a craft get the same air, as they do in reality: the two of a coaxial pair
     * a few blocks apart would no longer cancel each other's torque.
     * <p>
     * It is the air at the highest of them: where the air ends, no rotor lifts. (With the air at the middle of the craft it
     * could hang there with its rotors above the end of the atmosphere.)
     */
    private static void shareAir(final List<RotorBlockEntity> bearings) {
        final Map<SubLevel, Double> crafts = new IdentityHashMap<>();
        for (final RotorBlockEntity bearing : bearings) {
            final SubLevel craft = Sable.HELPER.getContaining(bearing);
            final double air = bearing.airAtRotor(craft);
            if (Double.isNaN(air)) {
                continue;
            }
            if (craft == null) {
                bearing.setAirDensity(air);
            } else {
                crafts.merge(craft, air, Math::min);
            }
        }
        if (crafts.isEmpty()) {
            return;
        }
        for (final RotorBlockEntity bearing : bearings) {
            final SubLevel craft = Sable.HELPER.getContaining(bearing);
            final Double air = craft != null ? crafts.get(craft) : null;
            if (air != null) {
                bearing.setAirDensity(air);
            }
        }
    }

    /**
     * Every craft with a rotor on it, once, after all rotors have pushed it (see {@link HullTurning}).
     */
    private static void turnHulls(final ServerLevel level, final List<RotorBlockEntity> bearings, final double timeStep) {
        final Set<ServerSubLevel> crafts = bearings.isEmpty() ? Set.of() : new LinkedHashSet<>();
        for (final RotorBlockEntity bearing : bearings) {
            if (!bearing.isRemoved() && Sable.HELPER.getContaining(bearing) instanceof final ServerSubLevel craft && !craft.isRemoved()) {
                crafts.add(craft);
            }
        }
        HullTurning.prepare(level, crafts, timeStep);
    }

    /**
     * The rings that flight computers of other mods steer stand where those want them, before any rotor reads them.
     */
    private static void followComputers(final ServerLevel level, final List<RotorBlockEntity> bearings, final double timeStep) {
        final List<RotorHead> heads = RotorHead.find(bearings);
        if (heads.isEmpty()) {
            return;
        }
        final long gameTime = level.getGameTime();
        try {
            for (final RotorHead head : heads) {
                head.measure(bearings);
            }
            // (first the command: it is an answer to what the computer was told in the last step)
            for (final RotorHead head : heads) {
                head.aim(gameTime);
            }
            CoursePilot.flyAll(heads, bearings, gameTime, timeStep);
            RotorHead.turn(heads, bearings, gameTime, timeStep);
            for (final RotorHead head : heads) {
                head.steer(gameTime, timeStep);
                head.report(gameTime, timeStep);
            }
        } catch (final RuntimeException e) {
            report("The rotor head at {} failed to follow its flight computer", heads.getFirst().position(), e);
        }
    }

    /**
     * Tilt rings that hold the angle of their craft set their cyclic pitch for this step, before any rotor reads it.
     */
    private static void holdAngles(final List<RotorBlockEntity> bearings, final double timeStep) {
        Set<SwashplateBlockEntity> rings = null;
        for (final RotorBlockEntity bearing : bearings) {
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
                report("The tilt ring at {} failed to hold its angle", ring.getBlockPos(), e);
            }
        }
    }
}
