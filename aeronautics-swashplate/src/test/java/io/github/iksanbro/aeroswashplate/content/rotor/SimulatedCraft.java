package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Quaterniond;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.Locale;
import java.util.function.DoubleConsumer;

/**
 * A simulated craft in the air for the tests of what flies it: rotors on one mast that lean their disks to turn it, as {@link RotorBlockEntity} does it.
 * {@link CourseGuide}, {@link CourseHold} and {@link AngleHold} fly it, as in {@link CoursePilot}.
 */
final class SimulatedCraft {
    static final double DT = 0.025;
    static final double GRAVITY = 11.0;
    static final Vector3dc UP = new Vector3d(0.0, 1.0, 0.0);
    static final double CRUISE = 5.0;

    /**
     * Like the navigation terminal of Create: Flight Control: the speed for the way that is left. Within {@link #THERE} of the goal it is content
     * with a craft that hardly moves; a step further it wants it back at full speed.
     */
    static final class Terminal {
        static final double THERE = 0.75;
        static final double SLOW = 0.25;
        static final double BRAKES = 2.0;
        boolean braking;
        double least;
        double limit;
        boolean captured;

        Vector3d speedFor(final Vector3dc at, final Vector3dc speed, final Vector3dc goal) {
            final Vector3d left = new Vector3d(goal).sub(at);
            final double far = left.length();
            this.captured = far <= THERE && speed.length() <= SLOW;
            if (this.captured || far < 1.0e-9) {
                return new Vector3d();
            }
            left.div(far);
            final double closing = Math.max(0.0, left.dot(speed));
            final double stops = closing + closing * closing / (2.0 * BRAKES);
            if (this.braking && (far > this.least + THERE || this.limit <= 1.0e-9 && far > THERE && stops < far)) {
                this.braking = false;
            }
            if (!this.braking && stops < far) {
                return left.mul(CRUISE);
            }
            final double raw = Math.min(CRUISE, Math.sqrt(2.0 * BRAKES * Math.max(0.0, far - closing)));
            this.least = this.braking ? Math.min(this.least, far) : far;
            this.limit = this.braking ? Math.min(this.limit, raw) : raw;
            this.braking = true;
            return left.mul(this.limit);
        }
    }

    final CourseGuide guide = new CourseGuide();
    final CourseGuide.Aim aim = new CourseGuide.Aim();
    final CourseHold course = new CourseHold();
    final CourseHold.Craft state = new CourseHold.Craft();
    final AngleHold hold = new AngleHold(AngleHold.HURRY);
    final AngleHold.Craft craft = new AngleHold.Craft();
    final double mass;
    final double arm;
    final double stiffness;

    final Vector3d at = new Vector3d();
    final Vector3d speed = new Vector3d();
    final Quaterniond attitude = new Quaterniond();
    /**
     * In the frame of the craft
     */
    final Vector2d rate = new Vector2d();
    final Vector2d disk = new Vector2d();
    final Vector2d fit = new Vector2d();
    double thrust;

    /**
     * What turns it besides its rotors [rad/s^2], what pushes it besides them, for its mass [m/s^2], and how the air drags the rotors back [1/s]
     */
    final Vector2d turns = new Vector2d();
    final Vector3d push = new Vector3d();
    double drag;
    /**
     * How much less it can lift for every m/s it climbs, for its weight [s/m]
     */
    double fades;
    private final double most;

    double time;

    /**
     * What it did on its way
     */
    double arrived = Double.NaN;
    double lowest;
    double highest;
    double mostLean;
    double past;
    double off;
    double swings;

    /**
     * @param inertia for its mass [m^2]
     * @param arm     how high its rotors are above its center of mass [m]
     * @param most    the most they lift, for its weight
     */
    SimulatedCraft(final double mass, final double inertia, final double arm, final double rpm, final double most) {
        this.mass = mass;
        this.arm = arm;
        final double turning = rpm * Math.PI / 30.0;
        final double damping = 12.0 * mass;
        this.craft.inertiaX = mass * inertia;
        this.craft.inertiaY = mass * inertia * 1.4;
        this.craft.diskTime = RotorDisk.followTime(9.0 * 10.67, turning, 8914.0 * rpm / 128.0);
        this.craft.dampingX = this.craft.dampingY = damping;
        this.stiffness = RotorDisk.hubStiffness(9.0 * 1.1 * damping / 667.0, turning);
        this.thrust = mass * GRAVITY;
        this.state.mass = mass;
        this.state.weight = mass * GRAVITY;
        this.state.others.set(0.0, -mass * GRAVITY, 0.0);
        this.most = most * mass * GRAVITY;
        this.state.lift.set(0.0, this.thrust, 0.0);
    }

    /**
     * A physics step towards what {@link #aim} says.
     */
    void step() {
        this.state.attitude.set(this.attitude);
        this.state.speed.set(this.speed);
        this.state.most = Math.max(0.0, this.most - this.fades * this.speed.y * this.state.weight);
        this.craft.diskMoment = this.state.lift.length() * this.arm + this.stiffness;
        final Vector3d force = this.guide.steer(this.aim, this.at, this.speed, UP, this.craft.authority(), this.hold.fastest(), GRAVITY, this.mass);
        this.course.step(this.state, force.add(0.0, this.state.weight, 0.0), DT);
        this.thrust = this.course.thrust();
        this.craft.diskMoment = this.thrust * this.arm + this.stiffness;
        this.fit.set(this.hold.step(this.craft, this.course.turn(), this.rate, this.fit, this.disk, false, DT));

        final double keepDisk = Math.exp(-DT / this.craft.diskTime);
        this.disk.fma(-DT, this.rate).mul(keepDisk).fma(1.0 - keepDisk, this.fit);
        final Vector3d hub = this.attitude.transform(new Vector3d(this.rate.x, 0.0, this.rate.y).cross(0.0, this.arm, 0.0)).add(this.speed);
        this.state.drag.set(hub).mul(-this.drag * this.mass);
        final Vector3d dragged = this.attitude.transformInverse(new Vector3d(this.state.drag));
        final Vector2d moment = new Vector2d(this.disk).mul(this.craft.diskMoment)
                .sub(this.craft.dampingX * this.rate.x, this.craft.dampingY * this.rate.y)
                .add(this.arm * dragged.z, -this.arm * dragged.x);
        this.rate.add(DT * (moment.x / this.craft.inertiaX + this.turns.x), DT * (moment.y / this.craft.inertiaY + this.turns.y));
        final Vector3d pushes = new Vector3d(0.0, 1.0, 0.0).add(new Vector3d(this.disk.x, 0.0, this.disk.y).cross(UP));
        this.state.lift.set(this.attitude.transform(pushes).normalize(this.thrust));
        this.speed.fma(DT / this.mass, this.state.lift).fma(DT / this.mass, this.state.drag).fma(-DT * GRAVITY, UP).fma(DT, this.push);
        this.at.fma(DT, this.speed);
        final double turned = this.rate.length() * DT;
        if (turned > 1.0e-12) {
            this.attitude.rotateAxis(turned, this.rate.x, 0.0, this.rate.y);
        }
        this.time += DT;
    }

    double lean() {
        return Math.toDegrees(this.attitude.transform(new Vector3d(UP)).angle(UP));
    }

    /**
     * What an autopilot asks for that tells it a speed.
     */
    void tell(final Vector3dc speed) {
        this.aim.speed.set(speed);
        this.aim.force.set(speed).sub(this.speed).mul(this.mass);
        this.aim.aside = this.aim.height = true;
    }

    /**
     * @param before what is done before every step, given how long it has been on its way
     */
    SimulatedCraft fly(final double seconds, final DoubleConsumer before) {
        for (int i = 0; i < seconds / DT; i++) {
            before.accept(i * DT);
            this.step();
        }
        return this;
    }

    private void forget() {
        this.lowest = Double.POSITIVE_INFINITY;
        this.highest = Double.NEGATIVE_INFINITY;
        this.mostLean = 0.0;
        this.past = 0.0;
        this.swings = 0.0;
        this.arrived = Double.NaN;
    }

    private void watch(final double height) {
        this.lowest = Math.min(this.lowest, this.at.y - height);
        this.highest = Math.max(this.highest, this.at.y - height);
        this.mostLean = Math.max(this.mostLean, this.lean());
    }

    /**
     * To a goal, and it stays there.
     */
    SimulatedCraft flyTo(final Vector3dc goal, final double seconds) {
        this.forget();
        final Terminal terminal = new Terminal();
        final Vector3d way = new Vector3d(goal).sub(this.at).normalize();
        final double from = this.time;
        for (int i = 0; i < seconds / DT; i++) {
            if (i % 2 == 0) {
                this.aim.speed.set(terminal.speedFor(this.at, this.speed, goal));
            }
            if (terminal.captured && Double.isNaN(this.arrived)) {
                this.arrived = this.time - from;
            }
            this.tell(new Vector3d(this.aim.speed));
            this.aim.known = true;
            this.aim.passes = false;
            this.aim.goal.set(goal);
            this.step();
            this.watch(goal.y());
            this.past = Math.max(this.past, new Vector3d(this.at).sub(goal).dot(way));
            if (this.time - from > this.arrived + 5.0) {
                this.swings = Math.max(this.swings, this.speed.length());
            }
        }
        this.off = this.at.distance(goal);
        return this;
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "there after %.1f s, in the end %.2f off at %.2f m/s, later up to %.2f m/s, past it by %.2f, height %.2f .. %.2f, leant up to %.1f",
                this.arrived, this.off, this.speed.length(), this.swings, this.past, this.lowest, this.highest, this.mostLean);
    }
}
