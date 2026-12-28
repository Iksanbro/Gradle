package io.github.iksanbro.aeroswashplate.content.rotor;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import io.github.iksanbro.aeroswashplate.content.swashplate.FlightComputers;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Vector2d;
import org.joml.Vector2dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Flies a craft with rotors for a flight computer that wants it to go somewhere.
 * <p>
 * Such a computer thinks of thrusters: it asks for a force to a side, and for a level craft at the same time. A craft that is carried by
 * its rotors cannot do both, it has to lean to be pushed anywhere. Left to the computer it would get a little of each and go nowhere.
 * So as long as something of the computer steers the craft to a side ({@link FlightComputers.Wish#course}) this takes where the computer
 * wants it, finds the way there for a craft that has to lean first ({@link CourseGuide}), leans it for that ({@link CourseHold}) and lets
 * the lift carry it. About its mast the craft turns as the computer says. And if the craft may fly as it likes along one way
 * ({@link FlightComputers.Steering#free}), the computer leans it there by itself.
 * <p>
 * Without a course the heads do what the computer tells each of them. Only the height of the craft is looked after then ({@link ClimbLimit},
 * {@link Ceiling}).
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
     * Close to the ground it rises before it leans, up to that fast [m/s] and that soon [1/s]
     */
    private static final double RISES = 1.5;
    private static final double SOON = 3.0;
    /**
     * It touches down with a lean up to this [rad]. But once it has it does not take off again for less than three times that: for the last few
     * decimetres.
     */
    private static final double LANDS = Math.toRadians(1.0);
    private static final double HOPS = 3.0;
    /**
     * No faster than this it touches down, whatever the computer says [m/s]. The rotors are that late with it [s].
     */
    private static final double GENTLY = 0.4;
    private static final double LATE = 0.1;
    /**
     * Rotors that turn a craft slower than this by lifting more on one side leave it to their disks [rad/s^2]. This much of what they can turn it
     * with is used, and they count as lifting at least this part of what they have to carry.
     */
    private static final double LEAST_TURN = 0.8;
    private static final double TURN_SHARE = 0.8;
    private static final double LIFTED = 0.5;
    /**
     * Rotors no further from the middle of the craft than this do not turn it about the mast by leaning [m]
     */
    private static final double LEAST_LEVER = 1.0;
    /**
     * A craft that points up less than this is on its side, or upside down
     */
    private static final double UPRIGHT = 0.3;
    /**
     * What pulls the craft to a place less than this does not [1/s^2], nor [m/s^2]
     */
    private static final double LEAST_SPRING = 1.0e-3;
    /**
     * Other thrusters that push the craft across the ground with more than this, for its weight, can do a lot of what it would have to lean for. That
     * is known for so long [s].
     */
    private static final double HELP = 0.08;
    private static final double HELPED = 10.0;

    /**
     * What a rotor head has to do for it.
     *
     * @param turn  the cyclic pitch for its tilt ring, as the turn it makes, in the frame of the craft [rad]
     * @param round the force to its side with which the computer has it turn the craft about the mast [pN]; null if the heads cannot do that by leaning
     * @param own   the axis across the craft about which the computer leans it by itself, of length one; null if there is none
     */
    record Order(Vector3dc turn, @Nullable Vector3dc round, @Nullable Vector3dc own) {
    }

    private final HeadingRate headingRate = new HeadingRate();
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
    private final Underside underside = new Underside();
    private final Footing footing = new Footing();
    private long looked = Long.MIN_VALUE / 2;
    /**
     * How fast it was in the last step, NaN if that is not known [m/s]
     */
    private final Vector3d was = new Vector3d(Double.NaN);
    /**
     * How fast the craft was as the physics step began, and whether that is known [m/s]
     */
    private final Vector3d began = new Vector3d();
    private boolean begins;
    /**
     * What the heads that lift the craft push it with as the computer sees it, and what its other thrusters do, world space [pN]
     */
    private final Vector3d heads = new Vector3d();
    private final Vector3d thrusters = new Vector3d();
    /**
     * The most they have pushed it across the ground with lately, for its weight
     */
    private double help;
    /**
     * How much higher the air carries the craft [m], and how fast it may fly across the ground for its rotors to carry it [m/s]
     */
    private double room;
    private double headway;

    /**
     * A physics step begins. (Sails of the hull and levitite push the craft before the rotors get to see it: it seems to move because of that.)
     */
    public void begin(final RigidBodyHandle handle) {
        handle.getLinearVelocity(this.began);
        this.begins = true;
    }

    /**
     * @return what the heads of this craft know about the heading it is to have
     */
    HeadingRate headingRate() {
        return this.headingRate;
    }

    private void reset() {
        this.guide.reset();
        this.course.reset();
        this.disks.reset();
        this.lifts.reset();
        this.rotors.forget();
        this.help = 0.0;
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
        final BlockPos computer = lifting.getFirst().computerOnCraft();
        if (gameTime - this.looked > FRESH) {
            this.footing.reset();
            this.was.set(Double.NaN);
        }
        this.looked = gameTime;
        if (gameTime - this.wanted > KEEPS) {
            this.course.reset();
            this.look(wish, linked, lifting, bearings, pose, up, pull, timeStep);
            this.carry(wish, computers.turn(craft.getLevel(), computer), lifting, pose, gameTime, timeStep);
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
        this.look(wish, linked, lifting, bearings, pose, up, pull, timeStep);
        final double carries = this.course.carries(this.state);
        final List<Vector2d> axes = this.axesOf(mix, Math.max(LIFTED * carries, this.course.thrust() - held(lifting)));
        final double authority = axes.isEmpty() ? this.leaned.authority()
                : axes.size() == 2 ? this.lifted.authority() : Math.min(this.leaned.authority(), this.lifted.authority());

        this.help = Math.max(new Vector3d(this.thrusters).fma(-this.thrusters.dot(up), up).length() / this.state.weight, this.help * Math.exp(-timeStep / HELPED));
        final Vector3dc speed = this.state.speed;
        final Vector3d needed = pose.transformNormal(new Vector3d(wish.force())).sub(this.state.others).sub(this.against(up));
        final double lifted = Math.min(this.lifts.fastest(), this.fastest);
        final double turns = axes.isEmpty() ? this.disks.fastest() : axes.size() == 2 ? lifted : Math.min(this.disks.fastest(), lifted);
        // (it leans, and falls, with what it hangs on its rotors with)
        final double hangs = carries / this.state.mass;
        needed.add(this.steer(wish, pose, speed, up, authority, turns, hangs, this.state.mass));
        this.slow(needed);
        needed.fma(this.climb(wish, pose), up);
        needed.fma(this.under(needed.dot(up)) - needed.dot(up), up);
        // where nothing should push the craft it is only leaned
        final List<Vector2d> own = new ArrayList<>(1);
        this.state.free.zero();
        if (wish.steering() != null && wish.steering().free() != null) {
            pose.transformNormal(this.state.free.set(wish.steering().free()));
            final Vector3d way = pose.transformNormalInverse(new Vector3d(this.state.free));
            own.add(new Vector2d(way.z, -way.x).normalize());
            needed.fma(-needed.dot(this.state.free), this.state.free);
        }

        final Vector3d turning = pose.transformNormalInverse(handle.getAngularVelocity(new Vector3d()));
        this.stand(craft, needed.dot(up), gameTime, timeStep);
        needed.fma(this.softly(needed.dot(up)) - needed.dot(up), up);
        this.state.attitude.set(pose.orientation());
        this.state.mostLean = CourseHold.MOST_LEAN;
        this.clear(pose, speed, up, needed);
        this.course.step(this.state, needed, timeStep);

        if (!this.lean(lifting, free, mix, axes, own, own.isEmpty() ? null : computers.turn(craft.getLevel(), computer), turning, timeStep)) {
            // nothing it could lean the craft with: the computer has to do with a level one
            this.reset();
        }
    }

    /**
     * What pushes the craft besides the rotors that lift it: its weight, the air, other thrusters. The computer knows about that, but not about the
     * weight of the hubs, and about rotors that are not linked to it. What is left of what it wants is for the rotors.
     */
    private void look(final FlightComputers.Wish wish, final List<RotorHead> linked, final List<RotorHead> lifting, final List<RotorBlockEntity> bearings,
                      final Pose3d pose, final Vector3dc up, final double pull, final double timeStep) {
        final ServerSubLevel craft = lifting.getFirst().craft();
        final Vector3d linkedOnes = new Vector3d();
        linked.forEach(head -> linkedOnes.add(head.link().force()));
        pose.transformNormal(this.state.others.set(wish.given()).sub(linkedOnes));
        pose.transformNormal(this.thrusters.set(wish.thrust()).sub(linkedOnes));
        this.heads.zero();
        lifting.forEach(head -> this.heads.add(head.link().force()));
        pose.transformNormal(this.heads);
        final double hubs = this.sumForces(lifting, craft, bearings);
        if (wish.weighs()) {
            this.state.others.fma(-hubs * pull, up);
        }
        this.state.mass = craft.getMassTracker().getMass() + hubs;
        this.state.weight = this.state.mass * pull;
        this.state.weighs = wish.weighs();
        this.state.up.set(up);
        this.state.speed.set(this.speed(craft, up, pull, timeStep));
        this.state.most = 0.0;
        double carries = 0.0;
        double blades = 0.0;
        for (final RotorHead head : lifting) {
            this.state.most += head.lifts();
            carries += head.carries();
            blades += head.carries() * head.bladeSpeed();
        }
        this.headway = carries > 0.0 ? Headway.most(blades / carries, carries, this.course.carries(this.state)) : Double.POSITIVE_INFINITY;
        final Vector3dc at = pose.position();
        final double air = DimensionPhysicsData.getAirPressure(craft.getLevel(), at);
        this.room = air > 0.0 && carries > 0.0
                ? Ceiling.room(higher -> DimensionPhysicsData.getAirPressure(craft.getLevel(), new Vector3d(at).fma(higher, up)), Ceiling.SPARE * this.course.carries(this.state) / carries * air)
                : Double.POSITIVE_INFINITY;
    }

    /**
     * Finds out whether the craft stands on something.
     *
     * @param told what the rotors are to push it up with [pN]
     */
    private void stand(final ServerSubLevel craft, final double told, final long gameTime, final double timeStep) {
        final double carries = this.course.carries(this.state);
        this.underside.look(craft, CourseHold.MOST_LEAN, ClimbLimit.stops(-this.state.speed.dot(this.state.up), this.state.most / carries, carries / this.state.mass), gameTime);
        final Vector3d held = new Vector3d(this.state.speed).sub(this.was).mul(this.state.mass / timeStep).sub(this.state.lift).sub(this.state.drag).sub(this.state.others)
                .sub(this.course.pushed());
        this.was.set(this.state.speed);
        this.footing.look(told - this.course.pushed().dot(this.state.up), this.state.lift.dot(this.state.up), carries,
                held.isFinite() ? held.dot(this.state.up) + (this.state.weighs ? 0.0 : this.state.weight) : 0.0, this.underside.touches(), this.state.speed.length(),
                RigidBodyHandle.of(craft).getAngularVelocity(new Vector3d()).length(), timeStep);
        this.state.flies = this.footing.flies();
    }

    /**
     * @param rises how the speed of the craft is to change, upwards [m/s^2]
     * @return what the rotors have to push it up with for that [pN]
     */
    private double lift(final double rises) {
        return this.state.mass * rises + (this.state.weighs ? 0.0 : this.state.weight) - this.state.others.dot(this.state.up);
    }

    /**
     * @param lift what the rotors are to push the craft up with [pN]
     * @return the same, or more: a computer that wants it lower than the ground would have it crash
     */
    private double softly(final double lift) {
        final double gap = this.underside.gap();
        if (!this.state.flies || gap == Double.POSITIVE_INFINITY) {
            return lift;
        }
        final double carries = this.course.carries(this.state);
        final double climbs = this.state.speed.dot(this.state.up);
        return Math.max(lift, this.lift(ClimbLimit.towards(-Math.max(1.0e-6, gap + LATE * climbs), climbs + GENTLY, SOON, this.state.most / carries,
                carries / this.state.mass)));
    }

    /**
     * @param lift what the rotors are to push the craft up with [pN]
     * @return what they may push it up with: it climbs no higher than the air carries it
     */
    private double under(final double lift) {
        return Math.min(lift, this.lift(Ceiling.most(this.room, this.state.speed.dot(this.state.up), this.course.carries(this.state) / this.state.mass)));
    }

    /**
     * The craft flies no faster than its rotors can carry it.
     *
     * @param needed what the rotors should push it with, world space [pN]
     */
    private void slow(final Vector3d needed) {
        final Vector3d way = new Vector3d(this.state.speed).fma(-this.state.speed.dot(this.state.up), this.state.up);
        final double speed = way.length();
        if (!(speed > 1.0e-6)) {
            return;
        }
        way.div(speed);
        final double most = this.state.mass * Headway.speedsUp(this.headway, speed) - this.state.others.dot(way);
        needed.fma(Math.min(0.0, most - needed.dot(way)), way);
    }

    /**
     * Other thrusters may push the craft across the ground as well. The computer has them make up for what the rotors do as the craft leans: that is
     * nothing it should lean for. They do without that once it is level, but as long as it leans against them they push back.
     *
     * @return what the other thrusters push against the heads with, across the ground, world space [pN]
     */
    private Vector3d against(final Vector3dc up) {
        final Vector3d way = new Vector3d(this.heads).fma(-this.heads.dot(up), up);
        final double leans = way.length();
        if (!(leans > 1.0e-6)) {
            return new Vector3d();
        }
        way.div(leans);
        return way.mul(Math.max(0.0, Math.min(leans, -this.thrusters.dot(way))));
    }

    /**
     * @return what keeps the height of the craft pushes it up with, but no harder than it can stop again there: up or down [pN]
     */
    private double climb(final FlightComputers.Wish wish, final Pose3d pose) {
        final double climbs = this.state.speed.dot(this.state.up);
        double asked = 0.0;
        double left = 0.0;
        double spring = 0.0;
        double damping = 0.0;
        for (final FlightComputers.Keep keep : wish.keeps()) {
            // like springs that pull at it, all together
            final double up = pose.transformNormal(new Vector3d(keep.way())).dot(this.state.up);
            asked += up * keep.asked();
            left += up * (Double.isNaN(keep.left()) ? keep.asked() + keep.damping() * up * climbs : keep.spring() * keep.left());
            spring += up * up * keep.spring();
            damping += up * up * keep.damping();
        }
        if (!(spring > LEAST_SPRING)) {
            return this.state.mass * asked;
        }
        // (a craft whose weight the computer does not make up for hangs so much lower)
        final double heavy = wish.weighs() ? 0.0 : this.state.weight / this.state.mass;
        final double carries = this.course.carries(this.state);
        return this.state.mass * (heavy
                + ClimbLimit.limit(asked - heavy, (left - heavy) / spring, climbs, damping, this.state.most / carries, carries / this.state.mass));
    }

    /**
     * Without a course every head does what the computer tells it. But what keeps the height of the craft may ask for more than it can stop with: together
     * they do not lift more than that, or less.
     */
    private void carry(final FlightComputers.Wish wish, final FlightComputers.@Nullable Turn turn, final List<RotorHead> lifting, final Pose3d pose,
                       final long gameTime, final double timeStep) {
        final double upright = pose.transformNormal(new Vector3d(0.0, 1.0, 0.0)).dot(this.state.up);
        if (wish.keeps().isEmpty() || !(upright > UPRIGHT)) {
            return;
        }
        final Vector3d needed = new Vector3d(wish.force());
        if (wish.steering() != null) {
            needed.add(wish.steering().force());
        }
        pose.transformNormal(needed).sub(this.state.others);
        final double lift = this.under(needed.dot(this.state.up) + this.climb(wish, pose));
        this.stand(lifting.getFirst().craft(), lift, gameTime, timeStep);
        final double thrust = this.footing.hold(Math.max(this.state.flies ? this.course.least(this.state) : 0.0, this.softly(lift)), this.course.carries(this.state), timeStep)
                / upright;

        // what turns the craft stays
        final List<RotorHead> free = new ArrayList<>(lifting);
        free.removeIf(RotorHead::isPlayers);
        final Vector3d moment = new Vector3d();
        free.forEach(head -> moment.add(head.from().cross(0.0, head.push(), 0.0)));
        if (turn != null && lifting.stream().noneMatch(RotorHead::tilts)) {
            moment.add(turn.missing());
        }
        final double[] shares = mix(free).share(thrust - held(lifting), moment.x, moment.z);
        for (int i = 0; i < shares.length; i++) {
            free.get(i).lift(shares[i]);
        }
    }

    /**
     * Close to the ground no edge of the hull may hit it: the craft leans no further than it has room for, and rises to have more.
     *
     * @param needed what the rotors should push it with: more up if it is too low for where it is to go
     */
    private void clear(final Pose3d pose, final Vector3dc speed, final Vector3dc up, final Vector3d needed) {
        final double vertical = needed.dot(up);
        final Vector3d side = new Vector3d(needed).fma(-vertical, up);
        final double aside = side.length();
        if (!(aside > 1.0e-9)) {
            return;
        }
        final Vector3d there = pose.transformNormalInverse(side.div(aside));
        there.y = 0.0;
        if (!(there.length() > 0.1)) {
            return;
        }
        final double leans = -Math.asin(Math.max(-1.0, Math.min(1.0, pose.transformNormal(new Vector3d(there.normalize())).dot(up))));
        this.state.mostLean = Math.min(this.state.mostLean, Math.max(0.0, leans + this.underside.free(there)));
        // (a craft that is to sink wants hardly any lift, or none: that is no reason to lean further)
        final double carries = this.course.carries(this.state);
        final double wants = Math.min(CourseHold.MOST_LEAN, Math.atan2(aside, Math.max(vertical, carries)));
        final double lacks = this.underside.lacks(there, wants - leans);
        final double part = Math.min(1.0, wants / LANDS - (this.state.flies && !this.underside.touches() ? 1.0 : HOPS));
        if (part > 0.0 && lacks > Double.NEGATIVE_INFINITY) {
            // it stays as high as it has to be for that, and stops there on its way down
            final double climbs = speed.dot(up);
            final double rises = Math.min(SOON * (RISES - climbs), ClimbLimit.towards(lacks, climbs, SOON, this.state.most / carries, carries / this.state.mass));
            needed.fma(part * Math.max(0.0, this.lift(rises) - vertical), up);
        }
    }

    /**
     * @return how fast the craft moves [m/s]. That is not quite what the engine says: it divides its steps into smaller ones, and gravity pulls
     * the craft down in each of them, after what holds it against that has pushed it up all at once. A craft that hangs still seems to sink.
     */
    private Vector3d speed(final ServerSubLevel craft, final Vector3dc up, final double gravity, final double timeStep) {
        final int steps = Math.max(1, SubLevelPhysicsSystem.get(craft.getLevel()).getConfig().solverIterations);
        final Vector3d speed = this.begins ? new Vector3d(this.began) : RigidBodyHandle.of(craft).getLinearVelocity(new Vector3d());
        this.begins = false;
        return speed.fma(0.5 * (steps - 1) / steps * gravity * timeStep, up);
    }

    /**
     * What the rotors do when the craft leans.
     *
     * @return false if they do not work
     */
    private boolean sum(final List<RotorHead> lifting, final ServerSubLevel craft, final Pose3d pose, final double timeStep) {
        this.rotors.begin();
        for (final RotorHead head : lifting) {
            head.addTo(this.rotors, pose, head.tilts());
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
     * @return the force that gives the craft the speed a speed regulator of the computer wants it to have, and keeps it where it should be across the
     * ground, world space
     */
    private Vector3d steer(final FlightComputers.Wish wish, final Pose3d pose, final Vector3dc speed, final Vector3dc up, final double authority,
                           final double turns, final double gravity, final double mass) {
        final boolean kept = this.keep(wish, pose, speed, up);
        final FlightComputers.Steering steering = wish.steering();
        if (steering == null && !kept) {
            this.guide.reset();
            return new Vector3d();
        }
        this.aim.speed.zero();
        this.aim.force.zero();
        this.aim.free.zero();
        this.aim.aside = this.aim.height = this.aim.known = false;
        this.aim.helped = this.help > HELP;
        if (steering == null) {
            return this.guide.steer(this.aim, pose.position(), speed, up, authority, turns, gravity, mass);
        }
        pose.transformNormal(this.aim.speed.set(steering.speed()));
        pose.transformNormal(this.aim.force.set(steering.force()));
        this.aim.aside = steering.aside();
        this.aim.height = steering.height();
        if (steering.free() != null) {
            pose.transformNormal(this.aim.free.set(steering.free()));
        }
        final FlightComputers.Way way = steering.way();
        this.aim.known = way != null;
        if (way != null) {
            this.aim.goal.set(way.goal());
            this.aim.moves.set(way.moves());
            this.aim.behind = way.behind();
            this.aim.passes = way.passes();
            this.aim.turns = way.next() != null;
            if (way.next() != null) {
                this.aim.next.set(way.next().goal());
                this.aim.onwards = way.next().onwards();
                this.aim.from.set(way.next().from());
                this.aim.begins.zero();
                if (way.next().begins() != null) {
                    this.aim.begins.set(way.next().begins());
                }
            }
            this.aim.curve = way.curve();
            this.aim.later = way.later() != null ? way.later().curve() : null;
            this.aim.until = way.later() != null ? way.later().far() : 0.0;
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
     * Finds out where to something of the computer wants the craft across the ground, to keep it so far away from something there.
     *
     * @return false if nothing does
     */
    private boolean keep(final FlightComputers.Wish wish, final Pose3d pose, final Vector3dc speed, final Vector3dc up) {
        this.aim.keeps.zero();
        this.aim.asked.zero();
        final Vector3d pulls = new Vector3d();
        final List<Vector3d> ways = new ArrayList<>(wish.keeps().size());
        for (final FlightComputers.Keep keep : wish.keeps()) {
            final Vector3d way = pose.transformNormal(new Vector3d(keep.way()));
            way.fma(-way.dot(up), up);
            ways.add(way);
            this.aim.asked.fma(keep.asked(), way);
            // like springs that pull at it, all together
            pulls.fma(Double.isNaN(keep.left()) ? keep.asked() + keep.damping() * way.dot(speed) : keep.spring() * keep.left(), way);
        }
        final double pull = pulls.length();
        if (!(pull > LEAST_SPRING)) {
            return false;
        }
        this.aim.keeps.set(pulls).div(pull);
        double spring = 0.0;
        for (int i = 0; i < ways.size(); i++) {
            final double along = ways.get(i).dot(this.aim.keeps);
            spring += wish.keeps().get(i).spring() * along * along;
        }
        this.aim.left = pull / Math.max(LEAST_SPRING, spring);
        return true;
    }

    /**
     * Gives the heads what leans the craft as it should, and lifts it.
     *
     * @param free    the heads that can lift more on one side
     * @param axes    the axes that turns the craft about
     * @param own     the axis the computer leans it about by itself, if there is one
     * @param told    what the computer does so with
     * @param turning how the craft turns, in its frame [rad/s]
     * @return false if the rotors cannot
     */
    private boolean lean(final List<RotorHead> lifting, final List<RotorHead> free, final ThrustMix mix, final List<Vector2d> axes, final List<Vector2d> own,
                         final FlightComputers.@Nullable Turn told, final Vector3dc turning, final double timeStep) {
        final Vector2d rate = new Vector2d(turning.x(), turning.z());
        final Vector2d moment = new Vector2d();
        final UnaryOperator<Vector2dc> lifted = turn -> without(own, about(axes, turn));
        if (axes.isEmpty()) {
            this.lifts.reset();
        } else {
            moment.set(lifted.apply(this.lifts.step(this.lifted, lifted.apply(this.course.turn()), lifted.apply(rate), new Vector2d(), lifted.apply(this.rotors.diskTilt()),
                    !this.state.flies, timeStep))).mul(this.lifted.liftMoment);
        }
        final Vector2d pitch = new Vector2d();
        final UnaryOperator<Vector2dc> leaned = turn -> without(own, without(axes, turn));
        if (axes.size() < 2) {
            pitch.set(leaned.apply(this.disks.step(this.leaned, leaned.apply(this.course.turn()), leaned.apply(rate), leaned.apply(this.rotors.diskPitch()),
                    leaned.apply(this.rotors.diskTilt()), !this.state.flies, timeStep)));
            if (axes.isEmpty() && !this.disks.isActive()) {
                return false;
            }
        } else {
            this.disks.reset();
        }
        if (told != null) {
            moment.add(about(own, about(axes, this.torque(told, rate))));
        }

        final double thrust = this.footing.hold(this.course.thrust(), this.course.carries(this.state), timeStep) - held(lifting);
        final double[] shares = mix.share(Math.max(0.0, thrust), moment.x, moment.y);
        for (int i = 0; i < shares.length; i++) {
            free.get(i).lift(shares[i]);
        }
        final Vector2d disks = own.isEmpty() ? new Vector2d() : without(axes, own.getFirst());
        command(lifting, pitch, disks.length() > 0.5 ? new Vector3d(disks.x, 0.0, disks.y).normalize() : null);
        return true;
    }

    /**
     * @param rate how the craft turns about the axes across it [rad/s]
     * @return what the computer wants to turn it with about them, and what its rotors hold it back with [Nm]
     */
    private Vector2d torque(final FlightComputers.Turn told, final Vector2dc rate) {
        final Vector2d wanted = new Vector2d(told.wanted().x(), told.wanted().z());
        final Vector2d should = new Vector2d(told.rate().x(), told.rate().z());
        final double lag = Math.abs(this.leaned.diskMoment) * this.leaned.diskTime;
        final double heldX = this.leaned.dampingX + lag;
        final double heldZ = this.leaned.dampingY + lag;
        return wanted.add(RotorHead.letTurn(wanted.x, rate.x(), should.x, heldX), RotorHead.letTurn(wanted.y, rate.y(), should.y, heldZ), new Vector2d());
    }

    /**
     * Heads beside the middle of a craft can lean round it, each to its own side, to turn it about the mast. The computer knows that: that part of
     * what it wants of them stays.
     *
     * @param own the axis the computer leans the craft about by itself, null if there is none
     */
    private static void command(final List<RotorHead> lifting, final Vector2dc pitch, @Nullable final Vector3dc own) {
        double torque = 0.0;
        double levers = 0.0;
        for (final RotorHead head : lifting) {
            final Vector3d from = head.from();
            torque += from.z * head.link().force().x() - from.x * head.link().force().z();
            levers += head.tilts() ? from.x * from.x + from.z * from.z : 0.0;
        }
        final boolean round = lifting.size() > 1 && levers > LEAST_LEVER * LEAST_LEVER;
        for (final RotorHead head : lifting) {
            final Vector3d turn = new Vector3d();
            if (head.tilts()) {
                turn.set(pitch.x(), 0.0, pitch.y());
                if (own != null) {
                    turn.fma(-turn.dot(own), own);
                }
            }
            final Vector3d from = head.from();
            head.obey(new Order(turn, round ? new Vector3d(from.z, 0.0, -from.x).mul(torque / levers) : null, own));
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
