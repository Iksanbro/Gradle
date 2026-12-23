package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorColliders;
import io.github.iksanbro.aeroswashplate.content.rotor.SwivelPropellerBearingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Blades touch nothing: a spinning rotor in the ground neither pushes its craft around nor makes the game lag.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BladeCollisionGameTests {
    private static final String FIELD = "field";
    private static final int RPM = 256;
    private static final int SPIN_UP = 300;
    private static final int MEASURED = 100;

    private BladeCollisionGameTests() {
    }

    /**
     * Blocks all around in the way of the blades, from their second block on.
     *
     * @return how many
     */
    private static int wall(final GameTestHelper helper, final BlockPos hub, final int length, final BlockState block) {
        for (final BlockPos at : wallAround(hub, length)) {
            if (helper.getBlockState(at).isAir()) {
                helper.setBlock(at, block);
            }
        }
        return count(helper, hub, length, block);
    }

    private static int count(final GameTestHelper helper, final BlockPos hub, final int length, final BlockState block) {
        return (int) wallAround(hub, length).stream().filter(at -> helper.getBlockState(at).is(block.getBlock())).count();
    }

    private static List<BlockPos> wallAround(final BlockPos hub, final int length) {
        final List<BlockPos> wall = new ArrayList<>();
        for (int x = -length - 1; x <= length + 1; x++) {
            for (int z = -length - 1; z <= length + 1; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) >= 2) {
                    for (int y = -1; y <= 1; y++) {
                        wall.add(hub.offset(x, y, z));
                    }
                }
            }
        }
        return wall;
    }

    /**
     * Lets a rotor spin up in the air, then puts blocks in its way: it turns on as if there was nothing.
     */
    private static void throughBlocks(final GameTestHelper helper, final String name, final BlockPos hub, final int length, final BlockState block,
                                      final Supplier<SwivelPropellerBearingBlockEntity> find) {
        final Cost[] costs = new Cost[2];
        final double[] slowest = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        final int[] walls = new int[1];
        helper.runAtTickTime(SPIN_UP, Cost::take);
        helper.runAtTickTime(SPIN_UP + MEASURED, () -> {
            costs[0] = Cost.take();
            // (the engine is told anew of a block that changes, and of those around it)
            paintBlades(helper.getLevel(), find.get());
            walls[0] = wall(helper, hub, length, block);
        });
        helper.runAtTickTime(SPIN_UP + MEASURED + 5, Cost::take);
        helper.onEachTick(() -> {
            final long tick = helper.getTick();
            final SwivelPropellerBearingBlockEntity bearing = find.get();
            if (bearing != null && tick > SPIN_UP && costs[1] == null) {
                final int part = tick < SPIN_UP + MEASURED ? 0 : 1;
                slowest[part] = Math.min(slowest[part], Math.abs(bearing.getRotorRpm()));
            }
        });
        helper.runAtTickTime(SPIN_UP + 2 * MEASURED + 5, () -> {
            costs[1] = Cost.take();
            final String seen = String.format(Locale.ROOT, "%s: in the air %s, %.1f rpm at the slowest; in %s %s, %.1f rpm at the slowest", name,
                    costs[0], slowest[0], block.getBlock(), costs[1], slowest[1]);
            AeroSwashplate.LOGGER.info("[gametest] blades {}", seen);
            helper.assertTrue(slowest[0] > 90.0 && slowest[1] > 0.97 * slowest[0], "the rotor should turn on as before, " + seen);
            helper.assertTrue(costs[1].soundsPerSecond() < 5.0, "nothing should be hit, " + seen);
            helper.assertTrue(count(helper, hub, length, block) == walls[0], "no block should be broken, " + seen);
            helper.succeed();
        });
    }

    /**
     * Gives the outermost sail of every blade another colour.
     */
    private static void paintBlades(final ServerLevel level, final SwivelPropellerBearingBlockEntity bearing) {
        int painted = 0;
        for (final ServerSubLevel part : partsOf(level, bearing)) {
            for (final BlockPos pos : DupeGameTests.blocksOf(level, part)) {
                final BlockState state = level.getBlockState(pos);
                if (SwivelPropellerBearingBlockEntity.isBladeSail(state) && ++painted % 2 == 0) {
                    level.setBlock(pos, dev.simulated_team.simulated.index.SimBlocks.DYED_SYMMETRIC_SAILS.get(net.minecraft.world.item.DyeColor.RED)
                            .getDefaultState().setValue(RotatedPillarBlock.AXIS, state.getValue(RotatedPillarBlock.AXIS)), 3);
                }
            }
        }
    }

    /**
     * @return the rotor of a bearing and the blades on it
     */
    private static List<ServerSubLevel> partsOf(final ServerLevel level, final SwivelPropellerBearingBlockEntity bearing) {
        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        final List<ServerSubLevel> parts = new ArrayList<>();
        if (container.getSubLevel(bearing.getSubLevelID()) instanceof final ServerSubLevel rotor) {
            parts.add(rotor);
        }
        if (bearing instanceof final RotorMountBlockEntity mount && mount.getHub() != null) {
            mount.getHub().getHinges().forEach(hinge -> {
                if (container.getSubLevel(hinge.blade()) instanceof final ServerSubLevel blade) {
                    parts.add(blade);
                }
            });
        }
        return parts;
    }

    /** four blades on the hinges of a rotor mount */
    private static void mount(final GameTestHelper helper, final BlockState block) {
        final ServerLevel level = helper.getLevel();
        FlightGameTests.open(helper);
        final BlockPos motor = new BlockPos(12, 3, 12);
        final BlockPos lowest = helper.absolutePos(motor.above());
        final BlockPos mount = HighSpeedGameTests.buildRotor(helper, level, lowest);
        helper.setBlock(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP));
        ((CreativeMotorBlockEntity) helper.getBlockEntity(motor)).getBehaviour(ScrollValueBehaviour.TYPE).setValue(RPM);
        throughBlocks(helper, "of a mount", motor.above().offset(mount.subtract(lowest)), HighSpeedGameTests.BLADE_LENGTH, block,
                () -> level.getBlockEntity(mount) instanceof final RotorMountBlockEntity found ? found : null);
    }

    @GameTest(template = FIELD, batch = "blades_mount", timeoutTicks = 900)
    public static void mountBladesPassThroughStone(final GameTestHelper helper) {
        mount(helper, Blocks.STONE.defaultBlockState());
    }

    /**
     * Leaves are broken by anything that hits them hard enough: not by blades.
     */
    @GameTest(template = FIELD, batch = "blades_mount_leaves", timeoutTicks = 900)
    public static void mountBladesPassThroughLeaves(final GameTestHelper helper) {
        mount(helper, Blocks.OAK_LEAVES.defaultBlockState());
    }

    @GameTest(template = FIELD, batch = "blades_compact", timeoutTicks = 900)
    public static void compactRotorPassesThroughStone(final GameTestHelper helper) {
        FlightGameTests.open(helper);
        final BlockPos bearing = new BlockPos(12, 4, 12);
        helper.setBlock(bearing, AeroRegistry.COMPACT_ROTOR_BEARING.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        blades(helper, bearing, 4);
        LinkageGameTests.addMotor(helper, bearing.below(), RPM);
        throughBlocks(helper, "of a compact bearing", bearing, 4, Blocks.STONE.defaultBlockState(), () -> helper.getBlockEntity(bearing));
    }

    @GameTest(template = FIELD, batch = "blades_propeller", timeoutTicks = 900)
    public static void propellerPassesThroughStone(final GameTestHelper helper) {
        FlightGameTests.open(helper);
        final BlockPos bearing = new BlockPos(12, 4, 12);
        helper.setBlock(bearing, AeroRegistry.SWIVEL_PROPELLER_BEARING.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        helper.setBlock(bearing.above(), Blocks.OAK_PLANKS);
        blades(helper, bearing.above(), 4);
        RotorGameTests.addDrive(helper, bearing, 128);
        throughBlocks(helper, "of a propeller bearing", bearing.above(), 4, Blocks.STONE.defaultBlockState(), () -> helper.getBlockEntity(bearing));
    }

    /**
     * Arms of planks on the same bearing are no blades: what is in their way holds them up.
     */
    @GameTest(template = FIELD, batch = "blades_none", timeoutTicks = 400)
    public static void armsWithoutSailsAreStopped(final GameTestHelper helper) {
        FlightGameTests.open(helper);
        final BlockPos bearing = new BlockPos(12, 4, 12);
        helper.setBlock(bearing, AeroRegistry.COMPACT_ROTOR_BEARING.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 3; r++) {
                helper.setBlock(bearing.relative(side, r), Blocks.OAK_PLANKS);
            }
            HardStressGameTests.glue(helper.getLevel(), helper.absolutePos(bearing), helper.absolutePos(bearing.relative(side, 3)));
        }
        LinkageGameTests.addMotor(helper, bearing.below(), 32);
        final SwivelPropellerBearingBlockEntity[] found = new SwivelPropellerBearingBlockEntity[1];
        final double[] turning = new double[2];
        helper.runAtTickTime(100, () -> {
            found[0] = helper.getBlockEntity(bearing);
            turning[0] = Math.abs(found[0].getRotorRpm());
            // a post between the arms, in the way of the next one
            helper.setBlock(bearing.offset(2, 0, 2), Blocks.STONE);
            helper.setBlock(bearing.offset(-2, 0, -2), Blocks.STONE);
        });
        // (the drive is strong: now and then it forces the planks past a post, and they snap on to the next one)
        helper.onEachTick(() -> {
            if (helper.getTick() > 105 && helper.getTick() <= 205) {
                turning[1] += Math.abs(found[0].getRotorRpm()) < 10.0f ? 1 : 0;
            }
        });
        helper.runAtTickTime(206, () -> {
            AeroSwashplate.LOGGER.info("[gametest] blades none, arms of planks: {} rpm, then stopped for {} of 100 ticks", turning[0], turning[1]);
            helper.assertTrue(partsOf(helper.getLevel(), found[0]).stream().noneMatch(RotorColliders::isHidden), "arms of planks should collide");
            helper.assertTrue(turning[0] > 30.0 && turning[1] > 50.0, "the posts should hold the arms up, " + turning[0] + " rpm, stopped for " + turning[1] + " of 100 ticks");
            helper.succeed();
        });
    }

    /**
     * Blades whose hub is broken are bodies like any other: they fall onto the ground and lie there.
     */
    @GameTest(template = FIELD, batch = "blades_off", timeoutTicks = 600)
    public static void bladesThatComeOffLandOnTheGround(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        FlightGameTests.open(helper);
        for (int x = -4; x < 29; x++) {
            for (int z = -4; z < 29; z++) {
                level.setBlock(helper.absolutePos(new BlockPos(x, 0, z)), Blocks.STONE.defaultBlockState(), 2);
            }
        }
        final BlockPos motor = new BlockPos(12, 3, 12);
        final BlockPos mountPos = HighSpeedGameTests.buildRotor(helper, level, helper.absolutePos(motor.above()));
        LinkageGameTests.addMotor(helper, motor, 16);
        final List<ServerSubLevel> blades = new ArrayList<>();
        helper.runAtTickTime(100, () -> {
            final RotorMountBlockEntity mount = (RotorMountBlockEntity) level.getBlockEntity(mountPos);
            final List<ServerSubLevel> parts = partsOf(level, mount);
            helper.assertTrue(parts.size() == 5 && parts.stream().allMatch(RotorColliders::isHidden), "a rotor and four blades that touch nothing, " + parts.size());
            blades.addAll(parts.subList(1, 5));
            level.destroyBlock(mount.getHub().getBlockPos(), false);
        });
        helper.runAtTickTime(110, () -> {
            helper.assertTrue(blades.stream().noneMatch(ServerSubLevel::isRemoved), "the blades should still be there");
            helper.assertTrue(blades.stream().noneMatch(RotorColliders::isHidden), "loose blades should collide");
        });
        helper.runAtTickTime(300, () -> {
            final double ground = helper.absolutePos(BlockPos.ZERO).getY() + 1.0;
            final StringBuilder where = new StringBuilder();
            for (final ServerSubLevel blade : blades) {
                final double height = blade.logicalPose().position().y() - ground;
                final double speed = RigidBodyHandle.of(blade).getLinearVelocity(new Vector3d()).length();
                where.append(String.format(Locale.ROOT, " %.2f above the ground at %.2f m/s;", height, speed));
                helper.assertTrue(height > -0.2 && height < 2.5 && speed < 0.2, "a loose blade should lie on the ground," + where);
            }
            AeroSwashplate.LOGGER.info("[gametest] blades off:{}", where);
            blades.forEach(blade -> SubLevelContainer.getContainer(level).removeSubLevel(blade, SubLevelRemovalReason.REMOVED));
            helper.succeed();
        });
    }

    /**
     * A rotor that turns in stone is unloaded with its chunk and loaded again: it turns on.
     */
    @GameTest(template = FIELD, batch = "blades_unload", timeoutTicks = 1200)
    public static void rotorInStoneTurnsOnAfterLoading(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final BlockPos near = helper.absolutePos(new BlockPos(4, 6, 4));
        // far from every test, in the middle of a chunk of its own
        final int cx = (near.getX() >> 4) + 9;
        final int cz = (near.getZ() >> 4) + 80;
        final BlockPos pos = new BlockPos(cx * 16 + 8, near.getY(), cz * 16 + 8);
        final int[] state = new int[2];
        final UUID[] rotor = new UUID[1];
        final Cost[] costs = new Cost[2];
        final double[] slowest = {Double.POSITIVE_INFINITY};
        final Supplier<SwivelPropellerBearingBlockEntity> find = () -> level.getBlockEntity(pos) instanceof final SwivelPropellerBearingBlockEntity found
                && found.isAssembled() && SubLevelContainer.getContainer(level).getSubLevel(found.getSubLevelID()) != null ? found : null;
        helper.onEachTick(() -> {
            state[1]++;
            switch (state[0]) {
                case 0 -> {
                    level.setChunkForced(cx, cz, true);
                    level.getChunk(cx, cz);
                    level.setBlock(pos, AeroRegistry.COMPACT_ROTOR_BEARING.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP), 3);
                    for (final Direction side : Direction.Plane.HORIZONTAL) {
                        for (int r = 1; r <= 4; r++) {
                            level.setBlock(pos.relative(side, r), LinkageGameTests.sail(), 3);
                        }
                    }
                    level.setBlock(pos.below(), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
                    ((CreativeMotorBlockEntity) level.getBlockEntity(pos.below())).getBehaviour(ScrollValueBehaviour.TYPE).setValue(RPM);
                    state[0] = 1;
                    state[1] = 0;
                }
                case 1 -> {
                    final SwivelPropellerBearingBlockEntity bearing = find.get();
                    if (bearing != null && Math.abs(bearing.getRotorRpm()) > 250.0) {
                        wallAround(pos, 4).forEach(at -> level.setBlock(at, Blocks.STONE.defaultBlockState(), 2));
                        Cost.take();
                        rotor[0] = bearing.getSubLevelID();
                        state[0] = 2;
                        state[1] = 0;
                    } else if (state[1] > 300) {
                        helper.fail("the rotor did not start");
                    }
                }
                case 2 -> {
                    if (state[1] == 60) {
                        costs[0] = Cost.take();
                        final SwivelPropellerBearingBlockEntity bearing = find.get();
                        helper.assertTrue(bearing != null && Math.abs(bearing.getRotorRpm()) > 250.0, "the rotor should turn in the stone");
                        level.setChunkForced(cx, cz, false);
                        state[0] = 3;
                        state[1] = 0;
                    }
                }
                case 3 -> {
                    if (SubLevelContainer.getContainer(level).getSubLevel(rotor[0]) == null && !level.getChunkSource().hasChunk(cx, cz)) {
                        Cost.take();
                        level.setChunkForced(cx, cz, true);
                        level.getChunk(cx, cz);
                        state[0] = 4;
                        state[1] = 0;
                    } else if (state[1] > 400) {
                        helper.fail("the chunk with the rotor did not unload");
                    }
                }
                case 4 -> {
                    // (the time it takes to load is not that of the mod)
                    if (find.get() != null) {
                        state[0] = 5;
                        state[1] = 0;
                    } else if (state[1] > 400) {
                        helper.fail("the rotor did not come back");
                    }
                }
                default -> {
                    final SwivelPropellerBearingBlockEntity bearing = find.get();
                    if (bearing != null && state[1] > 30) {
                        slowest[0] = Math.min(slowest[0], Math.abs(bearing.getRotorRpm()));
                    }
                    if (state[1] == 80) {
                        costs[1] = Cost.take();
                        final long before = costs[0].soundsNear(pos, 10.0);
                        final long after = costs[1].soundsNear(pos, 10.0);
                        AeroSwashplate.LOGGER.info("[gametest] blades unloaded in stone: {} sounds before, {}; {} after it was loaded, {}, {} rpm at the slowest",
                                before, costs[0], after, costs[1], slowest[0]);
                        helper.assertTrue(bearing != null && partsOf(level, bearing).stream().allMatch(RotorColliders::isHidden), "the rotor should be back and touch nothing");
                        helper.assertTrue(slowest[0] > 250.0 && slowest[0] < 1000.0, "the rotor should turn on, " + slowest[0]);
                        helper.assertTrue(after == 0, "nothing should be hit after loading, " + after + " sounds at " + pos + ": " + costs[1].heard);
                        SubLevelContainer.getContainer(level).removeSubLevel(SubLevelContainer.getContainer(level).getSubLevel(rotor[0]), SubLevelRemovalReason.REMOVED);
                        level.setChunkForced(cx, cz, false);
                        helper.succeed();
                    }
                }
            }
        });
    }

    private static void blades(final GameTestHelper helper, final BlockPos hub, final int length) {
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= length; r++) {
                helper.setBlock(hub.relative(side, r), LinkageGameTests.sail());
            }
        }
    }

    /**
     * A helicopter on its back, both rotors in the ground at full speed.
     */
    @GameTest(template = FIELD, batch = "blades_craft", timeoutTicks = 900)
    public static void rotorsRunInTheGround(final GameTestHelper helper) {
        FlightGameTests.open(helper);
        final BlockState stone = Blocks.STONE.defaultBlockState();
        final Helicopter heli = new Helicopter(helper, new BlockPos(12, 0, 12), 4, false).build();
        final Cost[] costs = new Cost[2];
        final Helicopter.Watch[] watch = new Helicopter.Watch[1];
        final Vector3d[] rest = new Vector3d[1];
        helper.runAtTickTime(2, heli::assemble);
        helper.runAtTickTime(6, () -> heli.find().tune(1));
        helper.runAtTickTime(10, () -> {
            turnOver(heli, new Quaterniond().rotateX(Math.PI), 13.5);
            for (int x = 0; x < 25; x++) {
                for (int z = 0; z < 25; z++) {
                    helper.setBlock(new BlockPos(x, 0, z), stone);
                }
            }
        });
        helper.runAtTickTime(90, Cost::take);
        helper.runAtTickTime(150, () -> {
            costs[0] = Cost.take();
            AeroSwashplate.LOGGER.info("[gametest] blades of a helicopter on its back: at {}, lies on it, standing still {}", heli.position(), costs[0]);
            rest[0] = heli.position();
            heli.motor(RPM);
            watch[0] = heli.new Watch();
        });
        helper.onEachTick(() -> {
            if (watch[0] != null && costs[1] == null) {
                watch[0].tick();
            }
        });
        helper.runAtTickTime(210, Cost::take);
        helper.runAtTickTime(310, () -> {
            costs[1] = Cost.take();
            AeroSwashplate.LOGGER.info("[gametest] blades of a helicopter on its back: with the motor on {}; {}; at {}", costs[1], watch[0], heli.position());
            helper.assertTrue(costs[1].soundsPerSecond() < 5.0, "rotors in the ground should not hit it, " + costs[1]);
            final double moved = heli.position().distance(rest[0]);
            helper.assertTrue(moved < 0.25, "the craft should stay where it lies, it moved " + moved);
            for (final RotorMountBlockEntity mount : heli.mounts) {
                helper.assertTrue(Math.abs(mount.getRotorRpm()) > 0.95 * RPM, "both rotors should turn in the ground, " + mount.getRotorRpm());
            }
            heli.remove();
            helper.succeed();
        });
    }

    /** what lies on the ground where a craft comes down */
    private enum Ground {
        STONE, MEADOW, LEAVES;

        void lay(final GameTestHelper helper) {
            for (int x = -6; x < 31; x++) {
                for (int z = -6; z < 31; z++) {
                    final BlockPos at = helper.absolutePos(new BlockPos(x, 0, z));
                    final ServerLevel level = helper.getLevel();
                    switch (this) {
                        case STONE -> level.setBlock(at, Blocks.STONE.defaultBlockState(), 2);
                        case MEADOW -> {
                            level.setBlock(at, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                            level.setBlock(at.above(), ((x + 2 * z) % 3 == 0 ? Blocks.SHORT_GRASS : (x + z) % 4 == 0 ? Blocks.POPPY : Blocks.AIR).defaultBlockState(), 2);
                        }
                        case LEAVES -> {
                            level.setBlock(at, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                            level.setBlock(at.above(), Blocks.OAK_LEAVES.defaultBlockState(), 2);
                            level.setBlock(at.above(2), Blocks.OAK_LEAVES.defaultBlockState(), 2);
                        }
                    }
                }
            }
        }

        /** how many blocks lie there that a hard hit breaks */
        int count(final GameTestHelper helper) {
            int leaves = 0;
            for (int x = -6; x < 31; x++) {
                for (int z = -6; z < 31; z++) {
                    for (int y = 1; y <= 2; y++) {
                        leaves += helper.getLevel().getBlockState(helper.absolutePos(new BlockPos(x, y, z))).is(Blocks.OAK_LEAVES) ? 1 : 0;
                    }
                }
            }
            return leaves;
        }
    }

    /**
     * A helicopter tipped over close to the ground, the motor running on: its rotors dig into the ground.
     */
    private static void crash(final GameTestHelper helper, final Ground ground, final int blades) {
        final FlightGameTests.Plan plan = new FlightGameTests.Plan("into " + ground + " with blades of " + blades, 1).takeOff(RPM);
        plan.blades = blades;
        plan.tail = false;
        final Cost[] costs = new Cost[4];
        final int[] laid = new int[1];
        plan.add(FlightGameTests.leg("in the air", 100).first(flight -> Cost.take()),
                FlightGameTests.leg("tip over", 60).tilt(15, 0, 0, 0).thrust(8).touching().first(flight -> {
                    costs[0] = Cost.take();
                    ground.lay(helper);
                    laid[0] = ground.count(helper);
                    turnOver(flight.heli, new Quaterniond().rotateX(Math.PI * 0.75), 6.0);
                    Cost.take();
                }),
                FlightGameTests.leg("dig", 100).tilt(15, 0, 0, 0).thrust(8).touching().first(flight -> costs[1] = Cost.take()),
                FlightGameTests.leg("dig on", 100).thrust(8).touching().first(flight -> costs[2] = Cost.take()),
                FlightGameTests.leg("end", 1).thrust(0).touching().first(flight -> costs[3] = Cost.take()));
        FlightGameTests.fly(helper, plan, flight -> {
            final int broken = laid[0] - ground.count(helper);
            AeroSwashplate.LOGGER.info("[gametest] blades crash {}: in the air {}; just down {}; digging {}; digging on {}; {} blocks broken; {} at {}",
                    plan.name, costs[0], costs[1], costs[2], costs[3], broken, flight.watch, flight.heli.position());
            // (the hull itself falls onto the ground: that is heard)
            helper.assertTrue(costs[1].soundsPerSecond() < 150.0, "only the hull should hit the ground, " + costs[1]);
            helper.assertTrue(costs[2].soundsPerSecond() < 60.0 && costs[3].soundsPerSecond() < 60.0,
                    "blades should not hit the ground, " + costs[2] + ", " + costs[3]);
            helper.assertTrue(broken < 40, "only the hull should break leaves, broken: " + broken);
        });
    }

    @GameTest(template = FIELD, batch = "blades_crash_stone", timeoutTicks = 2000)
    public static void crashOnStone(final GameTestHelper helper) {
        crash(helper, Ground.STONE, 4);
    }

    @GameTest(template = FIELD, batch = "blades_crash_meadow", timeoutTicks = 2000)
    public static void crashOnMeadow(final GameTestHelper helper) {
        crash(helper, Ground.MEADOW, 4);
    }

    @GameTest(template = FIELD, batch = "blades_crash_leaves", timeoutTicks = 2000)
    public static void crashOnLeaves(final GameTestHelper helper) {
        crash(helper, Ground.LEAVES, 4);
    }

    @GameTest(template = FIELD, batch = "blades_crash_long", timeoutTicks = 2000)
    public static void crashWithLongBlades(final GameTestHelper helper) {
        crash(helper, Ground.STONE, 9);
    }

    /**
     * Turns a whole craft about its center of mass and sets it to a height above the test's origin, at rest.
     */
    private static void turnOver(final Helicopter heli, final Quaterniond turn, final double height) {
        final Vector3d center = heli.position();
        final Vector3d to = new Vector3d(center.x, heli.ground.getY() + height, center.z);
        for (final ServerSubLevel part : heli.parts()) {
            final Vector3d place = turn.transform(new Vector3d(part.logicalPose().position()).sub(center)).add(to);
            final RigidBodyHandle body = RigidBodyHandle.of(part);
            body.teleport(place, new Quaterniond(turn).mul(part.logicalPose().orientation()));
            body.addLinearAndAngularVelocity(body.getLinearVelocity(new Vector3d()).negate(), body.getAngularVelocity(new Vector3d()).negate());
        }
    }
}
