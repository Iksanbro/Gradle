package io.github.iksanbro.aeroswashplate.content.swashplate;

import org.joml.Vector3dc;

/**
 * How a ring stands: a flat plate that is moved towards the rotor and tilted. It is worked out once, and then tells for every blade and
 * every link how far the ring is moved there.
 *
 * @param height how far the middle of the ring is moved towards the rotor (negative: away from it) [blocks]
 * @param x      how much further it is moved on the side that this axis of the block points to, for a ring with a radius of one [blocks]
 * @param y      the same for this axis
 * @param z      the same for this axis
 */
public record RingPlane(double height, double x, double y, double z) {
    /**
     * A ring that stands as it was built
     */
    public static final RingPlane LEVEL = new RingPlane(0.0, 0.0, 0.0, 0.0);

    /**
     * @param pitch the pitch the ring asks of the blades
     */
    static RingPlane of(final SwashplateState pitch) {
        final Vector3dc cyclic = pitch.cyclicDeg();
        return new RingPlane(lift(pitch.collectiveDeg()), lift(cyclic.x()), lift(cyclic.y()), lift(cyclic.z()));
    }

    /**
     * @param degrees pitch of a blade
     * @return how far the ring is moved for that [blocks]
     */
    static double lift(final double degrees) {
        return RingBlockEntity.RING_ARM * Math.toRadians(degrees);
    }

    /**
     * @param degrees collective pitch
     * @return this ring moved further by as much
     */
    RingPlane raised(final double degrees) {
        return degrees == 0.0 ? this : new RingPlane(this.height + lift(degrees), this.x, this.y, this.z);
    }

    /**
     * @return a ring that moves opposite to this one
     */
    RingPlane mirrored() {
        return new RingPlane(-this.height, -this.x, -this.y, -this.z);
    }

    /**
     * @param before       how the ring stood in the last tick
     * @param partialTicks how much of the way from there to this one it has gone, 0..1
     */
    RingPlane since(final RingPlane before, final float partialTicks) {
        return new RingPlane(between(before.height, this.height, partialTicks), between(before.x, this.x, partialTicks),
                between(before.y, this.y, partialTicks), between(before.z, this.z, partialTicks));
    }

    private static double between(final double before, final double now, final float partialTicks) {
        return before * (1.0f - partialTicks) + now * partialTicks;
    }

    /**
     * @param direction unit direction from the axis across the ring, in the frame of the block
     * @return how far the ring is moved towards the rotor there (negative: away from it) [blocks]
     */
    public double at(final Vector3dc direction) {
        return this.height + this.x * direction.x() + this.y * direction.y() + this.z * direction.z();
    }
}
