package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;

/**
 * How fast the heading itself turns that a craft is to have: it does on a curve, or after something that flies round it.
 * <p>
 * A craft that is to stop at its heading ({@link Braking}) has to know that, or it would stay behind. Only how far it still has to turn is known,
 * and how it has turned.
 * <p>
 * Has no Minecraft dependencies so it can be unit tested.
 */
final class HeadingRate {
    /**
     * It takes so long to find out [s]. The heading comes from a terminal that says a new one once per tick.
     */
    private static final double TAKES = 0.2;
    /**
     * One that is further than this from the last one is another one [rad]
     */
    private static final double LEAPS = Math.toRadians(5.0);
    /**
     * After so many ticks what was known is out of date
     */
    private static final long FRESH = 2;

    private final Quaterniond was = new Quaterniond();
    private double left = Double.NaN;
    private double rate;
    private long looked = Long.MIN_VALUE / 2;

    void reset() {
        this.left = Double.NaN;
        this.rate = 0.0;
    }

    /**
     * Once per physics step.
     *
     * @param left     how far the craft has to turn to its heading [rad]
     * @param attitude how the craft stands in the world
     * @param axis     what it turns about, the right-handed way, in its own frame
     * @return how fast that heading turns [rad/s]
     */
    double follow(final double left, final Quaterniondc attitude, final Vector3dc axis, final long gameTime, final double timeStep) {
        if (gameTime - this.looked > FRESH) {
            this.reset();
        }
        this.looked = gameTime;
        final Quaterniond turned = this.was.conjugate(new Quaterniond()).mul(attitude);
        final double about = 2.0 * Math.signum(turned.w == 0.0 ? 1.0 : turned.w) * (turned.x * axis.x() + turned.y * axis.y() + turned.z * axis.z());
        final double moved = Math.IEEEremainder(left - this.left + about, 2.0 * Math.PI);
        this.was.set(attitude);
        this.left = left;
        if (Math.abs(moved) < LEAPS) {
            this.rate += (moved / timeStep - this.rate) * (1.0 - Math.exp(-timeStep / TAKES));
        }
        return this.rate;
    }
}
