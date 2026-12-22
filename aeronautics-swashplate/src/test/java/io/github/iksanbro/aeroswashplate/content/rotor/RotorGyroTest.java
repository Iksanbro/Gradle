package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RotorGyroTest {
    private static final Vector3dc UP = new Vector3d(0, 1, 0);
    private static final double EPS = 1.0e-9;

    @Test
    void spinningUpTurnsTheCraftTheOtherWay() {
        final Vector3d impulse = RotorGyro.craftImpulse(UP, 2.0, 10.0, 8.0, new Vector3d());
        assertEquals(-2.0 * 2.0, impulse.y, EPS);
        assertEquals(0.0, impulse.x, EPS);
        assertEquals(0.0, impulse.z, EPS);
    }

    @Test
    void steadySpinTakesNothing() {
        final Vector3d impulse = RotorGyro.craftImpulse(UP, 2.0, 10.0, 10.0, new Vector3d());
        assertEquals(0.0, impulse.length(), EPS);
    }

    @Test
    void noSpinUpKickWithoutALastSpin() {
        final Vector3d impulse = RotorGyro.craftImpulse(UP, 2.0, 10.0, Double.NaN, new Vector3d());
        assertEquals(0.0, impulse.length(), EPS);
    }

    @Test
    void counterRotatingRotorsCancel() {
        final Vector3d lower = RotorGyro.craftImpulse(UP, 2.0, 12.0, 11.0, new Vector3d());
        final Vector3d upper = RotorGyro.craftImpulse(UP, 2.0, -12.0, -11.0, new Vector3d());
        assertEquals(0.0, lower.add(upper).length(), EPS);
    }

    // --------------------------------------------------------------------------------------------------------------
    // the disk

    @Test
    void diskWithoutSpinStandsWhereTheMastPutsIt() {
        final Vector3d normal = new Vector3d(0.3, 1, 0).normalize();
        RotorDisk.follow(normal, UP, 0.0, 0.05, 1.0);
        assertEquals(0.0, normal.distance(UP), EPS);
    }

    @Test
    void diskFollowsTheMastFasterTheFasterItSpins() {
        final Vector3d tilted = new Vector3d(Math.sin(0.1), Math.cos(0.1), 0);
        final Vector3d slow = RotorDisk.follow(new Vector3d(UP), tilted, 6.7, 0.025, 1.0);
        final Vector3d fast = RotorDisk.follow(new Vector3d(UP), tilted, 26.8, 0.025, 1.0);
        assertTrue(fast.angle(tilted) < slow.angle(tilted), "a faster disk should be closer, " + slow + " " + fast);
        assertTrue(slow.angle(tilted) > 0.0 && slow.angle(tilted) < 0.1);
    }

    @Test
    void diskLagsATurningMastByItsTimeConstant() {
        // the mast turns about +z at 0.5 rad/s: the disk settles a time constant behind it
        final double spin = 10.0;
        final double rate = 0.5;
        final double dt = 0.0125;
        final Vector3d normal = new Vector3d(UP);
        double mast = 0.0;
        for (int i = 0; i < 400; i++) {
            mast += rate * dt;
            RotorDisk.follow(normal, new Vector3d(-Math.sin(mast), Math.cos(mast), 0), spin, dt, 1.0);
        }
        final double disk = Math.atan2(-normal.x, normal.y);
        final double lag = mast - disk;
        // continuous time: lag = rate * LAG / spin; the steps make it a little longer
        assertEquals(rate * RotorDisk.LAG / spin, lag, 0.01);
    }

    @Test
    void diskLagIsLimited() {
        final Vector3d normal = new Vector3d(UP);
        RotorDisk.follow(normal, new Vector3d(1, 0, 0), 10.0, 0.0125, Math.toRadians(15));
        assertEquals(Math.toRadians(75), normal.angle(UP), 1.0e-6);
    }
}
