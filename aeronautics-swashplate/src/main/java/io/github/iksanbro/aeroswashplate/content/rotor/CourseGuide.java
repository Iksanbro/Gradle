package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Brings a craft to where an autopilot wants it.
 * <p>
 * An autopilot for crafts with thrusters gives a speed, and changes it as if the craft could follow at once: full speed until the last moment,
 * then none. A craft that has to lean first is late every time, flies past, and has to come back at full speed. So where the goal is known the
 * craft gets its own way there: as fast as the autopilot allows, but slowing down early enough for how fast it can lean
 * ({@link AngleHold.Craft#authority}, {@link AngleHold#fastest}), and then it stays at the very point. A craft that only has to stand still
 * stays where it stopped.
 * <p>
 * Has no Minecraft dependencies so it can be unit tested.
 */
public final class CourseGuide {
    /**
     * How fast a craft that leans at once gets to its goal [rad/s], and how far off a craft that leans slowly must not swing about it [m]
     */
    private static final double QUICKEST = 0.9;
    private static final double REACH = 4.0;
    /**
     * Speed for the way that is left, and force for the speed that is missing, for that quickness: calm enough not to swing
     */
    private static final double SOON = 0.7;
    private static final double EAGER = 1.4;
    /**
     * It is not waited for a craft that turns slower than this [rad/s]
     */
    private static final double LEAST_TURNS = Math.toRadians(1.0);
    /**
     * Further from its goal than this it brakes evenly, instead of by the way that is left [m]
     */
    private static final double NEAR = 3.3;
    /**
     * A goal that moved less than this is still the same one [m]
     */
    private static final double SAME = 0.5;
    /**
     * A craft that comes back to its place does not need to hurry [m/s]
     */
    private static final double BACK = 1.0;
    /**
     * It gets closer to something that flies away from it by at least this, even if it has to be faster than it is told for that [m/s]
     */
    private static final double LEAST_CLOSING = 0.5;
    /**
     * A craft that is told to stand and is slower than this has stopped [m/s], and how much further it rolls [s]
     */
    private static final double STANDS = 0.25;
    private static final double ROLLS = 0.6;
    /**
     * It goes straight for its goal if it flies no further beside it than this, for the way that is left
     */
    private static final double STRAIGHT = 0.2;
    /**
     * A goal it flies past would be missed with more speed to the side than this [m/s]. What it takes to turn: a moment [s], and longer for a
     * higher speed [s^2/m]. It does not get slower than that [m/s].
     */
    private static final double ASIDE = 0.7;
    private static final double TURN = 0.8;
    private static final double TURNING = 0.3;
    private static final double SLOWEST = 1.0;
    /**
     * How fast it flies round a right-angled corner, for its quickness [m]: that takes it two or three meters past it. The autopilot lets it
     * turn when it is so close to it [m].
     */
    private static final double CORNER = 3.0;
    private static final double CLOSE = 2.0;
    /**
     * On a circle it leans inwards: no further than this, for gravity, and only so fast that it takes this part of what its rotors can to turn
     * the lean round with it. How far ahead it looks for how its speed has to change there [s].
     */
    private static final double INWARDS = 0.25;
    private static final double LEAN_ROUND = 0.5;
    private static final double LOOKS = 0.05;

    /**
     * What the autopilot wants, world space.
     */
    public static final class Aim {
        /**
         * The speed the craft should have [m/s], and the force that is asked for because it has not [pN]
         */
        public final Vector3d speed = new Vector3d();
        public final Vector3d force = new Vector3d();
        /**
         * Whether that is all there is to say about how it goes across the ground, and how it climbs
         */
        public boolean aside;
        public boolean height;
        /**
         * Where it goes now, if that is known, how that moves itself [m/s], and whether it flies on from there
         */
        public boolean known;
        public final Vector3d goal = new Vector3d();
        public final Vector3d moves = new Vector3d();
        public boolean passes;
        /**
         * Whether it flies after something: straight to the goal, whatever speed it should have
         */
        public boolean behind;
        /**
         * Where it goes from there, if that is known
         */
        public boolean turns;
        public final Vector3d next = new Vector3d();
        /**
         * Whether it flies round the goal instead: about which axis, the right-handed way, how far from it [m], and how fast [m/s]
         */
        public boolean round;
        public final Vector3d axis = new Vector3d();
        public double radius;
        public double pace;
    }

    private final Vector3d goal = new Vector3d();
    private boolean going;
    private double fastest;
    private final Vector3d place = new Vector3d();
    private boolean stopped;

    public void reset() {
        this.going = false;
        this.fastest = 0.0;
        this.stopped = false;
    }

    /**
     * @param authority how hard its rotors can turn the craft [rad/s^2]
     * @param turns     how fast they turn it [rad/s]
     * @param mass      what they move [kpg]
     * @return the force that takes the craft on its way, instead of the one of the autopilot
     */
    public Vector3d steer(final Aim aim, final Vector3dc at, final Vector3dc speed, final Vector3dc up, final double authority, final double turns,
                          final double gravity, final double mass) {
        final double quick = Math.min(QUICKEST, Math.min(Math.pow(Math.max(1.0e-3, 0.5 * authority * gravity / REACH), 0.25),
                Math.cbrt(Math.max(1.0e-3, 0.5 * turns * gravity / REACH))));
        final double late = 0.5 * brakes(quick) / (gravity * Math.max(LEAST_TURNS, turns));
        final Vector3d force = new Vector3d(aim.force);
        if (aim.known && aim.aside && aim.height) {
            this.stopped = false;
            if (!this.going || this.goal.distance(aim.goal) > SAME) {
                this.fastest = 0.0;
            }
            this.going = true;
            this.goal.set(aim.goal);
            if (aim.round) {
                return round(aim, at, new Vector3d(speed).sub(aim.moves), quick, late, turns, gravity).mul(mass);
            }
            this.fastest = Math.max(this.fastest, aim.speed.length());
            return this.toGoal(aim, at, speed, quick, late).mul(mass);
        }
        this.going = false;
        if (!aim.aside && !aim.height) {
            this.stopped = false;
            return force;
        }

        // across the ground, and up and down
        final Vector3d wanted = new Vector3d(aim.speed);
        final double climbs = wanted.dot(up);
        wanted.fma(-climbs, up);
        final boolean still = (!aim.aside || wanted.length() < 0.01) && (!aim.height || Math.abs(climbs) < 0.01);
        if (!still) {
            this.stopped = false;
        } else if (!this.stopped) {
            this.place.set(at).fma(ROLLS, speed);
            this.stopped = speed.length() < STANDS;
        }
        final Vector3d own;
        if (this.stopped) {
            own = approach(new Vector3d(this.place).sub(at), speed, quick, late, BACK);
        } else {
            // no harder than it can lean for
            final double missing = new Vector3d(aim.speed).sub(speed).length();
            final double hard = missing > 1.0e-6 ? force.length() / (mass * missing) : 0.0;
            own = new Vector3d(force).div(mass);
            if (hard > EAGER * quick) {
                own.mul(EAGER * quick / hard);
            }
        }
        own.mul(mass);
        final double vertical = (aim.height ? own : force).dot(up);
        final Vector3d result = aim.aside ? own : force;
        return result.fma(vertical - result.dot(up), up);
    }

    private Vector3d toGoal(final Aim aim, final Vector3dc at, final Vector3dc speed, final double quick, final double late) {
        final Vector3d way = new Vector3d(aim.goal).sub(at);
        final double far = way.length();
        final double told = aim.speed.length();
        // on a curve it is not told to go to the goal
        final boolean straight = aim.behind || !(told > 1.0e-3) || new Vector3d(aim.speed).div(told).cross(way).length() < STRAIGHT * far || far < 1.0;
        if (!aim.passes && straight) {
            return approach(way, new Vector3d(speed).sub(aim.moves), quick, late, closing(way, aim.moves, Math.max(BACK, this.fastest)));
        }
        final Vector3d wanted = aim.behind && far > 1.0e-6 ? new Vector3d(way).mul(told / far) : new Vector3d(aim.speed);
        if (aim.passes && straight && far > 1.0e-6 && told > 1.0e-3) {
            way.div(far);
            // slowly, if it would fly past otherwise
            final double side = new Vector3d(speed).fma(-speed.dot(way), way).length();
            double most = side > ASIDE ? Math.max(SLOWEST, 0.5 * far / (TURN + TURNING * side)) : told;
            double slower = 0.0;
            if (aim.turns) {
                // and round a corner
                final double brakes = brakes(quick);
                final double corner = corner(way, new Vector3d(aim.next).sub(aim.goal), quick);
                final double lost = brakes * late;
                final double allowed = Math.sqrt((corner + lost) * (corner + lost) + 2.0 * brakes * Math.max(0.0, far - CLOSE)) - lost;
                if (allowed < most) {
                    most = allowed;
                    slower = far > CLOSE ? brakes / (allowed + lost) : 0.0;
                }
            }
            if (told > most) {
                return wanted.mul(most / told).sub(speed).mul(EAGER * quick).fma(-slower * speed.dot(way), way);
            }
        }
        return wanted.sub(speed).mul(EAGER * quick);
    }

    /**
     * @param way   where the goal is
     * @param moves how it moves
     * @param most  how fast the craft may fly [m/s]
     * @return how fast it can get closer to the goal then [m/s]
     */
    private static double closing(final Vector3dc way, final Vector3dc moves, final double most) {
        final double far = way.length();
        final double away = far > 1.0e-9 ? way.dot(moves) / far : 0.0;
        final double beside = moves.lengthSquared() - away * away;
        return Math.max(LEAST_CLOSING, Math.sqrt(Math.max(0.0, most * most - beside)) - away);
    }

    /**
     * @param way the way it flies now, of length one
     * @param on  how it goes on from there
     * @return how fast it may get there [m/s]
     */
    private static double corner(final Vector3dc way, final Vector3d on, final double quick) {
        final double length = on.length();
        if (!(length > 1.0e-6)) {
            return Double.POSITIVE_INFINITY;
        }
        on.div(length);
        // only what it has to the side is too much: all of it if it goes back
        final double side = way.dot(on) > 0.0 ? way.cross(on, new Vector3d()).length() : 1.0;
        return CORNER * quick / Math.max(1.0e-3, side);
    }

    /**
     * To the nearest point of the circle, and round it.
     */
    private static Vector3d round(final Aim aim, final Vector3dc at, final Vector3dc speed, final double quick, final double late, final double turns,
                                  final double gravity) {
        final double pace = Math.min(aim.pace, Math.min(Math.sqrt(INWARDS * gravity * aim.radius),
                Math.cbrt(LEAN_ROUND * Math.max(LEAST_TURNS, turns) * gravity * aim.radius * aim.radius)));
        final Vector3d wanted = onCircle(aim, at, pace, quick, late);
        // how that changes as it flies on: it is pulled inwards, and gets slower on its way to the circle
        final Vector3d changes = onCircle(aim, new Vector3d(at).fma(LOOKS, speed), pace, quick, late).sub(wanted).div(LOOKS);
        return wanted.sub(speed).mul(EAGER * quick).add(changes);
    }

    /**
     * @return how fast it should fly at a place near its circle, and where to [m/s]
     */
    private static Vector3d onCircle(final Aim aim, final Vector3dc at, final double pace, final double quick, final double late) {
        final Vector3d out = new Vector3d(at).sub(aim.goal);
        final double beside = out.dot(aim.axis);
        out.fma(-beside, aim.axis);
        final double from = out.length();
        if (from > 1.0e-6) {
            out.div(from);
        } else {
            // (in the middle any way out will do)
            out.set(Math.abs(aim.axis.x) < 0.7 ? 1.0 : 0.0, 0.0, Math.abs(aim.axis.x) < 0.7 ? 0.0 : 1.0).fma(-out.dot(aim.axis), aim.axis).normalize();
        }
        final Vector3d along = aim.axis.cross(out, new Vector3d());
        final Vector3d way = out.mul(aim.radius - from).fma(-beside, aim.axis);
        final double far = way.length();
        final double closer = Math.min(pace, allowed(far, quick, late));
        return along.mul(Math.sqrt(Math.max(0.0, pace * pace - closer * closer))).fma(far > 1.0e-9 ? closer / far : 0.0, way);
    }

    /**
     * @return how hard it brakes [m/s^2]
     */
    private static double brakes(final double quick) {
        return NEAR * SOON * SOON * quick * quick;
    }

    /**
     * @param way     what is left of it
     * @param late    how much later than at once it brakes, because it has to lean first [s]
     * @param fastest the highest speed on it [m/s]
     * @return the acceleration that brings the craft there, and keeps it there [m/s^2]
     */
    private static Vector3d approach(final Vector3d way, final Vector3dc speed, final double quick, final double late, final double fastest) {
        final double far = way.length();
        final double soon = SOON * quick;
        final Vector3d result = new Vector3d();
        if (far > 1.0e-9) {
            way.div(far);
            final double allowed = allowed(far, quick, late);
            final double wanted = Math.min(fastest, allowed);
            result.set(way).mul(EAGER * quick * wanted);
            if (allowed < fastest) {
                // it gets slower on the way
                final double brakes = brakes(quick);
                final double slower = far < NEAR ? soon : brakes / (allowed + brakes * late);
                result.fma(-slower * speed.dot(way), way);
            }
        }
        return result.fma(-EAGER * quick, speed);
    }

    /**
     * By the way that is left, and with an even force before that. The speed s it may have a way w before that: s^2 / (2 brakes) + s late = w
     *
     * @param far what is left of the way [m]
     * @return the speed it may have there if it is to stop at the end [m/s]
     */
    private static double allowed(final double far, final double quick, final double late) {
        final double soon = SOON * quick;
        if (far < NEAR) {
            return soon * far;
        }
        final double brakes = brakes(quick);
        final double lost = brakes * late;
        return Math.sqrt(lost * lost + 2.0 * brakes * (far - 0.5 * NEAR + soon * NEAR * late)) - lost;
    }
}
