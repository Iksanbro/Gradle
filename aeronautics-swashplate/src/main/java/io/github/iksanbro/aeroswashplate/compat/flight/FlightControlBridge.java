package io.github.iksanbro.aeroswashplate.compat.flight;

import ace.flight.api.IFCCSwivelMount;
import ace.flight.block.AngularVelocityCouplerBlockEntity;
import ace.flight.block.FlightControlComputerBlockEntity;
import ace.flight.block.MouseFlightControllerBlockEntity;
import ace.flight.block.NavigationTerminalBlockEntity;
import ace.flight.block.VelocityCouplerBlockEntity;
import ace.flight.navigation.NavigationControllerKind;
import ace.flight.navigation.NavigationControllerNode;
import ace.flight.physics.AllocationResult;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.swashplate.FlightComputers;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.List;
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
     * A force this little to a side, for its strength, does not steer the craft there
     */
    private static final double ASIDE = 0.02;
    /**
     * (Not before it is needed: it may not fit the mod.)
     */
    private @Nullable TerminalRoutes routes;
    private boolean changed;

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
        return torque.isFinite() && missing.isFinite() ? new Turn(torque, missing, leans(level, computer, block)) : null;
    }

    @Override
    public @Nullable Wish wish(final Level level, final BlockPos computer, final Vector3dc up) {
        return this.known(() -> this.wishOf(level, computer, up));
    }

    private @Nullable Wish wishOf(final Level level, final BlockPos computer, final Vector3dc up) {
        if (!(owner(level, computer) instanceof final FlightControlComputerBlockEntity block)) {
            return null;
        }
        final AllocationResult result = block.getLastResult();
        final double[] wanted = result != null ? result.targetForce() : null;
        final double[] given = result != null ? result.actualForce() : null;
        if (wanted == null || given == null || wanted.length < 3 || given.length < 3) {
            return null;
        }
        final Vector3d force = new Vector3d(wanted[0], wanted[1], wanted[2]);
        boolean course = false;
        boolean aside = true;
        boolean height = true;
        int speeds = 0;
        VelocityCouplerBlockEntity coupler = null;
        final Vector3d steers = new Vector3d();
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
                aside &= !found.vxDisableSignalHigh && !found.vzDisableSignalHigh;
                height &= !found.vyDisableSignalHigh;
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
        Steering steering = null;
        if (speeds == 1) {
            force.sub(steers);
            if (coupler.lastNavigationTargetActive) {
                steering = new Steering(new Vector3d(coupler.lastEffectiveTargetVx, coupler.lastEffectiveTargetVy, coupler.lastEffectiveTargetVz), steers,
                        aside, height, terminal != null ? this.way(terminal, level.getGameTime(), turning(level, computer, block)) : null);
            } else {
                // it flies along the axes of the craft. One that leans forwards to go there would go down, too: a pilot means the way the
                // craft points, on the level
                final Quaterniond upright = new Quaterniond().rotationTo(new Vector3d(0.0, 1.0, 0.0), up);
                final Vector3d speed = speed(coupler);
                final Vector3d has = upright.transformInverse(new Vector3d(coupler.lastBodyVx, coupler.lastBodyVy, coupler.lastBodyVz));
                final Vector3d asks = speed.sub(has, new Vector3d()).mul(coupler.vxDisableSignalHigh ? 0.0 : coupler.kpX,
                        coupler.vyDisableSignalHigh ? 0.0 : coupler.kpY, coupler.vzDisableSignalHigh ? 0.0 : coupler.kpZ).mul(coupler.lastKnownMass);
                steering = new Steering(upright.transform(speed), upright.transform(asks), aside, height, null);
            }
        }
        final Wish wish = new Wish(force, new Vector3d(given[0], given[1], given[2]), course, steering);
        return wish.force().isFinite() && wish.given().isFinite() && (steering == null || steering.speed().isFinite() && steering.force().isFinite()) ? wish : null;
    }

    /**
     * @return where a terminal has its craft fly, null if that is no point
     */
    private @Nullable Way way(final NavigationTerminalBlockEntity terminal, final long gameTime, final double turning) {
        return this.known(() -> {
            if (this.routes == null) {
                this.routes = new TerminalRoutes();
            }
            return this.routes.way(terminal, gameTime, turning);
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
