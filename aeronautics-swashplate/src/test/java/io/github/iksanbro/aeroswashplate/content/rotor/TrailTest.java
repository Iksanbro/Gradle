package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrailTest {
    /**
     * @param at where the craft is
     * @param to the corners of the trail, which starts at the first of them; it has a point every quarter of a meter
     */
    private static List<Vector3d> points(final Vector3d at, final Vector3d... to) {
        final List<Vector3d> points = new ArrayList<>();
        points.add(at);
        points.add(new Vector3d(to[0]));
        for (int i = 1; i < to.length; i++) {
            final int steps = (int) Math.round(to[i].distance(to[i - 1]) * 4.0);
            for (int k = 1; k <= steps; k++) {
                points.add(to[i - 1].lerp(to[i], k / (double) steps, new Vector3d()));
            }
        }
        return points;
    }

    @Test
    void goesStraightToTheEndOfAShortOne() {
        final Trail trail = Trail.along(points(new Vector3d(), new Vector3d(), new Vector3d(9.0, 1.0, 0.0)), true);
        assertEquals(0.0, trail.goal().distance(9.0, 1.0, 0.0), 1.0e-9);
        assertTrue(trail.ends());
        assertNull(trail.next());
    }

    @Test
    void looksNoFurtherThanItMattersNow() {
        final Trail trail = Trail.along(points(new Vector3d(), new Vector3d(), new Vector3d(60.0, 0.0, 0.0)), true);
        assertFalse(trail.ends(), "it goes on");
        assertEquals(16.0, trail.goal().x(), 1.0, "far enough to be fast");
        assertNull(trail.next(), "straight on");
    }

    @Test
    void knowsWhereItTurns() {
        final Trail trail = Trail.along(points(new Vector3d(), new Vector3d(), new Vector3d(8.0, 0.0, 0.0), new Vector3d(8.0, 0.0, 20.0)), true);
        assertFalse(trail.ends());
        assertTrue(trail.goal().distance(8.0, 0.0, 0.0) < 1.0, "to the corner, " + trail.goal());
        assertNotNull(trail.next());
        assertTrue(trail.next().z() > 5.0 && Math.abs(trail.next().x() - 8.0) < 0.5, "and on from there, " + trail.next());
    }

    /**
     * It has flown past a corner: it comes back to the trail further on, not where it left it.
     */
    @Test
    void comesBackToItAsItFliesOn() {
        final Vector3d at = new Vector3d(3.0, 0.0, 0.0);
        final Vector3d[] way = {new Vector3d(), new Vector3d(0.0, 0.0, 30.0)};
        final Trail on = Trail.along(points(at, way), true);
        assertTrue(on.goal().z() > 9.0, "further on, " + on.goal());
        final Trail first = Trail.along(points(at, way), false);
        assertTrue(first.goal().z() < 2.0, "it has not been on it yet: the shortest way, " + first.goal());
        assertNotNull(first.next());
        final Trail lost = Trail.along(points(new Vector3d(6.0, 0.0, 0.0), way), true);
        assertTrue(lost.goal().z() < 2.0, "too far away for that, " + lost.goal());
    }

    @Test
    void takesWhatItGets() {
        final Vector3d one = new Vector3d(1.0, 2.0, 3.0);
        for (final List<Vector3d> points : List.of(List.of(one), List.of(one, one), List.of(one, one, one), List.of(one, new Vector3d(1.1, 2.0, 3.0), one))) {
            final Trail trail = Trail.along(points, true);
            assertTrue(trail.goal().isFinite() && trail.goal().distance(one) < 0.2 && trail.ends(), points + ": " + trail);
        }
    }
}
