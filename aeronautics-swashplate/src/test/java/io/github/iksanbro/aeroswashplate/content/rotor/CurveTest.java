package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CurveTest {
    /**
     * @param line how long the lines between its points are [m]
     */
    private static List<Vector3d> circle(final double radius, final double angle, final double line) {
        final List<Vector3d> points = new ArrayList<>();
        final int count = (int) Math.ceil(radius * angle / line);
        for (int i = 0; i <= count; i++) {
            final double a = angle * i / count;
            points.add(new Vector3d(radius * Math.sin(a), 7.0, radius * (1.0 - Math.cos(a))));
        }
        return points;
    }

    /**
     * A curve with handles of a third of the way, from where a craft is, first the way it flies: like the navigation terminal of Create: Flight Control
     * lays it.
     */
    static List<Vector3d> bow(final Vector3dc from, final Vector3dc flies, final Vector3dc to) {
        final double third = from.distance(to) / 3.0;
        final Vector3d second = new Vector3d(flies).normalize(third).add(from);
        final Vector3d last = new Vector3d(to).sub(from).normalize(-third).add(to);
        final int count = (int) Math.max(32.0, Math.min(256.0, 2.0 * (from.distance(second) + second.distance(last) + last.distance(to))));
        final List<Vector3d> points = new ArrayList<>();
        for (int i = 0; i <= count; i++) {
            final double t = (double) i / count;
            final double u = 1.0 - t;
            points.add(new Vector3d(from).mul(u * u * u).fma(3.0 * u * u * t, second).fma(3.0 * u * t * t, last).fma(t * t * t, to));
        }
        return points;
    }

    @Test
    void knowsWhereToACircleGoes() {
        for (final double line : new double[]{0.15, 0.5, 1.2}) {
            final double radius = 12.0;
            final Curve curve = Curve.through(circle(radius, 2.5, line));
            assertNotNull(curve);
            assertEquals(radius * 2.5, curve.length(), 0.05);
            for (double along = 0.0; along <= curve.length(); along += 0.05) {
                final double a = along / radius;
                final String where = "lines of " + line + " m, after " + along + " m";
                assertTrue(curve.at(along).distance(radius * Math.sin(a), 7.0, radius * (1.0 - Math.cos(a))) < 0.04, where);
                assertTrue(curve.way(along).distance(Math.cos(a), 0.0, Math.sin(a)) < 0.02, where + " it goes to " + curve.way(along));
                assertTrue(curve.bend(along).mul(radius).distance(-Math.sin(a), 0.0, Math.cos(a)) < 0.08, where + " it bends by " + curve.bend(along).mul(radius));
            }
        }
    }

    /**
     * What the craft is pushed with for the bends must not shake.
     */
    @Test
    void bendsEvenly() {
        final Curve curve = Curve.through(bow(new Vector3d(0.0, 12.0, 0.0), new Vector3d(0.0, 1.0, 0.0), new Vector3d(25.0, 12.0, 0.0)));
        assertNotNull(curve);
        // more and more at first, up to nine times over the length
        double most = 0.0;
        for (double along = 0.0; along < curve.length(); along += 0.05) {
            most = Math.max(most, curve.bend(along).length());
        }
        assertEquals(9.0 / 25.0, most, 0.05);
        double shakes = 0.0;
        for (double along = 0.3; along < curve.length() - 0.3; along += 0.05) {
            shakes = Math.max(shakes, curve.bend(along + 0.25).add(curve.bend(along - 0.25)).mul(0.5).distance(curve.bend(along)));
        }
        assertTrue(shakes < 0.01, "jumps by " + shakes);
    }

    @Test
    void findsTheCraftWhereItIsAndNotWhereTheCurveComesBy() {
        // all the way round, and a bit
        final Curve curve = Curve.through(circle(5.0, 2.2 * Math.PI, 0.3));
        assertNotNull(curve);
        final Vector3dc craft = new Vector3d(0.4, 7.1, -0.2);
        assertEquals(0.4, curve.nearest(craft), 0.1);
        final double round = 2.0 * Math.PI * 5.0;
        final Curve later = curve.ahead(curve.length() - round + 0.5);
        assertEquals(round + 0.4, later.nearest(craft), 0.1);
        assertEquals(curve.length(), later.length(), 1.0e-9);
        // beyond its end the last of it is nearest
        assertEquals(curve.length(), curve.ahead(0.0).nearest(curve.at(curve.length()).fma(3.0, curve.way(curve.length()))), 1.0e-9);
    }

    /**
     * A long straight part is a single line.
     */
    @Test
    void staysStraightWhereItIsStraight() {
        final List<Vector3d> points = circle(10.0, 0.5 * Math.PI, 0.15);
        points.add(new Vector3d(10.0, 7.0, 40.0));
        final Curve curve = Curve.through(points);
        assertNotNull(curve);
        for (double along = 5.0 * Math.PI + 2.0; along <= curve.length(); along += 0.1) {
            assertTrue(curve.way(along).distance(0.0, 0.0, 1.0) < 1.0e-3 && curve.bend(along).length() < 1.0e-3, "after " + along + " m " + curve.way(along) + " " + curve.bend(along));
        }
        // two points are enough
        final Curve line = Curve.through(List.of(new Vector3d(1.0, 2.0, 3.0), new Vector3d(1.0, 2.0, 303.0)));
        assertNotNull(line);
        assertTrue(line.way(100.0).distance(0.0, 0.0, 1.0) < 1.0e-9 && line.bend(299.0).length() < 1.0e-9);
        assertEquals(50.0, line.ahead(250.5).nearest(new Vector3d(4.0, 2.0, 53.0)), 1.0e-6);
    }

    @Test
    void hasNoDirectionIfItIsTooShort() {
        assertNull(Curve.through(List.of()));
        assertNull(Curve.through(List.of(new Vector3d())));
        assertNull(Curve.through(List.of(new Vector3d(), new Vector3d(), new Vector3d(0.1, 0.0, 0.0))));
        assertNull(Curve.through(List.of(new Vector3d(), new Vector3d(Double.NaN, 0.0, 0.0))));
        final Curve doubled = Curve.through(List.of(new Vector3d(), new Vector3d(), new Vector3d(5.0, 0.0, 0.0), new Vector3d(5.0, 0.0, 0.0)));
        assertNotNull(doubled);
        assertTrue(doubled.way(0.0).distance(1.0, 0.0, 0.0) < 1.0e-9);
    }
}
