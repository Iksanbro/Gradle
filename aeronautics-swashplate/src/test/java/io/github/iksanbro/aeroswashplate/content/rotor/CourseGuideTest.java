package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.jupiter.api.Test;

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
        for (int kind = 0; kind < 16; kind++) {
            final CourseGuide.Aim aim = new CourseGuide.Aim();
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
