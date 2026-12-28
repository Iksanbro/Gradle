package io.github.iksanbro.aeroswashplate.content.rotor;

/**
 * Keeps a craft from climbing or sinking faster than it can stop.
 * <p>
 * What holds the height of a craft for a flight computer asks for a force by how far off that height is, without end. A craft that has far to
 * go gets all the thrust there is until shortly before it is there. Thrusters that push both ways may stop it then, a craft that hangs on its
 * rotors has nothing but its weight for that: one that was to rise to 60 m went to 120. So it gets no faster than it can brake on the way that is
 * left ({@link Braking}), and no faster than {@link #FASTEST}.
 * <p>
 * Has no Minecraft dependencies so it can be unit tested.
 */
final class ClimbLimit {
    /**
     * [m/s]
     */
    static final double FASTEST = 15.0;
    /**
     * How much is used of what brakes a craft: on its way up that is gravity, on its way down what its rotors lift more than it weighs. At
     * least this much of gravity, if they hardly carry it.
     */
    private static final double SHARE = 0.5;
    private static final double LEAST = 0.05;
    private ClimbLimit() {
    }

    /**
     * @param asked   how the computer wants the speed to change [m/s^2]
     * @param left    how much higher the craft should be, negative if it should be lower [m]
     * @param climbs  how fast it climbs [m/s]
     * @param soon    how soon the computer goes after a speed that is not right [1/s]
     * @param lifts   the most its rotors can lift, for its weight
     * @param gravity [m/s^2]
     * @return how the speed may change [m/s^2]
     */
    static double limit(final double asked, final double left, final double climbs, final double soon, final double lifts, final double gravity) {
        return Braking.limit(asked, left, climbs, soon, brakes(left < 0.0, lifts, gravity), FASTEST);
    }

    /**
     * @return how the speed of a craft changes that is to be there as soon as it can, and stop [m/s^2]
     */
    static double towards(final double left, final double climbs, final double soon, final double lifts, final double gravity) {
        return Braking.towards(left, climbs, soon, brakes(left < 0.0, lifts, gravity), FASTEST);
    }

    /**
     * @param sinks how fast it goes down [m/s]
     * @return how far down it needs to stop [m]
     */
    static double stops(final double sinks, final double lifts, final double gravity) {
        return Braking.stops(sinks, brakes(true, lifts, gravity));
    }

    private static double brakes(final boolean sinks, final double lifts, final double gravity) {
        return SHARE * gravity * (sinks ? Math.max(LEAST, Math.min(1.0, lifts - 1.0)) : 1.0);
    }
}
