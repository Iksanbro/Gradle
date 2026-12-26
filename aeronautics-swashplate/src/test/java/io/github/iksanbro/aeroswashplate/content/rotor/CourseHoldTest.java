package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Flies simulated crafts from one point to another with {@link CourseHold} and {@link AngleHold}, asked for forces like those the autopilot of a
 * mod for crafts with thrusters asks for.
 */
class CourseHoldTest {
    private static final Vector3d[] GOALS = {new Vector3d(1.0, 0.0, 0.0), new Vector3d(0.0, 0.0, 3.0), new Vector3d(8.0, 0.0, 0.0),
            new Vector3d(-30.0, 0.0, 0.0), new Vector3d(30.0, 14.0, 0.0), new Vector3d(0.0, 10.0, -60.0), new Vector3d(5.0, -12.0, 5.0)};

    /**
     * Big ones and small ones, with fast rotors and slow ones, close to the center of mass and high above it.
     */
    @Test
    void everyCraftGetsToItsGoalAndStaysThere() {
        final List<String> failures = new ArrayList<>();
        for (final double rpm : new double[]{64, 128, 256}) {
            for (final double inertia : new double[]{1.0, 4.8, 10.0}) {
                for (final double arm : new double[]{0.8, 3.3}) {
                    for (final double drag : new double[]{0.0, 0.22}) {
                        for (final Vector3d goal : GOALS) {
                            final SimulatedCraft craft = new SimulatedCraft(42.0, inertia, arm, rpm, 2.5);
                            craft.drag = drag;
                            craft.fades = 0.02;
                            craft.flyTo(goal, 40.0);
                            final boolean flat = goal.y == 0.0;
                            if (!(craft.arrived < goal.length() / SimulatedCraft.CRUISE + 11.0) || craft.off > 0.03 || craft.past > 0.1 || craft.swings > 0.1
                                    || craft.mostLean > 25.5 || flat && (craft.lowest < -0.15 || craft.highest > 0.15)) {
                                failures.add(rpm + " rpm, inertia " + inertia + ", arm " + arm + ", drag " + drag + ", to " + goal + ": " + craft);
                            }
                        }
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), "crafts that did not: " + failures);
    }

    /**
     * It takes long to lean, and needs nearly all the pitch it is given for that.
     */
    @Test
    void aSluggishCraftTakesLongerButDoesNotSwingEither() {
        for (final Vector3d goal : GOALS) {
            final SimulatedCraft craft = new SimulatedCraft(42.0, 10.0, 0.8, 32.0, 2.5);
            craft.drag = 0.22;
            craft.craft.most = Math.toRadians(5.0);
            craft.flyTo(goal, 60.0);
            assertTrue(craft.arrived < 40.0 && craft.off < 0.05 && craft.past < 0.1 && craft.swings < 0.1, goal + ": " + craft);
        }
    }

    /**
     * Wind, a balloon that carries a part of it, a load nobody counted.
     */
    @Test
    void makesUpForWhatPushesIt() {
        for (final Vector3d push : new Vector3d[]{new Vector3d(1.0, 0.0, 0.0), new Vector3d(0.0, 3.5, 0.0), new Vector3d(0.0, -3.5, 0.0), new Vector3d(-0.5, 2.0, 1.0)}) {
            for (final double rpm : new double[]{64, 256}) {
                final SimulatedCraft craft = new SimulatedCraft(42.0, 3.5, 2.5, rpm, 2.5);
                craft.drag = 0.2;
                craft.push.set(push);
                craft.flyTo(new Vector3d(0.0, 0.0, -20.0), 40.0);
                assertTrue(craft.arrived < 15.0 && craft.off < 0.03 && craft.swings < 0.1, rpm + " rpm, pushed " + push + ": " + craft);
                assertTrue(craft.lowest > -3.0 && craft.highest < 3.5, "it should not lose its height for long, " + rpm + " rpm, pushed " + push + ": " + craft);
                final Vector3d found = new Vector3d(craft.course.pushed()).div(craft.mass);
                assertTrue(found.distance(push) < 0.05, "it should know what pushes it, " + push + ": " + found);
            }
        }
    }

    /**
     * A load on one side: it hangs leaning then, and its disks lift upright all the same.
     */
    @Test
    void staysWhereItIsWithAWeightOnOneSide() {
        final SimulatedCraft craft = new SimulatedCraft(42.0, 3.5, 2.5, 128.0, 2.5);
        craft.drag = 0.2;
        craft.turns.set(0.5, -0.8);
        craft.flyTo(new Vector3d(10.0, 0.0, 0.0), 40.0);
        assertTrue(craft.arrived < 20.0 && craft.off < 0.03 && craft.swings < 0.1, craft.toString());
        assertTrue(craft.lean() > 0.5, "its mast leans, " + craft.lean());
        assertEquals(1.0, craft.state.lift.normalize(new Vector3d()).y, 1.0e-3, "its rotors lift upright");
    }

    /**
     * With no more than that to spare it leans less, and gets there later.
     */
    @Test
    void doesNotSinkForLackOfLift() {
        for (final double most : new double[]{1.03, 1.1, 1.3}) {
            final SimulatedCraft craft = new SimulatedCraft(42.0, 3.5, 2.5, 64.0, most);
            craft.drag = 0.2;
            craft.flyTo(new Vector3d(0.0, 0.0, -40.0), 40.0);
            assertTrue(craft.arrived < 25.0 && craft.off < 0.03, most + ": " + craft);
            assertTrue(craft.lowest > -0.3 && craft.highest < 0.3, most + ": " + craft);
        }
    }

    @Test
    void standsUprightOnTheGround() {
        final CourseHold hold = new CourseHold();
        final CourseHold.Craft craft = craft();
        craft.flies = false;
        for (int i = 0; i < 40; i++) {
            hold.step(craft, new Vector3d(300.0, 200.0, -100.0), 0.025);
        }
        assertEquals(0.0, hold.turn().length(), 1.0e-12, "it cannot lean there");
        assertEquals(200.0, hold.thrust(), 1.0e-9, "but it can get light");
        hold.step(craft, new Vector3d(0.0, 5000.0, 0.0), 0.025);
        assertEquals(craft.most, hold.thrust(), 1.0e-9);
        hold.step(craft, new Vector3d(0.0, -500.0, 0.0), 0.025);
        assertEquals(0.0, hold.thrust(), 1.0e-9);
    }

    @Test
    void hasNoAnswerToNonsense() {
        final CourseHold hold = new CourseHold();
        final CourseHold.Craft craft = craft();
        hold.step(craft, new Vector3d(0.0, 400.0, 0.0), 0.025);
        assertTrue(hold.thrust() > 0.0);
        hold.step(craft, new Vector3d(Double.NaN, 400.0, 0.0), 0.025);
        assertEquals(0.0, hold.thrust(), 0.0);
        craft.lift.set(0.0, Double.NaN, 0.0);
        craft.drag.set(Double.POSITIVE_INFINITY, 0.0, 0.0);
        hold.step(craft, new Vector3d(100.0, 400.0, 0.0), 0.025);
        hold.step(craft, new Vector3d(100.0, 400.0, 0.0), 0.025);
        assertTrue(hold.turn().isFinite() && Double.isFinite(hold.thrust()));
        craft.most = 0.0;
        hold.step(craft, new Vector3d(0.0, 400.0, 0.0), 0.025);
        assertEquals(0.0, hold.thrust(), 0.0, "nothing without rotors that lift");
    }

    /**
     * Whichever way round it is, there is a way back.
     */
    @Test
    void knowsAWayBackFromUpsideDown() {
        final CourseHold hold = new CourseHold();
        final CourseHold.Craft craft = craft();
        craft.attitude.rotateX(Math.PI);
        hold.step(craft, new Vector3d(0.0, 400.0, 0.0), 0.025);
        assertEquals(Math.PI, hold.turn().length(), 1.0e-6);
        craft.attitude.identity().rotateZ(2.0);
        hold.reset();
        hold.step(craft, new Vector3d(0.0, 400.0, 0.0), 0.025);
        assertEquals(0.0, hold.turn().x(), 1.0e-6);
        assertEquals(-2.0, hold.turn().y(), 1.0e-6);
        assertTrue(hold.thrust() >= 0.0, "it never pushes itself down");
    }

    private static CourseHold.Craft craft() {
        final CourseHold.Craft craft = new CourseHold.Craft();
        craft.mass = 40.0;
        craft.weight = 440.0;
        craft.most = 1000.0;
        craft.lift.set(0.0, 440.0, 0.0);
        craft.others.set(0.0, -440.0, 0.0);
        return craft;
    }
}
