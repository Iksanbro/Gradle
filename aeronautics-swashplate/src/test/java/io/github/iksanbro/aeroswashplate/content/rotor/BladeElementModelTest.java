package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BladeElementModelTest {
    private static final double K = 3.8;
    private static final BladeElementModel.Params PARAMS =
            new BladeElementModel.Params(K, Math.toRadians(10.0), 0.02, 1.0, 1.0);

    private static final Vector3dc HUB = new Vector3d(0, 0, 0);
    private static final Vector3dc UP = new Vector3d(0, 1, 0);
    private static final Vector3dc DOWN = new Vector3d(0, -1, 0);

    /**
     * Element at +X radius r on a rotor spinning right-handed about +Y with angular speed omega moves along -Z.
     */
    private static Vector3d spinVelocity(final double omega, final double r) {
        // omega x r = (0, w, 0) x (r, 0, 0) = (0, 0, -w r)
        return new Vector3d(0, 0, -omega * r);
    }

    /**
     * Normal of a blade at +X moving along -Z, pitched by {@code pitchDeg} (leading edge up towards +Y).
     * The flat normal is +Y, pitching tilts it towards +Z (backwards, against the motion).
     */
    private static Vector3d pitchedNormal(final double pitchDeg) {
        final double p = Math.toRadians(pitchDeg);
        return new Vector3d(0, Math.cos(p), Math.sin(p));
    }

    private static BladeElementModel.Result eval(final Vector3dc normal, final Vector3dc velocity, final Vector3dc thrustRef,
                                                 final double extraPitchDeg) {
        final BladeElementModel.Result result = new BladeElementModel.Result();
        BladeElementModel.compute(new Vector3d(2, 0, 0), normal, HUB, UP, thrustRef, velocity,
                Math.toRadians(extraPitchDeg), 1.0, PARAMS, result);
        return result;
    }

    @Test
    void flatSailHoversLikeAPropeller() {
        final Vector3d velocity = spinVelocity(10, 2);
        final BladeElementModel.Result result = eval(UP, velocity, UP, 0);

        assertTrue(result.valid);
        assertEquals(2.0, result.radius, 1e-9);
        assertEquals(0.0, result.geometricPitch, 1e-9);
        // at base pitch the element produces liftPerSpeed * speed of thrust
        assertEquals(K * 20.0, result.thrust, 1e-6);
        assertEquals(K * 20.0, result.force.y, 1e-6);
        // drag opposes the motion (motion is -Z, so drag points +Z)
        assertTrue(result.force.z > 0);
        assertEquals(0.0, result.force.x, 1e-9);
    }

    @Test
    void sailNormalSignDoesNotMatter() {
        final Vector3d velocity = spinVelocity(10, 2);
        final BladeElementModel.Result a = eval(pitchedNormal(5), velocity, UP, 0);
        final BladeElementModel.Result b = eval(pitchedNormal(5).negate(), velocity, UP, 0);
        assertEquals(a.force.x, b.force.x, 1e-9);
        assertEquals(a.force.y, b.force.y, 1e-9);
        assertEquals(a.force.z, b.force.z, 1e-9);
    }

    @Test
    void pitchingTheBladeChangesThrust() {
        final Vector3d velocity = spinVelocity(10, 2);
        final double base = eval(pitchedNormal(0), velocity, UP, 0).thrust;
        final double more = eval(pitchedNormal(8), velocity, UP, 0).thrust;
        final double less = eval(pitchedNormal(-5), velocity, UP, 0).thrust;
        final double zero = eval(pitchedNormal(-10), velocity, UP, 0).thrust;
        final double reverse = eval(pitchedNormal(-20), velocity, UP, 0).thrust;

        assertTrue(more > base, "more pitch should give more thrust");
        assertTrue(less < base, "less pitch should give less thrust");
        assertTrue(less > 0);
        assertTrue(Math.abs(zero) < 0.05 * base, "pitching against the base pitch (almost) cancels thrust");
        assertTrue(reverse < 0, "negative pitch should reverse thrust");

        // geometric pitch is read back correctly
        assertEquals(8.0, Math.toDegrees(eval(pitchedNormal(8), velocity, UP, 0).geometricPitch), 1e-6);
    }

    @Test
    void virtualPitchActsLikeGeometricPitch() {
        final Vector3d velocity = spinVelocity(10, 2);
        final double geometric = eval(pitchedNormal(6), velocity, UP, 0).thrust;
        final double virtual = eval(pitchedNormal(0), velocity, UP, 6).thrust;
        // virtual pitch is faded by cos^2 of the geometric pitch, so only compare roughly for a flat blade
        assertEquals(geometric, virtual, geometric * 0.02);
    }

    @Test
    void climbingReducesThrustAndDescendingIncreasesIt() {
        final Vector3d hover = spinVelocity(10, 2);
        final Vector3d climb = new Vector3d(hover).add(0, 3, 0);
        final Vector3d descend = new Vector3d(hover).add(0, -3, 0);

        final double hoverThrust = eval(UP, hover, UP, 0).thrust;
        assertTrue(eval(UP, climb, UP, 0).thrust < hoverThrust);
        assertTrue(eval(UP, descend, UP, 0).thrust > hoverThrust);
    }

    @Test
    void reversingRotationAndThrustReferenceMirrorsTheForce() {
        final Vector3d forward = spinVelocity(10, 2);
        final Vector3d backward = spinVelocity(-10, 2);
        final BladeElementModel.Result a = eval(pitchedNormal(4), forward, UP, 0);
        final BladeElementModel.Result b = eval(pitchedNormal(4), backward, DOWN, 0);

        assertEquals(a.thrust, b.thrust, 1e-9);
        assertEquals(a.force.y, -b.force.y, 1e-9);
        // drag still opposes the respective motion
        assertTrue(b.force.z < 0);
    }

    @Test
    void withoutBasePitchTheThrustReferenceIsIrrelevant() {
        final BladeElementModel.Params physical = new BladeElementModel.Params(K, 0.0, 0.02, 1.0, 1.0);
        final Vector3d velocity = spinVelocity(10, 2);
        final Vector3d normal = pitchedNormal(7);

        final BladeElementModel.Result up = new BladeElementModel.Result();
        final BladeElementModel.Result down = new BladeElementModel.Result();
        BladeElementModel.compute(new Vector3d(2, 0, 0), normal, HUB, UP, UP, velocity, 0, 1, physical, up);
        BladeElementModel.compute(new Vector3d(2, 0, 0), normal, HUB, UP, DOWN, velocity, 0, 1, physical, down);

        assertEquals(up.force.x, down.force.x, 1e-9);
        assertEquals(up.force.y, down.force.y, 1e-9);
        assertEquals(up.force.z, down.force.z, 1e-9);
        assertTrue(up.force.y > 0);
    }

    @Test
    void flatPlateWithoutBasePitchMakesNoLift() {
        final BladeElementModel.Params physical = new BladeElementModel.Params(K, 0.0, 0.02, 1.0, 1.0);
        final BladeElementModel.Result result = new BladeElementModel.Result();
        BladeElementModel.compute(new Vector3d(2, 0, 0), UP, HUB, UP, UP, spinVelocity(10, 2), 0, 1, physical, result);
        assertTrue(result.valid);
        assertEquals(0.0, result.thrust, 1e-9);
    }

    @Test
    void paddleAndRadialSailsMakeNoThrust() {
        final Vector3d velocity = spinVelocity(10, 2);
        // normal along the motion: a paddle
        final BladeElementModel.Result paddle = eval(new Vector3d(0, 0, 1), velocity, UP, 0);
        assertTrue(paddle.valid);
        assertEquals(0.0, paddle.thrust, 1e-6);
        assertTrue(paddle.force.z > 0, "a paddle is pure drag");

        // normal pointing outwards along the radius
        assertFalse(eval(new Vector3d(1, 0, 0), velocity, UP, 0).valid);
    }

    @Test
    void hubAndStillElementsAreIgnored() {
        final BladeElementModel.Result result = new BladeElementModel.Result();
        assertFalse(BladeElementModel.compute(new Vector3d(0.1, 0, 0), UP, HUB, UP, UP, new Vector3d(0, 0, -1), 0, 1, PARAMS, result));
        assertFalse(BladeElementModel.compute(new Vector3d(2, 0, 0), UP, HUB, UP, UP, new Vector3d(0, 5, 0), 0, 1, PARAMS, result));
    }

    @Test
    void airPressureScalesForce() {
        final Vector3d velocity = spinVelocity(10, 2);
        final BladeElementModel.Result thin = new BladeElementModel.Result();
        BladeElementModel.compute(new Vector3d(2, 0, 0), UP, HUB, UP, UP, velocity, 0, 0.5, PARAMS, thin);
        assertEquals(K * 20.0 * 0.5, thin.thrust, 1e-6);
    }

    @Test
    void torqueSlopeIsTheDerivativeOfTheTorque() {
        // hovering and climbing: the slope the yaw hold works with must match the model
        for (final Vector3d velocity : new Vector3d[]{spinVelocity(10, 2), new Vector3d(0, 3, -20), new Vector3d(0, -4, -20)}) {
            for (final double pitch : new double[]{-12.0, 0.0, 8.0, 20.0}) {
                final double h = 1.0e-4;
                final BladeElementModel.Result at = eval(UP, velocity, UP, pitch);
                final BladeElementModel.Result up = eval(UP, velocity, UP, pitch + Math.toDegrees(h));
                final BladeElementModel.Result down = eval(UP, velocity, UP, pitch - Math.toDegrees(h));
                // torque about +Y of a force at (2, 0, 0): (r x F).y = -2 F.z
                final double numeric = (-2.0 * up.force.z + 2.0 * down.force.z) / (2.0 * h);
                assertEquals(numeric, at.axialTorqueSlope, 1.0e-3 * Math.max(1.0, Math.abs(numeric)),
                        "pitch " + pitch + " velocity " + velocity);
            }
        }
    }

    @Test
    void autorotationDrivesTheRotorWhenDescending() {
        // slow rotor, fast descent: the in-plane force should push the blade forwards (along -Z)
        final Vector3d velocity = new Vector3d(0, -8, -6);
        final BladeElementModel.Result result = eval(UP, velocity, UP, 0);
        assertTrue(result.force.z < 0, "descending air should drive the blades forwards");
    }

    @Test
    void inPlaneFactorScalesOnlyTheTangentialForce() {
        final BladeElementModel.Params noTorque = new BladeElementModel.Params(K, Math.toRadians(10.0), 0.02, 1.0, 0.0);
        final BladeElementModel.Result result = new BladeElementModel.Result();
        BladeElementModel.compute(new Vector3d(2, 0, 0), UP, HUB, UP, UP, spinVelocity(10, 2), 0, 1, noTorque, result);
        assertEquals(0.0, result.force.z, 1e-12);
        assertEquals(K * 20.0, result.force.y, 1e-6);
    }

    @Test
    void flappingTakesAwayThePitch() {
        final Vector3d velocity = spinVelocity(10, 2);
        final BladeElementModel.Result flat = eval(pitchedNormal(0), velocity, UP, 0);
        final BladeElementModel.Result pitched = new BladeElementModel.Result();
        BladeElementModel.compute(new Vector3d(2, 0, 0), pitchedNormal(6), HUB, UP, UP, velocity,
                0, Math.toRadians(6), 1.0, PARAMS, pitched);

        // the pitch is still reported, but a blade that flapped up by its extra pitch lifts like a flat one
        assertEquals(Math.toRadians(6) + PARAMS.basePitchRad() * Math.pow(Math.cos(Math.toRadians(6)), 2), pitched.pitch, 1e-9);
        assertEquals(flat.thrust, pitched.thrust, flat.thrust * 0.03);
    }

    @Test
    void rotateAboutIsRightHanded() {
        final Vector3d v = new Vector3d(1, 0, 0);
        BladeElementModel.rotateAbout(v, UP, Math.toRadians(90));
        // rotating +X by +90 degrees about +Y gives -Z
        assertEquals(0.0, v.x, 1e-9);
        assertEquals(0.0, v.y, 1e-9);
        assertEquals(-1.0, v.z, 1e-9);
    }
}
