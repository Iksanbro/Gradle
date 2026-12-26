package io.github.iksanbro.aeroswashplate.content.rotor;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import io.github.iksanbro.aeroswashplate.content.swashplate.FlightComputers;
import net.minecraft.core.BlockPos;
import org.joml.Matrix3dc;
import org.joml.Vector2d;
import org.joml.Vector2dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Flies a craft with rotors for a flight computer that wants it to go somewhere.
 * <p>
 * Such a computer thinks of thrusters: it asks for a force to a side, and for a level craft at the same time. A craft that is carried by
 * its rotors cannot do both, it has to lean to be pushed anywhere. Left to the computer it would get a little of each and go nowhere.
 * So as long as something of the computer steers the craft to a side ({@link FlightComputers.Wish#course}) this takes where the computer
 * wants it, finds the way there for a craft that has to lean first ({@link CourseGuide}), leans it for that ({@link CourseHold}) and lets
 * the lift carry it. About its mast the craft turns as the computer says.
 * <p>
 * The craft is leaned by its rotors alone: a helicopter by the disks ({@link AngleHold} gives the tilt rings their pitch), a craft with
 * several rotors by lifting more on one side ({@link ThrustMix}).
 * <p>
 * The link of the first of the heads that lift the craft has it.
 */
public final class CoursePilot {
    /**
     * The computer may stop wanting a course for this long, between two routes [ticks]
     */
    private static final long KEEPS = 10;
    private static final long FRESH = 2;
    /**
     * With less than this part of its weight on its rotors, and at rest for so long [s], a craft stands on something
     */
    private static final double CARRIED = 0.97;
    private static final double RESTS = 0.25;
    /**
     * Close to the ground it rises before it leans, up to that fast [m/s] and that soon [1/s]: if it has to lean by this much more than it can there
     * [rad]
     */
    private static final double RISES = 1.5;
    private static final double EAGER = 1.5;
    private static final double TOO_LOW = Math.toRadians(2.0);
    /**
     * Rotors that turn a craft slower than this by lifting more on one side leave it to their disks [rad/s^2]. This much of what they can turn it
     * with is used, and they count as lifting at least this part of its weight.
     */
    private static final double LEAST_TURN = 0.8;
    private static final double TURN_SHARE = 0.8;
    private static final double LIFTED = 0.5;
    /**
     * Rotors no further from the middle of the craft than this do not turn it about the mast by leaning [m]
     */
    private static final double LEAST_LEVER = 1.0;

    /**
     * What a rotor head has to do for it.
     *
     * @param turn  the cyclic pitch for its tilt ring, as the turn it makes, in the frame of the craft [rad]
     * @param round whether the heads of the craft lean to turn it about the mast
     */
    record Order(Vector3dc turn, boolean round) {
    }

    private final CourseGuide guide = new CourseGuide();
    private final CourseGuide.Aim aim = new CourseGuide.Aim();
    private final CourseHold course = new CourseHold();
    private final CourseHold.Craft state = new CourseHold.Craft();
    /**
     * What leans the craft: the disks, and lifting more on one side
     */
    private final AngleHold disks = new AngleHold(AngleHold.HURRY);
    private final AngleHold lifts = new AngleHold(AngleHold.HURRY);
    private final AngleHold.Craft leaned = new AngleHold.Craft();
    private final AngleHold.Craft lifted = new AngleHold.Craft();
    private final RotorSum rotors = new RotorSum();
    /**
     * How fast lifting more on one side can turn the craft in the end [rad/s]
     */
    private double fastest;
    private long wanted = Long.MIN_VALUE / 2;
    private long last = Long.MIN_VALUE / 2;
    private double rested;
    private boolean flies;
    private final Underside underside = new Underside();

    private void reset() {
        this.guide.reset();
        this.course.reset();
        this.disks.reset();
        this.lifts.reset();
        this.rotors.forget();
        this.rested = 0.0;
        this.flies = false;
    }

    /**
     * All crafts of a level, once per physics step, when the heads know what their computers ask for.
     *
     * @param heads    the rotor heads with a computer
     * @param bearings all rotors
     */
    static void flyAll(final List<RotorHead> heads, final List<RotorBlockEntity> bearings, final long gameTime, final double timeStep) {
        final FlightComputers computers = FlightComputers.get();
        if (computers == null) {
            return;
        }
        final List<RotorHead> left = new ArrayList<>(heads);
        left.removeIf(head -> !head.follows() || head.computerOnCraft() == null);
        while (!left.isEmpty()) {
            final RotorHead first = left.getFirst();
            final BlockPos computer = first.computerOnCraft();
            final List<RotorHead> linked = new ArrayList<>(left);
            linked.removeIf(head -> head.craft() != first.craft() || !computer.equals(head.computerOnCraft()));
            left.removeIf(head -> head.craft() == first.craft());
            final List<RotorHead> lifting = new ArrayList<>(linked);
            lifting.removeIf(head -> !(head.lifts() > 0.0));
            if (!lifting.isEmpty()) {
                lifting.sort(Comparator.comparing(RotorHead::position));
                lifting.getFirst().link().pilot().fly(computers, linked, lifting, bearings, gameTime, timeStep);
            }
        }
    }

    /**
     * @param linked  the heads of the craft with this computer
     * @param lifting those of them that lift it
     */
    private void fly(final FlightComputers computers, final List<RotorHead> linked, final List<RotorHead> lifting, final List<RotorBlockEntity> bearings,
                     final long gameTime, final double timeStep) {
        final ServerSubLevel craft = lifting.getFirst().craft();
        final RigidBodyHandle handle = RigidBodyHandle.of(craft);
        final Pose3d pose = craft.logicalPose();
        final Vector3d up = DimensionPhysicsData.getGravity(craft.getLevel(), pose.position()).negate(new Vector3d());
        final double pull = up.length();
        if (handle == null || !(pull > 1.0e-6)) {
            return;
        }
        up.div(pull);
        final FlightComputers.Wish wish = computers.wish(craft.getLevel(), lifting.getFirst().computerOnCraft(), pose.transformNormalInverse(new Vector3d(up)));
        if (wish == null) {
            return;
        }
        if (wish.course()) {
            this.wanted = gameTime;
        }
        if (gameTime - this.wanted > KEEPS) {
            return;
        }
        if (gameTime - this.last > FRESH) {
            this.reset();
        }
        this.last = gameTime;

        // the heads that can lift more on one side, and what leans the craft
        final List<RotorHead> free = new ArrayList<>(lifting);
        free.removeIf(RotorHead::isPlayers);
        final ThrustMix mix = mix(free);
        if (!this.sum(lifting, craft, pose, timeStep)) {
            this.reset();
            return;
        }
        final double heavy = LIFTED * craft.getMassTracker().getMass() * pull;
        final List<Vector2d> axes = this.axesOf(mix, Math.max(heavy, this.course.thrust() - held(lifting)));
        final double authority = axes.isEmpty() ? this.leaned.authority()
                : axes.size() == 2 ? this.lifted.authority() : Math.min(this.leaned.authority(), this.lifted.authority());

        // What pushes the craft besides the rotors that lift it: its weight, the air, other thrusters. The computer knows about that, but not
        // about the weight of the hubs, and about rotors that are not linked to it. What is left of what it wants is for the rotors.
        this.state.others.set(wish.given());
        linked.forEach(head -> this.state.others.sub(head.link().force()));
        pose.transformNormal(this.state.others);
        final double hubs = this.sumForces(lifting, craft, bearings);
        this.state.others.fma(-hubs * pull, up);
        this.state.mass = craft.getMassTracker().getMass() + hubs;
        this.state.weight = this.state.mass * pull;
        final Vector3d speed = speed(craft, handle, up, pull, timeStep);
        this.state.speed.set(speed);
        final Vector3d needed = pose.transformNormal(new Vector3d(wish.force())).sub(this.state.others);
        final double lifted = Math.min(this.lifts.fastest(), this.fastest);
        final double turns = axes.isEmpty() ? this.disks.fastest() : axes.size() == 2 ? lifted : Math.min(this.disks.fastest(), lifted);
        needed.add(this.steer(wish.steering(), pose, speed, up, authority, turns, pull, this.state.mass));

        final Vector3d turning = pose.transformNormalInverse(handle.getAngularVelocity(new Vector3d()));
        final boolean rests = this.state.lift.dot(up) < CARRIED * this.state.weight && speed.length() < 0.2 && turning.length() < 0.1;
        this.rested = rests ? this.rested + timeStep : 0.0;
        this.flies = !rests || this.flies && this.rested < RESTS;

        this.state.attitude.set(pose.orientation());
        this.state.up.set(up);
        this.state.flies = this.flies;
        this.state.most = 0.0;
        this.state.mostLean = CourseHold.MOST_LEAN;
        for (final RotorHead head : lifting) {
            this.state.most += head.lifts();
            this.state.mostLean = Math.min(this.state.mostLean, head.mostLean());
        }
        this.clear(craft, pose, speed, up, needed, gameTime);
        this.course.step(this.state, needed, timeStep);

        if (!this.lean(lifting, free, mix, axes, turning, timeStep)) {
            // nothing it could lean the craft with: the computer has to do with a level one
            this.reset();
        }
    }

    /**
     * Close to the ground no edge of the hull may hit it: the craft leans no further than it has room for, and rises to have more.
     *
     * @param needed what the rotors should push it with: more up if it is too low for where it is to go
     */
    private void clear(final ServerSubLevel craft, final Pose3d pose, final Vector3dc speed, final Vector3dc up, final Vector3d needed, final long gameTime) {
        final double vertical = needed.dot(up);
        final Vector3d side = new Vector3d(needed).fma(-vertical, up);
        final double aside = side.length();
        if (!(aside > 1.0e-9)) {
            return;
        }
        this.underside.look(craft, CourseHold.MOST_LEAN, gameTime);
        final Vector3d there = pose.transformNormalInverse(side.div(aside));
        there.y = 0.0;
        if (!(there.length() > 0.1)) {
            return;
        }
        final double leans = -Math.asin(Math.max(-1.0, Math.min(1.0, pose.transformNormal(new Vector3d(there.normalize())).dot(up))));
        final double most = Math.max(0.0, leans + this.underside.free(there));
        this.state.mostLean = Math.min(this.state.mostLean, most);
        final double lacks = (Math.atan2(aside, vertical) - most) / TOO_LOW;
        if (lacks > 0.0) {
            final double rises = -this.state.others.dot(up) + EAGER * this.state.mass * (RISES * Math.min(1.0, 0.5 * Math.max(0.0, lacks - 1.0)) - speed.dot(up));
            needed.fma(Math.min(1.0, lacks) * Math.max(0.0, rises - vertical), up);
        }
    }

    /**
     * @return how fast the craft moves [m/s]. That is not quite what the engine says: it divides its steps into smaller ones, and gravity pulls
     * the craft down in each of them, after what holds it against that has pushed it up all at once. A craft that hangs still seems to sink.
     */
    private static Vector3d speed(final ServerSubLevel craft, final RigidBodyHandle handle, final Vector3dc up, final double gravity, final double timeStep) {
        final int steps = Math.max(1, SubLevelPhysicsSystem.get(craft.getLevel()).getConfig().solverIterations);
        return handle.getLinearVelocity(new Vector3d()).fma(0.5 * (steps - 1) / steps * gravity * timeStep, up);
    }

    /**
     * What the rotors do when the craft leans.
     *
     * @return false if they do not work
     */
    private boolean sum(final List<RotorHead> lifting, final ServerSubLevel craft, final Pose3d pose, final double timeStep) {
        this.rotors.begin();
        this.leaned.most = AngleHold.MAX_PITCH;
        for (final RotorHead head : lifting) {
            final double cyclic = head.mostCyclic();
            if (cyclic > 0.0) {
                this.leaned.most = Math.min(this.leaned.most, cyclic);
            }
            head.addTo(this.rotors, pose, cyclic > 0.0);
        }
        if (!this.rotors.end(this.leaned, pose, timeStep)) {
            return false;
        }
        final Matrix3dc inertia = craft.getMassTracker().getInertiaTensor();
        this.leaned.inertiaX = inertia.m00();
        this.leaned.inertiaY = inertia.m22();
        this.leaned.inertiaXY = inertia.m20();
        return true;
    }

    /**
     * @param thrust what the rotors that can lift more on one side lift together [pN]
     * @return the axes across the craft it is turned about by that
     */
    private List<Vector2d> axesOf(final ThrustMix mix, final double thrust) {
        final List<Vector2d> axes = new ArrayList<>(2);
        final AngleHold.Craft craft = this.leaned;
        double weakest = Double.POSITIVE_INFINITY;
        this.fastest = Double.POSITIVE_INFINITY;
        for (int k = 0; k < 2; k++) {
            final Vector2d axis = new Vector2d(mix.axisX(k), mix.axisZ(k));
            final double inertia = craft.inertiaX * axis.x * axis.x + 2.0 * craft.inertiaXY * axis.x * axis.y + craft.inertiaY * axis.y * axis.y;
            final double most = TURN_SHARE * mix.most(k, thrust);
            if (most > LEAST_TURN * inertia) {
                axes.add(axis);
                weakest = Math.min(weakest, most);
                // a rotor on its way up lifts less with all its pitch, and the disks stay behind and pull the craft back
                final double damping = craft.dampingX * axis.x * axis.x + 2.0 * craft.dampingXY * axis.x * axis.y + craft.dampingY * axis.y * axis.y;
                this.fastest = Math.min(this.fastest, most / Math.max(1.0e-6, damping + Math.abs(craft.diskMoment) * craft.diskTime));
            }
        }
        if (!axes.isEmpty()) {
            this.lifted.set(craft);
            // (the disks stay behind the craft all the same)
            this.lifted.flapping = 0.0;
            this.lifted.most = AngleHold.MAX_PITCH;
            this.lifted.liftMoment = weakest / AngleHold.MAX_PITCH;
            // what a rotor is to lift it lifts on its way up and down, too
            this.lifted.dampingX = this.lifted.dampingY = this.rotors.bladeDamping();
            this.lifted.dampingXY = 0.0;
        }
        return axes;
    }

    /**
     * @return what the heads lift that a player holds [pN]
     */
    private static double held(final List<RotorHead> lifting) {
        double lift = 0.0;
        for (final RotorHead head : lifting) {
            lift += head.isPlayers() ? head.lifts() : 0.0;
        }
        return lift;
    }

    /**
     * Adds up the lift and the drag of the rotors that lift the craft, and what the others do.
     *
     * @return mass of all their hubs [kpg]
     */
    private double sumForces(final List<RotorHead> lifting, final ServerSubLevel craft, final List<RotorBlockEntity> bearings) {
        this.state.lift.zero();
        this.state.drag.zero();
        double hubs = 0.0;
        final RotorBlockEntity.ControlSample sample = new RotorBlockEntity.ControlSample();
        for (final RotorBlockEntity bearing : bearings) {
            if (bearing.isRemoved() || Sable.HELPER.getContaining(bearing) != craft) {
                continue;
            }
            if (bearing.getRotor() instanceof final ServerSubLevel hub) {
                hubs += hub.getMassTracker().getMass();
            }
            if (bearing.sampleControl(sample)) {
                if (lifting.stream().anyMatch(head -> head.has(bearing))) {
                    // the lift leans with the disk
                    final Vector3d lift = new Vector3d(sample.axis).mul(sample.thrust);
                    final double leans = sample.diskTilt.length();
                    if (leans > 1.0e-9) {
                        lift.rotateAxis(leans, sample.diskTilt.x / leans, sample.diskTilt.y / leans, sample.diskTilt.z / leans);
                    }
                    this.state.lift.add(lift);
                    this.state.drag.add(sample.force).sub(lift);
                } else {
                    this.state.others.add(sample.force);
                }
            }
        }
        return hubs;
    }

    /**
     * @param steering what a speed regulator of the computer wants, null without one
     * @return the force that gives the craft the speed it should have, world space
     */
    private Vector3d steer(final FlightComputers.Steering steering, final Pose3d pose, final Vector3dc speed, final Vector3dc up, final double authority,
                           final double turns, final double gravity, final double mass) {
        if (steering == null) {
            this.guide.reset();
            return new Vector3d();
        }
        pose.transformNormal(this.aim.speed.set(steering.speed()));
        pose.transformNormal(this.aim.force.set(steering.force()));
        this.aim.aside = steering.aside();
        this.aim.height = steering.height();
        final FlightComputers.Way way = steering.way();
        this.aim.known = way != null;
        if (way != null) {
            this.aim.goal.set(way.goal());
            this.aim.moves.set(way.moves());
            this.aim.behind = way.behind();
            this.aim.passes = way.passes();
            this.aim.turns = way.next() != null;
            if (way.next() != null) {
                this.aim.next.set(way.next());
            }
            this.aim.round = way.round() != null;
            if (way.round() != null) {
                this.aim.axis.set(way.round().axis());
                this.aim.radius = way.round().radius();
                this.aim.pace = way.round().speed();
            }
        }
        return this.guide.steer(this.aim, pose.position(), speed, up, authority, turns, gravity, mass);
    }

    /**
     * Gives the heads what leans the craft as it should, and lifts it.
     *
     * @param free    the heads that can lift more on one side
     * @param axes    the axes that turns the craft about
     * @param turning how the craft turns, in its frame [rad/s]
     * @return false if the rotors cannot
     */
    private boolean lean(final List<RotorHead> lifting, final List<RotorHead> free, final ThrustMix mix, final List<Vector2d> axes, final Vector3dc turning,
                         final double timeStep) {
        final Vector2d rate = new Vector2d(turning.x(), turning.z());
        final Vector2d moment = new Vector2d();
        if (axes.isEmpty()) {
            this.lifts.reset();
        } else {
            moment.set(about(axes, this.lifts.step(this.lifted, about(axes, this.course.turn()), about(axes, rate), new Vector2d(), about(axes, this.rotors.diskTilt()),
                    !this.flies, timeStep))).mul(this.lifted.liftMoment);
        }
        final Vector2d pitch = new Vector2d();
        if (axes.size() < 2) {
            pitch.set(without(axes, this.disks.step(this.leaned, without(axes, this.course.turn()), without(axes, rate), without(axes, this.rotors.diskPitch()),
                    without(axes, this.rotors.diskTilt()), !this.flies, timeStep)));
            if (axes.isEmpty() && !this.disks.isActive()) {
                return false;
            }
        } else {
            this.disks.reset();
        }

        final double thrust = this.course.thrust() - held(lifting);
        final double[] shares = mix.share(Math.max(0.0, thrust), moment.x, moment.y);
        for (int i = 0; i < shares.length; i++) {
            free.get(i).lift(shares[i]);
        }
        command(lifting, pitch);
        return true;
    }

    /**
     * Heads beside the middle of a craft can lean round it, each to its own side, to turn it about the mast. The computer knows that: that part of
     * what it wants of them stays.
     */
    private static void command(final List<RotorHead> lifting, final Vector2dc pitch) {
        double torque = 0.0;
        double levers = 0.0;
        for (final RotorHead head : lifting) {
            final Vector3d from = head.from();
            torque += from.z * head.link().force().x() - from.x * head.link().force().z();
            levers += head.mostCyclic() > 0.0 ? from.x * from.x + from.z * from.z : 0.0;
        }
        final boolean round = lifting.size() > 1 && levers > LEAST_LEVER * LEAST_LEVER;
        for (final RotorHead head : lifting) {
            final Vector3d turn = new Vector3d();
            if (head.mostCyclic() > 0.0) {
                turn.set(pitch.x(), 0.0, pitch.y());
                if (round) {
                    final Vector3d from = head.from();
                    turn.add(head.leanFor(new Vector3d(from.z, 0.0, -from.x).mul(torque / levers)));
                }
            }
            head.obey(new Order(turn, round));
        }
    }

    private static ThrustMix mix(final List<RotorHead> heads) {
        final int count = heads.size();
        final double[] x = new double[count];
        final double[] z = new double[count];
        final double[] lowest = new double[count];
        final double[] highest = new double[count];
        for (int i = 0; i < count; i++) {
            final Vector3d from = heads.get(i).from();
            x[i] = from.x;
            z[i] = from.z;
            lowest[i] = heads.get(i).least();
            highest[i] = heads.get(i).lifts();
        }
        return new ThrustMix(x, z, lowest, highest);
    }

    /**
     * @return the part of a turn that is about some of the axes across the craft
     */
    private static Vector2d about(final List<Vector2d> axes, final Vector2dc turn) {
        final Vector2d part = new Vector2d();
        axes.forEach(axis -> part.fma(axis.dot(turn), axis));
        return part;
    }

    private static Vector2d without(final List<Vector2d> axes, final Vector2dc turn) {
        return new Vector2d(turn).sub(about(axes, turn));
    }
}
