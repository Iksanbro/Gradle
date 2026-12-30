package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.eriksonn.aeronautics.content.blocks.propeller.bearing.propeller_bearing.PropellerBearingBlockEntity;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.AeroConfig;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * How the thrust of a rotor follows its pitch: in proportion and without jumps, and only where there is air.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LiftGameTests {
    private static final String FIELD = "field";
    /**
     * Time the thrust ring takes for its full stroke [ticks]
     */
    private static final int STROKE = 20;

    private LiftGameTests() {
    }

    /**
     * A rotor on the ground: motor, tilt ring, thrust ring, mount and four blades.
     */
    private static final class Rig {
        final int rpm;
        final RotorMountBlockEntity mount;
        final UpperRingBlockEntity thrust;
        final SwashplateBlockEntity tilt;
        private final RotorBlockEntity.ControlSample sample = new RotorBlockEntity.ControlSample();
        /** thrust in the last tick, and by how much it changed from tick to tick at most */
        double last;
        double jump;
        /** speed of the rotor at its slowest and its fastest [rad/s] */
        double slowest = Double.POSITIVE_INFINITY;
        double fastest = Double.NEGATIVE_INFINITY;
        /** thrust at the end of each step */
        final List<Double> thrusts = new ArrayList<>();
        final List<Double> torques = new ArrayList<>();
        final List<Double> leans = new ArrayList<>();

        Rig(final GameTestHelper helper, final BlockPos motor, final int length, final int rpm) {
            this.rpm = rpm;
            final BlockPos tiltPos = motor.above();
            final BlockPos thrustPos = tiltPos.above();
            final BlockPos mountPos = thrustPos.above();
            LinkageGameTests.addMotor(helper, motor, rpm);
            helper.setBlock(tiltPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y));
            helper.setBlock(thrustPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y));
            helper.setBlock(mountPos, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
            this.thrust = helper.getBlockEntity(thrustPos);
            this.tilt = helper.getBlockEntity(tiltPos);
            this.mount = helper.getBlockEntity(mountPos);
            this.thrust.getPlus().setFrequency(true, new ItemStack(Items.IRON_INGOT));
            this.thrust.getPlus().setFrequency(false, new ItemStack(Items.STONE));
            tune(this.tilt);
            for (final Direction side : Direction.Plane.HORIZONTAL) {
                for (int r = 1; r <= length; r++) {
                    helper.setBlock(mountPos.relative(side, r), LinkageGameTests.sail());
                }
                final Direction edge = side.getCounterClockWise();
                final BlockPos connector = mountPos.relative(side, Math.min(2, length)).relative(edge);
                helper.setBlock(connector, LinkageGameTests.connector(edge));
                final LinkConnectorBlockEntity end = helper.getBlockEntity(connector);
                helper.assertTrue(LinkManager.connect(end, this.thrust) == LinkManager.Result.OK, "link");
            }
        }

        /** a ring takes signals from the air only on a frequency */
        static void tune(final SwashplateBlockEntity ring) {
            for (final Direction side : Direction.Plane.HORIZONTAL) {
                ring.getLink(side).setFrequency(true, new ItemStack(Items.GOLD_INGOT));
                ring.getLink(side).setFrequency(false, new ItemStack(side == Direction.NORTH ? Items.APPLE : Items.COAL));
            }
        }

        void raise(final int signal) {
            HardStressGameTests.receive(this.thrust.getPlus(), signal);
        }

        void tilt(final int north, final int others) {
            for (final Direction side : Direction.Plane.HORIZONTAL) {
                HardStressGameTests.receive(this.tilt.getLink(side), side == Direction.NORTH ? north : others);
            }
        }

        /**
         * @return whether the rotor turns
         */
        boolean watch() {
            if (!this.mount.sampleControl(this.sample)) {
                return false;
            }
            this.jump = Math.max(this.jump, Math.abs(this.sample.thrust - this.last));
            this.last = this.sample.thrust;
            this.slowest = Math.min(this.slowest, Math.abs(this.sample.spin));
            this.fastest = Math.max(this.fastest, Math.abs(this.sample.spin));
            return true;
        }

        void forget() {
            this.jump = 0.0;
            this.slowest = Double.POSITIVE_INFINITY;
            this.fastest = Double.NEGATIVE_INFINITY;
        }

        /** the end of a step */
        void note() {
            this.thrusts.add(this.sample.thrust);
            this.torques.add(this.mount.getAxialTorque());
            this.leans.add(Math.toDegrees(this.sample.diskTilt.length()));
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%d rpm: spin %.3f to %.3f rad/s, largest change in a tick %.1f, thrusts %s, torques %s, leans %s", this.rpm,
                    this.slowest, this.fastest, this.jump, round(this.thrusts), round(this.torques), round(this.leans));
        }

        private static List<String> round(final List<Double> values) {
            return values.stream().map(value -> String.format(Locale.ROOT, "%.2f", value)).toList();
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // on the ground

    /**
     * Twice the signal, twice the thrust, forwards and backwards, slow and fast; and a signal that comes at once raises the
     * thrust evenly. All that while the rotor keeps its speed. (Its own torque, worked out with the speed of the tick before,
     * made it run away above some twelve degrees of pitch: the thrust swung by ten times what it should be.)
     */
    @GameTest(template = FIELD, batch = "lift", timeoutTicks = 1200)
    public static void thrustFollowsThePitch(final GameTestHelper helper) {
        final List<Rig> rigs = List.of(new Rig(helper, new BlockPos(5, 1, 5), 4, 64), new Rig(helper, new BlockPos(19, 1, 5), 4, 128),
                new Rig(helper, new BlockPos(12, 1, 18), 4, 256));
        // up signal by signal, then all at once, and the same the other way round
        final List<int[]> steps = new ArrayList<>();
        for (int signal = 0; signal <= 15; signal++) {
            steps.add(new int[]{45, signal});
        }
        steps.addAll(List.of(new int[]{45, 0}, new int[]{45, 15}, new int[]{45, 0}, new int[]{-45, 15}, new int[]{-45, 7}, new int[]{45, 15}, new int[]{45, 0}));
        final int hold = 2 * STROKE + 8;
        final int[] clock = {0};
        helper.onEachTick(() -> {
            final int t = clock[0]++ - 60;
            final int step = Math.floorDiv(t, hold);
            final int in = Math.floorMod(t, hold);
            if (t < 0) {
                rigs.forEach(rig -> rig.thrust.setPitchRange(45));
                rigs.forEach(Rig::watch);
                rigs.forEach(Rig::forget);
                return;
            }
            if (step >= steps.size()) {
                rigs.forEach(rig -> AeroSwashplate.LOGGER.info("[gametest] thrust and pitch, {}", rig));
                for (final Rig rig : rigs) {
                    // 16 sails, as strong as a propeller with as many at 10 degrees and four and a half times as strong at 45
                    final double full = rig.thrusts.get(15);
                    final double propeller = AeroConfig.propellerStrength() * Math.pow(16, 1.5) * rig.rpm * rig.mount.getAirDensity();
                    helper.assertTrue(Math.abs(full - 4.5 * propeller) < 0.002 * full, "a rotor at 45 degrees should push with 4.5 times " + propeller + ", " + rig);
                    for (int i = 0; i < steps.size(); i++) {
                        final double asked = full * steps.get(i)[0] / 45.0 * steps.get(i)[1] / 15.0;
                        helper.assertTrue(Math.abs(rig.thrusts.get(i) - asked) < 0.002 * full, "step " + i + ": the thrust should go with the pitch, " + asked + ", " + rig);
                        // the drag of the blades: the same whichever way they push
                        final int turned = steps.get(i)[1];
                        helper.assertTrue(Math.abs(rig.torques.get(i) - rig.torques.get(turned)) < 0.002 * Math.abs(rig.torques.get(15)),
                                "step " + i + ": the same torque for the same pitch, " + rig);
                    }
                    helper.assertTrue(rig.jump < 1.02 * full / STROKE, "the thrust should change evenly, " + rig);
                    helper.assertTrue(rig.fastest - rig.slowest < 0.002 * rig.fastest, "the rotor should keep its speed, " + rig);
                }
                helper.succeed();
                return;
            }
            for (final Rig rig : rigs) {
                if (in == 0) {
                    rig.thrust.setPitchRange(steps.get(step)[0]);
                    rig.raise(steps.get(step)[1]);
                }
                helper.assertTrue(rig.watch(), "the rotor should turn");
                if (in == hold - 1) {
                    rig.note();
                }
            }
        });
    }

    /**
     * Tilting is not lifting: the disk leans in proportion to the signal and the thrust stays what the thrust ring gives,
     * in both modes. Only a signal on all four sides raises the rings.
     */
    @GameTest(template = FIELD, batch = "lift", timeoutTicks = 1200)
    public static void tiltingLeavesTheThrust(final GameTestHelper helper) {
        final Rig servos = new Rig(helper, new BlockPos(5, 1, 5), 4, 128);
        final Rig tiltOnly = new Rig(helper, new BlockPos(18, 1, 5), 4, 128);
        servos.tilt.setMixing(SwashplateBlockEntity.MixingMode.SERVOS);
        tiltOnly.tilt.setMixing(SwashplateBlockEntity.MixingMode.CYCLIC_ONLY);
        final List<Rig> rigs = List.of(servos, tiltOnly);
        for (final Rig rig : rigs) {
            rig.thrust.setPitchRange(6);
            rig.tilt.setPitchRange(10);
        }
        final int hold = 30;
        final int[] clock = {0};
        final double[] jump = new double[2];
        final double[] turn = new double[2];
        final double[] before = new double[2];
        helper.onEachTick(() -> {
            final int t = clock[0]++ - 80;
            if (t < 0) {
                rigs.forEach(rig -> rig.raise(15));
                rigs.forEach(Rig::watch);
                rigs.forEach(Rig::forget);
                return;
            }
            final int step = t / hold;
            final int in = t % hold;
            if (step == 21) {
                rigs.forEach(rig -> AeroSwashplate.LOGGER.info("[gametest] thrust and tilt, {}", rig));
                AeroSwashplate.LOGGER.info("[gametest] thrust and tilt: while tilting at most {} / {} in a tick, the disk by {} / {} degrees", jump[0], jump[1], turn[0], turn[1]);
                for (int i = 0; i < 2; i++) {
                    final Rig rig = rigs.get(i);
                    final double level = rig.thrusts.get(0);
                    helper.assertTrue(jump[i] < 0.002 * level, "tilting should not change the thrust, not for a moment either: " + jump[i] + ", " + rig);
                    for (int signal = 0; signal <= 15; signal++) {
                        helper.assertTrue(Math.abs(rig.thrusts.get(signal) - level) < 0.002 * level, "signal " + signal + ": the thrust should stay, " + rig);
                        // (with one servo of four the plate leans by half its stroke)
                        helper.assertTrue(Math.abs(rig.leans.get(signal) - (i == 0 ? 5.0 : 10.0) * signal / 15.0) < 0.05, "signal " + signal + ": the disk should lean with it, " + rig);
                    }
                    // back at once, over at once
                    helper.assertTrue(rig.leans.get(16) < 0.05 && Math.abs(rig.leans.get(17) - (i == 0 ? 5.0 : 10.0)) < 0.05, "the disk should lean with the signal, " + rig);
                    helper.assertTrue(turn[i] > 0.1 && turn[i] < 0.31 * (i == 0 ? 5.0 : 10.0), "the disk should not jump, " + turn[i] + ", " + rig);
                    // all four sides together
                    helper.assertTrue(rig.leans.get(19) < 0.05, "four equal signals should not tilt, " + rig);
                    final double all = i == 0 ? level * 16.0 / 6.0 : level;
                    helper.assertTrue(Math.abs(rig.thrusts.get(19) - all) < 0.005 * all, "four equal signals should raise the plate of the servos, " + rig);
                    helper.assertTrue(Math.abs(rig.thrusts.get(20) - level) < 0.002 * level, "and lower it again, " + rig);
                    helper.assertTrue(rig.jump < 1.02 * level * 10.0 / 6.0 / STROKE, "the thrust should change evenly, " + rig);
                }
                helper.succeed();
                return;
            }
            for (int i = 0; i < 2; i++) {
                final Rig rig = rigs.get(i);
                if (in == 0) {
                    switch (step) {
                        case 16, 18, 20 -> rig.tilt(0, 0);
                        case 17 -> rig.tilt(15, 0);
                        case 19 -> rig.tilt(15, 15);
                        default -> rig.tilt(step, 0);
                    }
                }
                helper.assertTrue(rig.watch(), "the rotor should turn");
                final double lean = Math.toDegrees(rig.sample.diskTilt.length());
                turn[i] = Math.max(turn[i], Math.abs(lean - before[i]));
                before[i] = lean;
                if (step < 18) {
                    jump[i] = rig.jump;
                }
                if (in == hold - 1) {
                    rig.note();
                }
            }
        });
    }

    /**
     * The ratio of sails to thrust is that of the propeller: with 10 degrees of pitch (the full signal of the thrust ring as
     * it comes) a rotor pushes as hard as a propeller bearing of Create Aeronautics with as many sails on an equal motor,
     * however many they are and however fast they turn.
     */
    @GameTest(template = FIELD, batch = "lift_propeller", timeoutTicks = 1200)
    public static void aRotorIsAsStrongAsAPropeller(final GameTestHelper helper) {
        final int[] lengths = {1, 2, 4, 5};
        final int[] speeds = {64, 256, 128};
        final List<Rig> rigs = new ArrayList<>();
        final List<PropellerBearingBlockEntity> propellers = new ArrayList<>();
        final List<BlockPos> motors = new ArrayList<>();
        for (int i = 0; i < lengths.length; i++) {
            // the propeller right above the rotor, on a motor of its own
            final BlockPos motor = new BlockPos(i % 2 == 0 ? 6 : 18, 1, i < 2 ? 6 : 18);
            rigs.add(new Rig(helper, motor, lengths[i], speeds[0]));
            final BlockPos bearing = motor.above(8);
            final BlockPos hub = bearing.above();
            helper.setBlock(bearing, AeroBlocks.PROPELLER_BEARING.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP));
            helper.setBlock(hub, Blocks.OAK_PLANKS);
            for (final Direction side : Direction.Plane.HORIZONTAL) {
                for (int r = 1; r <= lengths[i]; r++) {
                    helper.setBlock(hub.relative(side, r), LinkageGameTests.sail());
                }
                HardStressGameTests.glue(helper.getLevel(), helper.absolutePos(hub), helper.absolutePos(hub.relative(side, lengths[i])));
            }
            LinkageGameTests.addMotor(helper, bearing.below(), speeds[0]);
            propellers.add(helper.getBlockEntity(bearing));
            motors.addAll(List.of(motor, bearing.below()));
        }
        helper.runAtTickTime(5, () -> propellers.forEach(propeller -> propeller.setAssembleNextTick(true)));
        final List<String> report = new ArrayList<>();
        for (int step = 0; step < speeds.length; step++) {
            final int rpm = speeds[step];
            final int start = 10 + step * 200;
            helper.runAtTickTime(start, () -> {
                rigs.forEach(rig -> rig.thrust.setPitchRange(10));
                rigs.forEach(rig -> rig.raise(15));
                motors.forEach(motor -> ((SmartBlockEntity) helper.getBlockEntity(motor)).getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm));
            });
            // (a propeller with many sails takes its time)
            helper.runAtTickTime(start + 190, () -> {
                for (int i = 0; i < lengths.length; i++) {
                    final int sails = 4 * lengths[i];
                    final RotorMountBlockEntity mount = rigs.get(i).mount;
                    helper.assertTrue(rigs.get(i).watch(), "the rotor should turn");
                    final double rotor = rigs.get(i).last / mount.getAirDensity();
                    final double propeller = Math.abs(propellers.get(i).getThrust());
                    report.add(String.format(Locale.ROOT, "%d sails at %d rpm: rotor %.2f, propeller %.2f", sails, rpm, rotor, propeller));
                    AeroSwashplate.LOGGER.info("[gametest] rotor and propeller, {}", report.get(report.size() - 1));
                    helper.assertTrue(mount.getWorkingSails() == sails, "all of its sails should work, " + mount.getWorkingSails() + ", " + report);
                    helper.assertTrue(propeller > 0.1 * Math.pow(sails, 1.5) * rpm, "the propeller should push, " + report);
                    helper.assertTrue(Math.abs(rotor - propeller) < 0.003 * propeller, "the rotor should be as strong as the propeller, " + report);
                }
            });
        }
        helper.runAtTickTime(10 + speeds.length * 200, () -> {
            // (a contraption entity stays behind when its test is cleared)
            propellers.forEach(PropellerBearingBlockEntity::disassemble);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // in flight

    /**
     * What the rotors of a craft push with, tick by tick, in weights of the craft
     */
    private static final class Power {
        /** what one stretch of the flight came to */
        private static final class Stretch {
            final String name;
            /** by how much the thrust changed from one tick to the next at most */
            double jump;
            double least = Double.POSITIVE_INFINITY;
            double most = Double.NEGATIVE_INFINITY;
            double last;
            double lean;
            double climb;
            double speed;

            Stretch(final String name) {
                this.name = name;
            }

            @Override
            public String toString() {
                return String.format(Locale.ROOT, "%s: thrust %.3f to %.3f, in the end %.3f (up %.3f) at a lean of %.1f°, climbs %.2f, speed %.1f, largest change in a tick %.4f", this.name,
                        this.least, this.most, this.last, this.last * Math.cos(Math.toRadians(this.lean)), this.lean, this.climb, this.speed, this.jump);
            }
        }

        private FlightGameTests.Flight flight;
        private double before = Double.NaN;
        private FlightGameTests.Leg leg;
        final List<Stretch> stretches = new ArrayList<>();

        FlightGameTests.Leg watch(final FlightGameTests.Leg leg) {
            return leg.every(this::tick);
        }

        private void tick(final FlightGameTests.Leg leg) {
            if (this.leg != leg) {
                this.leg = leg;
                this.stretches.add(new Stretch(leg.name));
            }
            final Helicopter heli = this.flight.heli;
            final double weight = heli.mass() * DimensionPhysicsData.getGravity(heli.level, heli.position()).length();
            final RotorBlockEntity.ControlSample sample = new RotorBlockEntity.ControlSample();
            double thrust = 0.0;
            for (final RotorMountBlockEntity mount : heli.mounts) {
                heli.helper.assertTrue(mount.sampleControl(sample), "the rotors should turn");
                thrust += sample.thrust / weight;
            }
            final Stretch now = this.stretches.get(this.stretches.size() - 1);
            if (!Double.isNaN(this.before)) {
                now.jump = Math.max(now.jump, Math.abs(thrust - this.before));
            }
            this.before = thrust;
            now.last = thrust;
            now.least = Math.min(now.least, thrust);
            now.most = Math.max(now.most, thrust);
            now.lean = heli.lean().length();
            now.climb = heli.velocity().y;
            now.speed = heli.velocity().length();
        }
    }

    /**
     * The thrust signal stays as it is, and the craft leans: more and more, over to the other side, by hand, and with the
     * differential. The thrust follows what the craft does, it does not jump.
     */
    @GameTest(template = FIELD, batch = "lift_lean", timeoutTicks = 2000)
    public static void thrustIsEvenWhileTheCraftLeans(final GameTestHelper helper) {
        final FlightGameTests.Plan plan = new FlightGameTests.Plan("lift and lean", 22).takeOff(256);
        final Power power = new Power();
        final int thrust = 6;
        plan.add(FlightGameTests.leg("high up", 40).thrust(thrust).first(f -> {
            // (it sinks when it leans and nobody adds thrust)
            f.shift(0.0, 80.0, 0.0);
            power.flight = f;
        }), power.watch(FlightGameTests.leg("level", 20).thrust(thrust)));
        for (final int signal : new int[]{3, 6, 9, 12, 15}) {
            plan.add(power.watch(FlightGameTests.leg("north " + signal, 60).thrust(thrust).tilt(signal, 0, 0, 0)));
        }
        plan.add(power.watch(FlightGameTests.leg("south 15", 120).thrust(thrust).tilt(0, 0, 15, 0)),
                power.watch(FlightGameTests.leg("level again", 120).thrust(thrust)),
                power.watch(FlightGameTests.leg("differential", 40).thrust(thrust).differential(15)),
                power.watch(FlightGameTests.leg("none", 60).thrust(thrust)),
                power.watch(FlightGameTests.leg("by hand", 4).thrust(thrust).tilt(15, 0, 0, 0).first(f -> f.hold(0))),
                power.watch(FlightGameTests.leg("let go", 40).thrust(thrust)),
                power.watch(FlightGameTests.leg("by hand back", 4).thrust(thrust).tilt(0, 0, 15, 0)),
                power.watch(FlightGameTests.leg("let go again", 40).thrust(thrust)));
        FlightGameTests.fly(helper, plan, f -> {
            AeroSwashplate.LOGGER.info("[gametest] lift and lean | {}", String.join(" | ", power.stretches.stream().map(Power.Stretch::toString).toList()));
            for (final Power.Stretch stretch : power.stretches) {
                // over to the other side at full speed the air comes from below all of a sudden, as when a helicopter flares
                final boolean over = stretch.name.equals("south 15");
                helper.assertTrue(stretch.jump < (over ? 0.12 : 0.04), "the thrust should not jump, " + stretch);
                helper.assertTrue(stretch.least > 0.8 && stretch.most < (over ? 1.8 : 1.2), "the thrust should stay about what the signal gives, " + stretch);
            }
            // it leaned by the angles of the signals, and did not lose its thrust by that
            for (int i = 1; i <= 5; i++) {
                final Power.Stretch stretch = power.stretches.get(i);
                helper.assertTrue(Math.abs(stretch.lean - 4.0 * i) < 0.5 && stretch.last > 0.93, "leaning should cost next to no thrust, " + stretch);
            }
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // the rings on their way

    /**
     * A ring that is saved on its way goes on from there. One saved by an older version, which knew only its signals, is
     * where they want it.
     */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aRingOnItsWayIsSaved(final GameTestHelper helper) {
        final BlockPos pos = new BlockPos(4, 2, 4);
        helper.setBlock(pos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y));
        final SwashplateBlockEntity ring = helper.getBlockEntity(pos);
        Rig.tune(ring);
        ring.setMixing(SwashplateBlockEntity.MixingMode.SERVOS);
        ring.setPitchRange(20);
        helper.startSequence().thenExecuteAfter(5, () -> {
            for (final Direction side : Direction.Plane.HORIZONTAL) {
                HardStressGameTests.receive(ring.getLink(side), side == Direction.NORTH ? 15 : 12);
            }
        }).thenExecuteAfter(6, () -> {
            final double wanted = 20.0 * (15 + 3 * 12) / 60.0;
            final double there = ring.getState().collectiveDeg();
            helper.assertTrue(there > 2.0 && there < wanted - 2.0, "the ring should be on its way, " + there);
            final net.minecraft.nbt.CompoundTag tag = ring.saveWithoutMetadata(helper.getLevel().registryAccess());
            final SwashplateBlockEntity copy = new SwashplateBlockEntity(ring.getType(), helper.absolutePos(pos), ring.getBlockState());
            copy.loadWithComponents(tag, helper.getLevel().registryAccess());
            helper.assertTrue(copy.getState().collectiveDeg() == there && copy.getState().cyclicDeg().equals(ring.getState().cyclicDeg()),
                    "it should be where it was saved, " + ring.getState() + ", loaded " + copy.getState());
            tag.remove("Stand");
            ring.loadWithComponents(tag, helper.getLevel().registryAccess());
        }).thenExecuteAfter(2, () -> {
            final var state = ring.getState();
            helper.assertTrue(Math.abs(state.collectiveDeg() - 17.0) < 1.0e-9 && Math.abs(state.cyclicDeg().length() - 2.0) < 1.0e-9,
                    "without a saved place it should be where its signals want it, " + state);
        }).thenSucceed();
    }

    /**
     * A craft whose signals ask for no thrust, next to a block of stone that is let go beside it with the same speed.
     */
    private static final class Fall {
        final String name;
        /** ticks until the rings are there, and a rotor without its motor stands still */
        private final int settled;
        private final FlightGameTests.Flight[] flight;
        private ServerSubLevel stone;
        private int clock;
        /** speeds and heights when the stone was let go, and in the end */
        double from;
        private double craftFrom;
        private double stoneFrom;
        double speed;
        /** half a second before that */
        double before;
        double stoneSpeed;
        double way;
        double stoneWay;
        /** the most the rotors pushed along their mast, in weights of the craft */
        double thrust;
        /** and how far the blades were from flat [deg] */
        double pitch;
        /** how far down it still went when the rotors caught it */
        double caught;

        Fall(final String name, final int settled, final FlightGameTests.Flight[] flight) {
            this.name = name;
            this.settled = settled;
            this.flight = flight;
        }

        FlightGameTests.Leg watch(final FlightGameTests.Leg leg) {
            return leg.every(now -> this.tick(now.ticks));
        }

        FlightGameTests.Leg watchTheCatch(final FlightGameTests.Leg leg) {
            return leg.every(now -> this.caught = Math.max(this.caught, this.craftFrom - this.way - this.flight[0].heli.position().y));
        }

        private void tick(final int ticks) {
            final Helicopter heli = this.flight[0].heli;
            final int now = this.clock++;
            if (now < this.settled) {
                return;
            }
            if (now == this.settled) {
                final BlockPos beside = BlockPos.containing(heli.position().x + 14.0, heli.position().y, heli.position().z);
                heli.level.setBlock(beside, Blocks.STONE.defaultBlockState(), 2);
                this.stone = SubLevelAssemblyHelper.assembleBlocks(heli.level, beside, List.of(beside), BoundingBox3i.from(List.of(beside)));
                this.flight[0].ours.add(this.stone.getUniqueId());
                RigidBodyHandle.of(this.stone).addLinearAndAngularVelocity(heli.velocity(), new Vector3d());
                this.from = heli.velocity().y;
                this.craftFrom = heli.position().y;
                this.stoneFrom = this.stone.logicalPose().position().y();
                return;
            }
            final double weight = heli.mass() * DimensionPhysicsData.getGravity(heli.level, heli.position()).length();
            final RotorBlockEntity.ControlSample sample = new RotorBlockEntity.ControlSample();
            double push = 0.0;
            for (final RotorMountBlockEntity mount : heli.mounts) {
                push += mount.sampleControl(sample) ? sample.thrust / weight : 0.0;
                for (final BladeHinge hinge : mount.getHub().getHinges()) {
                    this.pitch = Math.max(this.pitch, Math.abs(Math.toDegrees(hinge.angle())));
                }
            }
            this.thrust = Math.max(this.thrust, Math.abs(push));
            this.speed = heli.velocity().y;
            if (now == ticks - 11) {
                this.before = this.speed;
            }
            this.stoneSpeed = RigidBodyHandle.of(this.stone).getLinearVelocity(new Vector3d()).y;
            this.way = this.craftFrom - heli.position().y;
            this.stoneWay = this.stoneFrom - this.stone.logicalPose().position().y();
            if (now == ticks - 1) {
                SubLevelContainer.getContainer(heli.level).removeSubLevel(this.stone, SubLevelRemovalReason.REMOVED);
            }
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%s: from %.2f m/s to %.2f m/s in %.1f m, the stone to %.2f m/s in %.1f m; thrust at most %.4f weights, blades at most %.3f° from flat; caught within %.1f m",
                    this.name, this.from, this.speed, this.way, this.stoneSpeed, this.stoneWay, this.thrust, this.pitch, this.caught);
        }
    }

    /**
     * Without a signal on the thrust ring a craft drops, and then comes down steadily, much faster than anything that hangs in
     * the air and much slower than a stone: like a real helicopter with its lever all the way down. So at any speed of the
     * rotors, leaning and turning. With its motor off nothing holds it. The rotors catch it as soon as they get pitch.
     */
    @GameTest(template = FIELD, batch = "lift_fall", timeoutTicks = 3000)
    public static void flatBladesComeDownFast(final GameTestHelper helper) {
        final FlightGameTests.Plan plan = new FlightGameTests.Plan("flat blades", 23).takeOff(256);
        final FlightGameTests.Flight[] flight = new FlightGameTests.Flight[1];
        final List<Fall> falls = new ArrayList<>();
        fall(plan, flight, falls, "256 rpm", 256, 4, 20, FlightGameTests.leg("falls at 256 rpm", 110));
        fall(plan, flight, falls, "128 rpm", 128, 7, 20, FlightGameTests.leg("falls at 128 rpm", 110));
        fall(plan, flight, falls, "64 rpm", 64, 14, 20, FlightGameTests.leg("falls at 64 rpm", 110));
        fall(plan, flight, falls, "leaning", 256, 4, 20, FlightGameTests.leg("falls leaning", 110).tilt(15, 0, 0, 0));
        fall(plan, flight, falls, "motor off", 128, 7, 40, FlightGameTests.leg("falls with the motor off", 80).rpm(0));
        fall(plan, flight, falls, "turning", 256, 4, 20, FlightGameTests.leg("falls turning", 110).differential(8));
        FlightGameTests.fly(helper, plan, f -> {
            AeroSwashplate.LOGGER.info("[gametest] flat blades | {}", String.join(" | ", falls.stream().map(Fall::toString).toList()));
            for (final Fall fall : falls) {
                if (fall.name.equals("motor off")) {
                    helper.assertTrue(fall.speed < -20.0 && Math.abs(fall.speed - fall.stoneSpeed) < 0.2 && Math.abs(fall.way - fall.stoneWay) < 0.2,
                            "without its motor the craft should fall like a stone, " + fall);
                } else {
                    // (rotors that hardly are faster than the wind hold it less)
                    helper.assertTrue(fall.speed < -12.0 && fall.speed > (fall.name.equals("64 rpm") ? -24.0 : -20.0) && fall.stoneSpeed < fall.speed - 20.0,
                            "the craft should come down fast, but not like a stone, " + fall);
                    helper.assertTrue(Math.abs(fall.speed - fall.before) < 0.6, "it should have found its speed, " + fall);
                }
            }
            for (final FlightGameTests.Flown leg : f.flown) {
                helper.assertTrue(!leg.leg.name.startsWith("caught") || Math.abs(leg.climb) < 1.5 && leg.height > 20.0, "the rotors should have caught it, " + leg);
            }
        });
    }

    private static double climb(final List<FlightGameTests.Flown> flown, final int signal) {
        return flown.stream().filter(leg -> leg.leg.thrust == signal).findFirst().orElseThrow().climb;
    }

    private static void fall(final FlightGameTests.Plan plan, final FlightGameTests.Flight[] flight, final List<Fall> falls, final String name,
                             final int rpm, final int range, final int settled, final FlightGameTests.Leg leg) {
        final Fall fall = new Fall(name, settled, flight);
        falls.add(fall);
        plan.add(FlightGameTests.leg("high up, " + name, 50).rpm(rpm).first(f -> {
            flight[0] = f;
            f.heli.thrustRing.setPitchRange(range);
            f.shift(0.0, 200.0 - (f.heli.position().y - f.heli.ground.getY()), 0.0);
        }), fall.watch(leg.thrust(0)), fall.watchTheCatch(FlightGameTests.leg("caught, " + name, 120).rpm(rpm)));
    }

    /**
     * Every signal of the thrust ring gives the craft a climb speed of its own, by the same amount more for every step above
     * the one it hovers with: it can be flown by hand. A little below that one it sinks gently, far below it falls.
     */
    @GameTest(template = FIELD, batch = "lift_signals", timeoutTicks = 2000)
    public static void everySignalHasItsClimbSpeed(final GameTestHelper helper) {
        final FlightGameTests.Plan plan = new FlightGameTests.Plan("signals", 24).takeOff(256);
        final int[] signals = {6, 7, 9, 12, 15, 5, 4, 3, 2, 1};
        for (final int signal : signals) {
            plan.add(FlightGameTests.leg("signal " + signal, 80).thrust(signal).first(f -> f.shift(0.0, 120.0 - (f.heli.position().y - f.heli.ground.getY()), 0.0)));
        }
        FlightGameTests.fly(helper, plan, f -> {
            final List<FlightGameTests.Flown> flown = f.flown.subList(f.flown.size() - signals.length, f.flown.size());
            AeroSwashplate.LOGGER.info("[gametest] climb speeds | {}", String.join(" | ", flown.stream()
                    .map(leg -> String.format(Locale.ROOT, "signal %d: %.2f m/s", leg.leg.thrust, leg.climb)).toList()));
            final List<FlightGameTests.Flown> sorted = new ArrayList<>(flown);
            sorted.sort(java.util.Comparator.comparingInt(leg -> leg.leg.thrust));
            for (int i = 1; i < sorted.size(); i++) {
                helper.assertTrue(sorted.get(i).climb > sorted.get(i - 1).climb + 0.1, "more thrust should climb faster, " + sorted.get(i - 1) + " and " + sorted.get(i));
            }
            for (final FlightGameTests.Flown leg : flown) {
                helper.assertTrue(leg.leg.thrust < 3 || leg.leg.thrust > 7 || Math.abs(leg.climb) < 2.0, "next to hovering it should climb or sink gently, " + leg);
            }
            helper.assertTrue(sorted.get(0).climb < -7.0 && sorted.get(0).climb > -14.0, "with little pitch it should come down fast, " + sorted.get(0));
            final double low = (climb(flown, 9) - climb(flown, 6)) / 3.0;
            final double high = (climb(flown, 15) - climb(flown, 9)) / 6.0;
            helper.assertTrue(low > 0.1 && high > 0.8 * low && high < 1.2 * low, "every step up should add the same climb speed: " + low + " m/s below signal 9, " + high + " above");
        });
    }

    /**
     * The two inputs of the repeater turn the craft their own ways however it flies: climbing, hovering, sinking, falling with
     * a little pitch, and pushed down by reverse thrust.
     */
    @GameTest(template = FIELD, batch = "lift_differential", timeoutTicks = 3000)
    public static void theDifferentialTurnsItsWayInEveryFlight(final GameTestHelper helper) {
        final FlightGameTests.Plan plan = new FlightGameTests.Plan("differential", 25).takeOff(256);
        final int[] signals = {15, 6, 3, 2, 1, -2, -8};
        for (final int signal : signals) {
            for (final int differential : new int[]{12, -12}) {
                plan.add(FlightGameTests.leg("to " + signal, 50).thrust(signal).first(f -> f.shift(0.0, 180.0 - (f.heli.position().y - f.heli.ground.getY()), 0.0)));
                plan.add(FlightGameTests.leg("turn " + signal + " " + differential, 16).thrust(signal).differential(differential));
                plan.add(FlightGameTests.leg("stop " + signal, 40).thrust(6));
            }
        }
        FlightGameTests.fly(helper, plan, f -> {
            // what the signal adds to the rate the craft turns with already
            final List<String> report = new ArrayList<>();
            final List<double[]> changes = new ArrayList<>();
            for (int i = 1; i < f.flown.size(); i++) {
                final FlightGameTests.Flown turn = f.flown.get(i);
                if (turn.leg.name.startsWith("turn ")) {
                    final double change = turn.yawRate - f.flown.get(i - 1).yawRate;
                    changes.add(new double[]{turn.leg.differential, change});
                    report.add(String.format(Locale.ROOT, "%s: climbs %.1f m/s, %+.2f°/s", turn.leg.name, turn.climb, change));
                }
            }
            AeroSwashplate.LOGGER.info("[gametest] differential in flight | {}", String.join(" | ", report));
            helper.assertTrue(changes.size() == 2 * signals.length, "all of it should be flown, " + report);
            final double way = Math.signum(changes.get(0)[1]);
            for (int i = 0; i < changes.size(); i++) {
                // (next to no pitch while it falls: next to no torque either)
                helper.assertTrue(changes.get(i)[1] * way * Math.signum(changes.get(i)[0]) > 0.05, "each input should turn the craft its own way, " + report.get(i) + " of " + report);
            }
        });
    }

    /**
     * Full power up to where the air ends: no rotor pushes there, so no craft stays there. It may coast over the edge, as
     * it was climbing, and falls back; and put high above, it falls until its rotors have air again.
     */
    @GameTest(template = FIELD, batch = "lift_ceiling", timeoutTicks = 3000)
    public static void noLiftWhereTheAirEnds(final GameTestHelper helper) {
        final FlightGameTests.Plan plan = new FlightGameTests.Plan("to the end of the air", 21).takeOff(256);
        // ten times what it takes to hover
        plan.collective = 25;
        final double end = helper.getLevel().getMinBuildHeight() + helper.getLevel().getLogicalHeight();
        final FlightGameTests.Flight[] flight = new FlightGameTests.Flight[1];
        final List<String> track = new ArrayList<>();
        final double[] top = {0.0, 0.0};
        final int[] clock = {0};
        final FlightGameTests.Leg[] last = new FlightGameTests.Leg[1];
        final java.util.function.Consumer<FlightGameTests.Leg> watch = leg -> {
            if (last[0] != leg) {
                // just put somewhere else: what the rotors did in the last tick they did there
                last[0] = leg;
                return;
            }
            final Helicopter heli = flight[0].heli;
            final RotorBlockEntity.ControlSample sample = new RotorBlockEntity.ControlSample();
            top[0] = Double.NEGATIVE_INFINITY;
            final StringBuilder out = new StringBuilder();
            for (final RotorMountBlockEntity mount : heli.mounts) {
                final BlockPos pos = mount.getBlockPos();
                final Vector3d at = heli.craft.logicalPose().transformPosition(new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
                helper.assertTrue(mount.sampleControl(sample), "the rotor should turn");
                top[0] = Math.max(top[0], at.y);
                out.append(String.format(Locale.ROOT, ", rotor at %.1f in %.4f of the air (there %.4f) thrust %.1f", at.y, mount.getAirDensity(),
                        DimensionPhysicsData.getAirPressure(heli.level, at), sample.thrust));
                helper.assertTrue(mount.getAirDensity() == heli.mounts.get(0).getAirDensity(), "the rotors of a craft should work in the same air" + out);
                // (the thrust is that of the last tick: the craft may have climbed by as much as a block since)
                helper.assertTrue(at.y < end + 1.5 || sample.thrust == 0.0, "no rotor should push above the end of the air at " + end + out);
            }
            top[1] = Math.max(top[1], top[0]);
            if (clock[0]++ % 40 == 0) {
                track.add(String.format(Locale.ROOT, "%s, climbs %.2f%s", leg.name, heli.velocity().y, out));
            }
        };
        // (with the air thinning out it bobs up and down for a while)
        plan.add(FlightGameTests.leg("up", 500).thrust(15).first(f -> {
            flight[0] = f;
            f.shift(0.0, end - 90.0 - f.heli.position().y, 0.0);
        }).every(watch), FlightGameTests.leg("from above", 500).thrust(15).first(f -> f.shift(0.0, end + 40.0 - f.heli.position().y, 0.0)).every(watch));
        FlightGameTests.fly(helper, plan, f -> {
            AeroSwashplate.LOGGER.info("[gametest] the end of the air at {}: at most {}, stays at {} | {}", end, top[1], top[0], String.join(" | ", track));
            helper.assertTrue(top[0] < end - 1.0 && top[0] > end - 20.0, "with full power the craft should hang under the end of the air, highest rotor at " + top[0]);
            for (final FlightGameTests.Flown leg : f.flown.subList(f.flown.size() - 2, f.flown.size())) {
                helper.assertTrue(Math.abs(leg.climb) < 1.0, "it should have come to rest there, " + leg);
            }
        });
    }
}
