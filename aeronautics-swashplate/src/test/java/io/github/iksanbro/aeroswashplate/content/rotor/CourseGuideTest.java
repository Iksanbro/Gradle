package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ways that are more than one goal to come to rest at: those are in {@link CourseHoldTest}.
 */
class CourseGuideTest {
    private static final double[] SPEEDS = {64, 256};

    private static SimulatedCraft craft(final double rpm) {
        final SimulatedCraft craft = new SimulatedCraft(42.0, 3.5, 2.5, rpm, 2.5);
        craft.drag = 0.2;
        return craft;
    }

    /**
     * Told to stand, and nobody says where: it stays where it stopped, even in the wind.
     */
    @Test
    void staysWhereItStopped() {
        for (final double rpm : SPEEDS) {
            final SimulatedCraft craft = craft(rpm);
            craft.fly(6.0, t -> craft.tell(new Vector3d(4.0, 0.0, 0.0)));
            assertEquals(4.0, craft.speed.x, 0.1, "as fast as it is told, " + rpm + " rpm");
            final Vector3d from = new Vector3d(craft.at);
            craft.fly(12.0, t -> craft.tell(new Vector3d()));
            assertTrue(craft.speed.length() < 0.02 && craft.at.distance(from) < 7.0, rpm + " rpm: stops after " + craft.at.distance(from) + " m, " + craft.speed);
            final Vector3d stopped = new Vector3d(craft.at);
            craft.push.set(0.0, 0.0, 0.8);
            craft.fly(20.0, t -> craft.tell(new Vector3d()));
            assertTrue(craft.at.distance(stopped) < 0.1 && craft.speed.length() < 0.02, rpm + " rpm: goes back to its place, " + craft.at.distance(stopped) + " m off");
        }
    }

    /**
     * Something else sees to its height: it stays over its place on its way up all the same, and does not go back to its old height when that is over.
     */
    @Test
    void staysOverItsPlaceWhileItClimbs() {
        for (final double rpm : SPEEDS) {
            final SimulatedCraft craft = craft(rpm);
            craft.fly(5.0, t -> craft.tell(new Vector3d()));
            craft.push.set(0.6, 0.0, 0.0);
            craft.fly(10.0, t -> {
                craft.tell(new Vector3d());
                // (an altitude stabilizer)
                craft.aim.height = false;
                craft.aim.force.y = craft.mass * 4.0 * (3.0 - craft.speed.y);
            });
            assertTrue(craft.at.y > 25.0 && craft.speed.y > 2.8, rpm + " rpm: climbs, " + craft.at + " " + craft.speed);
            craft.fly(12.0, t -> craft.tell(new Vector3d()));
            assertTrue(craft.at.y > 28.0 && craft.at.y < 33.0 && craft.speed.length() < 0.03, rpm + " rpm: stays in its new height, " + craft.at + " " + craft.speed);
            assertTrue(Math.hypot(craft.at.x, craft.at.z) < 0.2, rpm + " rpm: over its place, " + craft.at);
        }
    }

    /**
     * And the other way round: while it is told to fly it stays in its height.
     */
    @Test
    void staysInItsHeightWhileItFlies() {
        for (final double rpm : SPEEDS) {
            final SimulatedCraft craft = craft(rpm);
            craft.fly(5.0, t -> craft.tell(new Vector3d()));
            craft.push.set(0.0, -1.0, 0.0);
            final double height = craft.at.y;
            craft.fly(15.0, t -> craft.tell(new Vector3d(3.0, 0.0, -2.0)));
            assertEquals(3.0, craft.speed.x, 0.1);
            assertEquals(-2.0, craft.speed.z, 0.1);
            assertEquals(height, craft.at.y, 0.1, rpm + " rpm: in the height it had");
        }
    }

    /**
     * Along one way across the ground it may go as it likes: nothing is asked for there, whatever it does, and it keeps to the other one.
     */
    @Test
    void leavesOneWayAlone() {
        final CourseGuide guide = new CourseGuide();
        final CourseGuide.Aim aim = new CourseGuide.Aim();
        aim.free.set(0.6, 0.0, 0.8);
        aim.height = true;
        for (int i = 0; i < 100; i++) {
            final Vector3d speed = new Vector3d(aim.free).mul(7.0).add(0.8 * 0.5, 0.1, -0.6 * 0.5);
            aim.force.set(speed).mul(-42.0).add(100.0, 0.0, 0.0);
            final Vector3d force = guide.steer(aim, new Vector3d(speed).mul(0.05 * i), speed, SimulatedCraft.UP, 5.0, 1.0, 11.0, 42.0);
            assertEquals(0.0, force.dot(aim.free), 1.0e-9);
            assertTrue(force.x * 0.8 - force.z * 0.6 < 0.0 || force.x * 0.8 - force.z * 0.6 <= 1.4 * 42.0 * 0.5, "no harder than it can lean for, " + force);
        }
    }

    /**
     * What nobody says is left to who asks.
     */
    @Test
    void changesOnlyWhatIsKnown() {
        final CourseGuide guide = new CourseGuide();
        final CourseGuide.Aim aim = new CourseGuide.Aim();
        aim.speed.set(5.0, 1.0, 0.0);
        aim.force.set(700.0, 300.0, -20.0);
        final Vector3d free = guide.steer(aim, new Vector3d(), new Vector3d(), SimulatedCraft.UP, 5.0, 1.0, 11.0, 42.0);
        assertEquals(0.0, free.distance(aim.force), 1.0e-9);
        aim.aside = true;
        final Vector3d aside = guide.steer(aim, new Vector3d(), new Vector3d(), SimulatedCraft.UP, 5.0, 1.0, 11.0, 42.0);
        assertEquals(300.0, aside.y, 1.0e-9, "how it climbs is not a matter of this");
        assertTrue(aside.x > 0.0 && aside.x < 700.0, "calmer than it was asked for, " + aside.x);
        aim.aside = false;
        aim.height = true;
        final Vector3d height = guide.steer(aim, new Vector3d(), new Vector3d(), SimulatedCraft.UP, 5.0, 1.0, 11.0, 42.0);
        assertEquals(700.0, height.x, 1.0e-9);
        assertEquals(-20.0, height.z, 1.0e-9);
    }

    /**
     * It is told the speed for the way that is left, which would make it lag behind.
     */
    @Test
    void staysAtAGoalThatMoves() {
        for (final double rpm : SPEEDS) {
            final SimulatedCraft craft = craft(rpm);
            final Vector3d goal = new Vector3d(12.0, 3.0, 0.0);
            final Vector3d moves = new Vector3d(0.0, 0.0, 3.0);
            craft.aim.known = true;
            craft.aim.behind = true;
            craft.aim.moves.set(moves);
            craft.fly(25.0, t -> {
                craft.aim.goal.set(goal).fma(t, moves);
                craft.tell(new Vector3d(craft.aim.goal).sub(craft.at).normalize(SimulatedCraft.CRUISE));
            });
            assertTrue(craft.at.distance(craft.aim.goal) < 0.15, rpm + " rpm: " + craft.at.distance(craft.aim.goal) + " m off");
            assertTrue(craft.speed.distance(moves) < 0.1, rpm + " rpm: as fast as it, " + craft.speed);
        }
    }

    /**
     * It has to be faster than it is told for that.
     */
    @Test
    void doesNotLoseSomethingThatIsFaster() {
        final SimulatedCraft craft = craft(128.0);
        final Vector3d moves = new Vector3d(5.5, 0.0, 0.0);
        craft.aim.known = true;
        craft.aim.behind = true;
        craft.aim.moves.set(moves);
        craft.fly(60.0, t -> {
            craft.aim.goal.set(8.0, 0.0, 0.0).fma(t, moves);
            craft.tell(new Vector3d(craft.aim.goal).sub(craft.at).normalize(SimulatedCraft.CRUISE));
        });
        assertTrue(craft.at.distance(craft.aim.goal) < 0.5, craft.at.distance(craft.aim.goal) + " m behind");
    }

    /**
     * Also if that is hardly at all: it is not hurried to a place it has all the time for.
     */
    @Test
    void goesAsSlowlyAsItIsTold() {
        for (final double rpm : SPEEDS) {
            for (final double pace : new double[]{0.1, 1.0 / 3.0, 1.0}) {
                final SimulatedCraft craft = craft(rpm);
                craft.aim.known = true;
                craft.aim.goal.set(60.0, 0.0, 0.0);
                craft.fly(20.0, t -> craft.tell(new Vector3d(pace, 0.0, 0.0)));
                assertEquals(pace, craft.speed.x, 0.02 + 0.03 * pace, rpm + " rpm");
            }
        }
    }

    /**
     * Something pulls at the craft like a spring that is to keep it so far away from a wall, without end.
     */
    private static void pull(final SimulatedCraft craft, final double to, final double spring, final double damping) {
        final double left = to - craft.at.x;
        craft.aim.keeps.zero();
        craft.aim.asked.zero();
        if (Math.abs(left) > 1.0e-6) {
            craft.aim.keeps.set(Math.signum(left), 0.0, 0.0);
            craft.aim.left = Math.abs(left);
            craft.aim.asked.set(spring * left - damping * craft.speed.x, 0.0, 0.0);
        }
    }

    /**
     * And a speed regulator wants it to stand, or nothing does.
     */
    @Test
    void keepsItsDistance() {
        for (final double rpm : SPEEDS) {
            for (final double far : new double[]{60.0, 6.0, -15.0}) {
                for (final double damping : new double[]{0.0, 2.0}) {
                    for (final boolean stands : new boolean[]{true, false}) {
                        final SimulatedCraft craft = craft(rpm);
                        final double[] past = new double[2];
                        craft.fly(45.0, t -> {
                            craft.tell(new Vector3d());
                            craft.aim.aside = stands;
                            if (!stands) {
                                craft.aim.force.x = craft.aim.force.z = 0.0;
                            }
                            pull(craft, far, 3.0, damping);
                            past[0] = Math.max(past[0], (craft.at.x - far) * Math.signum(far));
                            past[1] = Math.max(past[1], craft.lean());
                        });
                        final String what = rpm + " rpm, " + far + " m, " + damping + ", " + stands + ": at " + craft.at + ", past it by " + past[0] + ", leant " + past[1];
                        assertTrue(past[0] < 0.5 && past[1] < 26.0, what);
                        assertEquals(far, craft.at.x, 0.1, what);
                        assertTrue(craft.speed.length() < 0.05, what);
                    }
                }
            }
        }
    }

    /**
     * What kept it lets go of it while it is on its way there: it stays where it stops, and does not fly back to where it once stood.
     */
    @Test
    void staysWhereItIsLetGo() {
        for (final double rpm : SPEEDS) {
            final SimulatedCraft craft = craft(rpm);
            craft.fly(5.0, t -> craft.tell(new Vector3d()));
            craft.fly(5.0, t -> {
                craft.tell(new Vector3d());
                pull(craft, 80.0, 3.0, 0.0);
            });
            final double let = craft.at.x;
            assertTrue(craft.speed.x > 3.0, rpm + " rpm: on its way, " + craft.speed);
            craft.aim.keeps.zero();
            craft.aim.asked.zero();
            final double[] back = new double[1];
            craft.fly(15.0, t -> {
                craft.tell(new Vector3d());
                back[0] = Math.max(back[0], -craft.speed.x);
            });
            assertTrue(craft.speed.length() < 0.03 && craft.at.x > let, rpm + " rpm: from " + let + " to " + craft.at + ", " + craft.speed);
            assertTrue(back[0] < 0.7, rpm + " rpm: flies back with " + back[0]);
        }
    }

    /**
     * Other thrusters push it as well, and those only do what the autopilot says: it has no way of its own then.
     */
    @Test
    void hasNoWayOfItsOwnWithOtherThrusters() {
        final CourseGuide.Aim aim = new CourseGuide.Aim();
        aim.known = aim.aside = aim.height = aim.behind = true;
        aim.goal.set(0.0, 0.0, 30.0);
        aim.speed.set(3.0, 0.0, 0.0);
        aim.force.set(3.0 * 42.0, 0.0, 0.0);
        final Vector3d alone = new CourseGuide().steer(aim, new Vector3d(), new Vector3d(), SimulatedCraft.UP, 5.0, 1.0, 11.0, 42.0);
        assertTrue(alone.z > 10.0, "flies after its goal, " + alone);
        aim.helped = true;
        final CourseGuide guide = new CourseGuide();
        final Vector3d helped = guide.steer(aim, new Vector3d(), new Vector3d(), SimulatedCraft.UP, 5.0, 1.0, 11.0, 42.0);
        assertTrue(helped.x > 10.0 && Math.abs(helped.z) < 1.0e-9, "goes where it is told, " + helped);
        // and it does not go back to where it stopped
        aim.speed.zero();
        aim.force.zero();
        for (int i = 0; i < 100; i++) {
            assertEquals(0.0, guide.steer(aim, new Vector3d(0.02 * i, 0.0, 0.0), new Vector3d(), SimulatedCraft.UP, 5.0, 1.0, 11.0, 42.0).length(), 1.0e-9);
        }
    }

    /**
     * Round a right-angled corner, and on from there: the autopilot shows the next way when it is close to the corner.
     */
    @Test
    void doesNotFlyFarPastACorner() {
        for (final double rpm : SPEEDS) {
            final SimulatedCraft craft = craft(rpm);
            final Vector3dc corner = new Vector3d(40.0, 0.0, 0.0);
            final Vector3dc end = new Vector3d(40.0, 0.0, 40.0);
            final SimulatedCraft.Terminal terminal = new SimulatedCraft.Terminal();
            final boolean[] round = new boolean[1];
            final double[] most = new double[2];
            craft.aim.known = true;
            craft.fly(40.0, t -> {
                round[0] |= craft.at.distance(corner) < 2.0;
                craft.aim.goal.set(round[0] ? end : corner);
                craft.aim.passes = craft.aim.turns = !round[0];
                craft.aim.next.set(end);
                craft.tell(round[0] ? terminal.speedFor(craft.at, craft.speed, end) : new Vector3d(corner).sub(craft.at).normalize(SimulatedCraft.CRUISE));
                most[0] = Math.max(most[0], craft.at.x - corner.x());
                most[1] = Math.max(most[1], round[0] ? 0.0 : craft.speed.length());
            });
            assertTrue(most[0] < 2.5, rpm + " rpm: past the corner by " + most[0]);
            assertTrue(most[1] > 4.5, rpm + " rpm: and fast before that, " + most[1]);
            assertTrue(craft.at.distance(end) < 0.05, rpm + " rpm: at the end, " + craft.at.distance(end) + " m off");
        }
    }

    /**
     * A flight terminal lays a wide curve that begins the way the nose of the craft points, if it hardly moves, and the way it flies otherwise. Upwards
     * that would be a loop into the air: after a steep way it nearly stops first. After a level one it flies on.
     */
    @Test
    void nearlyStopsBeforeAWideCurveIfItComesUp() {
        for (final Vector3dc comes : new Vector3dc[]{new Vector3d(0.0, 1.0, 0.0), new Vector3d(1.0, 0.0, 0.0)}) {
            for (final double rpm : SPEEDS) {
                final SimulatedCraft craft = craft(rpm);
                craft.aim.known = craft.aim.passes = craft.aim.turns = true;
                craft.aim.onwards = CourseGuide.Onwards.WIDE_CURVE;
                craft.aim.goal.set(comes).mul(40.0);
                craft.aim.next.set(craft.aim.goal).add(0.0, 0.0, 60.0);
                double fastest = 0.0;
                while (craft.at.distance(craft.aim.goal) > 2.0 && craft.time < 60.0) {
                    craft.tell(new Vector3d(craft.aim.goal).sub(craft.at).normalize(SimulatedCraft.CRUISE));
                    craft.step();
                    fastest = Math.max(fastest, craft.speed.length());
                }
                final String what = comes + " at " + rpm + " rpm: up to " + fastest + " m/s, there with " + craft.speed.length() + " after " + craft.time + " s";
                assertTrue(fastest > 4.5 && craft.time < 20.0, what);
                assertTrue(comes.y() > 0.0 ? craft.speed.length() < 0.5 : craft.speed.length() > 4.0, what);
            }
        }
    }

    /**
     * How a craft flew along a curve.
     */
    private static final class Along {
        private final Curve curve;
        private double place;
        private double strays;
        private double fastest;
        private double leans;
        private double arrived = Double.NaN;

        private Along(final Curve curve) {
            this.curve = curve;
        }

        /**
         * @param speed how fast it is told to fly, to somewhere ahead on the curve [m/s]
         */
        private void tell(final SimulatedCraft craft, final double speed, final double time) {
            craft.aim.known = true;
            craft.aim.goal.set(this.curve.at(this.curve.length()));
            // (the terminal knows where the craft was a tick ago)
            if (Math.round(time / SimulatedCraft.DT) % 2 == 0) {
                craft.aim.curve = this.curve.ahead(this.curve.length() - this.place);
                this.place = craft.aim.curve.nearest(craft.at);
            }
            craft.tell(this.curve.at(this.place + 4.0).sub(craft.at).normalize(speed));
            this.strays = Math.max(this.strays, craft.at.distance(this.curve.at(this.curve.ahead(this.curve.length() - this.place).nearest(craft.at))));
            this.fastest = Math.max(this.fastest, craft.speed.length());
            this.leans = Math.max(this.leans, craft.lean());
            if (Double.isNaN(this.arrived) && craft.at.distance(craft.aim.goal) < 0.75) {
                this.arrived = time;
            }
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "there after %.1f s of %.1f m, %.2f off the curve, up to %.1f m/s, leant up to %.1f°", this.arrived, this.curve.length(), this.strays,
                    this.fastest, this.leans);
        }
    }

    /**
     * To a place, and on from there in a curve, that begins the way it flies when it is close to that place.
     *
     * @param comes where it comes from, seen from there
     * @param to    where it goes, seen from there
     */
    private static Along bow(final SimulatedCraft craft, final double speed, final Vector3dc comes, final Vector3dc to) {
        final Vector3dc end = new Vector3d(to);
        craft.at.set(comes);
        craft.aim.known = craft.aim.passes = craft.aim.turns = true;
        craft.aim.onwards = CourseGuide.Onwards.CURVE;
        craft.aim.next.set(end);
        final Along[] along = new Along[1];
        final double[] from = new double[1];
        craft.fly(80.0, t -> {
            if (along[0] == null && craft.at.length() < 2.0) {
                along[0] = new Along(Curve.through(CurveTest.bow(craft.at, craft.speed, end)));
                craft.aim.passes = craft.aim.turns = false;
                from[0] = t;
            }
            if (along[0] == null) {
                craft.tell(new Vector3d(craft.at).normalize(-speed));
            } else {
                along[0].tell(craft, speed, t - from[0]);
            }
        });
        return along[0];
    }

    /**
     * It is told to go to a point on the curve ahead of it, at full speed, round every bend.
     */
    @Test
    void staysOnACurve() {
        final Vector3dc below = new Vector3d(0.0, -12.0, 0.0);
        final Vector3dc beside = new Vector3d(-100.0, 0.0, 0.0);
        for (final double rpm : new double[]{32, 64, 256}) {
            for (final double[] to : new double[][]{{25, 0, 0}, {60, 0, 0}, {12, 0, 0}, {20, -6, -20}, {5, 25, 0}, {20, -10, 0}}) {
                staysOnACurve(rpm, 5.0, below, new Vector3d(to[0], to[1], to[2]));
            }
            for (final double[] to : new double[][]{{0, 0, 30}, {-10, 0, 30}, {20, 0, 20}, {0, 8, 80}, {0, 0, 120}}) {
                staysOnACurve(rpm, 5.0, beside, new Vector3d(to[0], to[1], to[2]));
                staysOnACurve(rpm, 12.0, beside, new Vector3d(to[0], to[1], to[2]));
            }
        }
    }

    private static void staysOnACurve(final double rpm, final double speed, final Vector3dc comes, final Vector3dc to) {
        final SimulatedCraft craft = craft(rpm);
        final Along along = bow(craft, speed, comes, to);
        final String what = rpm + " rpm, at " + speed + " m/s from " + comes + " to " + to + ": " + along;
        assertTrue(along.strays < 0.9, what);
        assertTrue(along.fastest < speed + 0.3 && along.leans < 24.0, what);
        // (it is slow where the curve bends most)
        assertTrue(along.arrived < along.curve.length() / speed + 11.0, what);
        assertTrue(craft.at.distance(to) < 0.01 && craft.speed.length() < 0.01, what + ", at last " + craft.at.distance(to) + " m off");
    }

    /**
     * Into a curve in another height: the autopilot has it climb or sink the way its nose points first, and lays the curve when it is there.
     *
     * @param nose   where that points
     * @param climbs how far it is up to that height [m]
     * @param to     where it goes, seen from the craft
     */
    private static Along later(final SimulatedCraft craft, final double speed, final Vector3dc nose, final double climbs, final Vector3dc to) {
        final Vector3dc end = new Vector3d(to).add(craft.at);
        final double height = craft.at.y + climbs;
        craft.aim.known = true;
        craft.aim.passes = craft.aim.turns = false;
        craft.aim.goal.set(end);
        final Along[] along = new Along[1];
        final double[] from = {craft.time};
        craft.fly(100.0, t -> {
            final double left = height - craft.at.y;
            if (along[0] == null && Math.signum(climbs) * left <= 0.1) {
                along[0] = new Along(Curve.through(CurveTest.bow(craft.at, nose, end)));
                craft.aim.later = null;
                from[0] = t;
            }
            if (along[0] != null) {
                along[0].tell(craft, speed, t - from[0]);
                return;
            }
            // (it draws it as if that were a straight line)
            craft.aim.until = Math.abs(left);
            craft.aim.later = Curve.through(CurveTest.bow(new Vector3d(nose).mul(Math.abs(left)).add(craft.at.x, height, craft.at.z), nose, end));
            final double steep = Math.min(1.0, Math.abs(left) / Math.max(2.0, 0.75 * craft.speed.length()));
            craft.tell(new Vector3d(nose).add(0.0, Math.copySign(steep, left), 0.0).normalize(speed));
        });
        return along[0];
    }

    /**
     * That curve may turn round at once.
     */
    @Test
    void isSlowEnoughForACurveThatComesLater() {
        final Vector3dc nose = new Vector3d(1.0, 0.0, 0.0);
        for (final double rpm : new double[]{32, 64, 256}) {
            for (final double speed : new double[]{5.0, 12.0}) {
                for (final double climbs : new double[]{25.0, 6.0, -10.0}) {
                    for (final double[] to : new double[][]{{80, 0, 0}, {30, 0, 60}, {0, 0, 50}, {-20, 0, 50}, {-20, -5, -60}}) {
                        final SimulatedCraft craft = craft(rpm);
                        final Along along = later(craft, speed, nose, climbs, new Vector3d(to[0], climbs + to[1], to[2]));
                        final String what = rpm + " rpm, at " + speed + " m/s, " + climbs + " up and to " + to[0] + ", " + to[1] + ", " + to[2] + ": " + along;
                        assertTrue(along.strays < 0.9, what);
                        assertTrue(along.fastest < speed + 0.3 && along.leans < 24.0, what);
                        assertTrue(craft.at.distance(to[0], climbs + to[1], to[2]) < 0.01 && craft.speed.length() < 0.01, what + ", at last at " + craft.at);
                    }
                }
            }
        }
    }

    /**
     * To a place, and on from there in a curve that begins the way its nose points: not the way it comes.
     */
    @Test
    void isSlowBeforeACurveThatBeginsAnotherWay() {
        final Vector3dc nose = new Vector3d(1.0, 0.0, 0.0);
        for (final double rpm : new double[]{32, 64, 256}) {
            for (final double speed : new double[]{5.0, 12.0}) {
                for (final double[] comes : new double[][]{{0, 0, -60}, {60, 0, 0}, {-60, 0, 0}, {0, -30, 0}, {-50, 0, 50}}) {
                    for (final double climbs : new double[]{0.0, 5.0}) {
                        final SimulatedCraft craft = craft(rpm);
                        final Vector3dc end = new Vector3d(10.0, climbs, 60.0);
                        craft.at.set(comes);
                        craft.aim.known = craft.aim.passes = craft.aim.turns = true;
                        craft.aim.onwards = CourseGuide.Onwards.CURVE;
                        craft.aim.next.set(end);
                        craft.aim.begins.set(nose);
                        craft.aim.from.set(climbs, climbs, 0.0);
                        double fastest = 0.0;
                        while (craft.at.length() > 2.0 && craft.time < 100.0) {
                            craft.tell(new Vector3d(craft.at).normalize(-speed));
                            craft.step();
                            fastest = Math.max(fastest, craft.speed.length());
                        }
                        final double there = craft.speed.length();
                        final Along along = later(craft, speed, nose, climbs - craft.at.y, new Vector3d(end).sub(craft.at));
                        final String what = rpm + " rpm, at " + speed + " m/s from " + comes[0] + ", " + comes[1] + ", " + comes[2] + ", " + climbs + " up: up to " + fastest + " m/s, there with "
                                + there + ": " + along;
                        assertTrue(fastest > 4.5, what);
                        assertTrue(along.strays < 1.1, what);
                        assertTrue(craft.at.distance(end) < 0.01 && craft.speed.length() < 0.01, what + ", at last at " + craft.at);
                    }
                }
            }
        }
    }

    /**
     * It has been blown off its curve: it goes back to it on its way, no faster than it is told.
     */
    @Test
    void comesBackToACurve() {
        for (final double rpm : SPEEDS) {
            final SimulatedCraft craft = craft(rpm);
            final Along along = new Along(Curve.through(CurveTest.bow(new Vector3d(), new Vector3d(1.0, 0.0, 0.0), new Vector3d(70.0, 0.0, 30.0))));
            craft.at.set(3.0, 4.0, -6.0);
            craft.fly(12.0, t -> along.tell(craft, 5.0, t));
            assertTrue(along.fastest < 5.3, rpm + " rpm: " + along);
            along.strays = 0.0;
            craft.fly(30.0, t -> along.tell(craft, 5.0, t));
            assertTrue(along.strays < 0.25, rpm + " rpm: " + along);
            assertTrue(craft.at.distance(70.0, 0.0, 30.0) < 0.02, rpm + " rpm: at last at " + craft.at);
        }
    }

    /**
     * Wherever it starts: far out, on it, and right in the middle.
     */
    @Test
    void fliesRoundACircle() {
        for (final double rpm : SPEEDS) {
            for (final double from : new double[]{25.0, 12.0, 0.0}) {
                for (final double way : new double[]{1.0, -1.0}) {
                    final SimulatedCraft craft = craft(rpm);
                    craft.at.set(from, 5.0, 0.0);
                    craft.aim.known = craft.aim.round = true;
                    craft.aim.radius = 12.0;
                    craft.aim.pace = 3.0;
                    craft.aim.axis.set(0.0, way, 0.0);
                    craft.fly(25.0, t -> craft.tell(new Vector3d()));
                    final Vector3d last = new Vector3d(craft.at);
                    final double[] turned = new double[1];
                    final double[] off = new double[2];
                    craft.fly(30.0, t -> {
                        craft.tell(new Vector3d());
                        turned[0] += last.cross(craft.at, new Vector3d()).y / 144.0;
                        last.set(craft.at);
                        off[0] = Math.max(off[0], Math.abs(Math.hypot(craft.at.x, craft.at.z) - 12.0));
                        off[1] = Math.max(off[1], Math.abs(craft.at.y));
                    });
                    final String what = rpm + " rpm, from " + from + ", way " + way + ": off by " + off[0] + " and " + off[1] + ", turned " + turned[0] + ", " + craft.speed.length() + " m/s";
                    assertTrue(off[0] < 0.15 && off[1] < 0.1, what);
                    assertEquals(3.0, craft.speed.length(), 0.1, what);
                    assertEquals(way * 30.0 * 3.0 / 12.0, turned[0], 0.4, what);
                }
            }
        }
    }

    /**
     * Too fast for the circle: it would have to lean further than it can.
     */
    @Test
    void doesNotFlyFasterRoundACircleThanItCan() {
        final SimulatedCraft craft = craft(128.0);
        craft.at.set(4.0, 0.0, 0.0);
        craft.aim.known = craft.aim.round = true;
        craft.aim.radius = 4.0;
        craft.aim.pace = 20.0;
        craft.aim.axis.set(0.0, 1.0, 0.0);
        craft.fly(30.0, t -> craft.tell(new Vector3d()));
        assertEquals(4.0, Math.hypot(craft.at.x, craft.at.z), 0.5);
        assertTrue(craft.speed.length() > 1.0 && craft.speed.length() < 3.5 && craft.lean() < 25.0, craft.speed.length() + " m/s, leans " + craft.lean());
    }

    /**
     * At the very goal, on the axis of the circle, without rotors that turn it.
     */
    @Test
    void alwaysHasAnAnswer() {
        final CourseGuide guide = new CourseGuide();
        for (int kind = 0; kind < 64; kind++) {
            final CourseGuide.Aim aim = new CourseGuide.Aim();
            aim.onwards = CourseGuide.Onwards.values()[(kind >> 4) % CourseGuide.Onwards.values().length];
            aim.curve = (kind & 32) != 0 ? Curve.through(CurveTest.bow(new Vector3d(-9.0, 0.0, 0.0), new Vector3d(0.0, 0.0, 1.0), new Vector3d())).ahead(0.0) : null;
            aim.known = aim.aside = aim.height = true;
            aim.passes = (kind & 1) != 0;
            aim.turns = (kind & 2) != 0;
            aim.behind = (kind & 4) != 0;
            aim.round = (kind & 8) != 0;
            aim.axis.set(0.0, 1.0, 0.0);
            aim.radius = 5.0;
            aim.pace = 2.0;
            for (final double can : new double[]{0.0, 1.0e-6, 3.0}) {
                assertTrue(guide.steer(aim, new Vector3d(), new Vector3d(), SimulatedCraft.UP, can, can, 11.0, 42.0).isFinite(), "kind " + kind + ", " + can);
                aim.speed.set(5.0, 0.0, 0.0);
                assertTrue(guide.steer(aim, new Vector3d(), new Vector3d(3.0, 1.0, 0.0), SimulatedCraft.UP, can, can, 11.0, 42.0).isFinite(), "kind " + kind + ", " + can);
                aim.speed.zero();
            }
        }
    }
}
