package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector2d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Flies crafts of many kinds with {@link AngleHold}, simulated with the same steps as the rotor.
 */
class AngleHoldTest {
    private static final double DT = 0.025;
    private static final double GRAVITY = 11.0;

    /**
     * @param hang what hangs on the tilt of the disk with the thrust: thrust times height [Nm/rad]
     * @param damping of the air on the blades [Nm s/rad]
     */
    private static AngleHold.Craft craft(final double inertiaX, final double inertiaY, final double hang, final double damping, final double rpm) {
        final AngleHold.Craft craft = new AngleHold.Craft();
        final double spin = rpm * Math.PI / 30.0;
        craft.inertiaX = inertiaX;
        craft.inertiaY = inertiaY;
        // blades that go with the damping, like those of the test craft (two rotors of four blades of two sails)
        craft.diskMoment = hang + RotorDisk.hubStiffness(9.0 * 1.1 * damping / 667.0, spin);
        craft.diskTime = RotorDisk.followTime(9.0 * 10.67, spin, 8914.0 * rpm / 128.0);
        craft.dampingX = craft.dampingY = damping;
        return craft;
    }

    /**
     * A craft in the air: the real one ({@code truth}) may differ from what the pilot takes it for.
     */
    private static final class Flight {
        final AngleHold hold;
        final AngleHold.Craft truth;
        final AngleHold.Craft believed;
        final Vector2d angle = new Vector2d();
        final Vector2d rate = new Vector2d();
        final Vector2d fit = new Vector2d();
        final Vector2d disk = new Vector2d();
        final Vector2d push = new Vector2d();
        double most;
        double mostRate;

        Flight(final AngleHold.Craft truth, final AngleHold.Craft believed) {
            this(new AngleHold(), truth, believed);
        }

        Flight(final AngleHold hold, final AngleHold.Craft truth, final AngleHold.Craft believed) {
            this.hold = hold;
            this.truth = truth;
            this.believed = believed;
        }

        void fly(final double seconds, final Vector2d target) {
            this.most = 0.0;
            this.mostRate = 0.0;
            for (double t = 0.0; t < seconds; t += DT) {
                final Vector2d error = new Vector2d(target).sub(this.angle);
                final Vector2d pitch = new Vector2d(this.hold.step(this.believed, error, this.rate, this.fit, this.disk, false, DT));
                // as RotorBlockEntity does it
                final double keepFit = this.truth.fitTime > 0.0 ? Math.exp(-DT / this.truth.fitTime) : 0.0;
                final double keepDisk = Math.exp(-DT / this.truth.diskTime);
                this.fit.mul(keepFit).fma((1.0 - keepFit) * this.truth.flapping, pitch);
                this.disk.fma(-DT, this.rate).mul(keepDisk).fma(1.0 - keepDisk, this.fit);
                final Vector2d moment = new Vector2d(this.disk).mul(this.truth.diskMoment).fma(this.truth.liftMoment, pitch)
                        .sub(this.truth.dampingX * this.rate.x, this.truth.dampingY * this.rate.y);
                this.rate.add(DT * (moment.x / this.truth.inertiaX + this.push.x), DT * (moment.y / this.truth.inertiaY + this.push.y));
                this.angle.fma(DT, this.rate);
                this.most = Math.max(this.most, this.angle.length());
                this.mostRate = Math.max(this.mostRate, this.rate.length());
            }
        }
    }

    @Test
    void everyCraftReachesItsAngleAndStaysThere() {
        final java.util.List<String> failures = new java.util.ArrayList<>();
        for (final double rpm : new double[]{32, 64, 128, 256}) {
            for (final double inertia : new double[]{20, 170, 2000}) {
                for (final double height : new double[]{0.6, 2.0, 5.0}) {
                    // hovering: the thrust carries the weight, which goes with the inertia (a craft about 3 blocks wide)
                    final double thrust = inertia / 3.0 * GRAVITY;
                    final AngleHold.Craft craft = craft(inertia, inertia * 1.6, thrust * height, inertia * 4.0, rpm);
                    final Flight flight = new Flight(craft, craft);
                    final Vector2d target = new Vector2d(Math.toRadians(15), 0.0);
                    flight.fly(12.0, target);
                    final double overshoot = Math.toDegrees(flight.most) - 15.0;
                    final double off = Math.toDegrees(new Vector2d(flight.angle).sub(target).length());
                    flight.fly(6.0, target);
                    final double wander = Math.toDegrees(flight.most) - 15.0;
                    final String line = String.format("%.0f rpm I %.0f h %.1f: after 12 s off by %.2f, overshoot %.2f, later at most %.2f, rate %.3f", rpm, inertia, height,
                            off, overshoot, wander, flight.rate.length());
                    final boolean there = off < 1.0 && overshoot < 3.0 && wander < 0.6 && flight.rate.length() < 0.01;
                    flight.fly(12.0, new Vector2d());
                    if (!there || Math.toDegrees(flight.angle.length()) > 0.5) {
                        failures.add(line);
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), "crafts that did not hold their angle: " + failures);
    }

    @Test
    void holdsAgainstAnOffCenterMass() {
        final AngleHold.Craft craft = craft(170, 170, 580, 667, 128);
        final Flight flight = new Flight(craft, craft);
        flight.push.set(0.4, -0.25);
        flight.fly(12.0, new Vector2d());
        assertTrue(Math.toDegrees(flight.angle.length()) < 0.3, "level in the end, " + Math.toDegrees(flight.angle.length()));
        assertTrue(Math.toDegrees(flight.most) < 12.0, "and not far off before, " + Math.toDegrees(flight.most));
    }

    @Test
    void forgivesAWrongIdeaOfTheCraft() {
        for (final double factor : new double[]{0.6, 1.6}) {
            for (final double rpm : new double[]{48, 128, 256}) {
                final AngleHold.Craft truth = craft(170, 250, 580 * factor, 667 * factor, rpm);
                final Flight flight = new Flight(truth, craft(170, 250, 580, 667, rpm));
                final Vector2d target = new Vector2d(0.0, Math.toRadians(-10));
                flight.fly(15.0, target);
                assertTrue(Math.toDegrees(new Vector2d(flight.angle).sub(target).length()) < 0.5 && flight.rate.length() < 0.01,
                        factor + " at " + rpm + ": " + flight.angle + " " + flight.rate);
            }
        }
    }

    @Test
    void stopsATumblingCraft() {
        final AngleHold.Craft craft = craft(170, 170, 580, 667, 128);
        final Flight flight = new Flight(craft, craft);
        flight.angle.set(1.2, 0.0);
        flight.rate.set(-0.5, 0.8);
        flight.fly(15.0, new Vector2d());
        assertTrue(Math.toDegrees(flight.angle.length()) < 0.5, "level again, " + flight.angle);
    }

    @Test
    void worksWithRotorsUnderTheCenterOfMass() {
        // the tilted thrust turns the craft the other way round then
        final AngleHold.Craft craft = craft(170, 170, -900, 667, 32);
        assertTrue(craft.diskMoment < 0.0);
        final Flight flight = new Flight(craft, craft);
        final Vector2d target = new Vector2d(Math.toRadians(5), 0.0);
        flight.fly(20.0, target);
        assertTrue(Math.toDegrees(new Vector2d(flight.angle).sub(target).length()) < 1.0, "at its angle, " + flight.angle);
    }

    @Test
    void holdsRotorsFarApart() {
        // side by side: one goes up and the other down when the craft rolls, which slows the roll a lot
        final AngleHold.Craft craft = craft(60, 260, 750, 667, 128);
        craft.dampingY += 4800.0;
        final Flight flight = new Flight(craft, craft);
        final Vector2d target = new Vector2d(Math.toRadians(-8), Math.toRadians(8));
        flight.fly(15.0, target);
        assertTrue(Math.toDegrees(new Vector2d(flight.angle).sub(target).length()) < 0.5, "at its angle, " + flight.angle);
        assertTrue(Math.toDegrees(flight.most) < 14.0, "without swinging past it, " + Math.toDegrees(flight.most));
    }

    @Test
    void worksWithARotorOfTwoBladesThatShowTheirPitchLate() {
        final AngleHold.Craft craft = craft(170, 170, 580, 400, 128);
        craft.fitTime = 0.25;
        final Flight flight = new Flight(craft, craft);
        final Vector2d target = new Vector2d(Math.toRadians(15), 0.0);
        flight.fly(12.0, target);
        assertTrue(Math.toDegrees(new Vector2d(flight.angle).sub(target).length()) < 0.5, "at its angle, " + flight.angle);
        assertTrue(Math.toDegrees(flight.most) < 17.0, "without swinging past it, " + Math.toDegrees(flight.most));
    }

    /**
     * For a craft that has to get somewhere. How fast it will turn has to be known before: that is how far ahead it brakes.
     */
    @Test
    void hurriesIfItHasToGetSomewhere() {
        final java.util.List<String> failures = new java.util.ArrayList<>();
        for (final double rpm : new double[]{32, 64, 128, 256}) {
            for (final double inertia : new double[]{20, 170, 2000}) {
                for (final double most : new double[]{4.0, 14.0}) {
                    final AngleHold.Craft craft = craft(inertia, inertia * 1.4, inertia / 3.0 * GRAVITY * 2.0, inertia * 4.0, rpm);
                    craft.most = Math.toRadians(most);
                    final Vector2d far = new Vector2d(0.0, 3.0);
                    final Flight calm = new Flight(craft, craft);
                    final Flight quick = new Flight(new AngleHold(AngleHold.HURRY), craft, craft);
                    calm.fly(1.5, far);
                    quick.fly(1.5, far);
                    final double expected = quick.hold.fastest();
                    final double rate = Math.abs(quick.rate.y);
                    final boolean known = rate > 0.75 * expected && rate < 1.25 * expected;
                    final boolean faster = rate > 1.15 * Math.abs(calm.rate.y);
                    final Flight there = new Flight(new AngleHold(AngleHold.HURRY), craft, craft);
                    there.fly(15.0, new Vector2d(0.0, Math.toRadians(20.0)));
                    final double past = Math.toDegrees(there.most) - 20.0;
                    if (!known || !faster || past > 1.5 || Math.abs(Math.toDegrees(there.angle.y) - 20.0) > 0.3) {
                        failures.add(String.format("%.0f rpm, inertia %.0f, %.0f deg of pitch: turns with %.3f, expected %.3f, the calm one %.3f; past by %.2f", rpm, inertia, most,
                                rate, expected, Math.abs(calm.rate.y), past));
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), "crafts that did not: " + failures);
    }

    @Test
    void asksForNoMorePitchThanTheRingsGive() {
        final AngleHold.Craft craft = craft(170, 170, 580, 667, 128);
        craft.most = Math.toRadians(3.0);
        final Flight flight = new Flight(craft, craft);
        for (int i = 0; i < 200; i++) {
            flight.fly(DT, new Vector2d(0.4, -0.3));
            assertTrue(flight.hold.pitch().length() <= craft.most + 1.0e-9, "asks for " + Math.toDegrees(flight.hold.pitch().length()));
        }
        flight.fly(20.0, new Vector2d(0.4, -0.3));
        assertTrue(flight.angle.distance(0.4, -0.3) < 0.01, "it gets there all the same, " + flight.angle);
    }

    @Test
    void letsGoWithoutThrust() {
        final AngleHold.Craft craft = craft(170, 170, 580, 667, 128);
        final Flight flight = new Flight(craft, craft);
        flight.fly(0.5, new Vector2d(0.5, 0.0));
        assertTrue(flight.hold.isActive() && flight.hold.pitch().length() > 0.0);
        final AngleHold.Craft still = craft(170, 170, 0.0, 0.0, 0.0);
        for (int i = 0; i < 80; i++) {
            flight.hold.step(still, new Vector2d(0.5, 0.0), new Vector2d(), new Vector2d(), new Vector2d(), false, DT);
        }
        assertFalse(flight.hold.isActive());
        assertTrue(flight.hold.pitch().length() < 1.0e-9, "no pitch without a use for it");
    }
}
