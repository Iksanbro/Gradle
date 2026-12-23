package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BladeElementModelTest {
    private static final double K = 3.8;
    private static final BladeElementModel.Params PARAMS = new BladeElementModel.Params(K, 0.02, 1.0, 1.0);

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
    void flatSymmetricSailMakesNoThrust() {
        final BladeElementModel.Result result = eval(UP, spinVelocity(10, 2), UP, 0);
        assertTrue(result.valid);
        assertEquals(0.0, result.geometricPitch, 1e-9);
        assertEquals(0.0, result.thrust, 1e-9);
        // only drag, against the motion (-Z)
        assertTrue(result.force.z > 0);
    }

    @Test
    void pitchedSailMakesTheReferenceThrust() {
        final BladeElementModel.Result result = eval(pitchedNormal(10), spinVelocity(10, 2), UP, 0);
        assertTrue(result.valid);
        assertEquals(2.0, result.radius, 1e-9);
        // at 10 degrees the element produces liftPerSpeed * speed of thrust
        assertEquals(K * 20.0, result.thrust, 1e-6);
        assertEquals(0.0, result.force.x, 1e-9);
    }

    @Test
    void negativePitchReversesTheThrust() {
        final Vector3d velocity = spinVelocity(10, 2);
        final BladeElementModel.Result forward = eval(pitchedNormal(10), velocity, UP, 0);
        final BladeElementModel.Result reverse = eval(pitchedNormal(-10), velocity, UP, 0);
        assertEquals(-forward.thrust, reverse.thrust, 1e-9);
        assertEquals(-forward.force.y, reverse.force.y, 1e-9);
        // the drag (and so the torque the drive works against) is the same both ways
        assertEquals(forward.force.z, reverse.force.z, 1e-9);
    }

    /**
     * Twice the pitch, twice the thrust, both ways, as far as the rings turn a blade.
     */
    @Test
    void thrustIsProportionalToThePitch() {
        final Vector3d velocity = spinVelocity(10, 2);
        for (int pitch = -45; pitch <= 45; pitch++) {
            final BladeElementModel.Result result = eval(pitchedNormal(pitch), velocity, UP, 0);
            assertEquals(K * 20.0 * pitch / 10.0, result.thrust, 1e-6, "pitch " + pitch);
            // and that is what the angle hold is told
            assertEquals(K * 20.0 / Math.toRadians(10.0), result.thrustSlope, 1e-6, "slope at " + pitch);
        }
    }

    /**
     * Nothing jumps: neither the thrust nor the torque, at any angle of attack.
     */
    @Test
    void forcesChangeWithoutSteps() {
        final double step = 0.1;
        double lastLift = BladeElementModel.lift(Math.toRadians(-180.0));
        double lastDrag = BladeElementModel.drag(Math.toRadians(-180.0), PARAMS);
        for (double angle = -180.0 + step; angle <= 180.0; angle += step) {
            final double lift = BladeElementModel.lift(Math.toRadians(angle));
            final double drag = BladeElementModel.drag(Math.toRadians(angle), PARAMS);
            // a tenth of a degree never changes the lift by more than about two and a half times what it does for a blade with little pitch
            assertEquals(lastLift, lift, 2.5 * 2.0 * Math.toRadians(step), "lift at " + angle);
            assertEquals(lastDrag, drag, 2.5 * 2.0 * Math.toRadians(step), "drag at " + angle);
            // the slope is that of the curve
            final double half = Math.toRadians(step / 2.0);
            final double middle = Math.toRadians(angle) - half;
            assertEquals((lift - lastLift) / (2.0 * half), BladeElementModel.liftSlope(middle), 1.0e-3, "slope at " + angle);
            lastLift = lift;
            lastDrag = drag;
        }
        // the torque of a blade grows evenly over the range of the rings: no angle at which it suddenly drags
        double lastGrowth = 0.0;
        for (int pitch = 1; pitch <= 45; pitch++) {
            final double growth = BladeElementModel.drag(Math.toRadians(pitch), PARAMS) - BladeElementModel.drag(Math.toRadians(pitch - 1.0), PARAMS);
            assertTrue(growth > 0.0 && growth - lastGrowth < 7.0e-4, "pitch " + pitch + " grows by " + growth + " after " + lastGrowth);
            lastGrowth = growth;
        }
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
        final double base = eval(pitchedNormal(5), velocity, UP, 0).thrust;
        final double more = eval(pitchedNormal(12), velocity, UP, 0).thrust;
        final double less = eval(pitchedNormal(2), velocity, UP, 0).thrust;
        final double reverse = eval(pitchedNormal(-5), velocity, UP, 0).thrust;

        assertTrue(more > base, "more pitch should give more thrust");
        assertTrue(less < base && less > 0, "less pitch should give less thrust");
        assertTrue(reverse < 0, "negative pitch should reverse thrust");

        // geometric pitch is read back correctly
        assertEquals(12.0, Math.toDegrees(eval(pitchedNormal(12), velocity, UP, 0).geometricPitch), 1e-6);
    }

    @Test
    void virtualPitchActsLikeGeometricPitch() {
        final Vector3d velocity = spinVelocity(10, 2);
        final double geometric = eval(pitchedNormal(6), velocity, UP, 0).thrust;
        final double virtual = eval(pitchedNormal(0), velocity, UP, 6).thrust;
        assertEquals(geometric, virtual, Math.abs(geometric) * 0.02);
        final double negative = eval(pitchedNormal(0), velocity, UP, -6).thrust;
        assertEquals(-virtual, negative, 1e-9);
    }

    @Test
    void climbingReducesThrustAndDescendingIncreasesIt() {
        final Vector3d hover = spinVelocity(10, 2);
        final Vector3d climb = new Vector3d(hover).add(0, 3, 0);
        final Vector3d descend = new Vector3d(hover).add(0, -3, 0);

        final double hoverThrust = eval(pitchedNormal(10), hover, UP, 0).thrust;
        assertTrue(eval(pitchedNormal(10), climb, UP, 0).thrust < hoverThrust);
        assertTrue(eval(pitchedNormal(10), descend, UP, 0).thrust > hoverThrust);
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
    void theThrustReferenceDoesNotChangeTheForceOfARealBlade() {
        final Vector3d velocity = spinVelocity(10, 2);
        final Vector3d normal = pitchedNormal(7);

        final BladeElementModel.Result up = new BladeElementModel.Result();
        final BladeElementModel.Result down = new BladeElementModel.Result();
        BladeElementModel.compute(new Vector3d(2, 0, 0), normal, HUB, UP, UP, velocity, 0, 1, PARAMS, up);
        BladeElementModel.compute(new Vector3d(2, 0, 0), normal, HUB, UP, DOWN, velocity, 0, 1, PARAMS, down);

        assertEquals(up.force.x, down.force.x, 1e-9);
        assertEquals(up.force.y, down.force.y, 1e-9);
        assertEquals(up.force.z, down.force.z, 1e-9);
        assertTrue(up.force.y > 0);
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
        BladeElementModel.compute(new Vector3d(2, 0, 0), pitchedNormal(10), HUB, UP, UP, velocity, 0, 0.5, PARAMS, thin);
        assertEquals(K * 20.0 * 0.5, thin.thrust, 1e-6);
    }

    @Test
    void autorotationDrivesTheRotorWhenDescending() {
        // a turning rotor on a descending craft: the in-plane force should push the blade forwards (along -Z)
        final Vector3d velocity = new Vector3d(0, -6, -20);
        final BladeElementModel.Result result = eval(UP, velocity, UP, 0);
        assertTrue(result.force.z < 0, "descending air should drive the blades forwards");
    }

    @Test
    void inPlaneFactorScalesOnlyTheTangentialForce() {
        final BladeElementModel.Params noTorque = new BladeElementModel.Params(K, 0.02, 1.0, 0.0);
        final BladeElementModel.Result result = new BladeElementModel.Result();
        BladeElementModel.compute(new Vector3d(2, 0, 0), pitchedNormal(10), HUB, UP, UP, spinVelocity(10, 2), 0, 1, noTorque, result);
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
        assertEquals(Math.toRadians(6), pitched.pitch, 1e-9);
        assertEquals(flat.thrust, pitched.thrust, 0.03 * K * 20.0);
    }

    @Test
    void aSailAcrossTheFlowIsPushedSquarely() {
        // the sail hardly moves around the axis, mostly down
        for (final double pitch : new double[]{-10, 0, 10}) {
            for (int angle = 85; angle < 90; angle += 1) {
                final double phi = Math.toRadians(angle);
                final Vector3d velocity = new Vector3d(0, -10 * Math.sin(phi), -10 * Math.cos(phi));
                final Vector3d normal = pitchedNormal(pitch);
                final BladeElementModel.Result result = new BladeElementModel.Result();
                BladeElementModel.compute(new Vector3d(2, 0, 0), normal, HUB, UP, UP, velocity, 0.0, 1.0,
                        new BladeElementModel.Params(K, 0.0, 1.0, 1.0), result);
                assertTrue(result.valid);
                final double along = result.force.dot(normal);
                assertEquals(0.0, new Vector3d(result.force).fma(-along, normal).length(), 1e-9 * Math.abs(along) + 1e-9,
                        "square to the sail, pitch " + pitch + " flow " + angle);
                assertTrue(result.force.dot(velocity) < 0.0, "the air only slows it");
            }
        }
    }

    @Test
    void aStandingRotorIsNotSetSpinning() {
        // sails without pitch on a craft that falls and turns a little: whatever the way of the turn, the air does not drive it
        for (final double turn : new double[]{-3.0, -0.5, 0.5, 3.0}) {
            for (final double down : new double[]{4.0, 10.0, 30.0}) {
                final Vector3d velocity = new Vector3d(0, -down, turn);
                final BladeElementModel.Result result = eval(UP, velocity, UP, 0);
                BladeElementModel.rest(UP, velocity, UP, BladeElementModel.bladeShare(0.0, velocity.length()), 1.75, 1.0, result);
                assertTrue(result.force.z * turn <= 0.0, "down " + down + " turn " + turn + ": " + result.force);
            }
        }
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

    /**
     * A blade that stands still is a sail like any other on the craft; as long as the rotor turns, nothing changes for it.
     */
    @Test
    void aBladeAtRestIsAnOrdinarySail() {
        final double drag = 1.75;
        final Vector3d axis = new Vector3d(0.0, 1.0, 0.0);
        final Vector3d position = new Vector3d(2.5, 0.0, 0.0);
        final Vector3d normal = new Vector3d(0.0, Math.cos(0.2), Math.sin(0.2));
        final BladeElementModel.Result out = new BladeElementModel.Result();

        // falling with the rotor stopped: pushed along the normal, by the drag of the sail
        final Vector3d falling = new Vector3d(1.0, -9.0, 2.0);
        BladeElementModel.compute(position, normal, new Vector3d(), axis, axis, falling, 0.0, 1.0, PARAMS, out);
        final double asBlade = out.force.length();
        assertEquals(0.0, BladeElementModel.bladeShare(0.0, falling.length()), 1.0e-12);
        BladeElementModel.rest(normal, falling, axis, 0.0, drag, 1.0, out);
        final Vector3d expected = new Vector3d(normal).mul(-drag * normal.dot(falling));
        assertEquals(0.0, out.force.distance(expected), 1.0e-9);
        assertEquals(expected.y, out.thrust, 1.0e-9);
        assertTrue(asBlade > 8.0 * out.force.length(), "a blade is held much harder, " + asBlade + " against " + out.force.length());

        // straight down, not a bit of it sideways
        BladeElementModel.compute(position, axis, new Vector3d(), axis, axis, new Vector3d(0.0, -9.0, 0.0), 0.0, 1.0, PARAMS, out);
        BladeElementModel.rest(axis, new Vector3d(0.0, -9.0, 0.0), axis, 0.0, drag, 1.0, out);
        assertEquals(9.0 * drag, out.thrust, 1.0e-9);

        // the rotor turns: at 128 rpm even the innermost sail is a blade, while the craft climbs with 3 m/s
        assertTrue(BladeElementModel.bladeShare(13.4, 3.0) > 0.99);
        assertEquals(1.0, BladeElementModel.bladeShare(5.0, 0.0), 0.0);
        assertEquals(1.0, BladeElementModel.bladeShare(0.0, 0.0), 0.0);
        double last = 1.0;
        for (double carried = 0.0; carried < 40.0; carried += 0.5) {
            final double share = BladeElementModel.bladeShare(10.0, carried);
            assertTrue(share <= last && last - share < 0.1, "it changes over little by little");
            last = share;
        }
        assertTrue(last < 0.01);
    }
}
