package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Blade-element aerodynamics for a single sail block on a rotor.
 * <p>
 * Every sail is treated as a thin flat plate (a "blade element") sitting at some radius from the rotor axis.
 * Its aerodynamic force depends on:
 * <ul>
 *     <li>the speed of the element through the air (mostly {@code omega * r});</li>
 *     <li>its <b>pitch</b>: the angle between the plate and the rotor disk, measured around the radial direction.
 *     This is read from the real, current orientation of the block, so a blade that is physically rotated
 *     (for example by a blade pitch bearing driven by a swashplate) changes its lift;</li>
 *     <li>the inflow angle: climbing along the thrust direction lowers the angle of attack, descending raises it.</li>
 * </ul>
 * Create sails are traditionally built flat in the rotor plane, so a configurable <i>base pitch</i> is added to every
 * element. With zero geometric pitch the rotor therefore behaves like an ordinary Create propeller, and real blade
 * rotation is added on top of that.
 * <p>
 * Like Sable's sail lift and Aeronautics' propellers, the force scales <b>linearly</b> with speed (not quadratically),
 * which keeps rotors at different RPM well behaved. Lift uses the flat plate curve {@code CL = sin(2 alpha)} normalised
 * so that an untwisted element at the base pitch produces exactly {@code liftPerSpeed * speed}.
 * <p>
 * This class has no Minecraft dependencies so it can be unit tested.
 */
public final class BladeElementModel {

    /**
     * Elements closer than this to the axis are ignored (the hub).
     */
    public static final double MIN_RADIUS = 0.3;

    private BladeElementModel() {
    }

    /**
     * @param liftPerSpeed  force produced by one element at base pitch, per m/s of element speed [pN / (m/s)]
     * @param basePitchRad  virtual pitch of a sail that lies flat in the rotor disk [rad]
     * @param profileDrag   drag coefficient at zero angle of attack (relative to the lift normalisation)
     * @param inducedDrag   additional drag coefficient multiplied by {@code sin^2(alpha)}
     * @param inPlaneFactor multiplier for the force component in the rotor plane (drag torque / torque reaction).
     *                      0 disables torque reaction and autorotation, 1 is physical.
     */
    public record Params(double liftPerSpeed, double basePitchRad, double profileDrag, double inducedDrag,
                         double inPlaneFactor) {

        /**
         * Normalisation so an element at {@link #basePitchRad} produces {@link #liftPerSpeed} per m/s.
         * The base pitch is clamped to a small minimum to avoid dividing by zero.
         */
        public double normalisation() {
            final double reference = Math.max(Math.abs(this.basePitchRad), Math.toRadians(5.0));
            return 1.0 / Math.sin(2.0 * reference);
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
         * Distance from the rotor axis [m]
         */
        public double radius;
        /**
         * Geometric pitch of the plate relative to the rotor disk [rad]. Positive raises the leading edge towards
         * the thrust reference direction.
         */
        public double geometricPitch;
        /**
         * Pitch of the element: geometric pitch plus base and extra pitch, before the flapping correction [rad]
         */
        public double pitch;
        /**
         * Angle of attack after inflow [rad]
         */
        public double angleOfAttack;
        /**
         * How much the torque of the element about the rotor axis grows with its pitch [pN m / rad], right-handed about
         * the axis: what more pitch on every blade does to the torque the drive works against
         */
        public double axialTorqueSlope;
        /**
         * {@code false} if the element produced no force (on the axis, edge-on, not moving...)
         */
        public boolean valid;

        void reset() {
            this.force.zero();
            this.thrust = 0.0;
            this.radius = 0.0;
            this.geometricPitch = 0.0;
            this.pitch = 0.0;
            this.angleOfAttack = 0.0;
            this.axialTorqueSlope = 0.0;
            this.valid = false;
        }
    }

    private static final ThreadLocal<Vector3d[]> SCRATCH = ThreadLocal.withInitial(() -> new Vector3d[]{
            new Vector3d(), new Vector3d(), new Vector3d(), new Vector3d(), new Vector3d()
    });

    /**
     * Computes the aerodynamic force on a single blade element, without flapping correction.
     *
     * @see #compute(Vector3dc, Vector3dc, Vector3dc, Vector3dc, Vector3dc, Vector3dc, double, double, double, Params, Result)
     */
    public static boolean compute(final Vector3dc position, final Vector3dc normal, final Vector3dc hub,
                                  final Vector3dc axis, final Vector3dc thrustRef, final Vector3dc velocity,
                                  final double extraPitchRad, final double airPressure, final Params params,
                                  final Result out) {
        return compute(position, normal, hub, axis, thrustRef, velocity, extraPitchRad, 0.0, airPressure, params, out);
    }

    /**
     * Computes the aerodynamic force on a single blade element.
     *
     * @param position          world position of the element [m]
     * @param normal            world normal of the plate (unit length, sign does not matter)
     * @param hub               a world point on the rotor axis [m]
     * @param axis              unit rotor axis
     * @param thrustRef         unit vector, {@code +axis} or {@code -axis}: the direction the base pitch pushes in
     * @param velocity          velocity of the element relative to the air [m/s]
     * @param extraPitchRad     additional virtual pitch (e.g. swashplate input for fixed blades) [rad]
     * @param flapPitchRad      pitch taken away by flapping [rad]: a flapping blade rises where it has more pitch
     *                          until its angle of attack is back to normal, so the cyclic pitch tilts the rotor disk
     *                          (and its thrust) instead of changing the lift of the blade
     * @param airPressure       air pressure multiplier (1 at sea level)
     * @param params            model coefficients
     * @param out               result
     * @return {@code out.valid}
     */
    public static boolean compute(final Vector3dc position, final Vector3dc normal, final Vector3dc hub,
                                  final Vector3dc axis, final Vector3dc thrustRef, final Vector3dc velocity,
                                  final double extraPitchRad, final double flapPitchRad, final double airPressure,
                                  final Params params, final Result out) {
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

        // The virtual base pitch (and virtual swashplate pitch) only applies to blades lying close to the disk.
        // cos^2 fades it out smoothly for blades turned edge-on, and keeps the 180 degree symmetry of a flat plate.
        final double cos = Math.cos(geometricPitch);
        final double pitch = geometricPitch + (params.basePitchRad() + extraPitchRad) * cos * cos;
        out.pitch = pitch;

        final double inflowAngle = Math.atan2(vy, vx);
        final double alpha = pitch - flapPitchRad - inflowAngle;
        out.angleOfAttack = alpha;

        final double speed = Math.sqrt(vx * vx + vy * vy);
        final double sinAlpha = Math.sin(alpha);
        final double liftCoefficient = Math.sin(2.0 * alpha);
        final double dragCoefficient = params.profileDrag() + params.inducedDrag() * sinAlpha * sinAlpha;

        final double scale = params.liftPerSpeed() * speed * params.normalisation() * airPressure;
        final double lift = scale * liftCoefficient;
        final double drag = scale * dragCoefficient;

        // 2D section frame: x = motion, y = thrust reference
        final double ux = vx / speed;
        final double uy = vy / speed;

        // lift is perpendicular to the element velocity, drag opposes it
        final double fx = lift * -uy - drag * ux;
        final double fy = lift * ux - drag * uy;

        out.force.set(motion).mul(fx * params.inPlaneFactor()).fma(fy, thrustRef);
        out.thrust = fy;
        // d fx / d alpha; the element moves along +tangent or -tangent, and (radial x tangent) . axis = 1
        final double slope = scale * (-2.0 * Math.cos(2.0 * alpha) * uy - params.inducedDrag() * Math.sin(2.0 * alpha) * ux);
        out.axialTorqueSlope = r * Math.signum(vt) * slope * params.inPlaneFactor();
        out.valid = true;
        return true;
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
