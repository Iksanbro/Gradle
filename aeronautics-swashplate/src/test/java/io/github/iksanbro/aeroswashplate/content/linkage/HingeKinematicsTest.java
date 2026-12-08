package io.github.iksanbro.aeroswashplate.content.linkage;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HingeKinematicsTest {
    // a blade along +X hinged at the origin; the connector sits 0.7 north (-Z) of the axis
    private static final Vector3dc HINGE = new Vector3d(0, 0, 0);
    private static final Vector3dc AXIS = new Vector3d(1, 0, 0);
    private static final Vector3dc C0 = new Vector3d(1, 0, -0.7);
    // the ring point below the connector
    private static final Vector3dc P0 = new Vector3d(1, -1, -0.7);

    @Test
    void restLengthKeepsTheAngle() {
        assertEquals(0.0, HingeKinematics.solve(HINGE, AXIS, C0, P0, 1.0, 0.0), 1e-9);
    }

    @Test
    void solutionReallyHasTheRodLength() {
        final Vector3d target = new Vector3d(P0).add(0, 0.15, 0);
        final double angle = HingeKinematics.solve(HINGE, AXIS, C0, target, 1.0, 0.0);
        final Vector3d point = HingeKinematics.pointAt(HINGE, AXIS, C0, angle);
        assertEquals(1.0, point.distance(target), 1e-9);
        assertTrue(Math.abs(angle) < 0.5, "should stay on the branch near the old angle");
    }

    @Test
    void pushingTheRodUpTurnsTheLinkedPointUp() {
        final double angle = HingeKinematics.solve(HINGE, AXIS, C0, new Vector3d(P0).add(0, 0.1, 0), 1.0, 0.0);
        final Vector3d point = HingeKinematics.pointAt(HINGE, AXIS, C0, angle);
        assertTrue(point.y > 0.09, "the connector should rise with the rod, " + point);
        // about the lever rule: rise / arm
        assertEquals(Math.asin(0.1 / 0.7), Math.abs(angle), 0.02);
    }

    @Test
    void unreachableTargetComesAsCloseAsPossible() {
        final Vector3d far = new Vector3d(1, -5, -0.7);
        final double angle = HingeKinematics.solve(HINGE, AXIS, C0, far, 1.0, 0.0);
        final Vector3d point = HingeKinematics.pointAt(HINGE, AXIS, C0, angle);
        // the closest point of the circle the connector moves on: towards the target, seen along the axis
        final double towards = 0.7 / Math.hypot(5.0, 0.7);
        assertEquals(-5.0 * towards, point.y, 1e-6);
        assertEquals(-0.7 * towards, point.z, 1e-6);
    }

    @Test
    void closestWrapsByWholeTurns() {
        assertEquals(0.1, HingeKinematics.closest(0.1 + 4 * Math.PI, 0.0), 1e-9);
        assertEquals(Math.PI - 0.1, HingeKinematics.closest(-Math.PI - 0.1, 3.0), 1e-9);
    }

    @Test
    void pointAtIsRightHanded() {
        final Vector3d p = HingeKinematics.pointAt(HINGE, new Vector3d(0, 1, 0), new Vector3d(1, 0, 0), Math.PI / 2);
        assertEquals(0.0, p.x, 1e-9);
        assertEquals(-1.0, p.z, 1e-9);
    }
}
