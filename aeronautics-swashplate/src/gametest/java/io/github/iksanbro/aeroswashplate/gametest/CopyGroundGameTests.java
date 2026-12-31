package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlockEntity;
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Crafts that stand in the world as blocks, not assembled yet or put back: copied with a schematic of Create that is turned or mirrored, or
 * set down facing another way. Their blocks are turned then, not only their bodies (rotors that are assembled stay bodies): the pitch links
 * find their own rings, the front of the craft stays its front, and the rotors go back between the blocks as they were. See
 * {@link CopyGameTests} for crafts that are copied while they are assembled.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CopyGroundGameTests {
    private static final String FIELD = "field";
    private static final int RPM = 64;

    private CopyGroundGameTests() {
    }

    /**
     * Where a copy goes, and how it is turned.
     *
     * @param turns quarter turns to the left, seen from above, after it was mirrored
     */
    private record Placing(String name, Vec3i shift, int turns, Mirror mirror) {
        Vector3d apply(final Vector3d vector) {
            switch (this.mirror) {
                case LEFT_RIGHT -> vector.z = -vector.z;
                case FRONT_BACK -> vector.x = -vector.x;
                default -> {
                }
            }
            return vector.rotateY(Math.toRadians(90.0 * this.turns));
        }

        Direction apply(final Direction side) {
            final Vector3d to = this.apply(new Vector3d(side.getStepX(), side.getStepY(), side.getStepZ()));
            return Direction.getNearest(to.x, to.y, to.z);
        }

        BlockPos apply(final BlockPos pos, final BlockPos middle) {
            final Vector3d to = this.apply(new Vector3d(pos.getX() - middle.getX(), pos.getY() - middle.getY(), pos.getZ() - middle.getZ()));
            return middle.offset(this.shift).offset((int) Math.round(to.x), (int) Math.round(to.y), (int) Math.round(to.z));
        }

        BlockState apply(final BlockState state) {
            return state.mirror(this.mirror).rotate(this.rotation());
        }

        Rotation rotation() {
            return switch (this.turns) {
                case 1 -> Rotation.COUNTERCLOCKWISE_90;
                case 2 -> Rotation.CLOCKWISE_180;
                case 3 -> Rotation.CLOCKWISE_90;
                default -> Rotation.NONE;
            };
        }

        /**
         * @return -1 for the mirror image: all that turns turns the other way there
         */
        int sense() {
            return this.mirror == Mirror.NONE ? 1 : -1;
        }
    }

    /**
     * A craft that stands in the world, in a box.
     */
    private static final class Standing {
        final ServerLevel level;
        final Placing placing;
        final BlockPos from;
        final BlockPos to;
        List<BlockEntity> blocks = List.of();
        final List<RotorMountBlockEntity> mounts = new ArrayList<>();
        final List<UpperRingBlockEntity> thrustRings = new ArrayList<>();
        SwashplateBlockEntity tiltRing;
        /** the cyclic pitch of its rotors when its front got a signal, how far their blades are pitched altogether [deg], what they push [pN] */
        final List<Vector3d> cyclic = new ArrayList<>();
        final List<Double> collective = new ArrayList<>();
        final List<Double> thrust = new ArrayList<>();

        /**
         * @param middle what the original was turned about
         */
        Standing(final ServerLevel level, final Placing placing, final BlockPos low, final BlockPos high, final BlockPos middle) {
            this.level = level;
            this.placing = placing;
            this.from = placing.apply(low, middle);
            this.to = placing.apply(high, middle);
        }

        Standing find(final GameTestHelper helper, final int rotors) {
            return this.find(helper, rotors, Copies.standing(this.level, this.from, this.to));
        }

        /**
         * @param all the block entities of the craft
         */
        Standing find(final GameTestHelper helper, final int rotors, final List<BlockEntity> all) {
            this.blocks = all;
            this.mounts.clear();
            this.thrustRings.clear();
            this.tiltRing = null;
            for (final BlockEntity blockEntity : this.blocks) {
                switch (blockEntity) {
                    case final RotorMountBlockEntity found -> this.mounts.add(found);
                    case final UpperRingBlockEntity found -> this.thrustRings.add(found);
                    case final SwashplateBlockEntity found -> this.tiltRing = found;
                    default -> {
                    }
                }
            }
            this.mounts.sort(Comparator.comparingInt(mount -> mount.getBlockPos().getY()));
            helper.assertTrue(this.mounts.size() == rotors && !this.thrustRings.isEmpty() && this.tiltRing != null, this + " should be complete");
            return this;
        }

        void motors(final int rpm) {
            for (final BlockEntity blockEntity : this.blocks) {
                if (blockEntity instanceof final CreativeMotorBlockEntity motor) {
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm * this.placing.sense());
                }
            }
        }

        /**
         * @param front signal for the frequency that belongs to the north of the original
         */
        void control(final int up, final int front) {
            this.thrustRings.forEach(ring -> HardStressGameTests.receive(ring.getPlus(), up));
            for (final Direction side : Direction.Plane.HORIZONTAL) {
                HardStressGameTests.receive(this.tiltRing.getLink(side),
                        ItemStack.isSameItem(this.tiltRing.getLink(side).frequency(false), Helicopter.mark(Direction.NORTH)) ? front : 0);
            }
        }

        /**
         * @return which side of the original the frequency of every side is from
         */
        String sides() {
            final StringBuilder all = new StringBuilder();
            for (final Direction side : Direction.Plane.HORIZONTAL) {
                for (final Direction was : Direction.Plane.HORIZONTAL) {
                    if (ItemStack.isSameItem(this.tiltRing.getLink(side).frequency(false), Helicopter.mark(was))) {
                        all.append(side).append(" was ").append(was).append(this.placing.apply(was) == side ? ", " : " (WRONG), ");
                    }
                }
            }
            return all.toString();
        }

        Copies.Census whole(final GameTestHelper helper, final String when, final int blades) {
            // (the blades are gone from the world by now)
            this.find(helper, this.mounts.size());
            final Copies.Census census = Copies.census(this.level, this.blocks);
            AeroSwashplate.LOGGER.info("[gametest] ground {}, {}: {}; {}", this, when, census, this.sides());
            helper.assertTrue(census.hubs == this.mounts.size() && census.blades == blades && census.lost == 0 && census.links == blades
                    && census.own == blades && census.stretch < 0.1, this + ", " + when + ": " + census);
            helper.assertTrue(!this.sides().isEmpty() && !this.sides().contains("WRONG"), this + ", " + when + ", the frequencies should be turned with the craft: " + this.sides());
            return census;
        }

        /**
         * Notes how the blades stand.
         */
        void measure() {
            this.cyclic.clear();
            this.collective.clear();
            this.thrust.clear();
            for (final RotorMountBlockEntity mount : this.mounts) {
                final Vector3d sum = new Vector3d();
                double all = 0.0;
                final List<BladeHinge> hinges = mount.getHub().getHinges();
                for (final BladeHinge hinge : hinges) {
                    final double pitch = Math.toDegrees(hinge.angle()) / hinges.size();
                    final Vec3i side = hinge.side().getNormal();
                    sum.add(Sable.HELPER.getContaining(mount.getHub()).logicalPose().transformNormal(new Vector3d(side.getX(), side.getY(), side.getZ())).mul(2.0 * pitch));
                    all += pitch;
                }
                this.cyclic.add(sum);
                this.collective.add(all);
                this.thrust.add((double) mount.getRotorThrust());
            }
        }

        /**
         * Its blades should stand like those of the original, all turned by what the craft was turned.
         */
        void like(final GameTestHelper helper, final Standing original) {
            boolean steered = false;
            for (int i = 0; i < this.mounts.size(); i++) {
                final Vector3d wanted = this.placing.apply(new Vector3d(original.cyclic.get(i))).mul(this.placing.sense());
                final String all = String.format(Locale.ROOT, "%s, rotor %d: cyclic pitch %.2f %.2f° (should be %.2f %.2f°), collective %.2f° (%.2f°), pushes %.0f (%.0f)", this, i,
                        this.cyclic.get(i).x, this.cyclic.get(i).z, wanted.x, wanted.z, this.collective.get(i), this.placing.sense() * original.collective.get(i), this.thrust.get(i), original.thrust.get(i));
                AeroSwashplate.LOGGER.info("[gametest] ground {}", all);
                steered |= wanted.length() > 3.0;
                helper.assertTrue(this.cyclic.get(i).distance(wanted) < 1.0 && original.thrust.get(i) > 10.0
                        && Math.abs(this.collective.get(i) - this.placing.sense() * original.collective.get(i)) < 0.3
                        && Math.abs(this.thrust.get(i) - original.thrust.get(i)) < 0.1 * Math.abs(original.thrust.get(i)) + 5.0, all);
            }
            helper.assertTrue(steered, "one of the rotors should be steered");
        }

        /**
         * Takes the rotors apart: all blocks should be where they are in the original, turned with the craft.
         *
         * @param built the blocks of the original before its rotors were assembled
         */
        void takeApart(final GameTestHelper helper, final Map<BlockPos, BlockState> built, final BlockPos middle) {
            this.mounts.forEach(RotorMountBlockEntity::disassemble);
            final List<String> wrong = new ArrayList<>();
            built.forEach((pos, state) -> {
                final BlockState there = this.level.getBlockState(this.placing.apply(pos, middle));
                if (there != this.placing.apply(state)) {
                    wrong.add(pos.subtract(middle).toShortString() + ": " + there + " instead of " + this.placing.apply(state));
                }
            });
            AeroSwashplate.LOGGER.info("[gametest] ground {}, taken apart: {} of {} blocks are wrong", this, wrong.size(), built.size());
            helper.assertTrue(wrong.isEmpty(), this + " taken apart, " + wrong.size() + " blocks are wrong: " + String.join("; ", wrong.subList(0, Math.min(4, wrong.size()))));
        }

        boolean isLevel() {
            for (final RotorMountBlockEntity mount : this.mounts) {
                for (final BladeHinge hinge : mount.getHub().getHinges()) {
                    if (Math.abs(Math.toDegrees(hinge.angle())) > 0.1) {
                        return false;
                    }
                }
            }
            return true;
        }

        void clear() {
            for (final BlockPos pos : BlockPos.betweenClosed(this.from, this.to)) {
                this.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
            }
        }

        @Override
        public String toString() {
            return this.placing.name;
        }
    }

    private static final Placing ORIGINAL = new Placing("the original", Vec3i.ZERO, 0, Mirror.NONE);

    /**
     * @return what is where in a box
     */
    private static Map<BlockPos, BlockState> blocks(final ServerLevel level, final BlockPos low, final BlockPos high) {
        final Map<BlockPos, BlockState> blocks = new HashMap<>();
        BlockPos.betweenClosed(low, high).forEach(pos -> blocks.put(pos.immutable(), level.getBlockState(pos)));
        return blocks;
    }

    @GameTest(template = FIELD, batch = "copy_ground_turned", timeoutTicks = 500)
    public static void schematicsOfACraftThatIsNotAssembled(final GameTestHelper helper) {
        raft(helper, false, List.of(new Placing("a turned copy", new Vec3i(16, 0, 0), 1, Mirror.NONE),
                new Placing("a half turned copy", new Vec3i(0, 0, 16), 2, Mirror.NONE), new Placing("a copy turned the other way", new Vec3i(16, 0, 16), 3, Mirror.NONE)));
    }

    @GameTest(template = FIELD, batch = "copy_ground_mirrored", timeoutTicks = 500)
    public static void mirroredSchematicsOfACraftThatIsNotAssembled(final GameTestHelper helper) {
        raft(helper, false, List.of(new Placing("a mirrored copy", new Vec3i(16, 0, 0), 0, Mirror.LEFT_RIGHT),
                new Placing("a copy mirrored the other way", new Vec3i(0, 0, 16), 0, Mirror.FRONT_BACK), new Placing("a mirrored and turned copy", new Vec3i(16, 0, 16), 1, Mirror.LEFT_RIGHT)));
    }

    @GameTest(template = FIELD, batch = "copy_ground_spinning", timeoutTicks = 500)
    public static void schematicsOfACraftInTheWorldWhoseRotorsTurn(final GameTestHelper helper) {
        raft(helper, true, List.of(new Placing("a turned copy", new Vec3i(16, 0, 0), 1, Mirror.NONE),
                new Placing("a half turned copy", new Vec3i(0, 0, 16), 2, Mirror.NONE), new Placing("a copy turned the other way", new Vec3i(16, 0, 16), 3, Mirror.NONE)));
    }

    private static void raft(final GameTestHelper helper, final boolean spinning, final List<Placing> placings) {
        final Helicopter heli = CopyGameTests.raft(helper, 4, 4, 4);
        copied(helper, heli::build, 2, 8, spinning, placings, heli.at(-5, 0, -5), heli.at(5, 8, 5), heli.at(0, 0, 0));
    }

    @GameTest(template = FIELD, batch = "copy_ground_tail", timeoutTicks = 500)
    public static void aSchematicOfAHelicopterThatIsNotAssembled(final GameTestHelper helper) {
        tail(helper, false);
    }

    @GameTest(template = FIELD, batch = "copy_ground_tail_spinning", timeoutTicks = 500)
    public static void aSchematicOfAHelicopterInTheWorldWhoseRotorsTurn(final GameTestHelper helper) {
        tail(helper, true);
    }

    /**
     * With a tail rotor, whose mast lies on its side.
     */
    private static void tail(final GameTestHelper helper, final boolean spinning) {
        final BlockPos ground = helper.absolutePos(new BlockPos(6, 0, 12));
        copied(helper, () -> Drone.helicopter(helper, new BlockPos(6, 0, 12), false), 2, 8, spinning, List.of(new Placing("a turned copy", new Vec3i(24, 0, 0), 1, Mirror.NONE)),
                ground.offset(-5, 1, -6), ground.offset(5, 9, 14), ground);
    }

    /**
     * @param build    puts the original into the world
     * @param spinning whether its rotors turn when it is copied
     */
    private static void copied(final GameTestHelper helper, final Runnable build, final int rotors, final int blades, final boolean spinning, final List<Placing> placings,
                               final BlockPos low, final BlockPos high, final BlockPos middle) {
        FlightGameTests.open(helper);
        final ServerLevel level = helper.getLevel();
        final Set<UUID> before = new HashSet<>(Copies.all(level));
        final List<Standing> crafts = new ArrayList<>(List.of(new Standing(level, ORIGINAL, low, high, middle)));
        placings.forEach(placing -> crafts.add(new Standing(level, placing, low, high, middle)));
        final Standing original = crafts.getFirst();
        final Map<BlockPos, BlockState> built = new HashMap<>();
        build.run();
        helper.runAtTickTime(2, () -> {
            original.find(helper, rotors);
            built.putAll(blocks(level, low, high));
            tune(original);
            original.motors(spinning ? RPM : 0);
        });
        helper.runAtTickTime(50, () -> {
            original.mounts.forEach(mount -> helper.assertTrue(mount.isAssembled() == spinning, "the rotors should be assembled when they turn"));
            final var saved = Copies.saveBox(level, "ground", low, high, middle);
            placings.forEach(placing -> Copies.placeBox(level, saved, placing.shift, placing.turns, placing.mirror));
        });
        helper.runAtTickTime(60, () -> {
            for (final Standing craft : crafts) {
                craft.find(helper, rotors).motors(RPM);
                craft.control(0, 0);
            }
        });
        helper.runAtTickTime(130, () -> {
            final Set<UUID> bodies = new HashSet<>();
            for (final Standing craft : crafts) {
                for (final UUID body : craft.whole(helper, spinning ? "copied while it turned" : "copied before it was assembled", blades).bodies) {
                    helper.assertTrue(bodies.add(body), craft + " has a body of another one");
                }
            }
            final List<ServerSubLevel> all = Copies.since(level, before);
            all.removeIf(body -> bodies.contains(body.getUniqueId()));
            nothingLeft(helper, all);
        });
        // the front of one after the other gets a signal
        for (int i = 0; i < crafts.size(); i++) {
            final int now = i;
            helper.runAtTickTime(132 + 32 * i, () -> crafts.forEach(craft -> craft.control(craft == crafts.get(now) ? 3 : 0, craft == crafts.get(now) ? 15 : 0)));
            helper.runAtTickTime(132 + 32 * i + 30, () -> {
                crafts.get(now).measure();
                crafts.forEach(craft -> helper.assertTrue(craft == crafts.get(now) || craft.isLevel(), "only " + crafts.get(now) + " got a signal, but the blades of " + craft + " moved"));
                crafts.get(now).like(helper, original);
            });
        }
        final int after = 132 + 32 * crafts.size();
        helper.runAtTickTime(after, () -> crafts.forEach(craft -> {
            craft.control(0, 0);
            craft.motors(0);
        }));
        helper.runAtTickTime(after + 25, () -> crafts.forEach(craft -> craft.takeApart(helper, built, middle)));
        helper.runAtTickTime(after + 27, () -> {
            nothingLeft(helper, Copies.since(level, before));
            end(helper, before, crafts);
        });
    }

    /**
     * @param bodies those that belong to no craft
     */
    private static void nothingLeft(final GameTestHelper helper, final List<ServerSubLevel> bodies) {
        final List<ItemStack> items = Copies.lying(helper);
        helper.assertTrue(bodies.isEmpty() && items.isEmpty(), bodies.size() + " bodies belong to no craft, these items lie about: " + items);
    }

    private static void tune(final Standing craft) {
        final ItemStack first = new ItemStack(Items.AMETHYST_SHARD, 1);
        craft.thrustRings.forEach(ring -> {
            ring.getPlus().setFrequency(true, first);
            ring.getPlus().setFrequency(false, new ItemStack(Items.STONE));
        });
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            craft.tiltRing.getLink(side).setFrequency(true, first);
            craft.tiltRing.getLink(side).setFrequency(false, Helicopter.mark(side));
        }
    }

    private static void end(final GameTestHelper helper, final Set<UUID> before, final List<Standing> crafts) {
        crafts.forEach(Standing::clear);
        Copies.since(helper.getLevel(), before).forEach(ServerSubLevel::markRemoved);
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------------------
    // a craft that landed

    @GameTest(template = FIELD, batch = "copy_ground_landed_left", timeoutTicks = 500)
    public static void aCraftThatLandedFacingLeft(final GameTestHelper helper) {
        raftLanded(helper, 1);
    }

    @GameTest(template = FIELD, batch = "copy_ground_landed_back", timeoutTicks = 500)
    public static void aCraftThatLandedFacingBack(final GameTestHelper helper) {
        raftLanded(helper, 2);
    }

    @GameTest(template = FIELD, batch = "copy_ground_landed_right", timeoutTicks = 500)
    public static void aCraftThatLandedFacingRight(final GameTestHelper helper) {
        raftLanded(helper, 3);
    }

    @GameTest(template = FIELD, batch = "copy_ground_tail_landed_left", timeoutTicks = 500)
    public static void aHelicopterThatLandedFacingLeft(final GameTestHelper helper) {
        tailLanded(helper, 1);
    }

    @GameTest(template = FIELD, batch = "copy_ground_tail_landed_back", timeoutTicks = 500)
    public static void aHelicopterThatLandedFacingBack(final GameTestHelper helper) {
        tailLanded(helper, 2);
    }

    @GameTest(template = FIELD, batch = "copy_ground_tail_landed_right", timeoutTicks = 500)
    public static void aHelicopterThatLandedFacingRight(final GameTestHelper helper) {
        tailLanded(helper, 3);
    }

    private static void raftLanded(final GameTestHelper helper, final int turns) {
        final Helicopter heli = CopyGameTests.raft(helper, 12, 12, 4);
        landed(helper, turns, heli::build, 2, 8, heli.at(-5, 0, -5), heli.at(5, 8, 5), heli.at(0, 0, 0));
    }

    private static void tailLanded(final GameTestHelper helper, final int turns) {
        final BlockPos ground = helper.absolutePos(new BlockPos(12, 0, 12));
        landed(helper, turns, () -> Drone.helicopter(helper, new BlockPos(12, 0, 12), false), 2, 8, ground.offset(-5, 1, -6), ground.offset(5, 9, 14), ground);
    }

    /**
     * It comes down facing another way, and the physics assembler puts it back into the world there.
     *
     * @param parts all its bodies
     * @param goal  where its assembler goes
     */
    private static void land(final GameTestHelper helper, final List<ServerSubLevel> parts, final BlockPos goal, final Placing placing) {
        final ServerLevel level = helper.getLevel();
        final ServerSubLevel craft = craftOf(helper, parts);
        final BlockPos at = assemblerOn(level, craft);
        final Vector3d stood = craft.logicalPose().transformPosition(new Vector3d(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5));
        final Quaterniond by = new Quaterniond().rotateY(Math.toRadians(90.0 * placing.turns)).mul(new Quaterniond(craft.logicalPose().orientation()).conjugate());
        for (final ServerSubLevel part : parts) {
            final Vector3d position = by.transform(new Vector3d(part.logicalPose().position()).sub(stood)).add(goal.getX() + 0.5, goal.getY() + 0.5, goal.getZ() + 0.5);
            final Quaterniond orientation = new Quaterniond(by).mul(part.logicalPose().orientation());
            part.logicalPose().position().set(position);
            part.logicalPose().orientation().set(orientation);
            still(part, position, orientation);
        }
        SimAssemblyHelper.disassembleSubLevel(level, craft, at, goal, placing.rotation(), false);
    }

    /**
     * Puts a body somewhere, and there it does not move.
     */
    private static void still(final ServerSubLevel part, final Vector3d position, final Quaterniond orientation) {
        final RigidBodyHandle body = RigidBodyHandle.of(part);
        body.teleport(position, orientation);
        body.addLinearAndAngularVelocity(body.getLinearVelocity(new Vector3d()).negate(), body.getAngularVelocity(new Vector3d()).negate());
    }

    private static ServerSubLevel craftOf(final GameTestHelper helper, final List<ServerSubLevel> parts) {
        for (final ServerSubLevel part : parts) {
            if (assemblerOn(helper.getLevel(), part) != null) {
                return part;
            }
        }
        helper.fail("the craft should be assembled");
        return null;
    }

    private static @Nullable BlockPos assemblerOn(final ServerLevel level, final ServerSubLevel body) {
        for (final BlockPos pos : DupeGameTests.blocksOf(level, body)) {
            if (level.getBlockEntity(pos) instanceof PhysicsAssemblerBlockEntity) {
                return pos.immutable();
            }
        }
        return null;
    }

    private static Quaterniond orientation(final ServerLevel level, final RotorMountBlockEntity mount) {
        return new Quaterniond(SubLevelContainer.getContainer(level).getSubLevel(mount.getSubLevelID()).logicalPose().orientation());
    }

    /**
     * The physics assembler puts it back into the world the way it stands, with its rotors still assembled. They go on turning there, are
     * taken apart and assembled again.
     */
    private static void landed(final GameTestHelper helper, final int turns, final Runnable build, final int rotors, final int blades,
                               final BlockPos low, final BlockPos high, final BlockPos middle) {
        FlightGameTests.open(helper);
        final ServerLevel level = helper.getLevel();
        final Set<UUID> before = new HashSet<>(Copies.all(level));
        final Placing placing = new Placing("the craft that landed", Vec3i.ZERO, turns, Mirror.NONE);
        final Standing original = new Standing(level, ORIGINAL, low, high, middle);
        final Standing back = new Standing(level, placing, low, high, middle);
        final Map<BlockPos, BlockState> built = new HashMap<>();
        final PhysicsAssemblerBlockEntity[] assembler = new PhysicsAssemblerBlockEntity[1];
        build.run();
        helper.runAtTickTime(2, () -> {
            built.putAll(blocks(level, low, high));
            tune(original.find(helper, rotors));
            original.motors(RPM);
            original.blocks.forEach(found -> assembler[0] = found instanceof final PhysicsAssemblerBlockEntity one ? one : assembler[0]);
        });
        helper.runAtTickTime(50, () -> original.control(3, 15));
        helper.runAtTickTime(80, () -> {
            original.measure();
            original.whole(helper, "before", blades);
            original.control(0, 0);
            original.motors(0);
        });
        helper.runAtTickTime(110, () -> assembler[0].assembleOrDisassemble());
        final Map<UUID, Quaterniond> stood = new HashMap<>();
        helper.runAtTickTime(116, () -> {
            final List<ServerSubLevel> parts = Copies.since(level, before);
            helper.assertTrue(parts.size() == 1 + rotors + blades, "the craft should be assembled, " + parts.size() + " bodies");
            land(helper, parts, placing.apply(assembler[0].getBlockPos(), middle), placing);
            back.find(helper, rotors).mounts.forEach(mount -> stood.put(mount.getSubLevelID(), orientation(level, mount)));
        });
        helper.runAtTickTime(130, () -> {
            // the servo of a rotor goes on from where the rotor stands
            for (final RotorMountBlockEntity mount : back.mounts) {
                final Quaterniond moved = stood.get(mount.getSubLevelID()).conjugate().mul(orientation(level, mount));
                final double by = Math.toDegrees(2.0 * Math.acos(Math.min(1.0, Math.abs(moved.w))));
                AeroSwashplate.LOGGER.info(String.format(Locale.ROOT, "[gametest] ground the craft that landed: a rotor moved by %.2f°", by));
                helper.assertTrue(by < 1.0, "a rotor that stood should not turn when the craft is put back, by " + by);
            }
            back.motors(RPM);
        });
        helper.runAtTickTime(180, () -> {
            back.whole(helper, "put back into the world", blades);
            helper.assertTrue(back.isLevel(), "its blades should be level again");
            back.control(3, 15);
        });
        helper.runAtTickTime(210, () -> {
            back.measure();
            back.like(helper, original);
            final Set<UUID> bodies = Copies.census(level, back.blocks).bodies;
            final List<ServerSubLevel> all = Copies.since(level, before);
            all.removeIf(body -> bodies.contains(body.getUniqueId()));
            nothingLeft(helper, all);
            back.control(0, 0);
            back.motors(0);
        });
        helper.runAtTickTime(235, () -> back.takeApart(helper, built, middle));
        helper.runAtTickTime(238, () -> {
            nothingLeft(helper, Copies.since(level, before));
            back.find(helper, rotors).motors(RPM);
        });
        helper.runAtTickTime(290, () -> {
            back.whole(helper, "assembled again", blades);
            back.control(3, 15);
        });
        helper.runAtTickTime(320, () -> {
            back.measure();
            back.like(helper, original);
            end(helper, before, List.of(back));
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // and is copied there

    @GameTest(template = FIELD, batch = "copy_ground_landed_left_copied", timeoutTicks = 500)
    public static void aSchematicOfACraftThatLandedFacingLeft(final GameTestHelper helper) {
        landedAndCopied(helper, 1, 0);
    }

    @GameTest(template = FIELD, batch = "copy_ground_landed_right_copied", timeoutTicks = 500)
    public static void aTurnedSchematicOfACraftThatLandedFacingRight(final GameTestHelper helper) {
        landedAndCopied(helper, 3, 3);
    }

    /**
     * Its rotors are still those from before it landed: their sides are others than those of the craft now. The copy has to know that, too.
     *
     * @param turns how it landed
     * @param more  how the copy is turned from that
     */
    private static void landedAndCopied(final GameTestHelper helper, final int turns, final int more) {
        FlightGameTests.open(helper);
        final Helicopter heli = CopyGameTests.raft(helper, 4, 12, 4);
        final int rotors = 2;
        final int blades = 8;
        final BlockPos low = heli.at(-5, 0, -5);
        final BlockPos high = heli.at(5, 8, 5);
        final BlockPos middle = heli.at(0, 0, 0);
        final Vec3i shift = new Vec3i(16, 0, 0);
        final ServerLevel level = helper.getLevel();
        final Set<UUID> before = new HashSet<>(Copies.all(level));
        final Placing placing = new Placing("the craft that landed", Vec3i.ZERO, turns, Mirror.NONE);
        final Standing original = new Standing(level, ORIGINAL, low, high, middle);
        final Standing back = new Standing(level, placing, low, high, middle);
        final Standing copy = new Standing(level, new Placing("its copy", shift, (turns + more) % 4, Mirror.NONE), low, high, middle);
        final Map<BlockPos, BlockState> built = new HashMap<>();
        final PhysicsAssemblerBlockEntity[] assembler = new PhysicsAssemblerBlockEntity[1];
        heli.build();
        // (one blade of each rotor looks different, to tell them apart)
        BlockPos.betweenClosed(low, high).forEach(pos -> {
            if (pos.getZ() < middle.getZ() && level.getBlockState(pos).is(SimBlocks.WHITE_SYMMETRIC_SAIL.get())) {
                level.setBlock(pos.immutable(), SimBlocks.DYED_SYMMETRIC_SAILS.get(DyeColor.RED).get().withPropertiesOf(level.getBlockState(pos)), 3);
            }
        });
        helper.runAtTickTime(2, () -> {
            built.putAll(blocks(level, low, high));
            tune(original.find(helper, rotors));
            original.motors(RPM);
            original.blocks.forEach(found -> assembler[0] = found instanceof final PhysicsAssemblerBlockEntity one ? one : assembler[0]);
        });
        helper.runAtTickTime(50, () -> original.control(3, 15));
        helper.runAtTickTime(80, () -> {
            original.measure();
            original.control(0, 0);
            original.motors(0);
        });
        helper.runAtTickTime(110, () -> assembler[0].assembleOrDisassemble());
        helper.runAtTickTime(116, () -> {
            land(helper, Copies.since(level, before), placing.apply(assembler[0].getBlockPos(), middle), placing);
            back.find(helper, rotors);
        });
        helper.runAtTickTime(130, () -> back.motors(RPM));
        helper.runAtTickTime(180, () -> {
            back.whole(helper, "put back into the world", blades);
            Copies.placeBox(level, Copies.saveBox(level, "landed", back.from, back.to, middle), shift, more, Mirror.NONE);
        });
        final List<Standing> both = List.of(back, copy);
        helper.runAtTickTime(190, () -> both.forEach(craft -> {
            craft.find(helper, rotors).motors(RPM);
            craft.control(0, 0);
        }));
        helper.runAtTickTime(250, () -> {
            both.forEach(craft -> craft.whole(helper, "after that", blades));
            both.forEach(craft -> craft.mounts.forEach(mount -> helper.assertTrue(mount.turnedSinceAssembly() == craft.placing.rotation(),
                    craft + " was turned by " + craft.placing.rotation() + " since its rotors were assembled, not by " + mount.turnedSinceAssembly())));
            copy.control(3, 15);
        });
        helper.runAtTickTime(282, () -> {
            copy.measure();
            helper.assertTrue(back.isLevel(), "only the copy got a signal");
            copy.like(helper, original);
            both.forEach(craft -> {
                craft.control(0, 0);
                craft.motors(0);
            });
        });
        helper.runAtTickTime(310, () -> both.forEach(craft -> craft.takeApart(helper, built, middle)));
        helper.runAtTickTime(312, () -> {
            nothingLeft(helper, Copies.since(level, before));
            end(helper, before, both);
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // and flies again

    @GameTest(template = FIELD, batch = "copy_ground_flies_left", timeoutTicks = 500)
    public static void aHelicopterThatLandedFacingLeftFliesAgain(final GameTestHelper helper) {
        fliesAgain(helper, 1);
    }

    @GameTest(template = FIELD, batch = "copy_ground_flies_back", timeoutTicks = 500)
    public static void aHelicopterThatLandedFacingBackFliesAgain(final GameTestHelper helper) {
        fliesAgain(helper, 2);
    }

    @GameTest(template = FIELD, batch = "copy_ground_flies_right", timeoutTicks = 500)
    public static void aHelicopterThatLandedFacingRightFliesAgain(final GameTestHelper helper) {
        fliesAgain(helper, 3);
    }

    /**
     * It flies, lands facing another way, is put back into the world and assembled again. Its rotors stay assembled all the time. By the
     * same signals it does the same again, seen from the craft. Both flights begin in the air: a craft that is assembled drops onto the
     * ground, and jumps off again another way each time.
     */
    private static void fliesAgain(final GameTestHelper helper, final int turns) {
        FlightGameTests.open(helper);
        final ServerLevel level = helper.getLevel();
        final Set<UUID> before = new HashSet<>(Copies.all(level));
        final BlockPos middle = helper.absolutePos(new BlockPos(12, 0, 12));
        final BlockPos low = middle.offset(-5, 1, -6);
        final BlockPos high = middle.offset(5, 9, 14);
        final Standing original = new Standing(level, ORIGINAL, low, high, middle);
        final Standing back = new Standing(level, new Placing("the helicopter that landed", Vec3i.ZERO, turns, Mirror.NONE), low, high, middle);
        final PhysicsAssemblerBlockEntity[] assembler = new PhysicsAssemblerBlockEntity[1];
        final Vector3d[][] moved = new Vector3d[2][];
        Drone.helicopter(helper, new BlockPos(12, 0, 12), false);
        helper.runAtTickTime(2, () -> {
            tune(original.find(helper, 2));
            original.motors(2 * RPM);
            original.blocks.forEach(found -> assembler[0] = found instanceof final PhysicsAssemblerBlockEntity one ? one : assembler[0]);
        });
        for (int flight = 0; flight < 2; flight++) {
            final int now = flight;
            final Standing craft = flight == 0 ? original : back;
            helper.runAtTickTime(50 + 120 * flight, () -> ((PhysicsAssemblerBlockEntity) level.getBlockEntity(craft.placing.apply(assembler[0].getBlockPos(), middle))).assembleOrDisassemble());
            helper.runAtTickTime(56 + 120 * flight, () -> {
                craft.find(helper, 2, Copies.on(craftOf(helper, Copies.since(level, before)))).control(12, 5);
                for (final ServerSubLevel part : Copies.since(level, before)) {
                    still(part, new Vector3d(part.logicalPose().position()).add(0.0, 20.0, 0.0), new Quaterniond(part.logicalPose().orientation()));
                }
            });
            helper.runAtTickTime(116 + 120 * flight, () -> {
                final List<ServerSubLevel> parts = Copies.since(level, before);
                final ServerSubLevel body = craftOf(helper, parts);
                moved[now] = moving(body, craft.placing);
                AeroSwashplate.LOGGER.info(String.format(Locale.ROOT, "[gametest] ground %s flies: speed %.3f %.3f %.3f m/s, turns %.4f %.4f %.4f rad/s, thrust %.0f and %.0f", craft, moved[now][0].x, moved[now][0].y,
                        moved[now][0].z, moved[now][1].x, moved[now][1].y, moved[now][1].z, craft.mounts.get(0).getRotorThrust(), craft.mounts.get(1).getRotorThrust()));
                helper.assertTrue(moved[now][0].y > 1.0, craft + " should take off");
                craft.control(0, 0);
                if (now == 0) {
                    land(helper, parts, back.placing.apply(assembler[0].getBlockPos(), middle), back.placing);
                }
            });
        }
        helper.runAtTickTime(240, () -> {
            final double speed = moved[0][0].distance(moved[1][0]);
            final double turning = moved[0][1].distance(moved[1][1]);
            helper.assertTrue(speed < 0.03 && turning < 0.002,
                    String.format(Locale.ROOT, "it should do the same again, but its speed is off by %.3f m/s, its turning by %.4f rad/s", speed, turning));
            Copies.since(level, before).forEach(ServerSubLevel::markRemoved);
            helper.succeed();
        });
    }

    /**
     * @return how fast it goes and turns, seen from the craft before it was turned
     */
    private static Vector3d[] moving(final ServerSubLevel craft, final Placing placing) {
        final RigidBodyHandle body = RigidBodyHandle.of(craft);
        final Vector3d[] moving = {body.getLinearVelocity(new Vector3d()), body.getAngularVelocity(new Vector3d())};
        for (final Vector3d one : moving) {
            craft.logicalPose().transformNormalInverse(one).rotateY(Math.toRadians(-90.0 * placing.turns));
        }
        return moving;
    }
}
