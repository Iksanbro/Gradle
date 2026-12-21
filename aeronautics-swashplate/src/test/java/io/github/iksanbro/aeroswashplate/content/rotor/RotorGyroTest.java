package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RotorGyroTest {
    private static final Vector3dc UP = new Vector3d(0, 1, 0);
    private static final double EPS = 1.0e-9;

    @Test
    void spinningRotorPushesBackAgainstATilt() {
        // a rotor spinning right-handed about +Y, the craft pitching about +X (its top goes towards +Z):
        // turning L = +Y about +X takes a torque along +Z from the craft, which feels -Z
        final Vector3d impulse = RotorGyro.craftImpulse(UP, 2.0, 10.0, 10.0, new Vector3d(0.5, 0, 0), 0.1, new Vector3d());
        assertEquals(0.0, impulse.x, EPS);
        assertEquals(0.0, impulse.y, EPS);
        assertEquals(-2.0 * 10.0 * 0.5 * 0.1, impulse.z, EPS);
    }

    @Test
    void gyroscopicTorqueGrowsWithTheSpin() {
        final Vector3d slow = RotorGyro.craftImpulse(UP, 2.0, 5.0, 5.0, new Vector3d(0, 0, 1), 0.05, new Vector3d());
        final Vector3d fast = RotorGyro.craftImpulse(UP, 2.0, 20.0, 20.0, new Vector3d(0, 0, 1), 0.05, new Vector3d());
        assertEquals(4.0 * slow.length(), fast.length(), EPS);
    }

    @Test
    void turningAboutTheRotorAxisTakesNoGyroscopicTorque() {
        final Vector3d impulse = RotorGyro.craftImpulse(UP, 2.0, 10.0, 10.0, new Vector3d(0, 3.0, 0), 0.1, new Vector3d());
        assertEquals(0.0, impulse.length(), EPS);
    }

    @Test
    void spinningUpTurnsTheCraftTheOtherWay() {
        final Vector3d impulse = RotorGyro.craftImpulse(UP, 2.0, 10.0, 8.0, new Vector3d(), 0.05, new Vector3d());
        assertEquals(-2.0 * 2.0, impulse.y, EPS);
    }

    @Test
    void noSpinUpKickWithoutALastSpin() {
        final Vector3d impulse = RotorGyro.craftImpulse(UP, 2.0, 10.0, Double.NaN, new Vector3d(), 0.05, new Vector3d());
        assertEquals(0.0, impulse.length(), EPS);
    }

    @Test
    void counterRotatingRotorsCancel() {
        final Vector3d omega = new Vector3d(0.3, -0.2, 0.7);
        final Vector3d lower = RotorGyro.craftImpulse(UP, 2.0, 12.0, 11.0, omega, 0.05, new Vector3d());
        final Vector3d upper = RotorGyro.craftImpulse(UP, 2.0, -12.0, -11.0, omega, 0.05, new Vector3d());
        assertEquals(0.0, lower.add(upper).length(), EPS);
    }
}
