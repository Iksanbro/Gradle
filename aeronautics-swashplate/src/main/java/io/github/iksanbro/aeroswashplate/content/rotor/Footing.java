package io.github.iksanbro.aeroswashplate.content.rotor;

/**
 * Finds out whether a craft stands on something, and has its rotors let go of it there.
 * <p>
 * A flight computer that wants a craft lower than it can go asks for a bit less lift than would keep it in the air, and for no less than that as
 * long as it stands there. Carried like that all but for a few percent of its weight it creeps over the ground, and leans over its edge. A pilot
 * lowers the lever once the craft has touched down: so the rotors stop lifting it altogether, until it is to rise.
 * <p>
 * Has no Minecraft dependencies so it can be unit tested.
 */
final class Footing {
    /**
     * At rest for so long [s], a craft stands on something: on what is right below it, if its rotors are to lift less than this part of what would
     * keep it in the air, or on whatever pushes it up while they do lift no more than that
     */
    static final double CARRIED = 0.97;
    private static final double RESTS = 0.25;
    /**
     * That slow is at rest [m/s], [rad/s]. One that stands does so until it moves so many times faster: it settles as the rotors let go of it.
     */
    private static final double STILL = 0.2;
    private static final double TURNS = 0.1;
    private static final double SETTLES = 3.0;
    /**
     * How soon the rotors let go of it, and how soon they take it up again [s]
     */
    static final double LETS_GO = 0.3;

    private boolean flies;
    private double rested;
    private double holds = 1.0;
    /**
     * What pushes it up and nobody knows about, for what the rotors have to carry, without its ups and downs
     */
    private double held;

    void reset() {
        this.flies = false;
        this.rested = 0.0;
        this.holds = 1.0;
        this.held = 0.0;
    }

    /**
     * @param told    what the rotors are to lift the craft with [pN]
     * @param lift    what they lift it with [pN]
     * @param carries what they would have to lift it with for it to keep its height [pN]
     * @param held    what pushes it up besides all that is known: its speed changes by more than that makes it [pN]
     * @param touches whether something is right below it
     * @param speed   how fast it moves [m/s]
     * @param turning how fast it turns [rad/s]
     */
    void look(final double told, final double lift, final double carries, final double held, final boolean touches, final double speed, final double turning,
              final double timeStep) {
        this.held += (Math.max(-1.0, Math.min(1.0, held / carries)) - this.held) * (1.0 - Math.exp(-timeStep / RESTS));
        final double settles = this.flies ? 1.0 : SETTLES;
        final boolean rests = (touches && told < CARRIED * carries || lift < CARRIED * carries && this.held > 1.0 - CARRIED) && speed < settles * STILL
                && turning < settles * TURNS;
        this.rested = rests ? this.rested + timeStep : 0.0;
        this.flies = !rests || this.flies && this.rested < RESTS;
    }

    /**
     * @return false while the craft stands on something
     */
    boolean flies() {
        return this.flies;
    }

    /**
     * @param lift    what the rotors are to lift the craft with [pN]
     * @param carries what they would have to lift it with for it to keep its height [pN]
     * @return what they lift it with [pN]
     */
    double hold(final double lift, final double carries, final double timeStep) {
        final double goal = this.flies || lift > CARRIED * carries ? 1.0 : 0.0;
        this.holds += (goal - this.holds) * (1.0 - Math.exp(-timeStep / LETS_GO));
        return this.holds * lift;
    }
}
