package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector2d;
import org.joml.Vector2dc;

/**
 * Holds the angle of a craft with nothing but the cyclic pitch of its rotors, like the attitude hold of a helicopter's
 * autopilot.
 * <p>
 * Cyclic pitch does not set the angle of a craft, it makes a moment that turns it, and it does so late: the rotor disk
 * leans over first, then its thrust, acting above the center of mass, and the pull of its blades on the hub turn the
 * craft after it (see {@link RotorDisk}). How strong that is depends on the craft: its inertia, its thrust, how high its
 * rotors sit above its center of mass, how fast they turn. Gains that hold one craft steady would shake another. So the
 * gains are worked out for the craft as it is now ({@link Craft}), from the same equations the rotor is simulated with:
 * the ones that bring the angle to its target with the least error and pitch (a linear quadratic regulator).
 * <p>
 * What the model does not know (a center of mass beside the rotor axis, the air of forward flight) shows up as the craft
 * turning otherwise than predicted. It is estimated ({@link #disturbance}) and held against with a steady pitch.
 * <p>
 * Everything is in the frame of the craft, as rotation vectors about its two axes across the mast: an angle
 * {@code (x, y)} here is a turn about the first and the second of them [rad]. Has no Minecraft dependencies so it can be
 * unit tested.
 */
public final class AngleHold {
    /**
     * The most cyclic pitch it uses [rad]
     */
    public static final double MAX_PITCH = Math.toRadians(14.0);
    /**
     * How fast it brings a craft to its angle, when its rotors can [rad/s]
     */
    private static final double QUICKNESS = 2.2;
    /**
     * Weight of the turning rate against the angle [s]: more turns slower and overshoots less
     */
    private static final double CALM = 0.45;
    /**
     * How fast the estimate of the disturbance follows [1/s]
     */
    private static final double OBSERVER = 2.5;
    /**
     * The part of the pitch an angle error may ask for: the rest is left to slow the craft down again. For a craft that has to get
     * somewhere it is more ({@link #AngleHold(double)}): the pitch that slows the turn is taken off that.
     */
    private static final double ERROR_SHARE = 0.6;
    public static final double HURRY = 1.6;
    /**
     * The part of the pitch the disturbance may take
     */
    private static final double DISTURBANCE_SHARE = 0.7;
    /**
     * Rotors that cannot turn the craft faster than this with all their pitch cannot hold it [rad/s^2]
     */
    private static final double MIN_AUTHORITY = 0.03;

    /**
     * What the craft and its rotors are like now.
     */
    public static final class Craft {
        /**
         * Inertia about the two axes and their product (the tensor's off-diagonal element) [kpg m^2]
         */
        public double inertiaX;
        public double inertiaY;
        public double inertiaXY;
        /**
         * Moment of the tilted disks: thrust times its height above the center of mass and the pull of the blades on the
         * hub, all rotors [Nm/rad]
         */
        public double diskMoment;
        /**
         * Moment of the blades' own lift that flapping does not take away, all rotors [Nm/rad]: none with flapping 1
         */
        public double liftMoment;
        /**
         * What slows a turn of the craft, about the two axes and their product: blades that move up and down with it, and
         * whole rotors beside the center of mass that do [Nm s/rad]
         */
        public double dampingX;
        public double dampingY;
        public double dampingXY;
        /**
         * Time constant the disks follow the mast and the cyclic pitch with [s]
         */
        public double diskTime;
        /**
         * Time constant of the cyclic pitch the disk follows [s], 0 for at once
         */
        public double fitTime;
        /**
         * How much of the cyclic pitch tilts the disk, 0..1
         */
        public double flapping = 1.0;
        /**
         * The most cyclic pitch the rings give [rad], up to {@link #MAX_PITCH}
         */
        public double most = MAX_PITCH;

        public void set(final Craft other) {
            this.inertiaX = other.inertiaX;
            this.inertiaY = other.inertiaY;
            this.inertiaXY = other.inertiaXY;
            this.diskMoment = other.diskMoment;
            this.liftMoment = other.liftMoment;
            this.dampingX = other.dampingX;
            this.dampingY = other.dampingY;
            this.dampingXY = other.dampingXY;
            this.diskTime = other.diskTime;
            this.fitTime = other.fitTime;
            this.flapping = other.flapping;
            this.most = other.most;
        }

        /**
         * @return moment per radian of cyclic pitch, once everything has followed
         */
        public double steadyMoment() {
            return this.diskMoment * this.flapping + this.liftMoment;
        }

        public double authority() {
            return Math.abs(this.steadyMoment()) * this.most / Math.max(1.0e-6, Math.max(this.inertiaX, this.inertiaY));
        }
    }

    /**
     * Gains and the cost they were made from, for one principal axis of the inertia
     */
    private static final class Gains {
        final double[][] cost = new double[4][4];
        final double[] gain = new double[4];
        boolean warm;
        /**
         * How fast it turns the craft for a big error [rad/s]
         */
        double fastest;
    }

    private final double errorShare;
    private final Gains first = new Gains();
    private final Gains second = new Gains();

    // acceleration nobody commanded, and the turning rate the model expects, both in craft axes
    private final Vector2d disturbance = new Vector2d();
    private final Vector2d expectedRate = new Vector2d();
    private boolean observing;
    private final Vector2d pitch = new Vector2d();
    private boolean active;

    public AngleHold() {
        this(ERROR_SHARE);
    }

    /**
     * @param errorShare the part of the pitch an angle error may ask for
     */
    public AngleHold(final double errorShare) {
        this.errorShare = errorShare;
    }

    /**
     * Forgets the craft: the pitch goes back to nothing.
     */
    public void reset() {
        this.pitch.zero();
        this.release();
    }

    private void release() {
        this.active = false;
        this.observing = false;
        this.disturbance.zero();
        this.first.warm = false;
        this.second.warm = false;
    }

    /**
     * Without rotors that can hold the craft: lets the pitch go, gently.
     */
    public Vector2dc idle(final double timeStep) {
        this.release();
        final double length = this.pitch.length();
        final double step = MAX_PITCH * timeStep;
        return length <= step ? this.pitch.zero() : this.pitch.mul(1.0 - step / length);
    }

    /**
     * @param craft     the craft and its rotors as they are now
     * @param error     the turn that brings the craft to its target angle [rad]
     * @param rate      how fast it turns [rad/s]
     * @param diskPitch the cyclic pitch the disks followed in the last step, as the turn it makes [rad]
     * @param diskTilt  how far the disks were turned from the mast then [rad]
     * @param grounded  whether something else may be holding the craft (it stands on the ground): nothing is learnt then
     * @return the cyclic pitch to give the blades, as the turn it makes [rad]
     */
    public Vector2dc step(final Craft craft, final Vector2dc error, final Vector2dc rate, final Vector2dc diskPitch,
                          final Vector2dc diskTilt, final boolean grounded, final double timeStep) {
        if (!(craft.authority() > MIN_AUTHORITY) || !finite(error) || !finite(rate)
                || !finite(diskPitch) || !finite(diskTilt)) {
            return this.idle(timeStep);
        }
        this.active = true;

        final double keepFit = craft.fitTime > 0.0 ? Math.exp(-timeStep / craft.fitTime) : 0.0;
        final double keepDisk = craft.diskTime > 0.0 ? Math.exp(-timeStep / craft.diskTime) : 0.0;

        // the principal axes of the inertia across the mast: the craft turns about each on its own
        final double angle = 0.5 * Math.atan2(2.0 * craft.inertiaXY, craft.inertiaX - craft.inertiaY);
        final double cos = Math.cos(angle);
        final double sin = Math.sin(angle);
        final double inertia1 = craft.inertiaX * cos * cos + 2.0 * craft.inertiaXY * sin * cos + craft.inertiaY * sin * sin;
        final double inertia2 = craft.inertiaX * sin * sin - 2.0 * craft.inertiaXY * sin * cos + craft.inertiaY * cos * cos;
        final double[] inertias = {inertia1, inertia2};
        final Gains[] gains = {this.first, this.second};
        final double[][] axes = {{cos, sin}, {-sin, cos}};

        this.observe(rate, grounded, timeStep);

        final double steady = craft.steadyMoment();
        final Vector2d wanted = new Vector2d();
        for (int i = 0; i < 2; i++) {
            final double damping = craft.dampingX * axes[i][0] * axes[i][0] + 2.0 * craft.dampingXY * axes[i][0] * axes[i][1]
                    + craft.dampingY * axes[i][1] * axes[i][1];
            solve(gains[i], craft, inertias[i], damping, keepFit, keepDisk, timeStep);
            final double[] k = gains[i].gain;
            gains[i].fastest = this.fastest(craft, k, damping);
            final double x = axes[i][0];
            final double y = axes[i][1];

            // the pitch that holds against the disturbance, with the disk where it then ends up
            final double held = clamp(-inertias[i] * (this.disturbance.x * x + this.disturbance.y * y) / steady,
                    DISTURBANCE_SHARE * craft.most);
            final double most = Math.abs(k[0]) > 1.0e-9 ? this.errorShare * craft.most / Math.abs(k[0]) : 0.0;
            final double e = clamp(error.x() * x + error.y() * y, most);
            final double u = held + k[0] * e
                    - k[1] * (rate.x() * x + rate.y() * y)
                    - k[2] * (diskTilt.x() * x + diskTilt.y() * y - craft.flapping * held)
                    - k[3] * (diskPitch.x() * x + diskPitch.y() * y - craft.flapping * held);
            wanted.add(u * x, u * y);
        }
        final double length = wanted.length();
        if (!(length < Double.MAX_VALUE)) {
            this.reset();
            return this.pitch;
        }
        if (length > craft.most) {
            wanted.mul(craft.most / length);
        }
        this.pitch.set(wanted);

        // what the craft should do now, to see next time what else turned it
        final Vector2d fit = new Vector2d(diskPitch).mul(keepFit).fma((1.0 - keepFit) * craft.flapping, this.pitch);
        final Vector2d disk = new Vector2d(diskTilt).fma(-timeStep, rate).mul(keepDisk).fma(1.0 - keepDisk, fit);
        final Vector2d moment = new Vector2d(disk).mul(craft.diskMoment).fma(craft.liftMoment, this.pitch)
                .sub(craft.dampingX * rate.x() + craft.dampingXY * rate.y(), craft.dampingXY * rate.x() + craft.dampingY * rate.y());
        this.expectedRate.set(rate);
        for (int i = 0; i < 2; i++) {
            final double a = timeStep * (moment.x * axes[i][0] + moment.y * axes[i][1]) / inertias[i];
            this.expectedRate.add(a * axes[i][0], a * axes[i][1]);
        }
        this.expectedRate.fma(timeStep, this.disturbance);
        this.observing = true;
        return this.pitch;
    }

    /**
     * @return how fast the craft turns in the end while the error is a big one [rad/s]
     */
    private double fastest(final Craft craft, final double[] k, final double damping) {
        // A disk that turns with the craft stays behind the pitch, and pulls the craft back with that. The pitch has to make up for it and
        // for the damping. The gains take a part of the pitch away for each of these.
        final double follows = craft.diskTime + craft.fitTime;
        final double disks = Math.abs(craft.diskMoment);
        final double moment = disks * craft.flapping + Math.abs(craft.liftMoment);
        if (!(moment > 1.0e-9)) {
            return 0.0;
        }
        final double pitch = (damping + disks * follows) / moment;
        final double leans = Math.max(0.0, craft.flapping * pitch - follows);
        final double all = pitch * (1.0 + Math.abs(k[3]) * craft.flapping) + Math.abs(k[1]) + Math.abs(k[2]) * leans;
        return this.errorShare * craft.most / Math.max(1.0e-6, Math.max(all, this.errorShare * pitch));
    }

    /**
     * Compares how the craft turns with what was expected in the last step.
     */
    private void observe(final Vector2dc rate, final boolean grounded, final double timeStep) {
        if (grounded) {
            this.disturbance.mul(Math.exp(-2.0 * timeStep));
        } else if (this.observing) {
            final double part = 1.0 - Math.exp(-OBSERVER * timeStep);
            this.disturbance.add((rate.x() - this.expectedRate.x) / timeStep * part, (rate.y() - this.expectedRate.y) / timeStep * part);
        }
    }

    /**
     * Moves the gains one step on towards the best ones for the craft as it is now (all the way when they are new).
     * <p>
     * State of one axis: angle, rate, and disk tilt and the pitch the disk follows, both of the last step; input: cyclic
     * pitch. The step of the simulation: the disk takes in the pitch and is drawn to it (the mast has turned on under
     * it), the moment of the disk changes the rate, the rate the angle.
     */
    private static void solve(final Gains gains, final Craft craft, final double inertia, final double damping, final double keepFit,
                              final double keepDisk, final double dt) {
        final double g = dt / inertia;
        final double[][] a = new double[4][4];
        final double[] b = new double[4];
        a[3] = new double[]{0.0, 0.0, 0.0, keepFit};
        b[3] = (1.0 - keepFit) * craft.flapping;
        a[2] = new double[]{0.0, -keepDisk * dt, keepDisk, (1.0 - keepDisk) * a[3][3]};
        b[2] = (1.0 - keepDisk) * b[3];
        for (int j = 0; j < 4; j++) {
            a[1][j] = g * craft.diskMoment * a[2][j] + (j == 1 ? Math.max(0.0, 1.0 - g * damping) : 0.0);
            a[0][j] = dt * a[1][j] + (j == 0 ? 1.0 : 0.0);
        }
        b[1] = g * (craft.diskMoment * b[2] + craft.liftMoment);
        b[0] = dt * b[1];

        // The price of pitch grows with what it can do, so that every craft answers alike, whatever its rotors. Blades
        // moving up and down with the craft and the disk staying behind slow its turn: what holds a craft back, it has to
        // pay for.
        final double strength = Math.abs(craft.steadyMoment()) / inertia;
        final double drag = (damping + Math.max(0.0, craft.diskMoment) * craft.diskTime) / inertia;
        final double quick = QUICKNESS * QUICKNESS;
        final double price = Math.max(strength * strength / (quick * (quick + drag * drag)), 1.0e-3);

        final double[][] p = gains.cost;
        if (!gains.warm) {
            for (int i = 0; i < 4; i++) {
                java.util.Arrays.fill(p[i], 0.0);
                p[i][i] = 1.0;
            }
        }
        final int rounds = gains.warm ? 6 : 1200;
        final double[][] pa = new double[4][4];
        final double[] pb = new double[4];
        final double[] apb = new double[4];
        for (int round = 0; round < rounds; round++) {
            double s = price;
            for (int i = 0; i < 4; i++) {
                pb[i] = 0.0;
                for (int j = 0; j < 4; j++) {
                    pb[i] += p[i][j] * b[j];
                    double sum = 0.0;
                    for (int m = 0; m < 4; m++) {
                        sum += p[i][m] * a[m][j];
                    }
                    pa[i][j] = sum;
                }
                s += b[i] * pb[i];
            }
            for (int j = 0; j < 4; j++) {
                double sum = 0.0;
                for (int m = 0; m < 4; m++) {
                    sum += a[m][j] * pb[m];
                }
                apb[j] = sum;
                gains.gain[j] = sum / s;
            }
            for (int i = 0; i < 4; i++) {
                for (int j = 0; j < 4; j++) {
                    double sum = 0.0;
                    for (int m = 0; m < 4; m++) {
                        sum += a[m][i] * pa[m][j];
                    }
                    p[i][j] = sum - apb[i] * apb[j] / s;
                }
            }
            p[0][0] += 1.0;
            p[1][1] += CALM * CALM;
        }
        gains.warm = true;
    }

    private static double clamp(final double value, final double most) {
        return Math.max(-most, Math.min(most, value));
    }

    private static boolean finite(final Vector2dc vector) {
        return Double.isFinite(vector.x()) && Double.isFinite(vector.y());
    }

    /**
     * @return whether the last step held the craft
     */
    public boolean isActive() {
        return this.active;
    }

    /**
     * @return the cyclic pitch of the last step, as the turn it makes [rad]
     */
    public Vector2dc pitch() {
        return this.pitch;
    }

    /**
     * @return how fast it can turn the craft it held in the last step, about the axis that takes longer [rad/s]; 0 if it does not hold one
     */
    public double fastest() {
        return this.active ? Math.min(this.first.fastest, this.second.fastest) : 0.0;
    }

    /**
     * Takes up the pitch a craft was saved with.
     */
    public void restore(final double x, final double y) {
        this.release();
        this.pitch.set(x, y);
    }

    /**
     * @return acceleration that did not come from the cyclic pitch, about the two axes [rad/s^2]
     */
    public Vector2dc disturbance() {
        return this.disturbance;
    }
}
