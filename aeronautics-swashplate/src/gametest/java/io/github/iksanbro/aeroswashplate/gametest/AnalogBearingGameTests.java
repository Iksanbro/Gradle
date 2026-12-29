package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.content.redstone.analogLever.AnalogLeverBlockEntity;
import com.simibubi.create.content.redstone.link.LinkBehaviour;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlock;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlock;
import io.github.iksanbro.aeroswashplate.foundation.QuarterTurns;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The compact analog bearing: turned by the difference of the signals on two opposite faces, towards the stronger one.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AnalogBearingGameTests {
    private static final String EMPTY = "empty";
    private static final String TALL = "tall";
    private static final String FIELD = "field";

    private AnalogBearingGameTests() {
    }

    /**
     * A bearing with two sails on it: one in front of it and one beside that, towards the rest mark, which shows how it is
     * turned. Its signals come from analog levers on its faces.
     */
    static final class Rig {
        final GameTestHelper helper;
        final BlockPos pos;
        final Direction facing;
        final Direction mark;

        Rig(final GameTestHelper helper, final BlockPos pos, final Direction facing, final Direction mark) {
            this.helper = helper;
            this.pos = pos;
            this.facing = facing;
            this.mark = mark;
            helper.setBlock(pos, AnalogBearingBlock.withMark(AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState(), facing, mark));
            final BlockState sail = LinkageGameTests.sail().setValue(RotatedPillarBlock.AXIS, facing.getAxis());
            helper.setBlock(pos.relative(facing), sail);
            helper.setBlock(pos.relative(facing).relative(mark), sail);
        }

        AnalogBearingBlockEntity bearing() {
            return this.helper.getBlockEntity(this.pos);
        }

        /**
         * One of the two faces that take a signal: the one to the right of the mark, seen from the front
         */
        Direction side() {
            return QuarterTurns.next(this.mark, this.facing);
        }

        void signal(final Direction side, final int signal) {
            lever(this.helper, this.pos.relative(side), side, signal);
        }

        /**
         * @param positive signal on the face that turns it by a positive angle
         * @param negative signal on the face opposite
         */
        void signals(final int positive, final int negative) {
            this.signal(this.bearing().inputSide(0), positive);
            this.signal(this.bearing().inputSide(1), negative);
        }

        /**
         * @return the direction from the sail in front of the bearing to the one beside it, as they stand in the world
         */
        Vec3 arm() {
            final AnalogBearingBlockEntity bearing = this.bearing();
            final ServerSubLevel load = load(this.helper, bearing);
            if (load == null) {
                return Vec3.ZERO;
            }
            // (its blocks are as they were built)
            return load.logicalPose().transformNormal(new Vec3(this.mark.getStepX(), this.mark.getStepY(), this.mark.getStepZ()));
        }
    }

    static ServerSubLevel load(final GameTestHelper helper, final AnalogBearingBlockEntity bearing) {
        return bearing.getSubLevelID() == null ? null
                : (ServerSubLevel) SubLevelContainer.getContainer(helper.getLevel()).getSubLevel(bearing.getSubLevelID());
    }

    /**
     * An analog lever at {@code pos} on the block it stands out from towards {@code side}
     */
    static void lever(final GameTestHelper helper, final BlockPos pos, final Direction side, final int signal) {
        lever(helper.getLevel(), helper.absolutePos(pos), side, signal);
    }

    /**
     * @param pos in the world, or in the plot of a craft
     */
    static void lever(final ServerLevel level, final BlockPos pos, final Direction side, final int signal) {
        BlockState state = AllBlocks.ANALOG_LEVER.getDefaultState();
        if (side.getAxis() == Direction.Axis.Y) {
            state = state.setValue(LeverBlock.FACE, side == Direction.UP ? AttachFace.FLOOR : AttachFace.CEILING);
        } else {
            state = state.setValue(LeverBlock.FACE, AttachFace.WALL).setValue(LeverBlock.FACING, side);
        }
        if (!level.getBlockState(pos).is(state.getBlock())) {
            level.setBlock(pos, state, 3);
        }
        final AnalogLeverBlockEntity lever = (AnalogLeverBlockEntity) level.getBlockEntity(pos);
        for (int i = 0; i < 15 && lever.getState() != signal; i++) {
            lever.changeState(lever.getState() > signal);
        }
    }

    // ------------------------------------------------------------------------------------------------------------

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void analogTurnsToTheStrongerFaceUp(final GameTestHelper helper) {
        turnsToTheStrongerFace(helper, Direction.UP);
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void analogTurnsToTheStrongerFaceDown(final GameTestHelper helper) {
        turnsToTheStrongerFace(helper, Direction.DOWN);
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void analogTurnsToTheStrongerFaceNorth(final GameTestHelper helper) {
        turnsToTheStrongerFace(helper, Direction.NORTH);
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void analogTurnsToTheStrongerFaceSouth(final GameTestHelper helper) {
        turnsToTheStrongerFace(helper, Direction.SOUTH);
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void analogTurnsToTheStrongerFaceWest(final GameTestHelper helper) {
        turnsToTheStrongerFace(helper, Direction.WEST);
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void analogTurnsToTheStrongerFaceEast(final GameTestHelper helper) {
        turnsToTheStrongerFace(helper, Direction.EAST);
    }

    /**
     * Four bearings facing one way, with their marks on each of the four sides. The angle is measured on the sails.
     */
    private static void turnsToTheStrongerFace(final GameTestHelper helper, final Direction facing) {
        final List<Rig> rigs = new ArrayList<>();
        final BlockPos[] places = {new BlockPos(2, 5, 2), new BlockPos(6, 5, 2), new BlockPos(2, 5, 6), new BlockPos(6, 5, 6)};
        for (final Direction mark : Direction.values()) {
            if (mark.getAxis() != facing.getAxis()) {
                rigs.add(new Rig(helper, places[rigs.size()], facing, mark));
            }
        }
        final int[][] steps = {{15, 0}, {0, 15}, {12, 5}, {5, 12}, {9, 9}, {0, 1}, {0, 0}};
        final var sequence = helper.startSequence().thenIdle(3);
        for (final int[] step : steps) {
            sequence.thenExecute(() -> {
                for (final Rig rig : rigs) {
                    rig.signal(rig.side(), step[0]);
                    rig.signal(rig.side().getOpposite(), step[1]);
                }
            }).thenExecuteAfter(45, () -> {
                final StringBuilder report = new StringBuilder();
                double worst = 0.0;
                for (final Rig rig : rigs) {
                    // 90 degrees at a difference of 15: from the mark towards the stronger face
                    final double wanted = 6.0 * (step[0] - step[1]);
                    final Vec3 arm = rig.arm();
                    final Vec3 side = Vec3.atLowerCornerOf(rig.side().getNormal());
                    final Vec3 mark = Vec3.atLowerCornerOf(rig.mark.getNormal());
                    final double angle = Math.toDegrees(Math.atan2(arm.dot(side), arm.dot(mark)));
                    worst = Math.max(worst, Math.abs(angle - wanted));
                    report.append(String.format(Locale.ROOT, " %s:%.2f(%.2f)", rig.mark.getName(), angle, rig.bearing().standingAngle()));
                    helper.assertTrue(rig.bearing().isAssembled(), "the signal should assemble the bearing, " + facing + " " + rig.mark);
                }
                AeroSwashplate.LOGGER.info("[gametest] analog {} {}/{}:{}", facing, step[0], step[1], report);
                helper.assertTrue(worst < 1.0, "the arm should stand at the difference, " + facing + " " + step[0] + "/" + step[1] + ":" + report);
            });
        }
        sequence.thenSucceed();
    }

    // ------------------------------------------------------------------------------------------------------------
    // loads

    /**
     * What a bearing does over some ticks: where the marks stand against where they should
     */
    private static final class Track {
        final List<Double> angles = new ArrayList<>();
        final List<Double> aims = new ArrayList<>();

        void add(final AnalogBearingBlockEntity bearing) {
            double angle = bearing.standingAngle();
            if (!this.angles.isEmpty()) {
                // past 180 degrees without a jump
                final double last = this.angles.get(this.angles.size() - 1);
                angle = last + Mth.wrapDegrees(angle - last);
            }
            this.angles.add(angle);
            this.aims.add(bearing.getAngle());
        }

        double end() {
            return this.angles.get(this.angles.size() - 1);
        }

        double highest() {
            return this.angles.stream().mapToDouble(a -> a).max().orElse(Double.NaN);
        }

        double lowest() {
            return this.angles.stream().mapToDouble(a -> a).min().orElse(Double.NaN);
        }

        /**
         * @return the largest change of the speed from one tick to the next [deg per tick]
         */
        double roughest() {
            double most = 0.0;
            for (int i = 2; i < this.angles.size(); i++) {
                most = Math.max(most, Math.abs(this.angles.get(i) - 2.0 * this.angles.get(i - 1) + this.angles.get(i - 2)));
            }
            return most;
        }

        double furthestBehind() {
            double most = 0.0;
            for (int i = 0; i < this.angles.size(); i++) {
                most = Math.max(most, Math.abs(this.angles.get(i) - this.aims.get(i)));
            }
            return most;
        }

        String series(final int from, final int to) {
            final StringBuilder text = new StringBuilder();
            for (int i = from; i < Math.min(to, this.angles.size()); i++) {
                text.append(String.format(Locale.ROOT, " %.1f/%.1f", this.angles.get(i), this.aims.get(i)));
            }
            return text.toString();
        }
    }

    /**
     * An arm of iron on a bearing with a level axis: its whole weight pulls on the bearing, which neither gives way nor
     * swings past the angle, and starts and stops without a jerk.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void analogHoldsAHeavyArm(final GameTestHelper helper) {
        final BlockPos pos = new BlockPos(4, 5, 4);
        final Rig rig = new Rig(helper, pos, Direction.NORTH, Direction.UP);
        for (int i = 0; i < 4; i++) {
            helper.setBlock(pos.north().relative(Direction.UP, i), Blocks.IRON_BLOCK);
        }
        LinkageGameTests.glue(helper, pos.north(), pos.north().above(3));
        final Track track = new Track();
        final var sequence = helper.startSequence().thenIdle(3);
        final int[][] steps = {{15, 0}, {0, 15}, {0, 0}, {3, 0}, {3, 1}, {15, 15}};
        final double[] from = new double[1];
        for (final int[] step : steps) {
            sequence.thenExecute(() -> {
                track.angles.clear();
                track.aims.clear();
                rig.signals(step[0], step[1]);
            }).thenExecuteFor(50, () -> {
                if (rig.bearing().isAssembled()) {
                    track.add(rig.bearing());
                }
            }).thenExecute(() -> {
                final double wanted = 6.0 * (step[0] - step[1]);
                final String info = String.format(Locale.ROOT, "%d/%d: end %.2f range %.2f..%.2f roughest %.2f behind %.2f |%s",
                        step[0], step[1], track.end(), track.lowest(), track.highest(), track.roughest(), track.furthestBehind(), track.series(0, 30));
                AeroSwashplate.LOGGER.info("[gametest] analog heavy {}", info);
                helper.assertTrue(Math.abs(track.end() - wanted) < 0.3, "the arm should stand at the difference, " + info);
                helper.assertTrue(track.lowest() > Math.min(from[0], wanted) - 0.5 && track.highest() < Math.max(from[0], wanted) + 0.5,
                        "it should not swing past the angle, " + info);
                // up to the full speed of 9 degrees per tick in 5 ticks, and down again in as many (it is measured before the
                // physics of the tick moves it: a tick and a half behind)
                helper.assertTrue(track.roughest() < 2.5 && track.furthestBehind() < 13.5, "it should move evenly, " + info);
                from[0] = wanted;
            });
        }
        sequence.thenSucceed();
    }

    /**
     * A shaft goes straight through the bearing and on into what stands on it, at every angle and while it turns.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void analogPassesTheShaftThrough(final GameTestHelper helper) {
        final int rpm = 64;
        final List<Rig> rigs = new ArrayList<>();
        final BlockPos[] places = {new BlockPos(2, 4, 4), new BlockPos(6, 4, 4)};
        final Direction[] facings = {Direction.UP, Direction.NORTH};
        for (int i = 0; i < 2; i++) {
            final Direction facing = facings[i];
            final Rig rig = new Rig(helper, places[i], facing, facing == Direction.UP ? Direction.NORTH : Direction.UP);
            // instead of the sails: a shaft, and a cogwheel on it
            helper.setBlock(rig.pos.relative(facing).relative(rig.mark), Blocks.AIR);
            helper.setBlock(rig.pos.relative(facing), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarBlock.AXIS, facing.getAxis()));
            helper.setBlock(rig.pos.relative(facing, 2), AllBlocks.COGWHEEL.getDefaultState().setValue(RotatedPillarBlock.AXIS, facing.getAxis()));
            LinkageGameTests.glue(helper, rig.pos.relative(facing), rig.pos.relative(facing, 2));
            helper.setBlock(rig.pos.relative(facing.getOpposite()), AllBlocks.CREATIVE_MOTOR.getDefaultState()
                    .setValue(DirectionalKineticBlock.FACING, facing));
            final com.simibubi.create.foundation.blockEntity.SmartBlockEntity motor = helper.getBlockEntity(rig.pos.relative(facing.getOpposite()));
            motor.getBehaviour(com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour.TYPE).setValue(rpm);
            rigs.add(rig);
        }
        final Runnable shaftsTurn = () -> {
            for (final Rig rig : rigs) {
                final ServerSubLevel load = load(helper, rig.bearing());
                int turning = 0;
                float speed = 0.0f;
                for (final BlockPos pos : load != null ? DupeGameTests.blocksOf(helper.getLevel(), load) : List.<BlockPos>of()) {
                    if (helper.getLevel().getBlockEntity(pos) instanceof final KineticBlockEntity part
                            && (AllBlocks.SHAFT.has(part.getBlockState()) || AllBlocks.COGWHEEL.has(part.getBlockState()))) {
                        speed = part.getSpeed();
                        turning += Math.abs(speed) == rpm ? 1 : 0;
                    }
                }
                helper.assertTrue(turning == 2, "the shaft on the bearing facing " + rig.facing + " should turn, " + turning + " of 2 parts do, at " + speed);
            }
        };
        final var sequence = helper.startSequence().thenIdle(5).thenExecute(() -> {
            for (final Rig rig : rigs) {
                helper.assertTrue(!rig.bearing().isAssembled(), "a turning shaft alone should not assemble it");
                rig.signals(15, 0);
            }
        }).thenIdle(12);
        sequence.thenExecuteFor(40, shaftsTurn).thenExecute(() -> {
            for (final Rig rig : rigs) {
                helper.assertTrue(Math.abs(rig.bearing().standingAngle() - 90.0) < 0.5, "the shaft should not turn the bearing, " + rig.bearing().standingAngle());
                rig.signals(0, 0);
            }
        }).thenExecuteFor(40, shaftsTurn).thenExecute(() -> {
            for (final Rig rig : rigs) {
                helper.assertTrue(Math.abs(rig.bearing().standingAngle()) < 0.5, "and back, " + rig.bearing().standingAngle());
            }
        }).thenSucceed();
    }

    /**
     * Each of the two faces has a frequency of its own, for Create's redstone links. With a lever on it as well the stronger
     * signal counts.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void analogHearsItsFrequencies(final GameTestHelper helper) {
        final Rig rig = new Rig(helper, new BlockPos(4, 3, 2), Direction.UP, Direction.NORTH);
        final ItemStack[] marks = {new ItemStack(Items.ECHO_SHARD),
                new ItemStack(Items.RABBIT_FOOT)};
        final BlockPos[] senders = {new BlockPos(2, 3, 6), new BlockPos(6, 3, 6)};
        for (final BlockPos sender : senders) {
            helper.setBlock(sender.below(), Blocks.STONE);
            helper.setBlock(sender, AllBlocks.REDSTONE_LINK.getDefaultState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
        }
        final var sequence = helper.startSequence().thenExecuteAfter(3, () -> {
            for (int port = 0; port < 2; port++) {
                final com.simibubi.create.foundation.blockEntity.SmartBlockEntity sender = helper.getBlockEntity(senders[port]);
                sender.getBehaviour(LinkBehaviour.TYPE).setFrequency(true, marks[port]);
                rig.bearing().getLink(port).setFrequency(true, marks[port]);
            }
        });
        // by the link and by a lever, for the one face and for the other
        final int[][] steps = {{15, 0, 0, 0}, {4, 0, 14, 0}, {4, 9, 14, 3}, {0, 2, 0, 7}, {0, 0, 0, 0}};
        for (final int[] step : steps) {
            sequence.thenExecute(() -> {
                for (int port = 0; port < 2; port++) {
                    helper.setBlock(senders[port].east(), Blocks.STONE);
                    lever(helper, senders[port].east().above(), Direction.UP, step[2 * port]);
                    rig.signal(rig.bearing().inputSide(port), step[2 * port + 1]);
                }
            }).thenExecuteAfter(45, () -> {
                final int one = Math.max(step[0], step[1]);
                final int other = Math.max(step[2], step[3]);
                final String info = String.format(Locale.ROOT, "%d/%d, by link %d and %d: signals %d/%d, angle %.2f", step[1], step[3], step[0], step[2],
                        rig.bearing().getSignal(0), rig.bearing().getSignal(1), rig.bearing().standingAngle());
                AeroSwashplate.LOGGER.info("[gametest] analog frequencies {}", info);
                helper.assertTrue(rig.bearing().getSignal(0) == one && rig.bearing().getSignal(1) == other, "the stronger signal should count, " + info);
                helper.assertTrue(Math.abs(rig.bearing().standingAngle() - 6.0 * (one - other)) < 0.5, "it should turn by the difference, " + info);
            });
        }
        sequence.thenSucceed();
    }

    // ------------------------------------------------------------------------------------------------------------
    // a rotor that tilts

    /**
     * A rotor at full speed, with its motor and its rings, stands on a bearing with a level axis and is tilted by 90 degrees
     * to either side: thrust up, thrust to the side. The bearing holds against the gyroscope and the thrust, the rotor
     * keeps its speed and its blades.
     */
    @GameTest(template = TALL, timeoutTicks = 700, batch = "analog_rotor")
    public static void analogTiltsARunningRotor(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final BlockPos pos = new BlockPos(4, 10, 3);
        final Rig rig = new Rig(helper, pos, Direction.SOUTH, Direction.UP);
        final BlockPos motor = pos.south();
        LinkageGameTests.addMotor(helper, motor, 0);
        final BlockPos mountPos = HighSpeedGameTests.buildRotor(helper, level, helper.absolutePos(motor.above()));
        // the redstone of the thrust ring away from the bearing
        final BlockPos ring = mountPos.below();
        level.setBlock(ring.north(), Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(ring, InputRingBlock.withPlusSide(level.getBlockState(ring), Direction.SOUTH), 3);
        level.setBlock(ring.south(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        HardStressGameTests.glue(level, helper.absolutePos(motor), mountPos);
        HardStressGameTests.glue(level, ring, ring.south());
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            HardStressGameTests.glue(level, mountPos, mountPos.relative(side, HighSpeedGameTests.BLADE_LENGTH));
            HardStressGameTests.glue(level, mountPos.relative(side, 2), mountPos.relative(side, 2).relative(side.getCounterClockWise()));
        }
        final RotorMountBlockEntity[] mount = new RotorMountBlockEntity[1];
        final Track track = new Track();
        final HardStressGameTests.Result blades = new HardStressGameTests.Result();
        final var sequence = helper.startSequence().thenExecuteAfter(3, () -> rig.signals(1, 0))
                .thenWaitUntil(() -> {
                    final ServerSubLevel load = load(helper, rig.bearing());
                    helper.assertTrue(load != null, "the bearing should assemble");
                    for (final BlockPos block : DupeGameTests.blocksOf(level, load)) {
                        if (level.getBlockEntity(block) instanceof final RotorMountBlockEntity found) {
                            mount[0] = found;
                        } else if (level.getBlockEntity(block) instanceof final CreativeMotorBlockEntity found) {
                            found.getBehaviour(com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour.TYPE).setValue(256);
                        }
                    }
                    helper.assertTrue(mount[0] != null, "the rotor should be on it");
                })
                .thenIdle(80);
        final int[][] steps = {{0, 0}, {15, 0}, {0, 15}, {5, 0}, {0, 0}};
        for (final int[] step : steps) {
            sequence.thenExecute(() -> {
                track.angles.clear();
                track.aims.clear();
                rig.signals(step[0], step[1]);
            }).thenExecuteFor(70, () -> {
                track.add(rig.bearing());
                HardStressGameTests.measureBlades(level, List.of(mount[0]), blades);
            }).thenExecute(() -> {
                final double wanted = 6.0 * (step[0] - step[1]);
                final String info = String.format(Locale.ROOT, "%d/%d: end %.2f range %.2f..%.2f roughest %.2f behind %.2f; rotor %.1f rpm, thrust %.0f; blades: pitch error %.2f°, gap %.3f, off the bearing %.2f° |%s",
                        step[0], step[1], track.end(), track.lowest(), track.highest(), track.roughest(), track.furthestBehind(),
                        mount[0].getRotorRpm(), mount[0].getRotorThrust(), blades.pitchError, blades.gap, blades.offAxis, track.series(0, 24));
                AeroSwashplate.LOGGER.info("[gametest] analog rotor {}", info);
                helper.assertTrue(mount[0].getHub() != null && mount[0].getHub().getHinges().size() == 4, "the rotor should have its four blades");
                helper.assertTrue(Math.abs(track.end() - wanted) < 0.5 && track.furthestBehind() < 13.5, "the bearing should hold the rotor, " + info);
                helper.assertTrue(Math.abs(mount[0].getRotorRpm() - 256.0) < 20.0 && mount[0].getRotorThrust() > 100.0, "the rotor should keep running, " + info);
                helper.assertTrue(blades.gap < 0.1 && blades.offAxis < 3.0 && blades.pitchError < 15.0, "the blades should stay in place, " + info);
            });
        }
        sequence.thenSucceed();
    }

    // ------------------------------------------------------------------------------------------------------------
    // crafts

    /**
     * A craft with a bearing on it and analog levers on the faces of the bearing, held in the air by its center of mass,
     * but free to turn every way
     */
    static final class Craft {
        final ServerLevel level;
        final ServerSubLevel body;
        final AnalogBearingBlockEntity bearing;
        final Direction facing;
        final Direction mark;

        /**
         * @param arm how many blocks of iron are on the bearing, from the one in front of it towards the mark
         */
        Craft(final GameTestHelper helper, final BlockPos at, final Direction facing, final Direction mark, final int arm) {
            this.level = helper.getLevel();
            this.facing = facing;
            this.mark = mark;
            final Direction side = QuarterTurns.next(mark, facing);
            final BlockPos pos = helper.absolutePos(at);
            final List<BlockPos> blocks = new ArrayList<>();
            // the hull behind the bearing: 3 x 3 x 2
            for (int a = -1; a <= 1; a++) {
                for (int b = -1; b <= 1; b++) {
                    for (int depth = 1; depth <= 2; depth++) {
                        final BlockPos hull = pos.relative(facing, -depth).relative(mark, a).relative(side, b);
                        this.level.setBlock(hull, Blocks.OAK_PLANKS.defaultBlockState(), 3);
                        blocks.add(hull);
                    }
                }
            }
            this.level.setBlock(pos, AnalogBearingBlock.withMark(AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState(), facing, mark), 3);
            blocks.add(pos);
            for (int i = 0; i < arm; i++) {
                final BlockPos load = pos.relative(facing).relative(mark, i);
                this.level.setBlock(load, Blocks.IRON_BLOCK.defaultBlockState(), 3);
                blocks.add(load);
            }
            for (final Direction input : new Direction[]{side, side.getOpposite()}) {
                lever(this.level, pos.relative(input), input, 0);
                blocks.add(pos.relative(input));
            }
            this.body = SubLevelAssemblyHelper.assembleBlocks(this.level, pos, blocks, BoundingBox3i.from(blocks));
            AnalogBearingBlockEntity found = null;
            for (final BlockPos block : DupeGameTests.blocksOf(this.level, this.body)) {
                if (this.level.getBlockEntity(block) instanceof final AnalogBearingBlockEntity analog) {
                    found = analog;
                }
            }
            this.bearing = found;
            FreeFall.holdWith(this.body, List.of());
            if (arm > 1) {
                final BlockPos front = found.getBlockPos().relative(facing);
                LinkageGameTests.glueBlocks(this.level, front, front.relative(mark, arm - 1));
            }
        }

        void signals(final int positive, final int negative) {
            for (int port = 0; port < 2; port++) {
                final Direction side = this.bearing.inputSide(port);
                lever(this.level, this.bearing.getBlockPos().relative(side), side, port == 0 ? positive : negative);
            }
        }

        ServerSubLevel load() {
            return this.bearing.getSubLevelID() == null ? null
                    : (ServerSubLevel) SubLevelContainer.getContainer(this.level).getSubLevel(this.bearing.getSubLevelID());
        }

        static double rate(final ServerSubLevel subLevel) {
            return RigidBodyHandle.of(subLevel).getAngularVelocity(new Vector3d()).length();
        }

        /**
         * @return how far the hull is turned from how it was built, about any axis [deg]
         */
        double turned() {
            final var q = this.body.logicalPose().orientation();
            return Math.toDegrees(2.0 * Math.acos(Math.min(1.0, Math.abs(q.w()))));
        }

        void end() {
            FreeFall.release(this.body);
        }
    }

    /**
     * On a craft that nothing holds the joint turns both: what is on the bearing one way, the craft the other. Once the
     * bearing is where it should be, both stand still.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void analogCraftUp(final GameTestHelper helper) {
        craftTurns(helper, Direction.UP, Direction.NORTH);
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void analogCraftEast(final GameTestHelper helper) {
        craftTurns(helper, Direction.EAST, Direction.UP);
    }

    private static void craftTurns(final GameTestHelper helper, final Direction facing, final Direction mark) {
        final Craft[] craft = new Craft[1];
        final Track track = new Track();
        final double[] fastest = new double[1];
        final Momentum[] books = new Momentum[1];
        final var sequence = helper.startSequence()
                .thenExecuteAfter(2, () -> craft[0] = new Craft(helper, new BlockPos(4, 5, 4), facing, mark, 3))
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(!craft[0].bearing.isAssembled(), "without a signal it should not assemble by itself");
                    craft[0].signals(15, 0);
                })
                .thenWaitUntil(() -> helper.assertTrue(craft[0].bearing.isAssembled() && craft[0].load() != null, "it should assemble"))
                .thenExecute(() -> {
                    FreeFall.holdWith(craft[0].body, List.of(craft[0].load()));
                    books[0] = Momentum.watch(List.of(craft[0].body, craft[0].load()));
                });
        final int[][] steps = {{15, 0}, {0, 15}, {7, 7}, {4, 9}};
        for (final int[] step : steps) {
            sequence.thenExecute(() -> {
                track.angles.clear();
                track.aims.clear();
                fastest[0] = 0.0;
                craft[0].signals(step[0], step[1]);
            }).thenExecuteFor(50, () -> {
                track.add(craft[0].bearing);
                fastest[0] = Math.max(fastest[0], Craft.rate(craft[0].body));
            }).thenExecute(() -> {
                final double wanted = 6.0 * (step[0] - step[1]);
                final Vector3d now = craft[0].body.logicalPose().transformNormalInverse(
                        RigidBodyHandle.of(craft[0].body).getAngularVelocity(new Vector3d()));
                AeroSwashplate.LOGGER.info(String.format(Locale.ROOT, "[gametest] analog momentum %s %d/%d: masses %.1f %.1f, rate %.4f %.4f %.4f, out of nowhere %.4f %.4f %.4f",
                        facing, step[0], step[1], craft[0].body.getMassTracker().getMass(), craft[0].load().getMassTracker().getMass(),
                        now.x, now.y, now.z, books[0].ghost.x, books[0].ghost.y, books[0].ghost.z));
                AeroSwashplate.LOGGER.info(String.format(Locale.ROOT,
                        "[gametest] analog craft %s %d/%d: end %.2f range %.2f..%.2f roughest %.2f behind %.2f, hull turned %.1f, hull rate at most %.2f now %.4f, load rate now %.4f |%s",
                        facing, step[0], step[1], track.end(), track.lowest(), track.highest(), track.roughest(), track.furthestBehind(),
                        craft[0].turned(), fastest[0], Craft.rate(craft[0].body), Craft.rate(craft[0].load()), track.series(0, 26)));
                helper.assertTrue(Math.abs(track.end() - wanted) < 0.5, "the load should stand at the difference, " + track.end() + " for " + wanted);
                helper.assertTrue(Craft.rate(craft[0].body) < 0.002, "the craft should stand still again, " + Craft.rate(craft[0].body));
                helper.assertTrue(books[0].ghost.length() < 0.002, "nothing but the bearing should turn the two, " + books[0].ghost.length());
                if (wanted == 0.0) {
                    helper.assertTrue(craft[0].turned() < 0.5, "with the load back the craft is back, too, " + craft[0].turned());
                }
            });
        }
        sequence.thenExecute(() -> craft[0].end()).thenSucceed();
    }

    /**
     * An arm with two joints on a craft that nothing holds: a bearing on the hull, another one across on what it turns, with
     * iron on it. Both turn at once, and once they are where they should be, all three bodies stand still.
     */
    @GameTest(template = TALL, timeoutTicks = 500)
    public static void analogArmWithTwoJoints(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final BlockPos shoulder = helper.absolutePos(new BlockPos(4, 12, 4));
        final BlockPos upper = shoulder.above();
        final BlockPos elbow = upper.north();
        final List<BlockPos> blocks = new ArrayList<>();
        for (final BlockPos hull : BlockPos.betweenClosed(shoulder.offset(-1, -2, -1), shoulder.offset(1, -1, 1))) {
            level.setBlock(hull, Blocks.OAK_PLANKS.defaultBlockState(), 3);
            blocks.add(hull.immutable());
        }
        final BlockState bearing = AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState();
        level.setBlock(shoulder, AnalogBearingBlock.withMark(bearing, Direction.UP, Direction.NORTH), 3);
        level.setBlock(upper, Blocks.OAK_PLANKS.defaultBlockState(), 3);
        level.setBlock(elbow, AnalogBearingBlock.withMark(bearing, Direction.NORTH, Direction.UP), 3);
        for (int i = 0; i < 3; i++) {
            level.setBlock(elbow.north().above(i), Blocks.IRON_BLOCK.defaultBlockState(), 3);
        }
        LinkageGameTests.glueBlocks(level, elbow.north(), elbow.north().above(2));
        blocks.addAll(List.of(shoulder, upper, elbow));
        for (final BlockPos joint : new BlockPos[]{shoulder, elbow}) {
            for (int port = 0; port < 2; port++) {
                final Direction side = ((AnalogBearingBlockEntity) level.getBlockEntity(joint)).inputSide(port);
                lever(level, joint.relative(side), side, 0);
                blocks.add(joint.relative(side));
            }
        }
        final ServerSubLevel[] parts = new ServerSubLevel[3];
        final AnalogBearingBlockEntity[] joints = new AnalogBearingBlockEntity[2];
        final Momentum[] books = new Momentum[1];
        final double[] fastest = new double[1];
        final var sequence = helper.startSequence()
                // the elbow first: it is assembled when it is moved into the craft, and once more when the shoulder starts to turn
                .thenExecuteAfter(2, () -> lever(level, elbow.relative(((AnalogBearingBlockEntity) level.getBlockEntity(elbow)).inputSide(0)),
                        ((AnalogBearingBlockEntity) level.getBlockEntity(elbow)).inputSide(0), 5))
                .thenExecuteAfter(40, () -> {
                    final AnalogBearingBlockEntity first = (AnalogBearingBlockEntity) level.getBlockEntity(elbow);
                    helper.assertTrue(first.isAssembled() && Math.abs(first.standingAngle() - 30.0) < 0.5, "the elbow should be bent, " + first.standingAngle());
                    parts[2] = load(helper, first);
                    parts[0] = SubLevelAssemblyHelper.assembleBlocks(level, shoulder, blocks, BoundingBox3i.from(blocks));
                    for (final BlockPos pos : DupeGameTests.blocksOf(level, parts[0])) {
                        if (level.getBlockEntity(pos) instanceof final AnalogBearingBlockEntity found) {
                            joints[found.getBlockState().getValue(AnalogBearingBlock.FACING) == Direction.UP ? 0 : 1] = found;
                        }
                    }
                    FreeFall.holdWith(parts[0], List.of(parts[2]));
                    LinkageGameTests.glueBlocks(level, joints[1].getBlockPos(), joints[1].getBlockPos().south());
                    signals(level, joints[0], 1, 0);
                })
                .thenWaitUntil(() -> helper.assertTrue(joints[0].isAssembled() && load(helper, joints[0]) != null, "the shoulder should turn"))
                .thenExecute(() -> {
                    // (at once: the weight of a part the stand does not know about would set the craft turning)
                    parts[1] = load(helper, joints[0]);
                    FreeFall.holdWith(parts[0], List.of(parts[1], parts[2]));
                    books[0] = Momentum.watch(List.of(parts));
                })
                .thenExecuteAfter(40, () -> {
                    for (final BlockPos pos : DupeGameTests.blocksOf(level, parts[1])) {
                        if (level.getBlockEntity(pos) instanceof final AnalogBearingBlockEntity found) {
                            joints[1] = found;
                        }
                    }
                    helper.assertTrue(joints[1].isAssembled() && Math.abs(joints[1].standingAngle() - 30.0) < 0.5, "the elbow should have come along, " + joints[1].standingAngle());
                    AeroSwashplate.LOGGER.info(String.format(Locale.ROOT, "[gametest] analog two joints, before: %.4f, %.4f and %.4f rad/s, masses %.1f, %.1f and %.1f",
                            Craft.rate(parts[0]), Craft.rate(parts[1]), Craft.rate(parts[2]),
                            parts[0].getMassTracker().getMass(), parts[1].getMassTracker().getMass(), parts[2].getMassTracker().getMass()));
                });
        final int[][] steps = {{15, 0, 0, 15}, {0, 15, 15, 0}, {6, 0, 0, 3}, {0, 0, 0, 0}};
        for (final int[] step : steps) {
            sequence.thenExecute(() -> {
                fastest[0] = 0.0;
                signals(level, joints[0], step[0], step[1]);
                signals(level, joints[1], step[2], step[3]);
            }).thenExecuteFor(60, () -> fastest[0] = Math.max(fastest[0], Craft.rate(parts[0]))).thenExecute(() -> {
                final double[] angles = {joints[0].standingAngle(), joints[1].standingAngle()};
                final String info = String.format(Locale.ROOT, "%d/%d and %d/%d: %.2f° and %.2f°, hull at most %.2f rad/s, now %.4f, the arms %.4f and %.4f, out of nowhere %.4f",
                        step[0], step[1], step[2], step[3], angles[0], angles[1], fastest[0], Craft.rate(parts[0]), Craft.rate(parts[1]), Craft.rate(parts[2]),
                        books[0].ghost.length());
                AeroSwashplate.LOGGER.info("[gametest] analog two joints {}", info);
                helper.assertTrue(Math.abs(angles[0] - 6.0 * (step[0] - step[1])) < 0.5 && Math.abs(angles[1] - 6.0 * (step[2] - step[3])) < 0.5,
                        "both should stand at their differences, " + info);
                helper.assertTrue(Craft.rate(parts[0]) < 0.004 && Craft.rate(parts[1]) < 0.004 && Craft.rate(parts[2]) < 0.004, "all should stand still again, " + info);
            });
        }
        sequence.thenExecute(() -> FreeFall.release(parts[0])).thenSucceed();
    }

    private static void signals(final ServerLevel level, final AnalogBearingBlockEntity bearing, final int positive, final int negative) {
        for (int port = 0; port < 2; port++) {
            final Direction side = bearing.inputSide(port);
            lever(level, bearing.getBlockPos().relative(side), side, port == 0 ? positive : negative);
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // a craft put back into the world

    @GameTest(template = TALL, timeoutTicks = 400)
    public static void analogPutBackStraight(final GameTestHelper helper) {
        putBack(helper, Rotation.NONE, Direction.UP, Direction.NORTH);
    }

    @GameTest(template = TALL, timeoutTicks = 400)
    public static void analogPutBackClockwise(final GameTestHelper helper) {
        putBack(helper, Rotation.CLOCKWISE_90, Direction.UP, Direction.WEST);
    }

    @GameTest(template = TALL, timeoutTicks = 400)
    public static void analogPutBackCounterclockwise(final GameTestHelper helper) {
        putBack(helper, Rotation.COUNTERCLOCKWISE_90, Direction.NORTH, Direction.UP);
    }

    @GameTest(template = TALL, timeoutTicks = 400)
    public static void analogPutBackHalfTurned(final GameTestHelper helper) {
        putBack(helper, Rotation.CLOCKWISE_180, Direction.EAST, Direction.SOUTH);
    }

    /**
     * A craft that turned by a multiple of 90 degrees is put back into the world, as the Physics Assembler does it. What is
     * on the bearing stays where it was, and the bearing still turns it by the same rules.
     */
    private static void putBack(final GameTestHelper helper, final Rotation rotation, final Direction facing, final Direction mark) {
        final ServerLevel level = helper.getLevel();
        final Craft[] craft = new Craft[1];
        final Quaterniond[] before = new Quaterniond[1];
        final ServerSubLevel[] load = new ServerSubLevel[1];
        final BlockPos[] placed = new BlockPos[1];
        final double[] worst = new double[1];
        // (clockwise seen from above is left-handed about the vertical)
        final Quaterniond turn = new Quaterniond().rotateY(Math.toRadians(switch (rotation) {
            case NONE -> 0.0;
            case CLOCKWISE_90 -> -90.0;
            case CLOCKWISE_180 -> 180.0;
            case COUNTERCLOCKWISE_90 -> 90.0;
        }));
        helper.startSequence()
                .thenExecuteAfter(2, () -> craft[0] = new Craft(helper, new BlockPos(4, 12, 4), facing, mark, 3))
                .thenExecuteAfter(5, () -> craft[0].signals(9, 2))
                .thenWaitUntil(() -> helper.assertTrue(craft[0].bearing.isAssembled() && craft[0].load() != null, "it should assemble"))
                .thenExecute(() -> {
                    load[0] = craft[0].load();
                    FreeFall.holdWith(craft[0].body, List.of(load[0]));
                })
                .thenExecuteAfter(50, () -> {
                    final AnalogBearingBlockEntity bearing = craft[0].bearing;
                    helper.assertTrue(Math.abs(bearing.standingAngle() - 42.0) < 0.5, "42 degrees before, " + bearing.standingAngle());
                    craft[0].end();
                    // the craft as it was built but for the turn, the bearing in the middle of a block, the load along
                    final BlockPos goal = helper.absolutePos(new BlockPos(4, 12, 4));
                    final Vector3d middle = new Vector3d(goal.getX() + 0.5, goal.getY() + 0.5, goal.getZ() + 0.5);
                    final BlockPos pos = bearing.getBlockPos();
                    final Vector3d stood = craft[0].body.logicalPose().transformPosition(new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
                    final Quaterniond by = new Quaterniond(turn).mul(new Quaterniond(craft[0].body.logicalPose().orientation()).conjugate());
                    for (final ServerSubLevel part : new ServerSubLevel[]{craft[0].body, load[0]}) {
                        final Vector3d position = by.transform(new Vector3d(part.logicalPose().position()).sub(stood)).add(middle);
                        final Quaterniond orientation = new Quaterniond(by).mul(part.logicalPose().orientation());
                        part.logicalPose().position().set(position);
                        part.logicalPose().orientation().set(orientation);
                        RigidBodyHandle.of(part).teleport(position, orientation);
                    }
                    before[0] = new Quaterniond(load[0].logicalPose().orientation());
                    SimAssemblyHelper.disassembleSubLevel(level, craft[0].body, pos, goal, rotation, false);
                    placed[0] = goal;
                })
                .thenExecuteFor(40, () -> {
                    final Quaterniond now = new Quaterniond(before[0]).conjugate().mul(load[0].logicalPose().orientation());
                    worst[0] = Math.max(worst[0], Math.toDegrees(2.0 * Math.acos(Math.min(1.0, Math.abs(now.w)))));
                })
                .thenExecute(() -> {
                    helper.assertTrue(level.getBlockEntity(placed[0]) instanceof AnalogBearingBlockEntity, "the bearing should be back in the world, "
                            + level.getBlockState(placed[0]));
                    final AnalogBearingBlockEntity bearing = (AnalogBearingBlockEntity) level.getBlockEntity(placed[0]);
                    final BlockState state = bearing.getBlockState();
                    AeroSwashplate.LOGGER.info(String.format(Locale.ROOT, "[gametest] analog put back %s %s/%s -> %s/%s: assembled %s, angle %.2f, the load moved by %.2f at most, signals %d/%d",
                            rotation, facing, mark, state.getValue(AnalogBearingBlock.FACING), AnalogBearingBlock.mark(state), bearing.isAssembled(),
                            bearing.standingAngle(), worst[0], bearing.getSignal(0), bearing.getSignal(1)));
                    helper.assertTrue(state.getValue(AnalogBearingBlock.FACING) == rotation.rotate(facing) && AnalogBearingBlock.mark(state) == rotation.rotate(mark),
                            "the bearing should be turned with the craft, " + state);
                    helper.assertTrue(bearing.isAssembled() && Math.abs(bearing.standingAngle() - 42.0) < 0.5, "it should hold its angle, " + bearing.standingAngle());
                    helper.assertTrue(worst[0] < 2.0, "what is on it should stay where it was, it moved by " + worst[0]);
                    // and it still goes by the signals
                    for (int port = 0; port < 2; port++) {
                        lever(level, placed[0].relative(bearing.inputSide(port)), bearing.inputSide(port), port == 0 ? 0 : 15);
                    }
                })
                .thenExecuteAfter(60, () -> {
                    final AnalogBearingBlockEntity bearing = (AnalogBearingBlockEntity) level.getBlockEntity(placed[0]);
                    helper.assertTrue(Math.abs(bearing.standingAngle() + 90.0) < 0.5, "it should turn to the other side, " + bearing.standingAngle());
                    // taken apart, the arm is on the craft again as it was built: from the front of the bearing towards the mark
                    bearing.disassemble();
                    final StringBuilder arm = new StringBuilder();
                    for (int i = 0; i < 3; i++) {
                        arm.append(level.getBlockState(placed[0].relative(rotation.rotate(facing)).relative(rotation.rotate(mark), i)).is(Blocks.IRON_BLOCK) ? "+" : "-");
                    }
                    AeroSwashplate.LOGGER.info("[gametest] analog put back {} {}/{}, taken apart: {}", rotation, facing, mark, arm);
                    helper.assertTrue(arm.toString().equals("+++") && level.getBlockState(placed[0]).getBlock() instanceof AnalogBearingBlock && load[0].isRemoved(),
                            "what was on it should be back where it was built, " + arm);
                })
                .thenSucceed();
    }

    @GameTest(template = FIELD, timeoutTicks = 400)
    public static void analogSchematicsTurned(final GameTestHelper helper) {
        schematics(helper, Direction.UP, Direction.WEST);
    }

    @GameTest(template = FIELD, timeoutTicks = 400)
    public static void analogSchematicsOfALyingOneTurned(final GameTestHelper helper) {
        schematics(helper, Direction.NORTH, Direction.UP);
    }

    /**
     * Schematics of a bearing that stands in the world with something on it, placed turned. What is on the copies is only turned as a body,
     * its blocks are not, and the bearings turn it by the same rules.
     */
    private static void schematics(final GameTestHelper helper, final Direction facing, final Direction mark) {
        final ServerLevel level = helper.getLevel();
        final BlockPos at = helper.absolutePos(new BlockPos(5, 7, 5));
        final Vec3i[] shifts = {Vec3i.ZERO, new Vec3i(12, 0, 0), new Vec3i(12, 0, 12), new Vec3i(0, 0, 12)};
        final Rotation[] rotations = {Rotation.NONE, Rotation.COUNTERCLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.CLOCKWISE_90};
        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    level.setBlock(at, AnalogBearingBlock.withMark(AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState(), facing, mark), 3);
                    for (int i = 0; i < 3; i++) {
                        level.setBlock(at.relative(facing).relative(mark, i), Blocks.IRON_BLOCK.defaultBlockState(), 3);
                    }
                    LinkageGameTests.glueBlocks(level, at.relative(facing), at.relative(facing).relative(mark, 2));
                    final AnalogBearingBlockEntity bearing = (AnalogBearingBlockEntity) level.getBlockEntity(at);
                    lever(level, at.relative(bearing.inputSide(0)), bearing.inputSide(0), 9);
                    lever(level, at.relative(bearing.inputSide(1)), bearing.inputSide(1), 2);
                })
                .thenExecuteAfter(60, () -> {
                    final AnalogBearingBlockEntity bearing = (AnalogBearingBlockEntity) level.getBlockEntity(at);
                    helper.assertTrue(bearing.isAssembled() && Math.abs(bearing.standingAngle() - 42.0) < 0.5, "42 degrees before, " + bearing.standingAngle());
                    final CompoundTag saved = Copies.saveBox(level, "analog_" + facing.getName(), at.offset(-4, -4, -4), at.offset(4, 4, 4), at);
                    for (int turns = 1; turns < 4; turns++) {
                        Copies.placeBox(level, saved, shifts[turns], turns, Mirror.NONE);
                    }
                })
                .thenExecuteAfter(40, () -> {
                    for (int i = 0; i < 4; i++) {
                        final BlockPos pos = at.offset(shifts[i]);
                        helper.assertTrue(level.getBlockEntity(pos) instanceof AnalogBearingBlockEntity, "there should be a bearing, " + level.getBlockState(pos));
                        final AnalogBearingBlockEntity bearing = (AnalogBearingBlockEntity) level.getBlockEntity(pos);
                        final BlockState state = bearing.getBlockState();
                        AeroSwashplate.LOGGER.info(String.format(Locale.ROOT, "[gametest] analog schematic %s of %s/%s -> %s/%s: assembled %s, angle %.2f, signals %d/%d", rotations[i],
                                facing, mark, state.getValue(AnalogBearingBlock.FACING), AnalogBearingBlock.mark(state), bearing.isAssembled(), bearing.standingAngle(),
                                bearing.getSignal(0), bearing.getSignal(1)));
                        helper.assertTrue(state.getValue(AnalogBearingBlock.FACING) == rotations[i].rotate(facing) && AnalogBearingBlock.mark(state) == rotations[i].rotate(mark),
                                "the copy should be turned, " + state);
                        helper.assertTrue(bearing.isAssembled() && Math.abs(bearing.standingAngle() - 42.0) < 0.5, "the copy should hold the angle, " + bearing.standingAngle());
                        for (int port = 0; port < 2; port++) {
                            lever(level, pos.relative(bearing.inputSide(port)), bearing.inputSide(port), port == 0 ? 0 : 15);
                        }
                    }
                })
                .thenExecuteAfter(60, () -> {
                    for (int i = 0; i < 4; i++) {
                        final BlockPos pos = at.offset(shifts[i]);
                        final AnalogBearingBlockEntity bearing = (AnalogBearingBlockEntity) level.getBlockEntity(pos);
                        final double angle = bearing.standingAngle();
                        bearing.disassemble();
                        final StringBuilder arm = new StringBuilder();
                        for (int j = 0; j < 3; j++) {
                            arm.append(level.getBlockState(pos.relative(rotations[i].rotate(facing)).relative(rotations[i].rotate(mark), j)).is(Blocks.IRON_BLOCK) ? "+" : "-");
                        }
                        AeroSwashplate.LOGGER.info(String.format(Locale.ROOT, "[gametest] analog schematic %s of %s/%s: turned to %.2f, taken apart: %s", rotations[i], facing, mark, angle, arm));
                        helper.assertTrue(Math.abs(angle + 90.0) < 0.5, "the copy should turn to the other side, " + angle);
                        helper.assertTrue(arm.toString().equals("+++"), "what was on the copy should be where it was built, " + arm);
                    }
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------------------------------------------------
    // unloading

    /**
     * A bearing under a signal with a heavy arm on it, its axis level, is unloaded with its chunk and loaded again. The arm
     * is held from the first tick.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200)
    public static void analogKeepsItsAngleAcrossUnload(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final BlockPos near = helper.absolutePos(new BlockPos(4, 6, 4));
        // far from every test, in the middle of a chunk of its own
        final int cx = (near.getX() >> 4) + 7;
        final int cz = (near.getZ() >> 4) + 80;
        final BlockPos pos = new BlockPos(cx * 16 + 8, near.getY(), cz * 16 + 8);
        final Direction facing = Direction.NORTH;
        final Direction mark = Direction.UP;
        final int[] state = new int[1];
        final int[] timer = new int[1];
        final int[] waited = new int[1];
        final java.util.UUID[] loadId = new java.util.UUID[1];
        final StringBuilder first = new StringBuilder();
        final double[] range = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        helper.onEachTick(() -> {
            timer[0]++;
            switch (state[0]) {
                case 0 -> {
                    level.setChunkForced(cx, cz, true);
                    level.getChunk(cx, cz);
                    level.setBlock(pos, AnalogBearingBlock.withMark(AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState(), facing, mark), 3);
                    for (int i = 0; i < 4; i++) {
                        level.setBlock(pos.relative(facing).relative(mark, i), Blocks.IRON_BLOCK.defaultBlockState(), 3);
                    }
                    LinkageGameTests.glueBlocks(level, pos.relative(facing), pos.relative(facing).relative(mark, 3));
                    final AnalogBearingBlockEntity bearing = (AnalogBearingBlockEntity) level.getBlockEntity(pos);
                    lever(level, pos.relative(bearing.inputSide(0)), bearing.inputSide(0), 12);
                    lever(level, pos.relative(bearing.inputSide(1)), bearing.inputSide(1), 2);
                    state[0] = 1;
                    timer[0] = 0;
                }
                case 1 -> {
                    final AnalogBearingBlockEntity bearing = (AnalogBearingBlockEntity) level.getBlockEntity(pos);
                    if (!bearing.isAssembled()) {
                        // it takes a while until something happens in a chunk that was not there before
                        timer[0] = 0;
                        helper.assertTrue(++waited[0] < 400, "the bearing should be assembled");
                    } else if (timer[0] == 60) {
                        helper.assertTrue(Math.abs(bearing.standingAngle() - 60.0) < 0.5, "60 degrees before, " + bearing.standingAngle());
                        loadId[0] = bearing.getSubLevelID();
                        level.setChunkForced(cx, cz, false);
                        state[0] = 2;
                        timer[0] = 0;
                    }
                }
                case 2 -> {
                    if (SubLevelContainer.getContainer(level).getSubLevel(loadId[0]) == null && !level.getChunkSource().hasChunk(cx, cz)) {
                        AeroSwashplate.LOGGER.info("[gametest] analog unload: unloaded after {} ticks", timer[0]);
                        level.setChunkForced(cx, cz, true);
                        level.getChunk(cx, cz);
                        state[0] = 3;
                        timer[0] = 0;
                        waited[0] = 0;
                    } else if (timer[0] > 400) {
                        helper.fail("the chunk with the bearing did not unload");
                    }
                }
                case 3 -> {
                    final boolean back = SubLevelContainer.getContainer(level).getSubLevel(loadId[0]) != null
                            && level.getBlockEntity(pos) instanceof final AnalogBearingBlockEntity bearing && bearing.isAssembled();
                    if (back) {
                        final AnalogBearingBlockEntity bearing = (AnalogBearingBlockEntity) level.getBlockEntity(pos);
                        final double angle = bearing.standingAngle();
                        range[0] = Math.min(range[0], angle);
                        range[1] = Math.max(range[1], angle);
                        if (first.length() < 400) {
                            first.append(String.format(Locale.ROOT, " %d:%.2f", timer[0], angle));
                        }
                    } else if (first.isEmpty()) {
                        timer[0] = 0;
                        helper.assertTrue(++waited[0] < 400, "the bearing should come back with its load");
                    }
                    if (timer[0] == 100) {
                        AeroSwashplate.LOGGER.info(String.format(Locale.ROOT, "[gametest] analog unload: loaded again after %d ticks, %.2f..%.2f, signals %d/%d |%s", waited[0], range[0], range[1],
                                ((AnalogBearingBlockEntity) level.getBlockEntity(pos)).getSignal(0), ((AnalogBearingBlockEntity) level.getBlockEntity(pos)).getSignal(1), first));
                        helper.assertTrue(back, "the bearing should come back with its load");
                        helper.assertTrue(range[0] > 59.0 && range[1] < 61.0, "the arm should be held from the first tick, " + range[0] + ".." + range[1]);
                        final AnalogBearingBlockEntity bearing = (AnalogBearingBlockEntity) level.getBlockEntity(pos);
                        lever(level, pos.relative(bearing.inputSide(0)), bearing.inputSide(0), 0);
                        lever(level, pos.relative(bearing.inputSide(1)), bearing.inputSide(1), 0);
                    }
                    if (timer[0] == 160) {
                        final AnalogBearingBlockEntity bearing = (AnalogBearingBlockEntity) level.getBlockEntity(pos);
                        helper.assertTrue(Math.abs(bearing.standingAngle()) < 0.5, "without signals it should come back to the rest mark, " + bearing.standingAngle());
                        level.setChunkForced(cx, cz, false);
                        state[0] = 4;
                        helper.succeed();
                    }
                }
                default -> {
                }
            }
        });
    }
}
