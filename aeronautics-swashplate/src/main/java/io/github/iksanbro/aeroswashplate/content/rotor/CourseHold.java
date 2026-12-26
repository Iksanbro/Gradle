package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Quaterniond;
import org.joml.Vector2d;
import org.joml.Vector2dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Flies a craft that can only lift: its rotors push along the mast, so to be pushed to a side it has to lean there, like every
 * helicopter and drone does.
 * <p>
 * An autopilot that thinks of thrusters asks for a force. This finds how the craft has to lean for its lift to be that force, and how
 * much lift that takes:
 * <ul>
 *     <li><b>Height first.</b> Whatever the craft does on its way over, the part of the lift that carries it stays what it should be. It
 *     leans no further than its rotors can carry it.</li>
 *     <li><b>Ahead of time.</b> The craft needs a moment to lean, and is asked for less and less force as it gets up to speed. It leans for
 *     the force it will be asked for when it is there. Without that it would swing about its goal.</li>
 *     <li><b>What the rotors really do.</b> Their lift is not quite along the mast: the disks lean to hold a craft whose weight is not under
 *     them. A craft that leaned its mast right would drift, so it leans by that much less or more. And the air drags the rotors back: they push
 *     against that too.</li>
 *     <li><b>What else is there.</b> A balloon that carries a part of the craft, sails on its hull, a load: nobody tells about them. They show
 *     in how the craft moves, and the rotors make up for them.</li>
 * </ul>
 * The top of the craft is its y-axis. Has no Minecraft dependencies so it can be unit tested.
 */
public final class CourseHold {
    /**
     * A craft that has the lift for it leans up to this far, one that has not still this far [rad]: there that takes hardly any lift
     */
    public static final double MOST_LEAN = Math.toRadians(25.0);
    private static final double LEAST_LEAN = Math.toRadians(10.0);
    /**
     * The part of the weight that is carried at least, and what counts as carrying the craft before all of the rest may go to the side
     */
    private static final double LEAST_LIFT = 0.25;
    private static final double CARRIED = 1.05;
    /**
     * How far ahead it leans [s], over how long it looks at how the force changes [s], and the fastest change that is not a new goal, for
     * the weight of the craft [1/s]
     */
    private static final double AHEAD = 0.6;
    private static final double SMOOTH = 0.1;
    private static final double FASTEST = 0.5;
    /**
     * How slowly it learns where to the disks lean to hold the craft [s], and how far off that may be [rad]
     */
    private static final double LEARNING = 1.0;
    private static final double MOST_OFF = Math.toRadians(12.0);
    /**
     * How soon it knows the drag of the rotors [s]
     */
    private static final double DRAG = 0.2;
    /**
     * How soon it finds out what else pushes the craft [s], and how much of that it makes up for, across the ground and against gravity, for the
     * weight of the craft (a wall may push back as hard as it likes)
     */
    private static final double FINDING = 1.5;
    private static final double MOST_ASIDE = 0.15;
    private static final double MOST_UP = 0.6;

    /**
     * The craft as it is now, world space.
     */
    public static final class Craft {
        /**
         * How it is turned
         */
        public final Quaterniond attitude = new Quaterniond();
        /**
         * How fast it moves [m/s]
         */
        public final Vector3d speed = new Vector3d();
        /**
         * Against gravity, of length one
         */
        public final Vector3d up = new Vector3d(0.0, 1.0, 0.0);
        /**
         * What the rotors move [kpg], what that weighs, and the most they can lift along the mast [pN]
         */
        public double mass;
        public double weight;
        public double most;
        /**
         * The lift of its rotors in the last step, and what the air dragged them back with [pN]
         */
        public final Vector3d lift = new Vector3d();
        public final Vector3d drag = new Vector3d();
        /**
         * What else is known to push the craft, its weight counted in [pN]
         */
        public final Vector3d others = new Vector3d();
        /**
         * How far it may lean [rad]
         */
        public double mostLean = MOST_LEAN;
        /**
         * False while it stands on the ground: it does not lean there
         */
        public boolean flies = true;
    }

    private boolean going;
    private final Vector3d side = new Vector3d();
    private final Vector3d change = new Vector3d();
    private final Vector3d dragged = new Vector3d();
    /**
     * What pushes the craft and nobody tells about [pN]
     */
    private final Vector3d pushed = new Vector3d();
    private final Vector3d speed = new Vector3d();
    /**
     * The turn from the mast to where the rotors lift, in the frame of the craft [rad]
     */
    private final Vector3d off = new Vector3d();

    private final Vector2d turn = new Vector2d();
    private double thrust;
    private double lean;

    public void reset() {
        this.going = false;
        this.side.zero();
        this.change.zero();
        this.dragged.zero();
        this.pushed.zero();
        this.off.zero();
        this.turn.zero();
        this.thrust = 0.0;
        this.lean = 0.0;
    }

    /**
     * @param needed what the rotors together should push the craft with, its weight counted in, world space [pN]
     */
    public void step(final Craft craft, final Vector3dc needed, final double timeStep) {
        final Vector3dc up = craft.up;
        final double weight = craft.weight;
        final double most = craft.most;
        if (!needed.isFinite() || !(weight > 0.0) || !(most > 0.0)) {
            this.reset();
            return;
        }
        final Vector3d wanted = new Vector3d(needed);
        // the air drags the rotors back: they push that much more
        if (craft.drag.isFinite()) {
            this.dragged.lerp(craft.drag, this.going ? 1.0 - Math.exp(-timeStep / DRAG) : 1.0);
        }
        wanted.sub(this.dragged);
        this.find(craft, timeStep);
        wanted.sub(this.pushed);
        final double vertical = wanted.dot(up);
        final Vector3d asked = new Vector3d(wanted).fma(-vertical, up);
        if (this.going) {
            final Vector3d now = asked.sub(this.side, new Vector3d()).div(timeStep);
            final double fastest = FASTEST * weight;
            if (now.length() > fastest) {
                now.normalize(fastest);
            }
            this.change.lerp(now, 1.0 - Math.exp(-timeStep / SMOOTH));
        }
        this.going = true;
        this.side.set(asked);

        if (!craft.flies) {
            this.turn.zero();
            this.lean = 0.0;
            this.thrust = Math.max(0.0, Math.min(most, vertical));
            return;
        }

        // where the disks lift, against the mast
        if (craft.lift.isFinite() && craft.lift.length() > LEAST_LIFT * weight) {
            final Vector3d lifted = craft.attitude.transformInverse(new Vector3d(craft.lift)).normalize();
            if (lifted.y > 0.5) {
                final Vector3d now = new Vector3d(lifted.z, 0.0, -lifted.x);
                this.off.lerp(now, 1.0 - Math.exp(-timeStep / LEARNING));
                if (this.off.length() > MOST_OFF) {
                    this.off.normalize(MOST_OFF);
                }
            }
        }

        asked.fma(AHEAD, this.change);
        final double carried = Math.max(LEAST_LIFT * weight, Math.min(most, vertical));
        final double room = Math.acos(Math.min(1.0, Math.min(carried, CARRIED * weight) / most));
        this.lean = Math.min(craft.mostLean, Math.max(LEAST_LEAN, room));
        final double furthest = carried * Math.tan(this.lean);
        if (asked.length() > furthest) {
            asked.normalize(furthest);
        }

        // the turn that brings the mast to where the rotors then push that way
        final Vector3d goal = craft.attitude.transformInverse(asked.fma(carried, up)).normalize();
        final double angle = this.off.length();
        if (angle > 1.0e-9) {
            goal.rotateAxis(-angle, this.off.x / angle, 0.0, this.off.z / angle);
        }
        final double sin = Math.hypot(goal.x, goal.z);
        if (sin > 1.0e-9) {
            final double far = Math.atan2(sin, goal.y) / sin;
            this.turn.set(goal.z * far, -goal.x * far);
        } else {
            // (upside down: any way round will do)
            this.turn.set(goal.y < 0.0 ? Math.PI : 0.0, 0.0);
        }

        // the lift carries the craft as it leans now, not as it will
        final Vector3d pushes = new Vector3d(0.0, 1.0, 0.0);
        if (angle > 1.0e-9) {
            pushes.rotateAxis(angle, this.off.x / angle, 0.0, this.off.z / angle);
        }
        final double upright = craft.attitude.transform(pushes).dot(up);
        final double along = upright > 0.3 ? vertical / upright : wanted.dot(pushes);
        this.thrust = Math.min(most, Math.max(LEAST_LIFT * weight, along));
    }

    /**
     * Finds out what pushes the craft besides all that is known: its speed changes by more or less than that makes it.
     */
    private void find(final Craft craft, final double timeStep) {
        if (!craft.flies) {
            this.pushed.zero();
        } else if (this.going) {
            final Vector3d now = craft.speed.sub(this.speed, new Vector3d()).mul(craft.mass / timeStep).sub(craft.lift).sub(craft.drag).sub(craft.others);
            if (now.isFinite()) {
                limit(now, craft);
                limit(this.pushed.lerp(now, 1.0 - Math.exp(-timeStep / FINDING)), craft);
            }
        }
        this.speed.set(craft.speed);
    }

    private static void limit(final Vector3d force, final Craft craft) {
        final double vertical = force.dot(craft.up);
        force.fma(-vertical, craft.up);
        final double aside = force.length();
        if (aside > MOST_ASIDE * craft.weight) {
            force.mul(MOST_ASIDE * craft.weight / aside);
        }
        force.fma(Math.max(-MOST_UP * craft.weight, Math.min(MOST_UP * craft.weight, vertical)), craft.up);
    }

    /**
     * @return the turn that brings the craft to its lean, about its x and z axes [rad]
     */
    public Vector2dc turn() {
        return this.turn;
    }

    /**
     * @return what the rotors should push with, along the mast [pN]
     */
    public double thrust() {
        return this.thrust;
    }

    /**
     * @return how far the craft may lean now [rad]
     */
    public double lean() {
        return this.lean;
    }

    /**
     * @return what pushes the craft and nobody tells about [pN]
     */
    Vector3dc pushed() {
        return this.pushed;
    }

    /**
     * @return the turn from the mast to where the rotors lift, in the frame of the craft [rad]
     */
    Vector3dc off() {
        return this.off;
    }
}
