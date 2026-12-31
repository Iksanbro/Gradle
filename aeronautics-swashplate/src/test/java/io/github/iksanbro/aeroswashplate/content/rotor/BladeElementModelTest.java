package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.function.DoubleUnaryOperator;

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

    private static BladeElementModel.Result eval(final Vector3dc normal, final Vector3dc velocity) {
        final BladeElementModel.Result result = new BladeElementModel.Result();
        BladeElementModel.compute(new Vector3d(2, 0, 0), normal, HUB, UP, velocity, 1.0, PARAMS, result);
        return result;
    }

    /**
     * The same with flapping and with air that streams through the disk, see {@link BladeElementModel#throughFlow}
     */
    private static void compute(final Vector3dc normal, final Vector3dc velocity, final double flap, final double throughFlow,
                                final BladeElementModel.Result out) {
        final BladeElementModel.Element element = new BladeElementModel.Element();
        element.place(new Vector3d(2, 0, 0), normal, HUB, UP);
        BladeElementModel.compute(element, UP, velocity, flap, throughFlow, 1.0, PARAMS, out);
    }

    /**
     * Sails that stand anyhow on rotors that point anywhere, against the forces worked out straight from the vectors.
     */
    @Test
    void theForceIsTheSameWhicheverWayARotorPoints() {
        final Random random = new Random(7);
        final BladeElementModel.Element element = new BladeElementModel.Element();
        final BladeElementModel.Result result = new BladeElementModel.Result();
        int working = 0;
        for (int i = 0; i < 20_000; i++) {
            final Vector3d axis = anywhere(random, 1.0).normalize();
            final Vector3d hub = anywhere(random, 1000.0);
            final Vector3d position = new Vector3d(hub).add(anywhere(random, 5.0));
            final Vector3d normal = anywhere(random, 1.0).normalize();
            final Vector3d velocity = anywhere(random, 40.0);
            final double flap = 0.3 * random.nextGaussian();
            final double throughFlow = 0.2 * random.nextGaussian();
            element.place(position, normal, hub, axis);

            final Vector3d radial = new Vector3d(position).sub(hub);
            final double height = radial.dot(axis);
            assertEquals(height, element.height(), 1.0e-9);
            radial.fma(-height, axis);
            final double radius = radial.length();
            assertEquals(radius, element.radius(), 1.0e-9);
            final boolean moves = BladeElementModel.compute(element, axis, velocity, flap, throughFlow, 0.7, PARAMS, result);

            radial.div(radius);
            final Vector3d plate = new Vector3d(normal).fma(-normal.dot(radial), radial);
            assertEquals(radius >= BladeElementModel.MIN_RADIUS && plate.length() >= 0.25, moves);
            if (!moves) {
                continue;
            }
            working++;
            final Vector3d motion = axis.cross(radial, new Vector3d());
            motion.mul(Math.signum(velocity.dot(motion)));
            plate.normalize().mul(plate.dot(axis) < 0.0 ? -1.0 : 1.0);
            final double pitch = Math.atan2(-plate.dot(motion), plate.dot(axis));
            assertEquals(pitch, result.pitch, 1.0e-9);

            final double ahead = velocity.dot(motion);
            final double up = velocity.dot(axis);
            final double speed = Math.hypot(ahead, up);
            final double alpha = pitch - flap - Math.atan2(up, ahead);
            final double scale = PARAMS.liftPerSpeed() * PARAMS.normalisation() * speed * 0.7;
            final double follows = 1.0 - BladeElementModel.stall(Math.abs(alpha - Math.PI * Math.rint(alpha / Math.PI)));
            final double lift = scale * (BladeElementModel.lift(alpha) + follows * throughFlow);
            final double drag = scale * BladeElementModel.drag(alpha, PARAMS);
            // lift is square to the way of the sail through the air, drag against it
            final Vector3d force = new Vector3d(motion).mul((-lift * up - drag * ahead) / speed).fma((lift * ahead - drag * up) / speed, axis);
            assertEquals(0.0, force.distance(result.force), 1.0e-6 * (1.0 + force.length()));
            assertEquals(force.dot(axis), result.thrust, 1.0e-6 * (1.0 + force.length()));
        }
        assertTrue(working > 15_000);
    }

    private static Vector3d anywhere(final Random random, final double size) {
        return new Vector3d(random.nextDouble() - 0.5, random.nextDouble() - 0.5, random.nextDouble() - 0.5).mul(2.0 * size);
    }

    @Test
    void flatSymmetricSailMakesNoThrust() {
        final BladeElementModel.Result result = eval(UP, spinVelocity(10, 2));
        assertTrue(result.valid);
        assertEquals(0.0, result.pitch, 1e-9);
        assertEquals(0.0, result.thrust, 1e-9);
        // only drag, against the motion (-Z)
        assertTrue(result.force.z > 0);
    }

    @Test
    void pitchedSailMakesTheReferenceThrust() {
        final BladeElementModel.Result result = eval(pitchedNormal(10), spinVelocity(10, 2));
        assertTrue(result.valid);
        assertEquals(2.0, result.radius, 1e-9);
        // at 10 degrees the element produces liftPerSpeed * speed of thrust
        assertEquals(K * 20.0, result.thrust, 1e-6);
        assertEquals(0.0, result.force.x, 1e-9);
    }

    @Test
    void negativePitchReversesTheThrust() {
        final Vector3d velocity = spinVelocity(10, 2);
        final BladeElementModel.Result forward = eval(pitchedNormal(10), velocity);
        final BladeElementModel.Result reverse = eval(pitchedNormal(-10), velocity);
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
            final BladeElementModel.Result result = eval(pitchedNormal(pitch), velocity);
            assertEquals(K * 20.0 * pitch / 10.0, result.thrust, 1e-6, "pitch " + pitch);
            // and that is what the angle hold is told
            assertEquals(K * 20.0 / Math.toRadians(10.0), result.thrustSlope, 1e-6, "slope at " + pitch);
        }
    }

    /**
     * A rotor at the reference pitch makes the thrust of a propeller bearing of Create Aeronautics with as many sails at the
     * same speed, strength * sails^1.5 * RPM, wherever on its blades they are.
     */
    @Test
    void aRotorIsAsStrongAsAPropellerWithAsManySails() {
        final double strength = 0.2;
        final BladeElementModel.Result result = new BladeElementModel.Result();
        for (final int blades : new int[]{1, 2, 3, 4, 8}) {
            for (final int length : new int[]{1, 2, 4, 9}) {
                for (final int root : new int[]{0, 1, 3}) {
                    final int sails = blades * length;
                    double radiusSum = 0.0;
                    for (int r = root + 1; r <= root + length; r++) {
                        radiusSum += blades * r;
                    }
                    final BladeElementModel.Params params = new BladeElementModel.Params(
                            BladeElementModel.liftLikeAPropeller(strength, sails, radiusSum), 0.02, 1.0, 1.0);
                    for (final double rpm : new double[]{8, 64, 256}) {
                        for (final double pitch : new double[]{-10, 5, 10, 45}) {
                            double thrust = 0.0;
                            for (int r = root + 1; r <= root + length; r++) {
                                assertTrue(BladeElementModel.compute(new Vector3d(r, 0, 0), pitchedNormal(pitch), HUB, UP,
                                        spinVelocity(rpm * Math.PI / 30.0, r), 1.0, params, result));
                                thrust += blades * result.thrust;
                            }
                            final double propeller = strength * Math.pow(sails, 1.5) * rpm;
                            assertEquals(propeller * pitch / 10.0, thrust, 1e-9 * propeller,
                                    blades + " blades of " + length + " sails from " + root + " at " + rpm + " rpm, " + pitch + " degrees");
                        }
                    }
                }
            }
        }
        // a hub without sails, or with one on the axis
        assertEquals(0.0, BladeElementModel.liftLikeAPropeller(strength, 0, 0.0), 0.0);
        assertEquals(0.0, BladeElementModel.liftLikeAPropeller(strength, 1, 0.0), 0.0);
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
        final BladeElementModel.Result a = eval(pitchedNormal(5), velocity);
        final BladeElementModel.Result b = eval(pitchedNormal(5).negate(), velocity);
        assertEquals(a.force.x, b.force.x, 1e-9);
        assertEquals(a.force.y, b.force.y, 1e-9);
        assertEquals(a.force.z, b.force.z, 1e-9);
    }

    @Test
    void pitchingTheBladeChangesThrust() {
        final Vector3d velocity = spinVelocity(10, 2);
        final double base = eval(pitchedNormal(5), velocity).thrust;
        final double more = eval(pitchedNormal(12), velocity).thrust;
        final double less = eval(pitchedNormal(2), velocity).thrust;
        final double reverse = eval(pitchedNormal(-5), velocity).thrust;

        assertTrue(more > base, "more pitch should give more thrust");
        assertTrue(less < base && less > 0, "less pitch should give less thrust");
        assertTrue(reverse < 0, "negative pitch should reverse thrust");

        // the pitch is read back correctly
        assertEquals(12.0, Math.toDegrees(eval(pitchedNormal(12), velocity).pitch), 1e-6);
    }

    /**
     * When the craft tilts, one side of the disk rises and the other goes down: the blades work against that.
     */
    @Test
    void aBladeThatRisesLiftsLessThanTheOthers() {
        final Vector3d level = spinVelocity(10, 2);
        final Vector3d rising = new Vector3d(level).add(0, 3, 0);
        final Vector3d falling = new Vector3d(level).add(0, -3, 0);

        for (final double pitch : new double[]{0, 10}) {
            final double thrust = eval(pitchedNormal(pitch), level).thrust;
            assertTrue(eval(pitchedNormal(pitch), rising).thrust < thrust - 10.0);
            assertTrue(eval(pitchedNormal(pitch), falling).thrust > thrust + 10.0);
        }
    }

    /**
     * The thrust of one blade of a rotor that moves along its axis.
     */
    private static BladeElementModel.Result inStream(final double pitchDeg, final double along) {
        return inStream(pitchDeg, along, 0.0);
    }

    private static BladeElementModel.Result inStream(final double pitchDeg, final double along, final double windmill) {
        final BladeElementModel.Result result = new BladeElementModel.Result();
        compute(pitchedNormal(pitchDeg), spinVelocity(10, 2), 0.0,
                BladeElementModel.throughFlow(Math.toRadians(pitchDeg), along, 20.0, windmill), result);
        return result;
    }

    /**
     * With that switched off in the settings a craft without collective pitch falls like a stone: air from below does not make
     * flat blades push.
     */
    @Test
    void flatBladesDoNotPushHoweverTheCraftMoves() {
        final BladeElementModel.Result still = inStream(0, 0);
        for (double along = -80.0; along <= 80.0; along += 0.5) {
            for (final double turning : new double[]{0.0, 0.1, 5.0, 40.0, 120.0}) {
                assertEquals(0.0, BladeElementModel.throughFlow(0.0, along, turning, 0.0), 0.0);
                assertEquals(0.0, BladeElementModel.throughFlowDamping(0.0, along, turning, 0.0), 0.0);
            }
            final BladeElementModel.Result result = inStream(0, along);
            assertEquals(0.0, result.thrust, 1e-9);
            assertEquals(0.0, result.force.distance(still.force), 1e-9, "nor does it turn the rotor, along " + along);
        }
    }

    /**
     * A helicopter that hovers with 1.5 degrees lets its lever all the way down: hardly anything holds it at first, then it
     * comes down with about 15 m/s, a little faster with a slow rotor. Twice as heavy, half as fast again.
     */
    @Test
    void flatBladesComeDownLikeARealHelicopter() {
        final double weight = Math.toRadians(1.5) / BladeElementModel.REFERENCE_PITCH * 67.0;
        // speed of the blades, how many times as heavy, how fast it comes down
        for (final double[] craft : new double[][]{{67.0, 1.0, 15.2}, {67.0, 2.0, 22.0}, {33.5, 1.0, 16.5}, {33.5, 2.0, 26.8}}) {
            final double turning = craft[0];
            double speed = 0.0;
            double after = 0.0;
            for (int i = 0; i < 400; i++) {
                speed -= 11.0 * 0.025 * (1.0 - turning * BladeElementModel.thrust(0.0, 0.0, speed, turning, 1.0) / weight / craft[1]);
                if (i == 19) {
                    after = speed;
                }
            }
            assertEquals(-craft[2], speed, 0.3, "turning " + turning + " weight " + craft[1]);
            assertTrue(after < -5.0, "it drops at first, " + after);
        }
        // what moves slowly, or climbs after its thrust, does not feel it
        assertTrue(67.0 * BladeElementModel.thrust(0.0, 0.0, -1.0, 67.0, 1.0) / weight < 0.01);
        assertEquals(BladeElementModel.thrust(0.1, 0.1, 5.0, 67.0, 0.0), BladeElementModel.thrust(0.1, 0.1, 5.0, 67.0, 1.0), 0.0);
        // and a rotor that stands does not hold anything
        assertEquals(0.0, BladeElementModel.throughFlow(0.0, -30.0, 0.0, 1.0), 0.0);
    }

    /**
     * A rotor that goes after its thrust bites less, until it is as fast as its blades screw through the air. One that is
     * pushed back bites more. Never against its pitch, and never more than twice.
     */
    @Test
    void theStreamKeepsTheThrustBetweenNoneAndTwice() {
        for (int pitch = -45; pitch <= 45; pitch++) {
            if (pitch == 0) {
                continue;
            }
            final double still = inStream(pitch, 0).thrust;
            assertEquals(K * 20.0 * pitch / 10.0, still, 1e-6);
            // the speed the blades screw through the air with, along their thrust
            final double screw = Math.toRadians(pitch) * 20.0;
            double last = Double.POSITIVE_INFINITY;
            for (double along = -80.0; along <= 80.0; along += 0.25) {
                final BladeElementModel.Result result = inStream(pitch, along);
                final double ratio = result.thrust / still;
                final double s = along / screw;
                assertEquals(s > 0.0 ? Math.max(0.0, 1.0 - s) : 1.0 - s / (1.0 - s), ratio, 1e-9, "pitch " + pitch + " along " + along);
                assertTrue(ratio > -1e-12 && ratio < 2.0);
                assertTrue(result.thrust < last + 1e-9, "the faster it goes up, the less it lifts");
                last = result.thrust;
                // the drive does not feel it: a craft that climbs or sinks is not turned by that
                assertEquals(inStream(pitch, 0).force.z, result.force.z, 1e-9);
            }
        }
    }

    /**
     * Little by little the stream does what the blade elements alone give: that keeps the climb speed of a craft steady.
     */
    @Test
    void aSlowStreamIsWhatTheBladeElementsGive() {
        for (final double pitch : new double[]{-20, -5, 1.5, 5, 20}) {
            for (final double along : new double[]{-0.01, 0.01}) {
                final double still = inStream(pitch, 0).thrust;
                final double elements = eval(pitchedNormal(pitch), spinVelocity(10, 2).add(0, along, 0)).thrust - still;
                // (less the drag of a steep blade, which held a falling craft a little, too)
                assertEquals(elements, inStream(pitch, along).thrust - still, 0.08 * Math.abs(elements), "pitch " + pitch);
            }
            // and by how much per speed, at any speed
            for (final double along : new double[]{-30, -3, -0.2, 0, 0.2, 3, 30}) for (final double windmill : new double[]{0.0, 1.0, 3.0}) {
                final double step = 1.0e-5;
                final double slope = (BladeElementModel.throughFlow(Math.toRadians(pitch), along - step, 20.0, windmill)
                        - BladeElementModel.throughFlow(Math.toRadians(pitch), along + step, 20.0, windmill)) / (2.0 * step);
                assertEquals(slope, BladeElementModel.throughFlowDamping(Math.toRadians(pitch), along, 20.0, windmill), 1.0e-4 * slope + 1.0e-7, "pitch " + pitch + " along " + along);
            }
        }
    }

    /**
     * Whatever the craft does, more pitch is more thrust, evenly, and it goes through none with the pitch.
     */
    @Test
    void thrustGrowsEvenlyWithThePitchInAnyStream() {
        for (double along = -60.0; along <= 60.0; along += 2.5) for (final double windmill : new double[]{0.0, 1.0, 3.0}) {
            double last = inStream(-45, along, windmill).thrust;
            for (double pitch = -44.9; pitch <= 45.0; pitch += 0.1) {
                final double thrust = inStream(pitch, along, windmill).thrust;
                // at most twice of what it grows at rest
                assertTrue(thrust >= last - 1e-9 && thrust - last <= 2.0 * K * 20.0 * 0.01 + 1e-6, "pitch " + pitch + " along " + along + ": " + last + " to " + thrust);
                last = thrust;
            }
        }
    }

    /**
     * A flight computer asks for a thrust: the pitch for it, back through the same model, gives that thrust, whatever the craft
     * does and whatever other rotors do that push along the same line.
     */
    @Test
    void thePitchForAThrustGivesThatThrust() {
        final double turning = 20.0;
        int checked = 0;
        for (final double windmill : new double[]{0.0, 1.0, 10.0}) for (final double part : new double[]{1.0, 0.7, 0.3}) {
            for (final double others : new double[]{-6.0, 0.0, 3.0}) {
                for (double along = -40.0; along <= 40.0; along += 1.25) {
                    for (double wanted = -3.0; wanted <= 3.0; wanted += 0.125) {
                        final double other = part < 1.0 ? Math.toRadians(others) : 0.0;
                        final double mean = part * wanted * BladeElementModel.REFERENCE_PITCH + (1.0 - part) * other;
                        final double shared = BladeElementModel.sharedPitchFor(mean, part, along, turning, windmill);
                        final double pitch = BladeElementModel.pitchFor(wanted, shared, along, turning, windmill);
                        final String where = "part " + part + " others " + others + " along " + along + " thrust " + wanted + " windmill " + windmill;
                        assertTrue(Double.isFinite(shared) && Double.isFinite(pitch), where);
                        // (the flow follows blades up to there, and no ring goes further)
                        if (Math.abs(shared) < Math.toRadians(45.0) && Math.abs(pitch) < Math.toRadians(45.0)) {
                            assertEquals(part * pitch + (1.0 - part) * other, shared, 1e-9, where + ": the pitch they share");
                            assertEquals(wanted, BladeElementModel.thrust(pitch, shared, along, turning, windmill), 1e-9, where);
                            checked++;
                        }
                    }
                }
            }
        }
        assertTrue(checked > 5000, "only " + checked);
        // a rotor that stands does nothing, whatever is asked
        assertEquals(0.1, BladeElementModel.sharedPitchFor(0.1, 1.0, 5.0, 0.0, 1.0), 0.0);
        assertEquals(0.0, BladeElementModel.pitchFor(0.0, 0.0, -10.0, turning, 0.0), 0.0);
    }

    /**
     * The pitch difference a coaxial pair needs for a torque gives that torque.
     */
    @Test
    void thePitchDifferenceForATorqueGivesThatTorque() {
        final double strength = 5000.0;
        final double least = Math.toRadians(1.0);
        for (double pitch = -30.0; pitch <= 30.0; pitch += 0.5) {
            final double p = Math.toRadians(pitch);
            double last = Double.NEGATIVE_INFINITY;
            for (double torque = -400.0; torque <= 400.0; torque += 25.0) {
                final double difference = BladeElementModel.differentialFor(torque, strength, p, 0.0, least);
                assertTrue(Double.isFinite(difference) && Math.abs(difference) <= Math.PI / 2.0);
                final double first = Math.pow(Math.sin(p + 0.5 * difference), 2.0);
                final double second = Math.pow(Math.sin(p - 0.5 * difference), 2.0);
                final double given = strength * (first - second);
                if (Math.abs(pitch) >= 1.0 && Math.abs(torque) < 0.99 * strength * Math.abs(Math.sin(2.0 * p))) {
                    assertEquals(torque, given, 1e-6, "pitch " + pitch);
                } else {
                    // never more than that, and never the other way
                    assertTrue(given * torque >= -1e-9 && Math.abs(given) <= Math.abs(torque) + 1e-6, "pitch " + pitch + " torque " + torque + " given " + given);
                }
                assertTrue(difference * Math.signum(pitch) >= last - 1e-12 || pitch < 0.0);
                last = pitch > 0.0 ? difference : Double.NEGATIVE_INFINITY;
            }
        }
        assertEquals(0.0, BladeElementModel.differentialFor(100.0, strength, 0.0, 0.0, least), 0.0);
        assertEquals(0.0, BladeElementModel.differentialFor(100.0, 0.0, 0.1, 0.0, least), 0.0);
    }

    /**
     * So it does for a pair whose rotors are not alike, or whose craft turns, while both together lift the craft as before. What is too much for them
     * they do as well as they can, and never the wrong way.
     */
    @Test
    void aPairOfUnequalRotorsGivesThatTorqueToo() {
        final double strength = 5000.0;
        final double least = Math.toRadians(0.25);
        int given = 0;
        int most = 0;
        for (final double pitch : new double[] {-3.0, -0.5, 0.33, 1.0, 4.0}) {
            final double level = Math.toRadians(pitch);
            for (double power = -0.3; power <= 0.3; power += 0.05) {
                for (double drag = -0.3; drag <= 0.3; drag += 0.1) {
                    final double fades = power - 0.5 * drag;
                    // the torque of a difference, with the pitch both need for the lift then
                    final double stronger = power;
                    final double dragged = drag;
                    final DoubleUnaryOperator does = difference -> {
                        final double both = level - 0.5 * stronger * difference;
                        final double lift = (1.0 + stronger) * (both + 0.5 * difference) + (1.0 - stronger) * (both - 0.5 * difference);
                        assertEquals(2.0 * level, lift, 1e-12);
                        return strength * ((1.0 + dragged) * Math.pow(both + 0.5 * difference, 2.0) - (1.0 - dragged) * Math.pow(both - 0.5 * difference, 2.0)
                                - 2.0 * dragged * both * both);
                    };
                    for (double torque = -60.0; torque <= 60.0; torque += 7.5) {
                        final double difference = BladeElementModel.differentialFor(torque, strength, level, fades, least);
                        if (Math.abs(difference) > Math.toRadians(12.0)) {
                            continue;
                        }
                        final double done = does.applyAsDouble(difference);
                        final String what = "pitch " + pitch + " power " + power + " drag " + drag + " torque " + torque + " difference " + Math.toDegrees(difference);
                        if (Math.abs(done - torque) <= 0.02 * Math.abs(torque) + 1e-9) {
                            given++;
                        } else {
                            assertTrue(done * torque > 0.0 && Math.abs(done) < Math.abs(torque), what + " does " + done);
                            assertTrue(Math.abs(does.applyAsDouble(1.05 * difference)) <= Math.abs(done) + 1e-9, what + " does " + done + ", more would do more");
                            assertEquals(BladeElementModel.mostByDifferential(torque > 0.0 ? 1 : -1, strength, level, fades, Math.toRadians(12.0)), Math.abs(done),
                                    0.02 * Math.abs(done), what);
                            most++;
                        }
                    }
                }
            }
        }
        assertTrue(given > 2000 && most > 500, given + " given, " + most + " as well as they can");
    }

    /**
     * What stands across the disk is no blade: a stream along the axis does not push it to the side.
     */
    @Test
    void theStreamLeavesPaddlesAlone() {
        final BladeElementModel.Result still = inStream(85, 0);
        final BladeElementModel.Result streamed = new BladeElementModel.Result();
        compute(pitchedNormal(85), spinVelocity(10, 2), 0.0,
                BladeElementModel.throughFlow(Math.toRadians(20), -10.0, 20.0, 1.0), streamed);
        assertEquals(0.0, still.force.distance(streamed.force), 1e-9);
    }

    /**
     * The shaft turned the other way, seen along the axis that goes with it: everything is mirrored.
     */
    @Test
    void theOtherWayRoundIsTheMirrorImage() {
        final BladeElementModel.Result a = eval(pitchedNormal(4), spinVelocity(10, 2));
        final BladeElementModel.Result b = new BladeElementModel.Result();
        BladeElementModel.compute(new Vector3d(2, 0, 0), pitchedNormal(4), HUB, DOWN, spinVelocity(-10, 2), 1.0, PARAMS, b);

        assertEquals(a.thrust, b.thrust, 1e-9);
        assertEquals(a.force.y, -b.force.y, 1e-9);
        // drag still opposes the respective motion
        assertTrue(b.force.z < 0);
    }

    @Test
    void paddleAndRadialSailsMakeNoThrust() {
        final Vector3d velocity = spinVelocity(10, 2);
        // normal along the motion: a paddle
        final BladeElementModel.Result paddle = eval(new Vector3d(0, 0, 1), velocity);
        assertTrue(paddle.valid);
        assertEquals(0.0, paddle.thrust, 1e-6);
        assertTrue(paddle.force.z > 0, "a paddle is pure drag");

        // normal pointing outwards along the radius
        assertFalse(eval(new Vector3d(1, 0, 0), velocity).valid);
    }

    @Test
    void hubAndStillElementsAreIgnored() {
        final BladeElementModel.Result result = new BladeElementModel.Result();
        assertFalse(BladeElementModel.compute(new Vector3d(0.1, 0, 0), UP, HUB, UP, new Vector3d(0, 0, -1), 1, PARAMS, result));
        assertFalse(BladeElementModel.compute(new Vector3d(2, 0, 0), UP, HUB, UP, new Vector3d(0, 5, 0), 1, PARAMS, result));
    }

    @Test
    void airPressureScalesForce() {
        final Vector3d velocity = spinVelocity(10, 2);
        final BladeElementModel.Result thin = new BladeElementModel.Result();
        BladeElementModel.compute(new Vector3d(2, 0, 0), pitchedNormal(10), HUB, UP, velocity, 0.5, PARAMS, thin);
        assertEquals(K * 20.0 * 0.5, thin.thrust, 1e-6);
    }

    @Test
    void liftIsSquareToTheWayOfTheBlade() {
        // the side of the disk that goes down when the craft tilts: its lift leans forwards (along -Z)
        final Vector3d velocity = new Vector3d(0, -6, -20);
        final BladeElementModel.Result result = eval(UP, velocity);
        assertTrue(result.force.z < 0, "air from below should pull the blade forwards");
    }

    @Test
    void inPlaneFactorScalesOnlyTheTangentialForce() {
        final BladeElementModel.Params noTorque = new BladeElementModel.Params(K, 0.02, 1.0, 0.0);
        final BladeElementModel.Result result = new BladeElementModel.Result();
        BladeElementModel.compute(new Vector3d(2, 0, 0), pitchedNormal(10), HUB, UP, spinVelocity(10, 2), 1, noTorque, result);
        assertEquals(0.0, result.force.z, 1e-12);
        assertEquals(K * 20.0, result.force.y, 1e-6);
    }

    @Test
    void flappingTakesAwayThePitch() {
        final Vector3d velocity = spinVelocity(10, 2);
        final BladeElementModel.Result flat = eval(pitchedNormal(0), velocity);
        final BladeElementModel.Result pitched = new BladeElementModel.Result();
        compute(pitchedNormal(6), velocity, Math.toRadians(6), 0.0, pitched);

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
                BladeElementModel.compute(new Vector3d(2, 0, 0), normal, HUB, UP, velocity, 1.0,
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
        // sails without pitch that go down on a craft that tilts and turns a little: whatever the way of the turn, the air does not drive it
        for (final double turn : new double[]{-3.0, -0.5, 0.5, 3.0}) {
            for (final double down : new double[]{4.0, 10.0, 30.0}) {
                final Vector3d velocity = new Vector3d(0, -down, turn);
                final BladeElementModel.Result result = eval(UP, velocity);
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

        // carried along with the rotor stopped: pushed along the normal, by the drag of the sail
        final Vector3d falling = new Vector3d(1.0, -9.0, 2.0);
        BladeElementModel.compute(position, normal, new Vector3d(), axis, falling, 1.0, PARAMS, out);
        final double asBlade = out.force.length();
        assertEquals(0.0, BladeElementModel.bladeShare(0.0, falling.length()), 1.0e-12);
        BladeElementModel.rest(normal, falling, axis, 0.0, drag, 1.0, out);
        final Vector3d expected = new Vector3d(normal).mul(-drag * normal.dot(falling));
        assertEquals(0.0, out.force.distance(expected), 1.0e-9);
        assertEquals(expected.y, out.thrust, 1.0e-9);
        assertTrue(asBlade > 8.0 * out.force.length(), "a blade is held much harder, " + asBlade + " against " + out.force.length());

        // straight down, not a bit of it sideways
        BladeElementModel.compute(position, axis, new Vector3d(), axis, new Vector3d(0.0, -9.0, 0.0), 1.0, PARAMS, out);
        BladeElementModel.rest(axis, new Vector3d(0.0, -9.0, 0.0), axis, 0.0, drag, 1.0, out);
        assertEquals(9.0 * drag, out.thrust, 1.0e-9);

        // the rotor turns: at 128 rpm even the innermost sail is a blade, while the craft flies with 3 m/s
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
