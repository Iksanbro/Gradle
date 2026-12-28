package io.github.iksanbro.aeroswashplate.content.rotor;

/**
 * How fast a craft may fly across the ground for its rotors to carry it.
 * <p>
 * On one side of a rotor the craft takes the blades along through the air, on the other side it holds them back. The closer its speed comes to that
 * of the blades, the less they lift ({@link BladeElementModel#bladeShare}). With 64 RPM that takes a quarter of the lift at 12 m/s, and rotors that
 * hardly turn let a craft drop that is told to hurry. So it only flies as fast as leaves its rotors enough of what they can lift.
 * <p>
 * Has no Minecraft dependencies so it can be unit tested.
 */
final class Headway {
    /**
     * The rotors keep at least this part of their strength, and can lift so many times what they have to carry
     */
    private static final double LEAST_SHARE = 0.5;
    private static final double SPARE = 1.5;
    /**
     * Rotors that hardly carry the craft standing still keep this much of their strength: it can go somewhere at least
     */
    private static final double MOST_SHARE = 0.95;
    /**
     * How soon it comes to that speed [1/s]
     */
    private static final double SOON = 1.0;

    private Headway() {
    }

    /**
     * @param turning mean speed the rotors give their sails [m/s]
     * @param lifts   the most they can lift standing still [pN]
     * @param carries what they have to lift for the craft to keep its height [pN]
     * @return the fastest it may fly [m/s]
     */
    static double most(final double turning, final double lifts, final double carries) {
        final double share = Math.max(LEAST_SHARE, Math.min(MOST_SHARE, SPARE * carries / lifts));
        // the speed at which that much of a blade is left: turning^4 / (turning^4 + speed^4) = share
        return turning * Math.pow((1.0 - share) / share, 0.25);
    }

    /**
     * @param most  the fastest it may fly [m/s]
     * @param speed how fast it flies [m/s]
     * @return the most it may get faster by the way it flies, negative if it has to slow down [m/s^2]
     */
    static double speedsUp(final double most, final double speed) {
        return SOON * (most - speed);
    }
}
