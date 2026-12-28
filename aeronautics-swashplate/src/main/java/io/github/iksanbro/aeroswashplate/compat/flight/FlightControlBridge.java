package io.github.iksanbro.aeroswashplate.compat.flight;

import ace.flight.api.IFCCSwivelMount;
import ace.flight.block.AltitudeHoldBlockEntity;
import ace.flight.block.AngularVelocityCouplerBlockEntity;
import ace.flight.block.AttitudeHoldBlockEntity;
import ace.flight.block.DistanceCouplerBlockEntity;
import ace.flight.block.FlightControlComputerBlockEntity;
import ace.flight.block.MouseFlightControllerBlockEntity;
import ace.flight.block.NavigationTerminalBlockEntity;
import ace.flight.block.VelocityCouplerBlockEntity;
import ace.flight.control.AttitudeHoldMode;
import ace.flight.control.BodyForwardFacing;
import ace.flight.control.FlightControllerState;
import ace.flight.control.FlightControllerStore;
import ace.flight.navigation.NavigationControllerKind;
import ace.flight.navigation.NavigationControllerNode;
import ace.flight.physics.AllocationResult;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.swashplate.FlightComputers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/**
 * The flight control computer of the mod Create: Flight Control. It takes the rotor heads for thrusters (the mixin
 * {@code RotorHeadMixin} makes them some), and {@code RotorHead} asks it here for what a thruster is not told. Not loaded without that
 * mod.
 */
public final class FlightControlBridge implements FlightComputers {
    /**
     * What a computer keeps of each of its controllers: whether it works, its force, its torque
     */
    private static final int CONTROLLERS = 16;
    private static final int NUMBERS = 7;
    /**
     * A navigation terminal has a craft turn this much faster for every radian it is off its heading [1/s], and takes this for all it may
     */
    private static final double TERMINAL_GAIN = 1.5;
    private static final int THROTTLE = 15;
    /**
     * A force this little to a side, for its strength, does not steer the craft there
     */
    private static final double ASIDE = 0.02;
    /**
     * (Not before it is needed: it may not fit the mod.)
     */
    private @Nullable TerminalRoutes routes;
    private final Map<BlockEntity, Turned> turned = new WeakHashMap<>();
    private boolean changed;

    /**
     * How the craft of a computer was turned: now, and in the last step of the tick before.
     */
    private static final class Turned {
        private long tick = Long.MIN_VALUE / 2;
        private final Quaterniond now = new Quaterniond();
        private final Quaterniond before = new Quaterniond();
    }

    private FlightControlBridge() {
    }

    public static void register() {
        FlightComputers.install(new FlightControlBridge());
    }

    /**
     * @param pos what a thruster is linked to: a computer, or a bearing of the craft that is linked to one
     */
    private static @Nullable BlockEntity owner(final Level level, final BlockPos pos) {
        return level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
    }

    /**
     * What a later version of that mod does not have any more, nobody knows then. That is all: the rotors do without it.
     */
    private <T> @Nullable T known(final Supplier<@Nullable T> what) {
        try {
            return what.get();
        } catch (final LinkageError e) {
            if (!this.changed) {
                this.changed = true;
                AeroSwashplate.LOGGER.error("Create: Flight Control has changed. Its computer may fly crafts with rotors worse than it could", e);
            }
            return null;
        }
    }

    @Override
    public @Nullable Idle idle(final Level level, final BlockPos computer) {
        return this.known(() -> !(owner(level, computer) instanceof final FlightControlComputerBlockEntity block) ? null
                : !block.working ? Idle.OFF : block.mode != 0 ? Idle.DEBUG : block.workDryRun ? Idle.PREVIEW : null);
    }

    @Override
    public @Nullable Turn turn(final Level level, final BlockPos computer) {
        return this.known(() -> this.turnOf(level, computer));
    }

    private @Nullable Turn turnOf(final Level level, final BlockPos computer) {
        if (!(owner(level, computer) instanceof final FlightControlComputerBlockEntity block)) {
            return null;
        }
        final AllocationResult result = block.getLastResult();
        if (result == null) {
            return null;
        }
        final double[] wanted = result.targetTorque();
        final double[] given = result.actualTorque();
        if (wanted == null || given == null || wanted.length < 3 || given.length < 3) {
            return null;
        }
        final Vector3d torque = new Vector3d(wanted[0], wanted[1], wanted[2]);
        final Vector3d missing = torque.sub(given[0], given[1], given[2], new Vector3d());
        final Vector3d rate = this.known(() -> rate(level, computer, block));
        return torque.isFinite() && missing.isFinite() ? new Turn(torque, missing, rate != null && rate.isFinite() ? rate : new Vector3d(),
                this.known(() -> heading(level, computer, block)), leans(level, computer, block)) : null;
    }

    @Override
    public @Nullable Wish wish(final Level level, final BlockPos computer, final Vector3dc up) {
        return this.known(() -> this.wishOf(level, computer, up));
    }

    private @Nullable Wish wishOf(final Level level, final BlockPos computer, final Vector3dc up) {
        if (!(owner(level, computer) instanceof final FlightControlComputerBlockEntity block)) {
            return null;
        }
        final Quaterniond since = this.since(block, level.getGameTime());
        final AllocationResult result = block.getLastResult();
        final double[] wanted = result != null ? result.targetForce() : null;
        final double[] given = result != null ? result.actualForce() : null;
        if (wanted == null || given == null || wanted.length < 3 || given.length < 3) {
            return null;
        }
        final Vector3d force = new Vector3d(wanted[0], wanted[1], wanted[2]);
        boolean course = false;
        // whether nothing but a speed regulator pushes the craft across the ground, and up and down
        boolean aside = true;
        boolean height = block.considerGravity;
        // whether something keeps it so far away from what is beside it
        boolean kept = false;
        int speeds = 0;
        VelocityCouplerBlockEntity coupler = null;
        final Vector3d steers = new Vector3d();
        final List<Keep> keeps = new ArrayList<>();
        NavigationTerminalBlockEntity terminal = null;
        final List<FlightControlComputerBlockEntity.ControllerEntry> controllers = block.getLinkedControllerEntriesSnapshot();
        for (int i = 0; i < Math.min(CONTROLLERS, controllers.size()); i++) {
            final BlockEntity controller = owner(level, computer.offset(controllers.get(i).relativePos()));
            if (controller instanceof final NavigationTerminalBlockEntity found) {
                terminal = found;
                continue;
            }
            if (block.getCtrlDataAt(i * NUMBERS) == 0L) {
                continue;
            }
            final Vector3d gives = new Vector3d(Double.longBitsToDouble(block.getCtrlDataAt(i * NUMBERS + 1)),
                    Double.longBitsToDouble(block.getCtrlDataAt(i * NUMBERS + 2)), Double.longBitsToDouble(block.getCtrlDataAt(i * NUMBERS + 3)));
            if (controller instanceof final VelocityCouplerBlockEntity found) {
                speeds++;
                coupler = found;
                steers.set(gives);
                course |= !found.vxDisableSignalHigh || !found.vzDisableSignalHigh;
                height &= !found.vyDisableSignalHigh;
                continue;
            }
            final Keep keep = this.known(() -> keep(controller, gives, up));
            if (keep != null) {
                keeps.add(keep);
                force.sub(gives);
                final double upright = keep.way().dot(up);
                height &= !(Math.abs(upright) > ASIDE);
                kept |= Math.sqrt(1.0 - upright * upright) > ASIDE;
            } else if (kind(controller) == NavigationControllerKind.ALTITUDE_HOLD) {
                height = false;
            } else if (gives.lengthSquared() > 0.0) {
                // neither along the mast nor against gravity
                final double least = ASIDE * gives.length();
                course |= Math.hypot(gives.x, gives.z) > least && new Vector3d(gives).fma(-gives.dot(up), up).length() > least;
                aside = false;
                height = false;
            }
        }
        course |= kept;
        Steering steering = null;
        if (speeds == 1) {
            force.sub(steers);
            // it flies along the axes of the craft. One that leans forwards to go there would go down, too: a pilot means the way the
            // craft points, on the level
            final Quaterniond upright = new Quaterniond().rotationTo(new Vector3d(0.0, 1.0, 0.0), up);
            Vector3dc free = null;
            if (coupler.vxDisableSignalHigh || coupler.vzDisableSignalHigh) {
                free = aside && !kept && !(coupler.vxDisableSignalHigh && coupler.vzDisableSignalHigh)
                        ? upright.transform(coupler.vxDisableSignalHigh ? new Vector3d(1.0, 0.0, 0.0) : new Vector3d(0.0, 0.0, 1.0)) : null;
                aside = false;
            }
            if (coupler.lastNavigationTargetActive) {
                // A terminal finds out once per tick where to, along the axes the craft has in the last step of it. One that flies fast and
                // leans over would be told to climb or to sink a little by the time that arrives.
                final Vector3d told = new Vector3d(coupler.lastEffectiveTargetVx, coupler.lastEffectiveTargetVy, coupler.lastEffectiveTargetVz);
                final Way way = terminal != null ? this.way(terminal, coupler, up, level.getGameTime(), turning(level, computer, block)) : null;
                final Vector3d speed = way != null && way.speed() != null && Sable.HELPER.getContaining(block) instanceof final ServerSubLevel craft
                        ? craft.logicalPose().transformNormalInverse(new Vector3d(way.speed())) : since.transform(new Vector3d(told));
                steers.add(asks(coupler, speed, told));
                steering = new Steering(speed, steers, aside, height, free, way);
            } else {
                final Vector3d speed = speed(coupler);
                final Vector3d has = upright.transformInverse(new Vector3d(coupler.lastBodyVx, coupler.lastBodyVy, coupler.lastBodyVz));
                steering = new Steering(upright.transform(new Vector3d(speed)), upright.transform(asks(coupler, speed, has)), aside, height, free, null);
            }
        }
        final Vector3d thrust = new Vector3d();
        for (final double[] one : result.thrusterForces()) {
            thrust.add(one[0], one[1], one[2]);
        }
        final Wish wish = new Wish(force, new Vector3d(given[0], given[1], given[2]), thrust, block.considerGravity, course, steering, keeps);
        return wish.force().isFinite() && wish.given().isFinite() && thrust.isFinite() && (steering == null || steering.speed().isFinite() && steering.force().isFinite()) ? wish : null;
    }

    /**
     * @return the turn from the axes the craft had in the last step of the tick before to those it has now
     */
    private Quaterniond since(final BlockEntity computer, final long gameTime) {
        final Quaterniond now = Sable.HELPER.getContaining(computer) instanceof final ServerSubLevel craft
                ? new Quaterniond(craft.logicalPose().orientation()) : new Quaterniond();
        final Turned turned = this.turned.computeIfAbsent(computer, key -> new Turned());
        if (gameTime != turned.tick) {
            turned.before.set(gameTime == turned.tick + 1 ? turned.now : now);
            turned.tick = gameTime;
        }
        turned.now.set(now);
        return now.conjugate().mul(turned.before);
    }

    /**
     * @return what a speed regulator asks for because a craft does not have the speed it should have, along the axes of that [pN]
     */
    private static Vector3d asks(final VelocityCouplerBlockEntity coupler, final Vector3dc speed, final Vector3dc has) {
        return speed.sub(has, new Vector3d()).mul(coupler.vxDisableSignalHigh ? 0.0 : coupler.kpX, coupler.vyDisableSignalHigh ? 0.0 : coupler.kpY,
                coupler.vzDisableSignalHigh ? 0.0 : coupler.kpZ).mul(coupler.lastKnownMass);
    }

    /**
     * @param force what the controller has the computer push the craft with, in its frame [pN]
     * @param up    against gravity, in its frame
     * @return null if it does not keep the craft in a place, or does not say how far off that is
     */
    private static @Nullable Keep keep(@Nullable final BlockEntity controller, final Vector3dc force, final Vector3dc up) {
        if (controller == null || !(Sable.HELPER.getContaining(controller) instanceof final ServerSubLevel craft)) {
            return null;
        }
        final double mass = craft.getMassTracker().getMass();
        Keep keep = null;
        if (controller instanceof final AltitudeHoldBlockEntity altitude && altitude.kp > 0.0 && altitude.kd >= 0.0) {
            final FlightControllerState state = FlightControllerStore.get(controller);
            // One that only keeps the craft from getting too low never pulls it down, and that is as it should be: the way is not known by
            // its force then.
            final double left = state.altitudeMinimumMode ? Math.max(0.0, state.targetAltitude - craft.logicalPose().position().y()) : Double.NaN;
            keep = new Keep(new Vector3d(up), force.dot(up) / mass, left, altitude.kp, altitude.kd);
        } else if (controller instanceof final DistanceCouplerBlockEntity distance && distance.kp > 0.0 && distance.kd >= 0.0) {
            // to the nearer end of its range, or of the gap in it: closer to what its sensor sees if that is too far away
            final double is = distance.lastDistance;
            final double toLower = is - distance.lowerDistance;
            final double toUpper = is - distance.upperDistance;
            final double left = distance.invertedRange ? Math.abs(toLower) <= Math.abs(toUpper) ? toLower : toUpper : toLower < 0.0 ? toLower : toUpper;
            final double asks = distance.kp * left + distance.kd * distance.lastDistanceRate;
            if (force.lengthSquared() > 0.0 && asks != 0.0) {
                // One that leans to get there has a sensor that looks down, or up: it is not meant to go there
                final Vector3d ray = new Vector3d(force).normalize(Math.signum(asks));
                keep = new Keep(new Quaterniond().rotationTo(new Vector3d(0.0, 1.0, 0.0), up).transform(ray), Math.signum(asks) * force.length() / mass, left,
                        distance.kp, distance.kd);
            }
        }
        return keep != null && keep.way().isFinite() && Double.isFinite(keep.asked()) ? keep : null;
    }

    /**
     * @return how fast the craft is to turn, by signals on its regulator or on its flight terminal, or by its navigation terminal, in its frame
     * [rad/s]. Against something that holds an angle they only pull: how fast it turns then is another matter.
     */
    private static Vector3d rate(final Level level, final BlockPos computer, final FlightControlComputerBlockEntity block) {
        final Vector3d rate = new Vector3d();
        boolean across = true;
        boolean about = true;
        final List<FlightControlComputerBlockEntity.ControllerEntry> controllers = block.getLinkedControllerEntriesSnapshot();
        for (int i = 0; i < Math.min(CONTROLLERS, controllers.size()); i++) {
            if (block.getCtrlDataAt(i * NUMBERS) == 0L) {
                continue;
            }
            final BlockEntity controller = owner(level, computer.offset(controllers.get(i).relativePos()));
            if (controller instanceof final AngularVelocityCouplerBlockEntity coupler) {
                if (coupler.lastNavigationTargetActive) {
                    // (how it leans on its way is not a matter of the terminal)
                    rate.add(0.0, coupler.lastEffectiveTargetWy, 0.0);
                } else {
                    rate.add(coupler.wxDisableSignalHigh ? 0.0 : (coupler.maxWxPos * coupler.wxSignalPos - coupler.maxWxNeg * coupler.wxSignalNeg) / 15.0,
                            coupler.wyDisableSignalHigh ? 0.0 : (coupler.maxWyPos * coupler.wySignalPos - coupler.maxWyNeg * coupler.wySignalNeg) / 15.0,
                            coupler.wzDisableSignalHigh ? 0.0 : (coupler.maxWzPos * coupler.wzSignalPos - coupler.maxWzNeg * coupler.wzSignalNeg) / 15.0);
                }
            } else if (controller instanceof final MouseFlightControllerBlockEntity terminal) {
                final Vector3d roll = forward(terminal.bodyForwardFacing);
                final Vector3d pitch = roll.cross(0.0, 1.0, 0.0, new Vector3d());
                rate.fma(terminal.redstoneMaxPitchVelocity * (terminal.pitchUpSignal - terminal.pitchDownSignal) / 15.0, pitch)
                        .fma(terminal.redstoneMaxRollVelocity * (terminal.rollRightSignal - terminal.rollLeftSignal) / 15.0, roll)
                        .add(0.0, terminal.redstoneMaxYawVelocity * (terminal.yawLeftSignal - terminal.yawRightSignal) / 15.0, 0.0);
            } else if (kind(controller) == NavigationControllerKind.ATTITUDE_HOLD) {
                across = false;
                about &= controller instanceof final AttitudeHoldBlockEntity attitude && attitude.mode == AttitudeHoldMode.LEVEL_NO_YAW;
            }
        }
        return rate.mul(across ? 1.0 : 0.0, about ? 1.0 : 0.0, across ? 1.0 : 0.0);
    }

    /**
     * A stabilizer asks for a torque that turns the craft faster the further it is off its heading, and slower the faster it turns. A navigation
     * terminal has the regulator turn it, faster the further it is off, but no faster than it may.
     *
     * @return the heading something holds, null if nothing does
     */
    private static @Nullable Heading heading(final Level level, final BlockPos computer, final FlightControlComputerBlockEntity block) {
        if (!(Sable.HELPER.getContaining(level, computer) instanceof final ServerSubLevel craft)) {
            return null;
        }
        final RigidBodyHandle handle = RigidBodyHandle.of(craft);
        Heading heading = null;
        final List<FlightControlComputerBlockEntity.ControllerEntry> controllers = block.getLinkedControllerEntriesSnapshot();
        for (int i = 0; i < Math.min(CONTROLLERS, controllers.size()); i++) {
            if (block.getCtrlDataAt(i * NUMBERS) == 0L) {
                continue;
            }
            final BlockEntity controller = owner(level, computer.offset(controllers.get(i).relativePos()));
            final Heading found;
            if (controller instanceof final AttitudeHoldBlockEntity attitude && attitude.mode != AttitudeHoldMode.LEVEL_NO_YAW && attitude.kp > 0.0 && handle != null) {
                final Vector3d turns = new Vector3d(Double.longBitsToDouble(block.getCtrlDataAt(i * NUMBERS + 4)),
                        Double.longBitsToDouble(block.getCtrlDataAt(i * NUMBERS + 5)), Double.longBitsToDouble(block.getCtrlDataAt(i * NUMBERS + 6)));
                craft.getMassTracker().getInverseInertiaTensor().transform(turns);
                found = new Heading((turns.y + attitude.kd * craft.logicalPose().transformNormalInverse(handle.getAngularVelocity(new Vector3d())).y) / attitude.kp, false);
            } else if (controller instanceof final AngularVelocityCouplerBlockEntity coupler && coupler.lastNavigationTargetActive) {
                final double rate = coupler.lastEffectiveTargetWy;
                // (the throttle has so many steps: it is a number of them, or less than that)
                final double steps = THROTTLE * Math.abs(rate) / (rate > 0.0 ? coupler.maxWyPos : coupler.maxWyNeg);
                found = new Heading(rate / TERMINAL_GAIN, steps > 0.5 && Math.abs(steps - Math.rint(steps)) < 1.0e-6);
            } else {
                continue;
            }
            if (heading != null) {
                // (two of them: each wants its own)
                return null;
            }
            heading = found;
        }
        return heading != null && Double.isFinite(heading.left()) ? heading : null;
    }

    static Vector3d forward(@Nullable final BodyForwardFacing facing) {
        final Direction direction = facing != null ? facing.direction() : Direction.NORTH;
        return new Vector3d(direction.getStepX(), direction.getStepY(), direction.getStepZ());
    }

    /**
     * @return where a terminal has its craft fly, null if that is no point
     */
    private @Nullable Way way(final NavigationTerminalBlockEntity terminal, final VelocityCouplerBlockEntity coupler, final Vector3dc up, final long gameTime,
                              final double turning) {
        return this.known(() -> {
            if (this.routes == null) {
                this.routes = new TerminalRoutes();
            }
            return this.routes.way(terminal, coupler, up, gameTime, turning);
        });
    }

    /**
     * @return how fast the computer turns the craft about its mast at most [rad/s], 0 if nothing says so
     */
    private static double turning(final Level level, final BlockPos computer, final FlightControlComputerBlockEntity block) {
        final List<FlightControlComputerBlockEntity.ControllerEntry> controllers = block.getLinkedControllerEntriesSnapshot();
        for (int i = 0; i < Math.min(CONTROLLERS, controllers.size()); i++) {
            if (block.getCtrlDataAt(i * NUMBERS) == 0L) {
                continue;
            }
            final BlockEntity controller = owner(level, computer.offset(controllers.get(i).relativePos()));
            if (controller instanceof final AngularVelocityCouplerBlockEntity coupler) {
                return Math.min(coupler.maxWyPos, coupler.maxWyNeg);
            } else if (controller instanceof final MouseFlightControllerBlockEntity terminal) {
                return terminal.maxYawVelocity;
            }
        }
        return 0.0;
    }

    private static boolean leans(final Level level, final BlockPos computer, final FlightControlComputerBlockEntity block) {
        final List<FlightControlComputerBlockEntity.ControllerEntry> controllers = block.getLinkedControllerEntriesSnapshot();
        for (int i = 0; i < Math.min(CONTROLLERS, controllers.size()); i++) {
            if (block.getCtrlDataAt(i * NUMBERS) == 0L) {
                continue;
            }
            final BlockEntity controller = owner(level, computer.offset(controllers.get(i).relativePos()));
            // (one that only stops the craft from turning does not mind)
            if (controller instanceof final MouseFlightControllerBlockEntity terminal ? terminal.mouseControlEnabled
                    || terminal.pitchUpSignal != terminal.pitchDownSignal || terminal.rollLeftSignal != terminal.rollRightSignal
                    : controller instanceof final AngularVelocityCouplerBlockEntity coupler ? coupler.wxSignalPos != coupler.wxSignalNeg
                    || coupler.wzSignalPos != coupler.wzSignalNeg : kind(controller) == NavigationControllerKind.ATTITUDE_HOLD) {
                return true;
            }
        }
        return false;
    }

    private static NavigationControllerKind kind(@Nullable final BlockEntity controller) {
        return controller instanceof final NavigationControllerNode node ? node.navigationControllerKind() : NavigationControllerKind.UNKNOWN;
    }

    /**
     * @return the speed a coupler holds for its redstone signals, along the axes of the craft [m/s]
     */
    private static Vector3d speed(final VelocityCouplerBlockEntity coupler) {
        return new Vector3d(coupler.maxVxPos * coupler.vxSignalPos - coupler.maxVxNeg * coupler.vxSignalNeg,
                coupler.maxVyPos * coupler.vySignalPos - coupler.maxVyNeg * coupler.vySignalNeg,
                coupler.maxVzPos * coupler.vzSignalPos - coupler.maxVzNeg * coupler.vzSignalNeg).div(15.0);
    }

    @Override
    public int numberOf(final Level level, final BlockPos computer, final BlockPos ring) {
        final Integer number = this.known(() -> owner(level, computer) instanceof final FlightControlComputerBlockEntity block ? block.getThrusterIndex(ring) : 0);
        return number != null ? Math.max(0, number) : 0;
    }

    @Override
    public boolean knows(final Level level, final BlockPos computer, final BlockPos ring) {
        return !level.isLoaded(computer) || !Boolean.FALSE.equals(this.known(() -> {
            final BlockEntity owner = level.getBlockEntity(computer);
            return owner instanceof final FlightControlComputerBlockEntity block && block.getThrusterIndex(ring) > 0
                    || owner instanceof final IFCCSwivelMount mount && mount.hasFCCMountedThruster(ring);
        }));
    }

    @Override
    public void forget(final Level level, final BlockPos computer, final BlockPos ring) {
        this.known(() -> {
            final BlockEntity owner = owner(level, computer);
            if (owner instanceof final FlightControlComputerBlockEntity block) {
                block.removeThrusterAt(ring);
            } else if (owner instanceof final IFCCSwivelMount mount) {
                mount.removeFCCMountedThruster(ring);
            }
            return null;
        });
    }
}
