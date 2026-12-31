package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.index.SimBlocks;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * A coaxial helicopter for the stress tests, built from blocks like a player builds one and assembled by its physics
 * assembler: a cabin of 5 x 7 blocks on skids with a tail boom and fins, a motor in the roof, the mast with the tilt and
 * the thrust ring, two rotors of four blades and the repeater ring between them, all glued.
 */
final class Helicopter {
    private static final BlockState HULL = Blocks.SPRUCE_PLANKS.defaultBlockState();

    /**
     * The test it is part of, null outside of one
     */
    final @Nullable GameTestHelper helper;
    final ServerLevel level;
    /**
     * Where the middle of the craft stands on the ground (absolute)
     */
    BlockPos ground;
    final int bladeLength;
    final boolean tail;
    /**
     * With a deck of iron around the cabin, 13 x 13 blocks, that weighs many times as much as the rest
     */
    boolean deck;
    /**
     * A powered gearshift between the rotors turns the upper one the other way, not the repeater ring, and the upper rotor
     * is built exactly like the lower one
     */
    boolean gearshift;
    /**
     * A raft instead of the cabin: a deck of one layer with the devices standing on it in the open, and both rotors right at the
     * repeater ring
     */
    boolean raft;

    // the assembled craft
    ServerSubLevel craft;
    final List<RotorMountBlockEntity> mounts = new ArrayList<>();
    UpperRingBlockEntity thrustRing;
    SwashplateBlockEntity tiltRing;
    RepeaterRingBlockEntity repeater;
    CreativeMotorBlockEntity motor;
    PhysicsAssemblerBlockEntity assembler;

    /**
     * @param ground      the block the middle of the craft stands on, relative to the test
     * @param bladeLength sails per blade
     * @param tail        with a tail boom (its weight balanced in the nose only roughly, like a player does it), without it
     *                    the craft is the same to the front and to the back
     */
    Helicopter(final GameTestHelper helper, final BlockPos ground, final int bladeLength, final boolean tail) {
        this(helper, helper.getLevel(), helper.absolutePos(ground), bladeLength, tail);
    }

    /**
     * Outside of a test, on a block of the world.
     */
    Helicopter(final ServerLevel level, final BlockPos ground, final int bladeLength, final boolean tail) {
        this(null, level, ground, bladeLength, tail);
    }

    private Helicopter(@Nullable final GameTestHelper helper, final ServerLevel level, final BlockPos ground, final int bladeLength, final boolean tail) {
        this.helper = helper;
        this.level = level;
        this.ground = ground;
        this.bladeLength = bladeLength;
        this.tail = tail;
    }

    private void require(final boolean condition, final String message) {
        if (this.helper != null) {
            this.helper.assertTrue(condition, message);
        } else if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    BlockPos at(final int x, final int y, final int z) {
        return this.ground.offset(x, y, z);
    }

    /**
     * @return height of the motor above the ground; the tilt ring, the thrust ring and the lower rotor stand on it
     */
    private int motorHeight() {
        return this.raft ? 1 : 3;
    }

    private int repeaterHeight() {
        return this.motorHeight() + (this.raft ? 4 : 6);
    }

    /**
     * @return heights of the blocks of the rotor head: tilt ring, thrust ring, lower rotor, repeater ring, upper rotor
     */
    int[] headHeights() {
        final int motor = this.motorHeight();
        return new int[]{motor + 1, motor + 2, motor + 3, this.repeaterHeight(), this.repeaterHeight() + 1};
    }

    /**
     * @return where the physics assembler stands
     */
    private BlockPos assemblerPos() {
        return this.raft ? this.at(2, 1, 2) : this.at(0, 2, 0);
    }

    void put(final int x, final int y, final int z, final BlockState state) {
        this.level.setBlock(this.at(x, y, z), state, 3);
    }

    /**
     * Puts the blocks, glue and pitch links in place.
     */
    Helicopter build() {
        final int motor = this.motorHeight();
        final int lower = motor + 3;
        final int repeaterAt = this.repeaterHeight();
        final int upper = repeaterAt + 1;
        if (this.raft) {
            this.buildRaft();
        } else {
            this.buildCabin();
        }
        this.put(0, motor, 0, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP));
        ((CreativeMotorBlockEntity) this.level.getBlockEntity(this.at(0, motor, 0))).getBehaviour(ScrollValueBehaviour.TYPE).setValue(0);
        this.level.setBlock(this.assemblerPos(), SimBlocks.PHYSICS_ASSEMBLER.getDefaultState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH), 3);

        final BlockState shaft = AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y);
        this.put(0, motor + 1, 0, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        this.put(0, motor + 2, 0, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        this.put(0, lower, 0, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        for (int y = lower + 1; y < repeaterAt; y++) {
            this.put(0, y, 0, shaft);
        }
        if (this.gearshift) {
            this.put(1, lower + 2, 0, Blocks.REDSTONE_BLOCK.defaultBlockState());
            this.put(0, lower + 2, 0, AllBlocks.GEARSHIFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y)
                    .setValue(BlockStateProperties.POWERED, true));
        }
        this.put(0, repeaterAt, 0, AeroRegistry.REPEATER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        this.put(0, upper, 0, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        final UpperRingBlockEntity thrust = (UpperRingBlockEntity) this.level.getBlockEntity(this.at(0, motor + 2, 0));
        final RepeaterRingBlockEntity between = (RepeaterRingBlockEntity) this.level.getBlockEntity(this.at(0, repeaterAt, 0));
        between.setReversing(!this.gearshift);

        // the blades, their connectors on the leading edges: the upper rotor is the mirror image of the lower one
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (final int height : new int[]{lower, upper}) {
                final BlockPos mount = this.at(0, height, 0);
                for (int r = 1; r <= this.bladeLength; r++) {
                    this.level.setBlock(mount.relative(side, r), LinkageGameTests.sail(), 3);
                }
                final Direction edge = height == lower || this.gearshift ? side.getCounterClockWise() : side.getClockWise();
                final BlockPos connector = mount.relative(side, 2).relative(edge);
                this.level.setBlock(connector, LinkageGameTests.connector(edge), 3);
                final LinkManager.Result result = LinkManager.connect((LinkConnectorBlockEntity) this.level.getBlockEntity(connector),
                        height == lower ? thrust : between);
                this.require(result == LinkManager.Result.OK, "the pitch link should hold, " + result);
                HardStressGameTests.glue(this.level, mount, mount.relative(side, this.bladeLength));
                HardStressGameTests.glue(this.level, mount.relative(side, 2), connector);
            }
        }
        HardStressGameTests.glue(this.level, this.at(0, motor, 0), this.at(0, upper, 0));
        if (this.gearshift) {
            HardStressGameTests.glue(this.level, this.at(0, lower + 2, 0), this.at(1, lower + 2, 0));
        }
        return this;
    }

    /**
     * A deck of 5 x 6 blocks and a step to the east. What stands on it in the way of devices is up to the test.
     */
    private void buildRaft() {
        for (int x = -2; x <= 2; x++) {
            for (int z = -3; z <= 2; z++) {
                this.put(x, 0, z, HULL);
            }
        }
        this.put(3, 0, 1, HULL);
        HardStressGameTests.glue(this.level, this.at(-2, 0, -4), this.at(3, 2, 2));
    }

    /**
     * On skids, with a tail boom and fins if there is to be a tail.
     */
    private void buildCabin() {
        final int roof = this.motorHeight();
        for (int z = -2; z <= 2; z++) {
            this.put(-2, 0, z, HULL);
            this.put(2, 0, z, HULL);
        }
        for (int x = -2; x <= 2; x++) {
            for (int z = -3; z <= 3; z++) {
                this.put(x, 1, z, HULL);
                final boolean edge = Math.abs(x) == 2 || Math.abs(z) == 3;
                if (edge) {
                    this.put(x, 2, z, this.tail && z > 0 ? HULL : Blocks.GLASS.defaultBlockState());
                }
                if (x != 0 || z != 0) {
                    this.put(x, roof, z, HULL);
                }
            }
        }
        if (this.tail) {
            for (int z = 4; z <= 8; z++) {
                this.put(0, roof, z, HULL);
            }
            this.put(0, roof - 1, 8, HULL);
            this.put(0, roof + 1, 8, HULL);
            // weight in the nose
            this.put(-1, 2, -2, Blocks.IRON_BLOCK.defaultBlockState());
            this.put(1, 2, -2, Blocks.IRON_BLOCK.defaultBlockState());
        }
        if (this.deck) {
            for (int x = -6; x <= 6; x++) {
                for (int z = -6; z <= 6; z++) {
                    if (Math.abs(x) > 2 || Math.abs(z) > 3) {
                        this.put(x, 1, z, Blocks.IRON_BLOCK.defaultBlockState());
                    }
                }
            }
            HardStressGameTests.glue(this.level, this.at(-6, 1, -6), this.at(6, 1, 6));
        }
        HardStressGameTests.glue(this.level, this.at(-2, 0, -3), this.at(2, roof, 3));
        if (this.tail) {
            HardStressGameTests.glue(this.level, this.at(0, roof - 1, 3), this.at(0, roof + 1, 8));
        }
    }

    /**
     * Frequencies of its own on the rings, for the remote control.
     */
    Helicopter tune(final int id) {
        final ItemStack first = new ItemStack(BuiltInRegistries.ITEM.byId(20 + id));
        this.thrustRing.getPlus().setFrequency(true, first);
        this.thrustRing.getPlus().setFrequency(false, new ItemStack(Items.STONE));
        this.thrustRing.getMinus().setFrequency(true, first);
        this.thrustRing.getMinus().setFrequency(false, new ItemStack(Items.LAPIS_LAZULI));
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            this.tiltRing.getLink(side).setFrequency(true, first);
            this.tiltRing.getLink(side).setFrequency(false, mark(side));
        }
        this.repeater.getPlus().setFrequency(true, first);
        this.repeater.getPlus().setFrequency(false, new ItemStack(Items.EMERALD));
        this.repeater.getMinus().setFrequency(true, first);
        this.repeater.getMinus().setFrequency(false, new ItemStack(Items.REDSTONE));
        return this;
    }

    /**
     * @return what tells the frequency of a side of the tilt ring from those of the others
     */
    static ItemStack mark(final Direction side) {
        return new ItemStack(switch (side) {
            case NORTH -> Items.APPLE;
            case EAST -> Items.STICK;
            case SOUTH -> Items.COAL;
            default -> Items.BONE;
        });
    }

    /**
     * Pulls the lever of the physics assembler on the ground.
     */
    void assemble() {
        ((PhysicsAssemblerBlockEntity) this.level.getBlockEntity(this.assemblerPos())).assembleOrDisassemble();
    }

    /**
     * Finds the craft and its parts after {@link #assemble}.
     */
    Helicopter find() {
        this.craft = null;
        for (final SubLevel subLevel : SubLevelContainer.getContainer(this.level).getAllSubLevels()) {
            if (!subLevel.isRemoved() && subLevel instanceof final ServerSubLevel found && found.logicalPose().position().distance(
                    this.ground.getX() + 0.5, this.ground.getY() + 3.0, this.ground.getZ() + 0.5) < 4.0
                    && (this.craft == null || found.getMassTracker().getMass() > this.craft.getMassTracker().getMass())) {
                this.craft = found;
            }
        }
        this.require(this.craft != null, "the craft should be assembled at " + this.ground + ", the assembler says "
                + (this.level.getBlockEntity(this.assemblerPos()) instanceof final PhysicsAssemblerBlockEntity left ? left.getLastAssemblyException() : "nothing, it is gone")
                + ", there are only " + SubLevelContainer.getContainer(this.level).getAllSubLevels().stream().map(one -> one.logicalPose().position()).toList());
        return this.findParts();
    }

    Helicopter findParts() {
        this.mounts.clear();
        this.thrustRing = null;
        this.tiltRing = null;
        this.repeater = null;
        this.motor = null;
        this.assembler = null;
        for (final PlotChunkHolder holder : this.craft.getPlot().getLoadedChunks()) {
            for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                switch (blockEntity) {
                    case final RotorMountBlockEntity found -> this.mounts.add(found);
                    case final UpperRingBlockEntity found -> this.thrustRing = found;
                    case final SwashplateBlockEntity found -> this.tiltRing = found;
                    case final RepeaterRingBlockEntity found -> this.repeater = found;
                    case final CreativeMotorBlockEntity found -> this.motor = found;
                    case final PhysicsAssemblerBlockEntity found -> this.assembler = found;
                    default -> {
                    }
                }
            }
        }
        this.mounts.sort(Comparator.comparingInt(m -> m.getBlockPos().getY()));
        this.require(this.mounts.size() == 2 && this.thrustRing != null && this.tiltRing != null && this.repeater != null
                && this.motor != null && this.assembler != null, "the rings, mounts, the motor and the assembler should be on the craft, got "
                + this.mounts.size() + " mounts, " + this.thrustRing + ", " + this.tiltRing + ", " + this.repeater + ", " + this.motor + ", " + this.assembler);
        return this;
    }

    /**
     * @return what is set on the rings, as they would save it
     */
    String settings() {
        return (this.tiltRing.isHoldingAngle() ? "hold " : "cyclic ") + range(this.tiltRing) + ", collective " + range(this.thrustRing)
                + ", reversing " + this.repeater.isReversing();
    }

    private static int range(final BlockEntity ring) {
        final var saved = ring.saveWithoutMetadata(ring.getLevel().registryAccess());
        return saved.getAllKeys().stream().filter(key -> key.contains("PitchRange")).mapToInt(saved::getInt).findFirst().orElse(Integer.MIN_VALUE);
    }

    void motor(final int rpm) {
        this.motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
    }

    /**
     * Signals of the remote: thrust -15..15, tilt to the four sides 0..15, differential -15..15.
     */
    void control(final int thrust, final int north, final int east, final int south, final int west, final int differential) {
        HardStressGameTests.receive(this.thrustRing.getPlus(), Math.max(0, thrust));
        HardStressGameTests.receive(this.thrustRing.getMinus(), Math.max(0, -thrust));
        HardStressGameTests.receive(this.tiltRing.getLink(Direction.NORTH), north);
        HardStressGameTests.receive(this.tiltRing.getLink(Direction.EAST), east);
        HardStressGameTests.receive(this.tiltRing.getLink(Direction.SOUTH), south);
        HardStressGameTests.receive(this.tiltRing.getLink(Direction.WEST), west);
        HardStressGameTests.receive(this.repeater.getPlus(), Math.max(0, differential));
        HardStressGameTests.receive(this.repeater.getMinus(), Math.max(0, -differential));
    }

    void lift(final double height) {
        AngleHoldGameTests.lift(this.level, this.craft, this.mounts, height);
    }

    /**
     * @return the craft and the hubs of its rotors; the blades have their mass on the craft
     */
    List<ServerSubLevel> bodies() {
        final List<ServerSubLevel> bodies = new ArrayList<>(List.of(this.craft));
        for (final RotorMountBlockEntity mount : this.mounts) {
            if (mount.getSubLevelID() != null && SubLevelContainer.getContainer(this.level).getSubLevel(mount.getSubLevelID()) instanceof final ServerSubLevel rotor) {
                bodies.add(rotor);
            }
        }
        return bodies;
    }

    /**
     * Takes all of the craft out of the world, with its rotors and their blades.
     */
    void remove() {
        final SubLevelContainer container = SubLevelContainer.getContainer(this.level);
        for (final ServerSubLevel part : this.parts()) {
            if (!part.isRemoved()) {
                container.removeSubLevel(part, SubLevelRemovalReason.REMOVED);
            }
        }
    }

    /**
     * @return the craft, the hubs of its rotors and their blades
     */
    List<ServerSubLevel> parts() {
        final SubLevelContainer container = SubLevelContainer.getContainer(this.level);
        final List<ServerSubLevel> parts = this.bodies();
        for (final RotorMountBlockEntity mount : this.mounts) {
            if (mount.getHub() != null) {
                mount.getHub().getHinges().forEach(hinge -> {
                    if (container.getSubLevel(hinge.blade()) instanceof final ServerSubLevel blade) {
                        parts.add(blade);
                    }
                });
            }
        }
        return parts;
    }

    double mass() {
        return this.bodies().stream().mapToDouble(body -> body.getMassTracker().getMass()).sum();
    }

    Vector3d position() {
        return new Vector3d(this.craft.logicalPose().position());
    }

    Vector3d velocity() {
        return RigidBodyHandle.of(this.craft).getLinearVelocity(new Vector3d());
    }

    /**
     * Rate of turning in the frame of the craft [rad/s]
     */
    Vector3d rate() {
        return this.craft.logicalPose().transformNormalInverse(RigidBodyHandle.of(this.craft).getAngularVelocity(new Vector3d()));
    }

    /**
     * Where the craft leans, in its own frame: x to the east, z to the south [deg]
     */
    Vector3d lean() {
        final Vector3d up = this.craft.logicalPose().transformNormalInverse(new Vector3d(0.0, 1.0, 0.0));
        final double tilt = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, up.y))));
        final Vector3d lean = new Vector3d(-up.x, 0.0, -up.z);
        return lean.lengthSquared() > 1.0e-12 ? lean.normalize(tilt) : lean.zero();
    }

    /**
     * How the craft holds together and what it did, watched every tick.
     */
    final class Watch {
        double pitchError;
        double gap;
        double offAxis;
        double frameError;
        double yaw;
        double mostYaw;
        double mostTilt;
        double mostRate;
        double mostSpeed;
        boolean finite = true;
        boolean torn;
        private final Quaterniond last = new Quaterniond(Helicopter.this.craft.logicalPose().orientation());

        void tick() {
            final var q = Helicopter.this.craft.logicalPose().orientation();
            final var p = Helicopter.this.craft.logicalPose().position();
            if (!Double.isFinite(q.w()) || !Double.isFinite(p.x()) || !Double.isFinite(p.y()) || !Double.isFinite(p.z())) {
                this.finite = false;
                return;
            }
            final Quaterniond step = new Quaterniond(this.last).conjugate().mul(q);
            this.last.set(q);
            this.yaw += Math.toDegrees(2.0 * Math.atan2(step.y * Math.signum(step.w), Math.abs(step.w)));
            this.mostYaw = Math.max(this.mostYaw, Math.abs(this.yaw));
            this.mostTilt = Math.max(this.mostTilt, Helicopter.this.lean().length());
            this.mostRate = Math.max(this.mostRate, Helicopter.this.rate().length());
            this.mostSpeed = Math.max(this.mostSpeed, Helicopter.this.velocity().length());
            final SubLevelContainer container = SubLevelContainer.getContainer(Helicopter.this.level);
            for (final RotorMountBlockEntity mount : Helicopter.this.mounts) {
                final RotorMountHubBlockEntity hub = mount.getHub();
                final SubLevel rotor = mount.getSubLevelID() != null ? container.getSubLevel(mount.getSubLevelID()) : null;
                if (hub == null || rotor == null) {
                    this.torn = this.torn || mount.isAssembled();
                    continue;
                }
                final double frame = mount.craftFrameError();
                this.frameError = Math.max(this.frameError, Double.isNaN(frame) ? Double.POSITIVE_INFINITY : frame);
                for (final BladeHinge hinge : hub.getHinges()) {
                    final SubLevel blade = container.getSubLevel(hinge.blade());
                    if (blade == null) {
                        this.torn = true;
                        continue;
                    }
                    final double error = Math.toDegrees(Math.abs(hinge.angle() - hub.measuredAngle(hinge)));
                    this.pitchError = Math.max(this.pitchError, Double.isNaN(error) ? 90.0 : error);
                    this.gap = Math.max(this.gap, rotor.logicalPose().transformPosition(hinge.rotorAnchor())
                            .distance(blade.logicalPose().transformPosition(hinge.bladeAnchor())));
                    final Vector3d axis = new Vector3d(hinge.side().getStepX(), hinge.side().getStepY(), hinge.side().getStepZ());
                    this.offAxis = Math.max(this.offAxis, Math.toDegrees(rotor.logicalPose().transformNormal(new Vector3d(axis))
                            .angle(blade.logicalPose().transformNormal(new Vector3d(axis)))));
                }
            }
        }

        /**
         * The craft holds together: finite numbers, every blade on its hinge and at its pitch.
         */
        void sound(final String what) {
            Helicopter.this.require(this.finite, what + ": the physics went out of bounds");
            Helicopter.this.require(!this.torn && this.pitchError < 3.0 && this.gap < 0.1 && this.offAxis < 3.0 && this.frameError < 0.3,
                    what + ": every blade should stay on its hinge and at its pitch, " + this);
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "turned %.2f° (at most %.2f°), leaned %.1f° at most, rate %.2f rad/s, speed %.1f at most; blades: pitch error %.2f°, gap %.3f, off the hinge %.2f°, rotor off its frame %.3f%s",
                    this.yaw, this.mostYaw, this.mostTilt, this.mostRate, this.mostSpeed, this.pitchError, this.gap, this.offAxis, this.frameError,
                    this.torn ? ", TORN" : "");
        }
    }

    int links() {
        int links = 0;
        for (final RotorMountBlockEntity mount : this.mounts) {
            if (mount.getHub() == null) {
                continue;
            }
            for (final BladeHinge hinge : mount.getHub().getHinges()) {
                links += hinge.isDriven() ? 1 : 0;
            }
        }
        return links;
    }

    static boolean onCraft(final BlockEntity blockEntity) {
        return Sable.HELPER.getContaining(blockEntity) != null;
    }
}
