package io.github.iksanbro.aeroswashplate.content.rotor;

import org.jetbrains.annotations.Nullable;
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
     * No faster than this to a place nobody says how fast to go to [m/s]
     */
    private static final double FASTEST = 15.0;
    /**
     * A goal that moved less than this is still the same one [m]
     */
    private static final double SAME = 0.5;
    /**
     * A craft that comes back to its place does not need to hurry [m/s]
     */
    private static final double BACK = 1.0;
    /**
     * It gets closer to something that flies away from it by at least this, even if it has to be faster than it is told for that [m/s], but for a
     * craft that is told to go slower
     */
    private static final double LEAST_CLOSING = 0.5;
    /**
     * A craft that is told to go no faster than this is told to stand [m/s]. Slower than that it has stopped [m/s], and it rolls on for a while
     * [s].
     */
    private static final double STILL = 0.01;
    private static final double STANDS = 0.25;
    private static final double ROLLS = 0.6;
    /**
     * Up and down it does not have to lean first: the force that is asked for because of the speed may be harder there [1/s]
     */
    private static final double LIFTS = 4.0;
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
     * A curve may begin another way than the craft comes. This much speed to the side it may still have there, for its quickness [m]: that takes it no more
     * than a meter off the curve.
     */
    private static final double SHARP = 1.1;
    /**
     * It is in the height of a curve if it is no further off than this [m]. The autopilot has it climb there as steeply as this, for its way across the
     * ground, and less only close to it.
     */
    private static final double IN_HEIGHT = 0.1;
    private static final double LEVELS_OFF = 0.999;
    /**
     * On a circle or a curve it leans inwards: no further than this, for gravity, and only so fast that it takes this part of what its rotors can to
     * turn the lean round with it. How far ahead it looks for how its speed has to change on a circle [s].
     */
    private static final double INWARDS = 0.25;
    private static final double LEAN_ROUND = 0.5;
    private static final double LOOKS = 0.05;
    /**
     * It does not have to lean for a curve that goes up or down. This much of such a bend counts.
     */
    private static final double UPWARDS = 0.5;
    /**
     * A curve that begins the way the craft flies already bends most soon after that, after this part of the way
     */
    private static final double SOON_BOWS = 0.1;
    /**
     * Its nose does not point upwards or downwards: it flies as steeply as that if more than this much of its speed goes up or down. Slower than this it
     * hardly moves [m/s], and it is to be so slow a bit earlier than it has to be [m].
     */
    private static final double STEEP = 0.35;
    private static final double HARDLY = 0.3;
    private static final double EARLIER = 0.5;

    /**
     * How a craft flies on from a place.
     */
    public enum Onwards {
        /**
         * Straight to the next one
         */
        STRAIGHT,
        /**
         * In a curve that begins the way the craft flies, unless {@link Aim#begins} says another one
         */
        CURVE,
        /**
         * In a curve so wide that the nose of the craft could be turned with it. That begins like the other one, but where its nose points if it hardly
         * moves
         */
        WIDE_CURVE
    }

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
         * Which way across the ground it may go as it likes, of length one; zero if there is no such way
         */
        public final Vector3d free = new Vector3d();
        /**
         * Which way across the ground something wants it that keeps it in a place, of length one, zero if nothing does; how far that is [m], and how
         * it asks for the speed to change because of that [m/s^2]
         */
        public final Vector3d keeps = new Vector3d();
        public double left;
        public final Vector3d asked = new Vector3d();
        /**
         * Whether other thrusters push it across the ground as well, and hard: they do what the autopilot says and nothing else. The craft must not have
         * its own way then, or they would work against each other.
         */
        public boolean helped;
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
         * Where it goes from there, if that is known, and how
         */
        public boolean turns;
        public final Vector3d next = new Vector3d();
        public Onwards onwards = Onwards.STRAIGHT;
        /**
         * Which way the curve to that place begins, of length one, and where. Zero if it begins at the goal, the way the craft comes.
         */
        public final Vector3d begins = new Vector3d();
        public final Vector3d from = new Vector3d();
        /**
         * The curve it is to fly to its goal along, null if it goes straight there or nobody knows how
         */
        public @Nullable Curve curve;
        /**
         * The curve it will have when it is in the height of that, null if there is none, and how far up or down that is [m]
         */
        public @Nullable Curve later;
        public double until;
        /**
         * Whether it flies round the goal instead: about which axis, the right-handed way, how far from it [m], and how fast [m/s]
         */
        public boolean round;
        public final Vector3d axis = new Vector3d();
        public double radius;
        public double pace;
    }

    /**
     * How fast a craft may fly because of what is ahead of it: it has to brake early enough.
     */
    private static final class Pace {
        private final double soon;
        private final double brakes;
        private final double late;
        private final double lost;
        /**
         * That speed [m/s], and how much slower it gets for every meter the craft flies [1/s]
         */
        private double most;
        private double slower;

        private Pace(final double most, final double quick, final double late) {
            this.most = most;
            this.soon = SOON * quick;
            this.brakes = brakes(quick);
            this.late = late;
            this.lost = this.brakes * late;
        }

        /**
         * @param there how fast it may be there [m/s]
         * @param far   how far ahead that is [m]
         */
        private void slowTo(final double there, final double far) {
            final double allowed = Math.sqrt((there + this.lost) * (there + this.lost) + 2.0 * this.brakes * Math.max(0.0, far)) - this.lost;
            if (allowed < this.most) {
                this.most = allowed;
                this.slower = far > 0.0 ? this.brakes / (allowed + this.lost) : 0.0;
            }
        }

        /**
         * @param far where it is to stop [m]: behind it if that is negative
         */
        private void stop(final double far) {
            final double allowed = allowed(far, this.soon, this.brakes, this.late);
            if (allowed < this.most) {
                this.most = allowed;
                this.slower = far < NEAR ? this.soon : this.brakes / (allowed + this.lost);
            }
        }

        /**
         * @param time how long it has to get slower [s]
         * @return how much slower it can be then [m/s]
         */
        private double gains(final double time) {
            return this.brakes * Math.max(0.0, time - this.late);
        }

        /**
         * @return whether it matters now what is so far ahead [m]
         */
        private boolean reaches(final double far) {
            return Math.sqrt(this.lost * this.lost + 2.0 * this.brakes * Math.max(0.0, far)) - this.lost < this.most;
        }
    }

    /**
     * Where a craft stays that is told to stand still.
     */
    private static final class Stand {
        private final Vector3d place = new Vector3d();
        private boolean stopped;

        void leave() {
            this.stopped = false;
        }

        /**
         * Something moves it along that axis, and that is as it should be.
         */
        void follow(final Vector3dc at, final Vector3dc axis) {
            this.place.fma(at.dot(axis) - this.place.dot(axis), axis);
        }

        /**
         * @param still whether it is told to stand
         * @return the way back to where it stopped, null as long as it has not
         */
        @Nullable Vector3d back(final boolean still, final Vector3dc at, final Vector3dc speed) {
            if (!still) {
                this.stopped = false;
            } else if (!this.stopped) {
                this.place.set(at).fma(ROLLS, speed);
                this.stopped = speed.length() < STANDS;
            }
            return this.stopped ? new Vector3d(this.place).sub(at) : null;
        }
    }

    private final Vector3d goal = new Vector3d();
    private boolean going;
    private double fastest;
    /**
     * Over which place it stands, and in which height: it may do one without the other
     */
    private final Stand over = new Stand();
    private final Stand high = new Stand();
    /**
     * The way something kept it in a place in the last step
     */
    private final Vector3d kept = new Vector3d();

    public void reset() {
        this.going = false;
        this.fastest = 0.0;
        this.over.leave();
        this.high.leave();
        this.kept.zero();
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
        final boolean kept = aim.keeps.lengthSquared() > 0.0;
        if (aim.known && aim.aside && aim.height && !kept && !aim.helped) {
            this.over.leave();
            this.high.leave();
            if (!this.going || this.goal.distance(aim.goal) > SAME) {
                this.fastest = 0.0;
            }
            this.going = true;
            this.goal.set(aim.goal);
            if (aim.round) {
                return round(aim, at, new Vector3d(speed).sub(aim.moves), quick, late, turns, gravity).mul(mass);
            }
            this.fastest = Math.max(this.fastest, aim.speed.length());
            return (aim.curve != null ? this.along(aim, aim.curve, at, speed, up, quick, late, turns, gravity)
                    : aim.later != null ? toCurve(aim, aim.later, speed, up, quick, late, turns, gravity)
                    : this.toGoal(aim, at, speed, up, quick, late, gravity)).mul(mass);
        }
        this.going = false;
        if (!kept && Math.abs(speed.dot(this.kept)) > STANDS) {
            // it is let go on its way there: it stays where it stops
            this.over.leave();
        }
        this.kept.set(aim.keeps);
        final Vector3d across = this.across(aim, at, speed, up, quick, late, mass);
        if (kept) {
            this.over.follow(at, aim.keeps);
            final double asked = aim.asked.dot(aim.keeps) + aim.force.dot(aim.keeps) / mass;
            across.fma(mass * closer(asked, aim.left, speed.dot(aim.keeps), quick, late) - across.dot(aim.keeps), aim.keeps);
        }
        return across.add(this.upwards(aim, at, speed, up, mass));
    }

    /**
     * What keeps a distance asks for a force by how far off that is, without end. A craft that has far to go would not be able to stop there.
     *
     * @param asked how it wants the speed to change [m/s^2]
     * @param left  how far it is [m]
     * @param goes  how fast it goes there [m/s]
     * @return how that may change [m/s^2]
     */
    private static double closer(final double asked, final double left, final double goes, final double quick, final double late) {
        final double allowed = allowed(left, quick, late);
        final double slower = left < NEAR ? SOON * quick : allowed < FASTEST ? brakes(quick) / (allowed + brakes(quick) * late) : 0.0;
        return Math.min(asked, EAGER * quick * (Math.min(FASTEST, allowed) - goes) - slower * Math.max(0.0, goes));
    }

    /**
     * @return the force across the ground
     */
    private Vector3d across(final Aim aim, final Vector3dc at, final Vector3dc speed, final Vector3dc up, final double quick, final double late,
                            final double mass) {
        final Vector3d force = without(aim.force, up);
        final Vector3d wanted = without(aim.speed, up);
        final Vector3d flies = without(speed, up);
        if (!aim.aside) {
            this.over.leave();
            return aim.free.lengthSquared() > 0.0
                    ? gently(without(force, aim.free), without(wanted.sub(flies), aim.free), EAGER * quick, mass) : force;
        }
        final Vector3d back = this.over.back(wanted.length() < STILL && !aim.helped, at, flies);
        // no harder than it can lean for
        return back != null ? approach(without(back, up), flies, quick, late, BACK).mul(mass) : gently(force, wanted.sub(flies), EAGER * quick, mass);
    }

    /**
     * @return the force up or down
     */
    private Vector3d upwards(final Aim aim, final Vector3dc at, final Vector3dc speed, final Vector3dc up, final double mass) {
        final Vector3d force = new Vector3d(up).mul(aim.force.dot(up));
        if (!aim.height) {
            this.high.leave();
            return force;
        }
        final Vector3d wanted = new Vector3d(up).mul(aim.speed.dot(up));
        final Vector3d climbs = new Vector3d(up).mul(speed.dot(up));
        final Vector3d back = this.high.back(wanted.length() < STILL, at, climbs);
        return back != null ? approach(new Vector3d(up).mul(back.dot(up)), climbs, QUICKEST, 0.0, BACK).mul(mass) : gently(force, wanted.sub(climbs), LIFTS, mass);
    }

    private static Vector3d without(final Vector3dc vector, final Vector3dc axis) {
        return new Vector3d(vector).fma(-vector.dot(axis), axis);
    }

    /**
     * @param force   what is asked for [pN]
     * @param missing the speed the craft lacks for what it should have [m/s]
     * @param hard    the most that may be asked for because of that [1/s]
     * @return the force, as far as it is no harder than that
     */
    private static Vector3d gently(final Vector3d force, final Vector3dc missing, final double hard, final double mass) {
        final double most = hard * mass * missing.length();
        final double asked = force.length();
        return asked > most ? force.mul(most / asked) : force;
    }

    private Vector3d toGoal(final Aim aim, final Vector3dc at, final Vector3dc speed, final Vector3dc up, final double quick, final double late,
                            final double gravity) {
        final Vector3d way = new Vector3d(aim.goal).sub(at);
        final double far = way.length();
        final double told = aim.speed.length();
        // on a curve it is not told to go to the goal
        final boolean straight = aim.behind || !(told > 1.0e-3) || new Vector3d(aim.speed).div(told).cross(way).length() < STRAIGHT * far || far < 1.0;
        if (!aim.passes && straight) {
            // (right at its goal it may not have been told any speed yet)
            return approach(way, new Vector3d(speed).sub(aim.moves), quick, late, closing(way, aim.moves, this.fastest > STILL ? this.fastest : BACK));
        }
        final Vector3d wanted = aim.behind && far > 1.0e-6 ? new Vector3d(way).mul(told / far) : new Vector3d(aim.speed);
        if (aim.passes && straight && far > 1.0e-6 && told > 1.0e-3) {
            way.div(far);
            // slowly, if it would fly past otherwise
            final double side = new Vector3d(speed).fma(-speed.dot(way), way).length();
            final Pace pace = new Pace(side > ASIDE ? Math.max(SLOWEST, 0.5 * far / (TURN + TURNING * side)) : told, quick, late);
            if (aim.turns) {
                // and round a corner
                turn(pace, aim, way, far, up, quick, gravity);
            }
            if (told > pace.most) {
                return wanted.mul(pace.most / told).sub(speed).mul(EAGER * quick).fma(-pace.slower * speed.dot(way), way);
            }
        }
        final Vector3d missing = wanted.sub(speed);
        // (where it is told to go another way than to its goal it goes up and down as it is told at once: it does not have to lean for that)
        final double lifts = straight ? 0.0 : Math.max(0.0, LIFTS - EAGER * quick) * missing.dot(up);
        return missing.mul(EAGER * quick).fma(lifts, up);
    }

    /**
     * As it is told, until it is in the height of a curve. That is laid when it gets there, and may bend at once: it has to be slow enough for that by then.
     */
    private static Vector3d toCurve(final Aim aim, final Curve curve, final Vector3dc speed, final Vector3dc up, final double quick, final double late, final double turns,
                                    final double gravity) {
        final double lifts = aim.speed.dot(up);
        final double climbs = speed.dot(up);
        final Vector3d way = without(aim.speed, up);
        final double told = way.length();
        final Vector3d result = without(speed, up).mul(-EAGER * quick).fma(LIFTS * (lifts - climbs), up);
        if (!(told > 1.0e-3)) {
            return result;
        }
        way.div(told);
        final double steep = Math.abs(lifts) / told;
        if (steep < LEVELS_OFF && aim.until > IN_HEIGHT) {
            // (it is told to climb slower and slower now)
            result.fma(-steep * told / aim.until / (1.0 + steep * steep) * climbs, up);
        }
        final Pace pace = new Pace(told, quick, late);
        bends(pace, curve, 0.0, up, turns, gravity);
        final double soonest = Math.max(0.0, aim.until - IN_HEIGHT) / Math.max(1.0e-3, Math.max(Math.abs(lifts), Math.abs(climbs)));
        final double most = Math.min(told, pace.most + pace.gains(soonest));
        if (most < told && soonest > late) {
            result.fma(-pace.brakes * Math.clamp(speed.dot(way) / (most + pace.lost), 0.0, 1.0), way);
        }
        return result.fma(EAGER * quick * most, way);
    }

    /**
     * Along a curve, to its end. The autopilot has it fly to a point some way ahead on it, at full speed: a craft that has to lean for every bend would
     * leave the curve to the outside.
     */
    private Vector3d along(final Aim aim, final Curve curve, final Vector3dc at, final Vector3dc speed, final Vector3dc up, final double quick, final double late,
                           final double turns, final double gravity) {
        final double from = curve.nearest(at);
        final Vector3d way = curve.way(from);
        final Vector3d aside = curve.at(from).sub(at);
        // (the end may be behind it already)
        final double left = curve.length() - from + aside.dot(way);
        aside.fma(-aside.dot(way), way);
        final double goes = speed.dot(way);
        final Vector3d drifts = new Vector3d(speed).fma(-goes, way);

        // (right at its goal it is not told any speed)
        final double told = !aim.passes && left < NEAR ? Math.max(this.fastest, BACK) : aim.speed.length();
        final Pace pace = new Pace(told, quick, late);
        if (!aim.passes) {
            pace.stop(left);
        } else if (aim.turns) {
            turn(pace, aim, curve.way(curve.length()), left, up, quick, gravity);
        }
        bends(pace, curve, from, up, turns, gravity);

        // back to it if it is beside it, no faster than it may fly altogether
        final double most = Math.max(told, BACK);
        final double closer = Math.min(most, allowed(aside.length(), quick, late));
        final double along = Math.min(pace.most, Math.sqrt(Math.max(0.0, told * told - closer * closer)));
        final Vector3d result = approach(aside, drifts, quick, late, most);
        result.fma(EAGER * quick * (along - goes) - (along < pace.most ? 0.0 : pace.slower * goes), way);
        // and it is pulled inwards
        return result.fma(goes * goes, curve.bend(from));
    }

    /**
     * Slows it down for the bends of a curve.
     *
     * @param from where on it the craft is [m]
     */
    private static void bends(final Pace pace, final Curve curve, final double from, final Vector3dc up, final double turns, final double gravity) {
        for (double far = 0.0; from + far < curve.length() && pace.reaches(far); far += curve.step()) {
            pace.slowTo(bending(curve, from + far, up, turns, gravity), far);
        }
    }

    /**
     * @param there how far along the curve [m]
     * @return how fast it may fly there: it leans inwards, and has to turn that lean round with the curve [m/s]
     */
    private static double bending(final Curve curve, final double there, final Vector3dc up, final double turns, final double gravity) {
        final Vector3d bend = curve.bend(there);
        final double lifts = bend.dot(up);
        final double leans = bend.fma(-lifts, up).length();
        final double beside = 3.0 * curve.step();
        final double before = Math.max(0.0, there - beside);
        final double after = Math.min(curve.length(), there + beside);
        final Vector3d changes = curve.bend(after).sub(curve.bend(before)).div(after - before);
        final double rounds = changes.fma(-changes.dot(up), up).length() + leans * leans;
        return Math.min(Math.sqrt(INWARDS * gravity / Math.max(1.0e-9, Math.hypot(leans, UPWARDS * lifts))),
                Math.cbrt(LEAN_ROUND * Math.max(LEAST_TURNS, turns) * gravity / Math.max(1.0e-9, rounds)));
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
        return Math.max(Math.min(LEAST_CLOSING, most), Math.sqrt(Math.max(0.0, most * most - beside)) - away);
    }

    /**
     * Slows it down for how it goes on from its goal.
     *
     * @param way the way it gets there, of length one
     * @param far how far that is [m]
     */
    private static void turn(final Pace pace, final Aim aim, final Vector3dc way, final double far, final Vector3dc up, final double quick, final double gravity) {
        final boolean own = aim.begins.lengthSquared() > 0.0;
        double gains = 0.0;
        if (own) {
            // it has to fly that way soon
            final Vector3d aside = new Vector3d(way).fma(-Math.max(0.0, way.dot(aim.begins)), aim.begins);
            final double lifts = aside.dot(up);
            pace.slowTo(SHARP * quick / Math.max(1.0e-3, Math.hypot(aside.fma(-lifts, up).length(), UPWARDS * lifts)), far - CLOSE);
            // but the curve comes when it is in the height of that
            gains = pace.gains(Math.sqrt(2.0) * Math.abs(new Vector3d(aim.from).sub(aim.goal).dot(up)) / Math.max(STILL, aim.speed.length()));
        }
        if (aim.onwards == Onwards.WIDE_CURVE) {
            if (!own && Math.abs(way.dot(up)) > STEEP) {
                // Straight up at full speed it would begin with a loop of a hundred meters and more, and one with rotors never flies the way its nose
                // points then
                pace.slowTo(HARDLY, far - CLOSE - EARLIER);
            }
            return;
        }
        final Vector3d on = new Vector3d(aim.next).sub(own ? aim.from : aim.goal);
        final double length = on.length();
        if (!(length > 1.0e-6)) {
            return;
        }
        on.div(length);
        final double along = own ? on.dot(aim.begins) : on.dot(way);
        if (aim.onwards == Onwards.CURVE) {
            pace.slowTo(Math.sqrt(INWARDS * gravity * length / Math.max(1.0e-6, bow(along))) + gains, far - CLOSE + SOON_BOWS * length);
        } else {
            // only what it has to the side is too much: all of it if it goes back
            final double side = along > 0.0 ? way.cross(on, new Vector3d()).length() : 1.0;
            pace.slowTo(CORNER * quick / Math.max(1.0e-3, side), far - CLOSE);
        }
    }

    /**
     * A cubic curve between two places, with handles of a third of the way from one to the other. If it begins to an angle to that way, it goes there as
     * (1 - q) times where it begins to and q times where it ends to, with q = 4 t - 3 t^2. The slowest of that, at q = 1/2, is where it bends most.
     *
     * @param along the cosine of that angle
     * @return how much it bends at most, times how far apart the places are
     */
    private static double bow(final double along) {
        if (along < -0.5) {
            // it goes round to a side first, in two parts
            return 8.0;
        }
        final double squared = 0.5 * (1.0 + Math.min(1.0, along));
        return Math.sqrt(1.0 - squared) * Math.max(Math.sqrt(10.0) * 2.0 / squared, 8.0 * Math.sqrt(squared));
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
        return allowed(far, SOON * quick, brakes(quick), late);
    }

    private static double allowed(final double far, final double soon, final double brakes, final double late) {
        if (far < NEAR) {
            return soon * far;
        }
        final double lost = brakes * late;
        return Math.sqrt(lost * lost + 2.0 * brakes * (far - 0.5 * NEAR + soon * NEAR * late)) - lost;
    }
}
