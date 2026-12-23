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
 *     This is read from the real, current orientation of the block, so a blade that is physically rotated
 *     (for example by the link of a rotor mount or a blade pitch bearing) changes its lift. A swashplate can add a
 *     virtual pitch to sails that sit on the rotor itself;</li>
 *     <li>its speed along the axis against the other blades: when the craft tilts, a blade that goes down lifts more and
 *     one that goes up lifts less, which slows every rocking.</li>
 * </ul>
 * A symmetric profile makes no lift at zero angle of attack and pushes the other way at a negative one: negative
 * collective pitch reverses the thrust, like the rotor of an aerobatic helicopter.
 * <p>
 * <b>A rotor with flat blades does not push</b>, however fast the craft moves: air that streams through the whole disk
 * changes how hard pitched blades push, and nothing else ({@link #throughFlow}). A craft without collective pitch falls
 * like a stone.
 * <p>
 * <b>Lift is proportional to the angle of attack</b>, like that of a real blade, as far as the rings can turn one (45
 * degrees): twice the pitch, twice the thrust. An element at {@link #REFERENCE_PITCH} makes exactly
 * {@code liftPerSpeed * speed}. Real blades stall at about 15 degrees; here nothing of the kind happens in the range of
 * the controls, neither the thrust nor the torque changes in a step there. A sail that stands further across the flow is
 * pushed squarely, like any plate.
 * <p>
 * Like Sable's sail lift and Aeronautics' propellers, the force scales <b>linearly</b> with speed (not quadratically),
 * which keeps rotors at different RPM well behaved.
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
        return (1.0 - gone) * 2.0 * folded + gone * Math.sin(2.0 * folded);
    }

    /**
     * @return how fast {@link #lift} grows [1/rad]
     */
    static double liftSlope(final double alpha) {
        final double angle = Math.abs(fold(alpha));
        final double gone = stall(angle);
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
     * Mutable result of a blade element evaluation. Re-used to avoid allocations in the physics tick.
     */
    public static final class Result {
        /**
         * World-space force on the element [pN]
         */
        public final Vector3d force = new Vector3d();
        /**
         * Force component along the thrust reference direction [pN]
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
         * Geometric pitch of the plate relative to the rotor disk [rad]. Positive raises the leading edge towards
         * the thrust reference direction.
         */
        public double geometricPitch;
        /**
         * Pitch of the element: geometric pitch plus virtual pitch, before the flapping correction [rad]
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
            this.geometricPitch = 0.0;
            this.pitch = 0.0;
            this.angleOfAttack = 0.0;
            this.valid = false;
        }
    }

    private static final ThreadLocal<Vector3d[]> SCRATCH = ThreadLocal.withInitial(() -> new Vector3d[]{
            new Vector3d(), new Vector3d(), new Vector3d(), new Vector3d(), new Vector3d()
    });

    /**
     * What air that streams through the whole disk does to the lift of its blades: the craft climbs or sinks, or it flies
     * ahead and leans.
     * <p>
     * Pitched blades screw through the air with the speed {@code pitch * turning}. A rotor that goes after its thrust bites
     * less, and no more at all once it is as fast as that screw: every pitch has its own climb speed. One that is pushed back
     * bites more. This is what the blade elements give, but by them alone flat blades would hold a falling craft too, the air
     * from below meets them at an angle. Real rotors do that when they turn without a motor; these ones need little more than
     * a degree of pitch to hover, and without any pitch a craft came down with 1.8 m/s, as on a parachute. So the stream
     * works through the pitch only: the thrust stays between none and twice what it is at rest,
     * <pre>
     * s = along / (pitch * turning)
     * goes after its thrust: thrust at rest * (1 - s), none from s = 1 on
     * is pushed back:        thrust at rest * (1 + |s| / (1 + |s|))
     * </pre>
     * and blades without pitch never push. The torque of the rotor does not change with it.
     *
     * @param collective pitch the blades share [rad]
     * @param along      speed of the rotor through the air along the thrust reference [m/s]
     * @param turning    mean speed the rotor gives its sails [m/s]
     * @return change of the lift coefficient, the same for every blade
     */
    public static double throughFlow(final double collective, final double along, final double turning) {
        final double screw = Math.abs(collective) * turning;
        final double speed = Math.abs(along);
        if (speed < 1.0e-9) {
            return 0.0;
        }
        final double share = along * collective > 0.0 ? Math.min(1.0, speed / screw) : speed / (screw + speed);
        return -Math.signum(along) * Math.abs(lift(collective)) * share;
    }

    /**
     * @return lift coefficient that {@link #throughFlow} takes away per speed along the thrust reference [1 / (m/s)]
     */
    public static double throughFlowDamping(final double collective, final double along, final double turning) {
        final double screw = Math.abs(collective) * turning;
        final double speed = Math.abs(along);
        if (screw < 1.0e-9) {
            return 0.0;
        }
        if (along * collective > 0.0) {
            return speed < screw ? Math.abs(lift(collective)) / screw : 0.0;
        }
        return Math.abs(lift(collective)) * screw / ((screw + speed) * (screw + speed));
    }

    /**
     * Computes the aerodynamic force on a single blade element, without flapping correction and air through the disk.
     *
     * @see #compute(Vector3dc, Vector3dc, Vector3dc, Vector3dc, Vector3dc, Vector3dc, double, double, double, double, Params, Result)
     */
    public static boolean compute(final Vector3dc position, final Vector3dc normal, final Vector3dc hub,
                                  final Vector3dc axis, final Vector3dc thrustRef, final Vector3dc velocity,
                                  final double extraPitchRad, final double airPressure, final Params params,
                                  final Result out) {
        return compute(position, normal, hub, axis, thrustRef, velocity, extraPitchRad, 0.0, 0.0, airPressure, params, out);
    }

    /**
     * Computes the aerodynamic force on a single blade element.
     *
     * @param position          world position of the element [m]
     * @param normal            world normal of the plate (unit length, sign does not matter)
     * @param hub               a world point on the rotor axis [m]
     * @param axis              unit rotor axis
     * @param thrustRef         unit vector, {@code +axis} or {@code -axis}: the direction positive pitch pushes in
     * @param velocity          velocity of the element relative to the air, without the speed of the whole rotor along its
     *                          axis (see {@link #throughFlow}) [m/s]
     * @param extraPitchRad     virtual pitch (swashplate input for sails on the rotor itself) [rad]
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
    public static boolean compute(final Vector3dc position, final Vector3dc normal, final Vector3dc hub,
                                  final Vector3dc axis, final Vector3dc thrustRef, final Vector3dc velocity,
                                  final double extraPitchRad, final double flapPitchRad, final double throughFlow,
                                  final double airPressure, final Params params, final Result out) {
        out.reset();

        final Vector3d[] s = SCRATCH.get();
        final Vector3d radial = s[0];
        final Vector3d tangent = s[1];
        final Vector3d motion = s[2];
        final Vector3d plate = s[3];

        // radial direction from the axis to the element
        position.sub(hub, radial);
        radial.fma(-radial.dot(axis), axis);
        final double r = radial.length();
        out.radius = r;

        if (r < MIN_RADIUS) {
            return false;
        }
        radial.div(r);

        // tangential direction for positive (right-handed) rotation about the axis
        axis.cross(radial, tangent);

        final double vt = velocity.dot(tangent);
        if (Math.abs(vt) < 1.0e-4) {
            return false;
        }

        // direction the element actually moves in
        tangent.mul(Math.signum(vt), motion);
        final double vx = Math.abs(vt);
        final double vy = velocity.dot(thrustRef);

        // project the plate normal onto the plane spanned by the motion and the axis (pitch is a rotation about radial)
        plate.set(normal).fma(-normal.dot(radial), radial);
        final double plateLength = plate.length();

        // sail faces outwards (normal along the radius): it is edge-on to every flow we care about
        if (plateLength < 0.25) {
            return false;
        }
        plate.div(plateLength);

        // a flat plate is symmetric, make the normal point "up" along the thrust reference
        if (plate.dot(thrustRef) < 0.0) {
            plate.negate();
        }

        // leading edge raised towards the thrust reference <=> normal tilted back against the motion
        final double geometricPitch = Math.atan2(-plate.dot(motion), plate.dot(thrustRef));
        out.geometricPitch = geometricPitch;

        // The virtual swashplate pitch only applies to blades lying close to the disk. cos^2 fades it out smoothly for
        // blades turned edge-on, and keeps the 180 degree symmetry of a flat plate.
        final double cos = Math.cos(geometricPitch);
        final double pitch = geometricPitch + extraPitchRad * cos * cos;
        out.pitch = pitch;

        final double alpha = pitch - flapPitchRad - Math.atan2(vy, vx);
        out.angleOfAttack = alpha;

        final double speed = Math.sqrt(vx * vx + vy * vy);
        final double scale = params.liftPerSpeed() * speed * params.normalisation() * airPressure;
        // (air through the disk does nothing to a sail that stands across the disk)
        final double follows = 1.0 - stall(Math.abs(fold(alpha)));
        final double lift = scale * (lift(alpha) + follows * throughFlow);
        final double drag = scale * drag(alpha, params);

        // 2D section frame: x = motion, y = thrust reference
        final double ux = vx / speed;
        final double uy = vy / speed;

        // lift is perpendicular to the element velocity, drag opposes it
        final double fx = lift * -uy - drag * ux;
        final double fy = lift * ux - drag * uy;

        out.force.set(motion).mul(fx * params.inPlaneFactor()).fma(fy, thrustRef);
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
     *                    rotor along its axis: a craft falls like a stone with its rotors stopped, too [m/s]
     * @param share       how much of a blade it is, see {@link #bladeShare}
     * @param drag        drag of the sail at rest [pN / (m/s)]
     * @param airPressure air pressure multiplier (1 at sea level)
     */
    public static void rest(final Vector3dc normal, final Vector3dc velocity, final Vector3dc thrustRef, final double share,
                            final double drag, final double airPressure, final Result out) {
        out.force.mul(share).fma(-(1.0 - share) * drag * airPressure * normal.dot(velocity), normal);
        out.thrust = out.force.dot(thrustRef);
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
