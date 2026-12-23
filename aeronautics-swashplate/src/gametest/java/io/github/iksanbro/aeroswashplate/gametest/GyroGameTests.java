package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorDisk;
import io.github.iksanbro.aeroswashplate.content.rotor.SwivelPropellerBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The rotor as a gyroscope, measured on an assembled craft in free fall ({@link FreeFall}) with level rings: at every
 * speed of its rotors it gets the same kick and the same steady torque. The faster the rotors turn the less the craft may
 * give way, by as much as the formulas of the disk say, without swinging back and without being turned aside.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GyroGameTests {
    private static final String TALL = "tall";
    private static final String BATCH = "gyro";

    /**
     * One speed: spin up, a kick of 1 rad/s and two seconds after it, a steady torque for two seconds, and a second to
     * calm down
     */
    private static final int SPIN_UP = 50;
    private static final int KICK_END = SPIN_UP + 40;
    private static final int TORQUE_END = KICK_END + 40;
    private static final int LEG = TORQUE_END + 20;

    private GyroGameTests() {
    }

    static final class Leg {
        final int rpm;
        /** given way to the kick at the end and at most, what the formulas say, given way to the steady torque [deg] */
        double kick;
        double most;
        double expected;
        double mostExpected;
        double torque;
        double torqueExpected;
        /** leaned aside, square to the push, and turned about the mast, at most [deg] */
        double aside;
        double yaw;
        double stiffness;
        double diskTime;
        double damping;

        Leg(final int rpm) {
            this.rpm = rpm;
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%d rpm: kick %.2f° (at most %.2f°; formula %.2f°, at most %.2f°), torque %.2f° (formula %.2f°), aside %.2f°, about the mast %.2f° [hub %.0f Nm/rad, disk follows in %.3f s, air %.0f Nm s/rad]",
                    this.rpm, this.kick, this.most, this.expected, this.mostExpected, this.torque, this.torqueExpected, this.aside, this.yaw, this.stiffness, this.diskTime, this.damping);
        }
    }

    /**
     * Two rotors turning against each other: what would turn the craft aside cancels, the hold of both adds up.
     */
    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 1500)
    public static void coaxialRotorsHoldTheCraftHarderTheFasterTheyTurn(final GameTestHelper helper) {
        measure(helper, false, 100.0, legs -> steadier(helper, legs, 0.5));
    }

    /**
     * One rotor, the craft kept from turning about the mast as by a tail rotor.
     */
    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 1500)
    public static void oneRotorHoldsTheCraftHarderTheFasterItTurns(final GameTestHelper helper) {
        measure(helper, true, 50.0, legs -> steadier(helper, legs, 1.5));
    }

    /**
     * @param aside how far the craft may lean aside [deg]: one rotor is a spinning body on the craft, two cancel
     */
    private static void steadier(final GameTestHelper helper, final List<Leg> legs, final double aside) {
        for (int i = 0; i < legs.size(); i++) {
            final Leg leg = legs.get(i);
            // (The kick sweeps the upper rotor sideways at 4.6 m/s and the lower one hardly at all. At 32 RPM that is about
            // as fast as the blades go, and the torques of the two differ until the craft is at rest again.)
            helper.assertTrue(leg.aside < aside && leg.yaw < (leg.rpm < 100 ? 1.0 : 0.3), "the craft should not be turned aside, " + leg);
            if (leg.rpm == 0) {
                continue;
            }
            helper.assertTrue(Math.abs(leg.kick - leg.expected) < 0.15 * leg.expected + 0.2, "a kick should do what the formulas say, " + leg);
            helper.assertTrue(Math.abs(leg.torque - leg.torqueExpected) < 0.15 * leg.torqueExpected + 0.2, "a torque should do what the formulas say, " + leg);
            helper.assertTrue(Math.abs(leg.most - leg.mostExpected) < 0.15 * leg.mostExpected + 0.2, "it should not swing further than the formulas say, " + leg);
            final Leg slower = legs.get(i - 1);
            // (with stopped rotors the craft still tumbles from the kick when the torque sets in)
            helper.assertTrue(leg.kick < slower.kick && (slower.rpm == 0 || leg.torque < slower.torque), "a faster rotor should hold the craft better, " + legs);
        }
        final Leg slowest = legs.get(1);
        final Leg fastest = legs.get(4);
        helper.assertTrue(fastest.kick < 0.7 * slowest.kick && fastest.torque < 0.7 * slowest.torque, "at top speed much better, " + legs);
    }

    private static void measure(final GameTestHelper helper, final boolean single, final double torque, final java.util.function.Consumer<List<Leg>> check) {
        final ServerLevel level = helper.getLevel();
        final BlockPos turntablePos = new BlockPos(4, 1, 4);
        final SwivelBearingBlockEntity turntable = LinkageGameTests.buildCoaxialCraft(helper, !single, false, false, false, null, false, single);
        turntable.getBehaviour(ScrollValueBehaviour.TYPE).setValue(0);
        turntable.assembleNextTick = true;
        // (with the rotors stopped at last: nothing holds the craft then, it would still tumble when the next leg begins)
        final int[] speeds = {32, 64, 128, 256, 0};
        final ServerSubLevel[] craft = new ServerSubLevel[1];
        final List<RotorMountBlockEntity> mounts = new ArrayList<>();
        final CreativeMotorBlockEntity[] motor = new CreativeMotorBlockEntity[1];
        final FreeFall.Held[] held = new FreeFall.Held[1];
        final List<Leg> legs = new ArrayList<>();
        final int[] clock = {-1};
        final Quaterniond from = new Quaterniond();
        helper.onEachTick(() -> {
            if (clock[0] < 0) {
                return;
            }
            final int index = clock[0] / LEG;
            final int t = clock[0]++ % LEG;
            if (index >= speeds.length) {
                clock[0] = -1;
                FreeFall.release(craft[0]);
                legs.sort(java.util.Comparator.comparingInt(leg -> leg.rpm));
                AeroSwashplate.LOGGER.info("[gametest] gyroscope, {}: {}", single ? "one rotor" : "coaxial", legs.stream().map(Leg::toString).collect(java.util.stream.Collectors.joining(" | ")));
                check.accept(legs);
                helper.succeed();
                return;
            }
            // to and fro, so that the craft stays about upright
            final double way = index % 2 == 0 ? 1.0 : -1.0;
            if (t == 0) {
                legs.add(new Leg(speeds[index]));
                motor[0].getBehaviour(ScrollValueBehaviour.TYPE).setValue(speeds[index]);
            }
            final Leg leg = legs.get(index);
            // the turn since the start of the push, in the frame the craft had then [deg]
            final Quaterniond turned = new Quaterniond(from).conjugate().mul(craft[0].logicalPose().orientation());
            final Vector3d turn = new Vector3d(turned.x, turned.y, turned.z).mul(2.0 * Math.signum(turned.w));
            turn.set(Math.toDegrees(turn.x), Math.toDegrees(turn.y), Math.toDegrees(turn.z));
            if (t > SPIN_UP) {
                leg.aside = Math.max(leg.aside, Math.abs(turn.z));
                leg.yaw = Math.max(leg.yaw, Math.abs(turn.y));
            }
            if (t > SPIN_UP && t <= KICK_END) {
                leg.kick = turn.x * way;
                leg.most = Math.max(leg.most, leg.kick);
            } else if (t > KICK_END && t <= TORQUE_END) {
                leg.torque = -turn.x * way;
            }
            if (t == SPIN_UP || t == KICK_END) {
                from.set(craft[0].logicalPose().orientation());
            }
            if (t == SPIN_UP) {
                held[0].kick(craft[0], new Vector3d(way, 0.0, 0.0));
                expect(leg, craft[0], mounts, torque);
            } else if (t == KICK_END) {
                held[0].torque.set(-way * torque, 0.0, 0.0);
            } else if (t == TORQUE_END) {
                held[0].torque.zero();
            }
        });
        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    craft[0] = (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(turntable.getSubLevelID());
                    for (final PlotChunkHolder holder : craft[0].getPlot().getLoadedChunks()) {
                        for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                            if (blockEntity instanceof final RotorMountBlockEntity mount) {
                                mounts.add(mount);
                            } else if (blockEntity instanceof final CreativeMotorBlockEntity found) {
                                motor[0] = found;
                            }
                        }
                    }
                    // the rotors come together only when they turn
                    motor[0].getBehaviour(ScrollValueBehaviour.TYPE).setValue(32);
                })
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(mounts.size() == (single ? 1 : 2) && mounts.stream().allMatch(m -> m.isAssembled() && m.getHub() != null), "the rotors should be assembled");
                    final var handle = ((SwivelBearingBlockEntityAccessor) turntable).aeroswashplate$getHandle();
                    if (handle != null) {
                        handle.remove();
                    }
                    helper.setBlock(turntablePos, Blocks.AIR);
                    // clear of the walls and of other tests
                    AngleHoldGameTests.lift(level, craft[0], mounts, 45.0);
                })
                .thenExecuteAfter(1, () -> {
                    held[0] = FreeFall.hold(craft[0], mounts);
                    held[0].tail = single;
                    clock[0] = 0;
                });
    }

    /**
     * What the formulas of the rotor disk ({@link RotorDisk}) say about the kick and the torque, for the rotors as they
     * are now.
     */
    private static void expect(final Leg leg, final ServerSubLevel craft, final List<RotorMountBlockEntity> mounts, final double torque) {
        final SwivelPropellerBearingBlockEntity.ControlSample sample = new SwivelPropellerBearingBlockEntity.ControlSample();
        double inertia = craft.getMassTracker().getInertiaTensor().m00();
        for (final RotorMountBlockEntity mount : mounts) {
            if (mount.sampleControl(sample)) {
                leg.stiffness += sample.hubStiffness;
                leg.damping += sample.turnDamping;
                leg.diskTime = Math.max(leg.diskTime, sample.diskTime);
            }
            // the hub turns with the craft
            final ServerSubLevel rotor = (ServerSubLevel) SubLevelContainer.getContainer(craft.getLevel()).getSubLevel(mount.getSubLevelID());
            final double arm = rotor.logicalPose().position().distance(craft.logicalPose().position());
            inertia += rotor.getMassTracker().getMass() * arm * arm + rotor.getMassTracker().getInertiaTensor().m00();
        }
        final double[] kicked = given(leg, inertia, 1.0, 0.0);
        leg.expected = kicked[0];
        leg.mostExpected = kicked[1];
        leg.torqueExpected = given(leg, inertia, 0.0, torque)[0];
    }

    /**
     * @return how far the craft gives way: at the end and at most [deg]
     */
    private static double[] given(final Leg leg, final double inertia, final double kick, final double torque) {
        final double dt = 0.025;
        double angle = 0.0;
        double rate = kick;
        double disk = 0.0;
        double most = 0.0;
        for (int i = 0; i < 80; i++) {
            final double keep = leg.diskTime > 0.0 ? Math.exp(-dt / leg.diskTime) : 0.0;
            disk = disk * keep + angle * (1.0 - keep);
            rate += dt * (torque - leg.stiffness * (angle - disk) - leg.damping * rate) / inertia;
            angle += dt * rate;
            most = Math.max(most, angle);
        }
        return new double[]{Math.toDegrees(angle), Math.toDegrees(most)};
    }
}
