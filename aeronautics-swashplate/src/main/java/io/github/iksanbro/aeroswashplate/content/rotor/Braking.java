package io.github.iksanbro.aeroswashplate.content.rotor;

/**
 * Takes something where it should be, no faster than it can stop there.
 * <p>
 * What a flight computer holds a height or a heading with asks for a force by how far off that is, without end. What has far to go gets all there is
 * until shortly before it is there, flies past it, and swings to and fro. So it gets no faster than it can brake on the way that is left. Close to
 * its place, and wherever it does not come to that, it does what the computer says.
 * <p>
 * Has no Minecraft dependencies so it can be unit tested.
 */
final class Braking {
    /**
     * It goes after that speed at least this soon [1/s], and for the last bit of its way it needs this long
     */
    private static final double SOON = 2.0;

    private Braking() {
    }

    /**
     * @param asked   how the computer wants the speed to change [m/s^2]
     * @param left    how far it is, with the sign of the way there [m]
     * @param speed   how fast it goes [m/s]
     * @param soon    how soon the computer goes after a speed that is not right [1/s]
     * @param brakes  how hard it can brake [m/s^2]
     * @param fastest no faster than this [m/s]
     * @return how the speed may change [m/s^2]
     */
    static double limit(final double asked, final double left, final double speed, final double soon, final double brakes, final double fastest) {
        final double way = Math.signum(left);
        return left == 0.0 ? asked : way * Math.min(way * asked, way * towards(left, speed, soon, brakes, fastest));
    }

    /**
     * @return how the speed changes of what is to be there as soon as it can, and stop [m/s^2]
     */
    static double towards(final double left, final double speed, final double soon, final double brakes, final double fastest) {
        final double way = left < 0.0 ? -1.0 : 1.0;
        final double goes = way * speed;
        final double allowed = allowed(left, brakes);
        final double slower = allowed < fastest && goes > 0.0 ? brakes / (allowed + brakes / SOON) * goes : 0.0;
        return way * (Math.max(SOON, soon) * (Math.min(fastest, allowed) - goes) - slower);
    }

    /**
     * @return the speed that is gone at the end if it gets slower evenly, and at last by the way that is left [m/s]
     */
    static double allowed(final double left, final double brakes) {
        final double last = brakes / SOON;
        return Math.sqrt(2.0 * brakes * Math.abs(left) + last * last) - last;
    }

    /**
     * @return how far something goes on that is this fast, until it stops [m]
     */
    static double stops(final double speed, final double brakes) {
        return speed > 0.0 ? speed * (speed + 2.0 * brakes / SOON) / (2.0 * brakes) : 0.0;
    }
}
