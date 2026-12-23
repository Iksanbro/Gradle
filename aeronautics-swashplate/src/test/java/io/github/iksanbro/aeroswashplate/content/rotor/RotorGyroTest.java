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
        RotorDisk.follow(normal, UP, RotorDisk.followTime(5.0, 0.0, 4000.0), 0.05, 1.0);
        assertEquals(0.0, normal.distance(UP), EPS);
    }

    @Test
    void heavierBladesKeepTheirPlaneLonger() {
        final double light = RotorDisk.followTime(5.0, 13.4, 4500.0);
        final double heavy = RotorDisk.followTime(45.0, 13.4, 4500.0);
        assertEquals(9.0, heavy / light, 1.0e-9);
        // the air on sails grows with the speed as their momentum does
        assertEquals(heavy, RotorDisk.followTime(45.0, 26.8, 9000.0), 1.0e-9);
        // thin air lets the disk go on as it was, but not for ever
        assertTrue(RotorDisk.followTime(45.0, 13.4, 1000.0) > heavy);
        assertTrue(RotorDisk.followTime(45.0, 13.4, 0.0) < 1.0);
    }

    @Test
    void theDiskPullsTheCraftByTheSquareOfTheSpeed() {
        assertEquals(16.0, RotorDisk.hubStiffness(0.55, 26.8) / RotorDisk.hubStiffness(0.55, 6.7), 1.0e-9);
        assertEquals(RotorDisk.hubStiffness(0.55, 13.4), RotorDisk.hubStiffness(0.55, -13.4), EPS);
        assertEquals(0.0, RotorDisk.hubStiffness(0.55, 0.0), EPS);
    }

    @Test
    void diskLagsATurningMastByItsTimeConstant() {
        // the mast turns about +z at 0.5 rad/s: the disk settles a time constant behind it
        final double time = 0.2;
        final double rate = 0.5;
        final double dt = 0.0125;
        final Vector3d normal = new Vector3d(UP);
        double mast = 0.0;
        for (int i = 0; i < 400; i++) {
            mast += rate * dt;
            RotorDisk.follow(normal, new Vector3d(-Math.sin(mast), Math.cos(mast), 0), time, dt, 1.0);
        }
        final double disk = Math.atan2(-normal.x, normal.y);
        final double lag = mast - disk;
        // continuous time: lag = rate * time; the steps make it a little shorter
        assertEquals(rate * time, lag, 0.01);
    }

    @Test
    void diskLagIsLimited() {
        final Vector3d normal = new Vector3d(UP);
        RotorDisk.follow(normal, new Vector3d(1, 0, 0), 0.2, 0.0125, Math.toRadians(15));
        assertEquals(Math.toRadians(75), normal.angle(UP), 1.0e-6);
    }

    /**
     * A craft held at its center of mass gets a kick: the faster its rotors, the less it turns, and it does not swing.
     */
    @Test
    void theFasterTheRotorTheSteadierTheCraft() {
        final double inertia = 171.0;
        final double air = 667.0;
        double last = Double.MAX_VALUE;
        for (final double rpm : new double[]{0, 32, 64, 128, 256}) {
            final double spin = rpm * Math.PI / 30.0;
            final double dt = 0.025;
            final double stiffness = RotorDisk.hubStiffness(9.0 * 1.1, spin);
            final double time = RotorDisk.followTime(9.0 * 10.67, spin, 8914.0 * rpm / 128.0);
            final Vector3d normal = new Vector3d(UP);
            double angle = 0.0;
            double rate = 1.0;
            double most = 0.0;
            for (int i = 0; i < 200; i++) {
                RotorDisk.follow(normal, new Vector3d(-Math.sin(angle), Math.cos(angle), 0), time, dt, Math.toRadians(15));
                final double behind = angle - Math.atan2(-normal.x, normal.y);
                rate += dt * (-stiffness * behind - air * rate) / inertia;
                angle += dt * rate;
                most = Math.max(most, angle);
            }
            assertTrue(most < last - 1.0e-3, "a faster rotor should hold the craft better, " + rpm + ": " + most + " after " + last);
            assertTrue(most - angle < 0.2 * most, "hardly swinging back, " + rpm + ": " + most + " to " + angle);
            last = most;
        }
        assertTrue(last < 0.6 * inertia / air, "at top speed clearly less than the air alone would let it, " + last);
    }
}
