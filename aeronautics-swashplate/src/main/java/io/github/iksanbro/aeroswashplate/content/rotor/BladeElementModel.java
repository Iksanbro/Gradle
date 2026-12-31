package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Blade-element aerodynamics for a single sail block on a rotor.
 * <p>
 * Every sail is a symmetric sail (Simulated): a thin flat plate with a symmetric profile, a "blade element" sitting at
 * some radius from the rotor axis. Its aerodynamic force depends on:
 * <ul>
 *     <li>the speed of the element through the air (mostly {@code omega * r});</li>
 *     <li>its <b>pitch</b>: the angle between the plate and the rotor disk, measured around the radial direction.
 *     This is read from the real, current orientation of the block, so a blade that is turned (by its pitch link) changes its
 *     lift;</li>
 *     <li>its speed along the axis against the other blades: when the craft tilts, a blade that goes down lifts more and
 *     one that goes up lifts less, which slows every rocking.</li>
 * </ul>
 * A symmetric profile makes no lift at zero angle of attack and pushes the other way at a negative one: negative
 * collective pitch reverses the thrust, like the rotor of an aerobatic helicopter.
 * <p>
 * <b>A rotor with flat blades does not push</b> while the craft stands still or moves slowly: a craft without collective pitch
 * drops. The faster it comes down, the harder the air from below pushes on the turning blades, until they carry it at a dozen
 * metres per second ({@link #throughFlow}).
 * <p>
 * <b>Lift is proportional to the angle of attack</b>, like that of a real blade, as far as the rings can turn one (45
 * degrees): twice the pitch, twice the thrust. An element at {@link #REFERENCE_PITCH} makes exactly
 * {@code liftPerSpeed * speed}. Real blades stall at about 15 degrees; here nothing of the kind happens in the range of
 * the controls, neither the thrust nor the torque changes in a step there. A sail that stands further across the flow is
 * pushed squarely, like any plate.
 * <p>
 * Like Sable's sail lift and Aeronautics' propellers, the force scales <b>linearly</b> with speed (not quadratically),
 * which keeps rotors at different RPM well behaved. How strong a sail is depends on how many the rotor has, so that the whole
 * rotor is as strong as a propeller with as many ({@link #liftLikeAPropeller}).
 * <p>
 * This holds for sails that the rotor swings around. Blades that stand still are sails like any other on the craft, and the
 * air holds those much less ({@link #rest}).
 * <p>
 * This class has no Minecraft dependencies so it can be unit tested.
 */
public final class BladeElementModel {

    /**
     * Elements closer than this to the axis are ignored (the hub).
     */
    public static final double MIN_RADIUS = 0.3;
    /**
     * An element slower than this makes no force [m/s]
     */
    private static final double STILL = 1.0e-4;
    /**
     * Angle of attack at which a sail produces {@code liftPerSpeed} per m/s [rad]
     */
    public static final double REFERENCE_PITCH = Math.toRadians(10.0);
    /**
     * Angles of attack up to which the flow follows a sail (the rings turn the blades no further) and beyond which it is only
     * pushed by the air [rad]
     */
    private static final double FOLLOWS = Math.toRadians(45.0);
    private static final double PUSHED = Math.toRadians(75.0);
    /**
     * Drag multiplier of sin^2 of the angle of attack with which lift and drag together are square to the sail
     */
    private static final double SQUARE_PUSH = 2.0;
    /**
     * Lift coefficient the air streaming through a fast rotor gives its blades by itself, for the square of the speed of the
     * stream over that of the blades [s/m]: a light raft with two rotors of 16 sails comes down with 10 m/s, a helicopter of
     * twice its mass with 15 m/s
     */
    private static final double WINDMILL = 0.016;

    private BladeElementModel() {
    }

    /**
     * @param angle angle of attack without sign, up to 90 degrees [rad]
     * @return how far the flow has let go of a sail: 0 it follows it, 1 it has
     */
    static double stall(final double angle) {
        final double t = Math.max(0.0, Math.min(1.0, (angle - FOLLOWS) / (PUSHED - FOLLOWS)));
        return t * t * (3.0 - 2.0 * t);
    }

    /**
     * @return an angle of attack as a sail, which is the same from both edges, feels it: -90 to 90 degrees [rad]
     */
    private static double fold(final double alpha) {
        return alpha - Math.PI * Math.rint(alpha / Math.PI);
    }

    /**
     * @param alpha angle of attack [rad]
     * @return lift coefficient: 2 per radian, a straight line, up to 45 degrees; that of a flat plate from 75 on
     */
    static double lift(final double alpha) {
        final double folded = fold(alpha);
        final double gone = stall(Math.abs(folded));
        return gone == 0.0 ? 2.0 * folded : (1.0 - gone) * 2.0 * folded + gone * Math.sin(2.0 * folded);
    }

    /**
     * @return how fast {@link #lift} grows [1/rad]
     */
    static double liftSlope(final double alpha) {
        final double angle = Math.abs(fold(alpha));
        final double gone = stall(angle);
        if (gone == 0.0) {
            return 2.0;
        }
        final double t = Math.max(0.0, Math.min(1.0, (angle - FOLLOWS) / (PUSHED - FOLLOWS)));
        final double going = 6.0 * t * (1.0 - t) / (PUSHED - FOLLOWS);
        return (1.0 - gone) * 2.0 + gone * 2.0 * Math.cos(2.0 * angle) + going * (Math.sin(2.0 * angle) - 2.0 * angle);
    }

    /**
     * @return drag coefficient: grows evenly with the square of the sine of the angle of attack; a sail across the flow is
     * pushed squarely
     */
    static double drag(final double alpha, final Params params) {
        final double sin = Math.sin(alpha);
        final double gone = stall(Math.abs(fold(alpha)));
        final double induced = params.inducedDrag() + gone * Math.max(0.0, SQUARE_PUSH - params.inducedDrag());
        return params.profileDrag() + induced * sin * sin;
    }

    /**
     * @param liftPerSpeed  force produced by one element at {@link #REFERENCE_PITCH}, per m/s of element speed
     *                      [pN / (m/s)]
     * @param profileDrag   drag coefficient at zero angle of attack (relative to the lift normalisation)
     * @param inducedDrag   additional drag coefficient multiplied by {@code sin^2(alpha)}, while the flow follows the
     *                      sail; one across the flow is pushed squarely, that is at least 2
     * @param inPlaneFactor multiplier for the force component in the rotor plane (drag torque / torque reaction).
     *                      0 disables the torque reaction, 1 is physical.
     */
    public record Params(double liftPerSpeed, double profileDrag, double inducedDrag, double inPlaneFactor) {

        /**
         * Normalisation so an element at {@link #REFERENCE_PITCH} produces {@link #liftPerSpeed} per m/s.
         */
        public double normalisation() {
            return 1.0 / lift(REFERENCE_PITCH);
        }
    }

    /**
     * Where a sail is on its rotor and how it stands, whatever the air does. Re-used to avoid allocations in the physics tick.
     */
    public static final class Element {
        /**
         * Unit directions from the rotor axis to the element, and the way it moves when the rotor turns the positive way (right-handed about
         * the axis)
         */
        private final Vector3d radial = new Vector3d();
        private final Vector3d tangent = new Vector3d();
        private double radius;
        private double height;
        private double pitch;
        private boolean blade;

        /**
         * @param position world position of the element [m]
         * @param normal   world normal of the plate (unit length, sign does not matter)
         * @param hub      a world point on the rotor axis [m]
         * @param axis     unit rotor axis: positive pitch pushes along it, whichever way the rotor turns
         */
        public void place(final Vector3dc position, final Vector3dc normal, final Vector3dc hub, final Vector3dc axis) {
            position.sub(hub, this.radial);
            this.height = this.radial.dot(axis);
            this.radial.fma(-this.height, axis);
            this.radius = this.radial.length();
            this.pitch = 0.0;
            this.blade = false;
            if (this.radius < MIN_RADIUS) {
                return;
            }
            this.radial.div(this.radius);
            axis.cross(this.radial, this.tangent);

            // the normal in the plane of the motion and the axis (pitch is a rotation about radial)
            final double up = normal.dot(axis);
            final double ahead = normal.dot(this.tangent);
            // a sail that faces outwards (normal along the radius) is edge-on to every flow we care about
            if (up * up + ahead * ahead < 0.25 * 0.25) {
                return;
            }
            // Leading edge raised along the axis <=> normal tilted back against the motion. (A flat plate is the same from both sides: its
            // normal is taken "up" along the axis.)
            this.pitch = up < 0.0 ? Math.atan2(ahead, -up) : Math.atan2(-ahead, up);
            this.blade = true;
        }

        /**
         * @return distance from the rotor axis [m]
         */
        public double radius() {
            return this.radius;
        }

        /**
         * @return how far along the axis it is from the hub [m]
         */
        public double height() {
            return this.height;
        }

        /**
         * @param direction a unit direction across the axis
         * @return the part of the direction to the element along it, 0 for one on the axis
         */
        public double towards(final Vector3dc direction) {
            return this.radius < MIN_RADIUS ? 0.0 : this.radial.dot(direction);
        }

        /**
         * @param speed speed of the element the positive way round, negative for the other way [m/s]
         * @return pitch of the plate relative to the rotor disk [rad]: positive raises the edge that leads then along the rotor axis
         */
        public double pitch(final double speed) {
            return speed < 0.0 ? -this.pitch : this.pitch;
        }

        /**
         * @param speed as for {@link #pitch}
         * @return whether air that streams past with that speed pushes it like a blade
         */
        public boolean works(final double speed) {
            return this.blade && Math.abs(speed) >= STILL;
        }
    }

    /**
     * Mutable result of a blade element evaluation. Re-used to avoid allocations in the physics tick.
     */
    public static final class Result {
        /**
         * World-space force on the element [pN]
         */
        public final Vector3d force = new Vector3d();
        /**
         * Force component along the rotor axis [pN]
         */
        public double thrust;
        /**
         * How much the thrust grows with the pitch [pN/rad]
         */
        public double thrustSlope;
        /**
         * How much the thrust grows with the lift coefficient that air streaming through the disk changes [pN]
         */
        public double thrustPerLift;
        /**
         * Distance from the rotor axis [m]
         */
        public double radius;
        /**
         * Pitch of the plate relative to the rotor disk [rad]. Positive raises the leading edge along the rotor axis.
         */
        public double pitch;
        /**
         * Angle of attack: the pitch less what flapping and the way of the element up or down take from it [rad]
         */
        public double angleOfAttack;
        /**
         * {@code false} if the element produced no force (on the axis, edge-on, not moving...)
         */
        public boolean valid;

        void reset() {
            this.force.zero();
            this.thrust = 0.0;
            this.thrustSlope = 0.0;
            this.thrustPerLift = 0.0;
            this.radius = 0.0;
            this.pitch = 0.0;
            this.angleOfAttack = 0.0;
            this.valid = false;
        }
    }

    /**
     * How strong each sail of a rotor is for the whole rotor to be as strong as a propeller bearing of Create Aeronautics with
     * as many sails. That one makes
     * <pre>
     * thrust = strength * sails^1.5 * RPM
     * </pre>
     * wherever its sails are; it cannot turn them. A rotor whose blades all have {@link #REFERENCE_PITCH} makes the same, and
     * more or less in proportion to its pitch. The sails further out are faster and do more of it.
     *
     * @param strength  thrust of a propeller with a single sail at 1 RPM [pN]
     * @param sails     number of sails of the rotor
     * @param radiusSum their distances from the rotor axis, added up [m]
     * @return {@link Params#liftPerSpeed} for the sails of this rotor [pN / (m/s)]
     */
    public static double liftLikeAPropeller(final double strength, final int sails, final double radiusSum) {
        if (radiusSum < 1.0e-6) {
            return 0.0;
        }
        // at 1 RPM the sails together move at radiusSum * pi / 30
        return strength * Math.pow(sails, 1.5) * 30.0 / Math.PI / radiusSum;
    }

    /**
     * What air that streams through the whole disk does to the lift of its blades: the craft climbs or sinks, or it flies
     * ahead and leans.
     * <p>
     * Pitched blades screw through the air with the speed {@code pitch * turning}. A rotor that goes after its thrust bites
     * less, and no more at all once it is as fast as that screw: every pitch has its own climb speed. One that is pushed back
     * bites more. This is what the blade elements give, but by them alone flat blades would hold a falling craft too, the air
     * from below meets them at an angle. Real rotors do that when they turn without a motor; these ones need little more than
     * a degree of pitch to hover, and without any pitch a craft came down with 1.8 m/s, as on a parachute. So a slow stream
     * works through the pitch only: that keeps the thrust between none and twice what it is at rest,
     * <pre>
     * s = along / (pitch * turning)
     * goes after its thrust: thrust at rest * (1 - s), none from s = 1 on
     * is pushed back:        thrust at rest * (1 + |s| / (1 + |s|))
     * </pre>
     * To that comes what a stream does that is faster than the screw, {@link #windmill}: it holds a falling craft with flat blades
     * at the speed of a real one that comes down with its lever all the way down. The torque of the rotor does not change
     * with either.
     *
     * @param collective pitch the blades share [rad]
     * @param along      speed of the rotor through the air along its axis [m/s]
     * @param turning    mean speed the rotor gives its sails [m/s]
     * @param windmill   how strong {@link #windmill} is: 1 as it is meant to be, 0 for flat blades that never push
     * @return change of the lift coefficient, the same for every blade
     */
    public static double throughFlow(final double collective, final double along, final double turning, final double windmill) {
        final double screw = Math.abs(collective) * turning;
        final double speed = Math.abs(along);
        if (speed < 1.0e-9) {
            return 0.0;
        }
        final double share = along * collective > 0.0 ? Math.min(1.0, speed / screw) : speed / (screw + speed);
        return -Math.signum(along) * (Math.abs(lift(collective)) * share + windmill * windmill(excess(collective, along, turning), turning));
    }

    /**
     * @return how much faster the air streams through the disk than the blades screw through it: all of its speed if it pushes
     * the rotor back [m/s]
     */
    private static double excess(final double collective, final double along, final double turning) {
        final double speed = Math.abs(along);
        return along * collective > 0.0 ? Math.max(0.0, speed - Math.abs(collective) * turning) : speed;
    }

    /**
     * What a fast stream does by itself, like wind to a windmill. The force grows with the square of its speed, as the drag of
     * everything does, and hardly depends on how fast the rotor turns, as long as that is faster than the stream. A slow one
     * cannot hold it, and one that stands still does nothing.
     *
     * @return lift coefficient
     */
    private static double windmill(final double excess, final double turning) {
        return excess > 0.0 ? WINDMILL * excess * excess * turning / (turning * turning + excess * excess) : 0.0;
    }

    /**
     * @return how fast {@link #windmill} grows with the stream [1 / (m/s)]
     */
    private static double windmillSlope(final double excess, final double turning) {
        final double squares = turning * turning + excess * excess;
        return excess > 0.0 ? 2.0 * WINDMILL * excess * turning * turning * turning / (squares * squares) : 0.0;
    }

    /**
     * @return lift coefficient that {@link #throughFlow} takes away per speed along the rotor axis [1 / (m/s)]
     */
    public static double throughFlowDamping(final double collective, final double along, final double turning, final double windmill) {
        final double screw = Math.abs(collective) * turning;
        final double speed = Math.abs(along);
        final double byItself = windmill * windmillSlope(excess(collective, along, turning), turning);
        if (screw < 1.0e-9) {
            return byItself;
        }
        if (along * collective > 0.0) {
            return (speed < screw ? Math.abs(lift(collective)) / screw : 0.0) + byItself;
        }
        return Math.abs(lift(collective)) * screw / ((screw + speed) * (screw + speed)) + byItself;
    }

    /**
     * What the blades of a rotor push together.
     *
     * @param collective pitch of this rotor, up to 45 degrees both ways [rad]
     * @param shared     pitch the rotors of the craft share that push along the same line, this one among them [rad]
     * @param along      speed of the rotor through the air along its axis [m/s]
     * @param turning    mean speed the rotor gives its sails [m/s]
     * @param windmill   how strong {@link #windmill} is: 1 as it is meant to be, 0 for flat blades that never push
     * @return thrust, relative to that at {@link #REFERENCE_PITCH} in air that stands still
     */
    public static double thrust(final double collective, final double shared, final double along, final double turning, final double windmill) {
        return (lift(collective) + throughFlow(shared, along, turning, windmill)) / lift(REFERENCE_PITCH);
    }

    /**
     * The other way round: the pitch the rotors of a craft share that push along the same line, when some of them (or all)
     * are to give a certain thrust. That of each of them follows with {@link #pitchFor}.
     *
     * @param mean    the mean pitch there would be in air that stands still: that of the ones with a thrust to give by
     *                {@link #pitchFor} without a stream, that of the others as it is, by how strong they are [rad]
     * @param part    how much of the strength of all these rotors is that of the ones with a thrust to give, 0..1
     * @param along   speed of the rotors through the air along their axis [m/s]
     * @param turning mean speed the rotors give their sails [m/s]
     * @param windmill see {@link #throughFlow}
     * @return the pitch they share [rad]
     */
    public static double sharedPitchFor(final double mean, final double part, final double along, final double turning, final double windmill) {
        // the pitch at which the blades screw through the air as fast as it streams
        final double stream = turning > 1.0e-9 ? Math.abs(along) / turning : 0.0;
        if (stream == 0.0) {
            return mean;
        }
        // positive: the way the stream pushes
        final double way = -Math.signum(along);
        final double given = way * mean - 0.5 * part * windmill * windmill(Math.abs(along), turning);
        if (given >= 0.0) {
            // they are pushed back: pitch * (1 + part * stream / (pitch + stream)) = given
            final double half = 0.5 * (given - (1.0 + part) * stream);
            return way * (half + Math.sqrt(half * half + given * stream));
        }
        // they go after their thrust: pitch - part * (min(pitch, stream) + windmill / 2) = against
        final double against = -way * mean;
        if (against >= (1.0 - part) * stream) {
            return -way * (against + part * stream);
        }
        // (slower than the stream, both parts of it change with the pitch; the left side only grows)
        double low = 0.0;
        double high = stream;
        for (int i = 0; i < 50; i++) {
            final double pitch = 0.5 * (low + high);
            final double excess = Math.abs(along) - pitch * turning;
            if ((1.0 - part) * pitch - 0.5 * part * windmill * windmill(excess, turning) < against) {
                low = pitch;
            } else {
                high = pitch;
            }
        }
        return -way * 0.5 * (low + high);
    }

    /**
     * @param thrust  thrust the rotor is to give, relative to that at {@link #REFERENCE_PITCH} in air that stands still
     * @param shared  pitch the rotors of the craft share then ({@link #sharedPitchFor})
     * @param along   speed of the rotor through the air along its axis [m/s]
     * @param turning mean speed the rotor gives its sails [m/s]
     * @param windmill see {@link #throughFlow}
     * @return the pitch of its blades for that, while the flow follows them (up to 45 degrees) [rad]
     */
    public static double pitchFor(final double thrust, final double shared, final double along, final double turning, final double windmill) {
        return 0.5 * (thrust * lift(REFERENCE_PITCH) - throughFlow(shared, along, turning, windmill));
    }

    /**
     * How much harder one of two rotors has to work than the other for a torque about their axis.
     *
     * @param torque   drag torque the first one should have more than the second [Nm]
     * @param strength drag torque of one of them per square of the sine of its pitch, see {@link Params#inducedDrag} [Nm]
     * @param pitch    pitch of both without the difference [rad]
     * @param fades    how much less the difference does the greater it is, per radian of it: with the stronger one pitched further, both need less
     *                 pitch for the same lift. 0 for two that are alike.
     * @param least    pitch below which the difference goes to zero instead of growing without end: blades without pitch have
     *                 no torque to give [rad]
     * @return pitch the first one needs more than the second [rad]
     */
    public static double differentialFor(final double torque, final double strength, final double pitch, final double fades, final double least) {
        // sin^2(pitch + d/2) - sin^2(pitch - d/2) = sin(2 pitch) sin(d)
        final double grip = Math.sin(2.0 * pitch);
        if (!(strength > 1.0e-9) || grip == 0.0) {
            return 0.0;
        }
        final double soft = Math.sin(2.0 * least);
        final double firm = Math.max(grip * grip, soft * soft) / grip;
        // firm * sin(d) - fades * sin(d)^2 is to be this: the smaller one of the differences that do it, or the one that does the most
        final double asked = torque / strength;
        final double room = firm * firm - 4.0 * fades * asked;
        final double sin = room > 0.0 ? 2.0 * asked / (firm + Math.copySign(Math.sqrt(room), firm)) : 0.5 * firm / fades;
        return Math.asin(Math.max(-1.0, Math.min(1.0, sin)));
    }

    /**
     * @param way  whether the first one is to have more drag torque (1), or the second (-1)
     * @param most the greatest difference between them [rad]
     * @return the most drag torque one of them can have more than the other then [Nm], see {@link #differentialFor}
     */
    public static double mostByDifferential(final int way, final double strength, final double pitch, final double fades, final double most) {
        final double grip = Math.abs(Math.sin(2.0 * pitch));
        final double loses = way * fades;
        final double sin = 2.0 * loses * Math.sin(most) > grip ? 0.5 * grip / loses : Math.sin(most);
        return strength * (grip - loses * sin) * sin;
    }

    /**
     * Computes the aerodynamic force on a single blade element, without flapping correction and air through the disk.
     *
     * @see #compute(Element, Vector3dc, Vector3dc, double, double, double, Params, Result)
     */
    public static boolean compute(final Vector3dc position, final Vector3dc normal, final Vector3dc hub, final Vector3dc axis,
                                  final Vector3dc velocity, final double airPressure, final Params params, final Result out) {
        final Element element = new Element();
        element.place(position, normal, hub, axis);
        return compute(element, axis, velocity, 0.0, 0.0, airPressure, params, out);
    }

    /**
     * Computes the aerodynamic force on a single blade element.
     *
     * @param element           where it is and how it stands
     * @param axis              unit rotor axis, as for {@link Element#place}
     * @param velocity          velocity of the element relative to the air, without the speed of the whole rotor along its
     *                          axis (see {@link #throughFlow}) [m/s]
     * @param flapPitchRad      pitch taken away by flapping [rad]: a flapping blade rises where it has more pitch
     *                          until its angle of attack is back to normal, so the cyclic pitch tilts the rotor disk
     *                          (and its thrust) instead of changing the lift of the blade
     * @param throughFlow       what the air streaming through the disk changes of the lift coefficient, from
     *                          {@link #throughFlow}
     * @param airPressure       air pressure multiplier (1 at sea level)
     * @param params            model coefficients
     * @param out               result
     * @return {@code out.valid}
     */
    public static boolean compute(final Element element, final Vector3dc axis, final Vector3dc velocity, final double flapPitchRad,
                                  final double throughFlow, final double airPressure, final Params params, final Result out) {
        out.reset();
        out.radius = element.radius;

        final double vt = velocity.dot(element.tangent);
        if (!element.works(vt)) {
            return false;
        }

        // along the way the element actually moves, and along the axis
        final double vx = Math.abs(vt);
        final double vy = velocity.dot(axis);

        out.pitch = element.pitch(vt);
        final double alpha = out.pitch - flapPitchRad - Math.atan2(vy, vx);
        out.angleOfAttack = alpha;

        final double speed = Math.sqrt(vx * vx + vy * vy);
        final double scale = params.liftPerSpeed() * speed * params.normalisation() * airPressure;
        // (air through the disk does nothing to a sail that stands across the disk)
        final double follows = 1.0 - stall(Math.abs(fold(alpha)));
        final double lift = scale * (lift(alpha) + follows * throughFlow);
        final double drag = scale * drag(alpha, params);

        // 2D section frame: x = motion, y = axis
        final double ux = vx / speed;
        final double uy = vy / speed;

        // lift is perpendicular to the element velocity, drag opposes it
        final double fx = lift * -uy - drag * ux;
        final double fy = lift * ux - drag * uy;

        out.force.set(element.tangent).mul(Math.signum(vt) * fx * params.inPlaneFactor()).fma(fy, axis);
        out.thrust = fy;
        out.thrustSlope = scale * liftSlope(alpha) * ux;
        out.thrustPerLift = scale * follows * ux;
        out.valid = true;
        return true;
    }

    /**
     * How much of a blade a sail is: 1 as long as the rotor moves it much faster than the craft does, 0 for a sail that is
     * only carried along by the craft.
     *
     * @param turning speed the rotor gives the sail [m/s]
     * @param carried speed the craft gives it, without that of the whole rotor along its axis [m/s]
     */
    public static double bladeShare(final double turning, final double carried) {
        final double byRotor = turning * turning * turning * turning;
        final double byCraft = carried * carried * carried * carried;
        return byCraft > 0.0 ? byRotor / (byRotor + byCraft) : 1.0;
    }

    /**
     * Mixes the force of a sail that works as a blade, as it is in {@code out}, with that of the same sail at rest: Sable
     * pushes a symmetric sail squarely, by its drag times the speed at which the air meets it.
     *
     * @param normal      world normal of the plate (unit length, sign does not matter)
     * @param velocity    velocity of the element relative to the air, as for {@link #compute} without the speed of the whole
     *                    rotor along its axis: a craft falls like a stone with its rotors stopped [m/s]
     * @param share       how much of a blade it is, see {@link #bladeShare}
     * @param drag        drag of the sail at rest [pN / (m/s)]
     * @param airPressure air pressure multiplier (1 at sea level)
     */
    public static void rest(final Vector3dc normal, final Vector3dc velocity, final Vector3dc axis, final double share,
                            final double drag, final double airPressure, final Result out) {
        out.force.mul(share).fma(-(1.0 - share) * drag * airPressure * normal.dot(velocity), normal);
        out.thrust = out.force.dot(axis);
        out.thrustSlope *= share;
        out.thrustPerLift *= share;
        out.valid = true;
    }

    /**
     * Rotates {@code vector} about the unit {@code axis} by {@code angleRad} (right-handed), in place.
     */
    public static Vector3d rotateAbout(final Vector3d vector, final Vector3dc axis, final double angleRad) {
        if (angleRad == 0.0) {
            return vector;
        }
        final double cos = Math.cos(angleRad);
        final double sin = Math.sin(angleRad);
        final double dot = vector.dot(axis);
        final double cx = axis.y() * vector.z - axis.z() * vector.y;
        final double cy = axis.z() * vector.x - axis.x() * vector.z;
        final double cz = axis.x() * vector.y - axis.y() * vector.x;
        return vector.set(
                vector.x * cos + cx * sin + axis.x() * dot * (1 - cos),
                vector.y * cos + cy * sin + axis.y() * dot * (1 - cos),
                vector.z * cos + cz * sin + axis.z() * dot * (1 - cos)
        );
    }
}
