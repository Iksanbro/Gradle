package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.index.SimBlocks;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlock;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A craft with several rotors, each on a motor of its own with a thrust ring: a drone with four arms, or a helicopter with a tail rotor.
 */
final class Drone {
    private static final BlockState HULL = Blocks.OAK_PLANKS.defaultBlockState();
    /**
     * The analog bearing of {@link #nacelle}
     */
    static final BlockPos BEARING = new BlockPos(2, 3, 0);

    /**
     * A motor with its rings and one rotor.
     *
     * @param motor       from the middle of the craft on the ground
     * @param mast        where it faces, along an axis of the world and not against it
     * @param sails       of each of its four blades
     * @param rightHanded its way round
     * @param tilting     with a tilt ring under the thrust ring
     * @param range       of the thrust ring [deg]
     * @param both        whether that can go as far the other way
     */
    record Head(BlockPos motor, Direction mast, int sails, boolean rightHanded, boolean tilting, int range, boolean both) {
        BlockPos thrustRing() {
            return this.motor.relative(this.mast, this.tilting ? 2 : 1);
        }

        BlockPos mount() {
            return this.thrustRing().relative(this.mast);
        }

        /**
         * @return the block a flight computer knows the head by
         */
        BlockPos link() {
            return this.motor.relative(this.mast);
        }
    }

    final GameTestHelper helper;
    final ServerLevel level;
    final BlockPos ground;
    final List<Head> heads = new ArrayList<>();
    ServerSubLevel craft;
    private BlockPos plot = BlockPos.ZERO;

    private Drone(final GameTestHelper helper, final BlockPos ground) {
        this.helper = helper;
        this.level = helper.getLevel();
        this.ground = helper.absolutePos(ground);
    }

    /**
     * Four arms. The rotors of opposite arms turn alike, the other two the other way round.
     */
    static Drone quadcopter(final GameTestHelper helper, final BlockPos ground, final boolean tilting) {
        final Drone drone = new Drone(helper, ground);
        drone.cabin(2);
        for (final Direction arm : Direction.Plane.HORIZONTAL) {
            final BlockPos end = new BlockPos(0, 1, 0).relative(arm, 6);
            drone.beam(new BlockPos(0, 1, 0).relative(arm, 2), end);
            drone.beam(end.below(), end.below());
            HardStressGameTests.glue(drone.level, drone.at(0, 1, 0), drone.at(end));
            HardStressGameTests.glue(drone.level, drone.at(end.below()), drone.at(end.above()));
            drone.put(new Head(end.above(), Direction.UP, 3, arm.getAxis() == Direction.Axis.Z, tilting, 5, false));
        }
        return drone;
    }

    /**
     * One rotor on the cabin, and one across at the end of a long tail that pushes it round.
     *
     * @param reversible whether the tail rotor pushes both ways
     */
    static Drone helicopter(final GameTestHelper helper, final BlockPos ground, final boolean reversible) {
        final Drone drone = new Drone(helper, ground);
        drone.cabin(3);
        drone.beam(new BlockPos(0, 3, 2), new BlockPos(0, 3, 9));
        HardStressGameTests.glue(drone.level, drone.at(0, 3, 0), drone.at(0, 3, 10));
        // weight in the nose
        for (int z = 2; z <= 5; z++) {
            drone.level.setBlock(drone.at(0, 1, -z), Blocks.IRON_BLOCK.defaultBlockState(), 3);
        }
        HardStressGameTests.glue(drone.level, drone.at(0, 1, -5), drone.at(0, 1, 0));
        drone.put(new Head(new BlockPos(0, 3, 0), Direction.UP, 4, true, true, 10, false));
        drone.put(new Head(new BlockPos(0, 3, 10), Direction.EAST, 2, true, false, 10, reversible));
        return drone;
    }

    /**
     * One rotor in front of an analog bearing on the side of the cabin, on a deck of iron that stays where it is.
     */
    static Drone nacelle(final GameTestHelper helper, final BlockPos ground) {
        final Drone drone = new Drone(helper, ground);
        BlockPos.betweenClosed(-3, 1, -3, 3, 1, 3).forEach(pos -> drone.level.setBlock(drone.at(pos), Blocks.IRON_BLOCK.defaultBlockState(), 3));
        HardStressGameTests.glue(drone.level, drone.at(-3, 1, -3), drone.at(3, 1, 3));
        drone.cabin(3);
        drone.level.setBlock(drone.at(BEARING), AnalogBearingBlock.withMark(AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState(), Direction.EAST, Direction.UP), 3);
        HardStressGameTests.glue(drone.level, drone.at(0, 3, 0), drone.at(BEARING.east()));
        drone.put(new Head(BEARING.east(), Direction.UP, 3, true, false, 5, false));
        return drone;
    }

    /**
     * A floor, the assembler and room for the computer, and a roof.
     */
    private void cabin(final int height) {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                this.level.setBlock(this.at(x, 1, z), HULL, 3);
                if (height > 2) {
                    this.level.setBlock(this.at(x, height, z), HULL, 3);
                }
            }
        }
        this.level.setBlock(this.at(0, 2, 1), SimBlocks.PHYSICS_ASSEMBLER.getDefaultState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH), 3);
        HardStressGameTests.glue(this.level, this.at(-1, 1, -1), this.at(1, height, 1));
    }

    private void beam(final BlockPos from, final BlockPos to) {
        BlockPos.betweenClosed(from, to).forEach(pos -> this.level.setBlock(this.at(pos), HULL, 3));
    }

    private void put(final Head head) {
        this.heads.add(head);
        final Direction.Axis axis = head.mast.getAxis();
        this.level.setBlock(this.at(head.motor), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, head.mast), 3);
        ((CreativeMotorBlockEntity) this.level.getBlockEntity(this.at(head.motor))).getBehaviour(ScrollValueBehaviour.TYPE).setValue(0);
        if (head.tilting) {
            this.level.setBlock(this.at(head.link()), AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, axis), 3);
        }
        this.level.setBlock(this.at(head.thrustRing()), AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, axis), 3);
        final BlockPos mount = this.at(head.mount());
        this.level.setBlock(mount, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, head.mast), 3);
        HardStressGameTests.glue(this.level, this.at(head.motor), mount);
        final UpperRingBlockEntity ring = (UpperRingBlockEntity) this.level.getBlockEntity(this.at(head.thrustRing()));
        for (final Direction side : Direction.values()) {
            if (side.getAxis() == axis) {
                continue;
            }
            for (int r = 1; r <= head.sails; r++) {
                // (the cloth of a sail lies across the mast)
                this.level.setBlock(mount.relative(side, r), LinkageGameTests.sail().setValue(RotatedPillarBlock.AXIS, axis), 3);
            }
            // on the leading edge
            final Vec3i ahead = head.mast.getNormal().cross(side.getNormal());
            final Direction edge = Direction.getNearest(ahead.getX(), ahead.getY(), ahead.getZ());
            final Direction facing = head.rightHanded ? edge : edge.getOpposite();
            final BlockPos connector = mount.relative(side, 2).relative(facing);
            this.level.setBlock(connector, LinkageGameTests.connector(facing), 3);
            final LinkManager.Result result = LinkManager.connect((LinkConnectorBlockEntity) this.level.getBlockEntity(connector), ring);
            this.helper.assertTrue(result == LinkManager.Result.OK, "the pitch link should hold, " + result);
            HardStressGameTests.glue(this.level, mount, mount.relative(side, head.sails));
            HardStressGameTests.glue(this.level, mount.relative(side, 2), connector);
        }
    }

    BlockPos at(final int x, final int y, final int z) {
        return this.ground.offset(x, y, z);
    }

    private BlockPos at(final BlockPos pos) {
        return this.ground.offset(pos);
    }

    /**
     * @return a block of the assembled craft
     */
    BlockPos on(final BlockPos pos) {
        return this.at(pos).offset(this.plot);
    }

    UpperRingBlockEntity thrustRing(final Head head) {
        return (UpperRingBlockEntity) this.level.getBlockEntity(this.on(head.thrustRing()));
    }

    RotorMountBlockEntity mount(final Head head) {
        return (RotorMountBlockEntity) this.level.getBlockEntity(this.on(head.mount()));
    }

    void assemble() {
        ((PhysicsAssemblerBlockEntity) this.level.getBlockEntity(this.at(0, 2, 1))).assembleOrDisassemble();
    }

    void find() {
        this.craft = null;
        for (final SubLevel subLevel : SubLevelContainer.getContainer(this.level).getAllSubLevels()) {
            if (!subLevel.isRemoved() && subLevel instanceof final ServerSubLevel found
                    && (this.craft == null || found.getMassTracker().getMass() > this.craft.getMassTracker().getMass())) {
                this.craft = found;
            }
        }
        this.helper.assertTrue(this.craft != null, "the drone should be assembled");
        for (final PlotChunkHolder holder : this.craft.getPlot().getLoadedChunks()) {
            for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                if (blockEntity instanceof PhysicsAssemblerBlockEntity) {
                    this.plot = blockEntity.getBlockPos().subtract(this.at(0, 2, 1));
                }
            }
        }
        for (final Head head : this.heads) {
            this.helper.assertTrue(this.thrustRing(head) != null && this.mount(head) != null, "the drone should be complete");
            this.thrustRing(head).setPitchRange(head.range);
            this.thrustRing(head).setRangeMode(head.both ? UpperRingBlockEntity.RangeMode.BOTH : UpperRingBlockEntity.RangeMode.UP);
        }
    }

    AnalogBearingBlockEntity bearing() {
        return (AnalogBearingBlockEntity) this.level.getBlockEntity(this.on(BEARING));
    }

    /**
     * @return the thrust ring on what the bearing has turned
     */
    UpperRingBlockEntity ringOnBearing() {
        final SubLevel load = this.bearing().getSubLevelID() != null ? SubLevelContainer.getContainer(this.level).getSubLevel(this.bearing().getSubLevelID()) : null;
        this.helper.assertTrue(load != null, "the bearing should have its load");
        for (final BlockPos pos : DupeGameTests.blocksOf(this.level, load)) {
            if (this.level.getBlockEntity(pos) instanceof final UpperRingBlockEntity ring) {
                ((CreativeMotorBlockEntity) this.level.getBlockEntity(pos.below())).getBehaviour(ScrollValueBehaviour.TYPE).setValue(128);
                return ring;
            }
        }
        this.helper.fail("the rotor should be on the bearing");
        return null;
    }

    void motor(final Head head, final int rpm) {
        ((CreativeMotorBlockEntity) this.level.getBlockEntity(this.on(head.motor))).getBehaviour(ScrollValueBehaviour.TYPE).setValue(head.rightHanded ? rpm : -rpm);
    }

    /**
     * Something heavy on one of the arms
     */
    Drone cargo() {
        final BlockPos arm = new BlockPos(3, 2, 0);
        this.level.setBlock(this.craft != null ? this.on(arm) : this.at(arm), Blocks.IRON_BLOCK.defaultBlockState(), 3);
        if (this.craft == null) {
            HardStressGameTests.glue(this.level, this.at(arm.below()), this.at(arm));
        }
        return this;
    }

    /**
     * Takes its speed over the ground away, as a pilot does who lets it lean a little.
     */
    void stop() {
        final Vector3d speed = RigidBodyHandle.of(this.craft).getLinearVelocity(new Vector3d());
        final Vector3d back = new Vector3d(-speed.x, 0.0, -speed.z);
        RigidBodyHandle.of(this.craft).addLinearAndAngularVelocity(back, new Vector3d());
        for (final Head head : this.heads) {
            if (SubLevelContainer.getContainer(this.level).getSubLevel(this.mount(head).getSubLevelID()) instanceof final ServerSubLevel rotor) {
                RigidBodyHandle.of(rotor).addLinearAndAngularVelocity(back, new Vector3d());
            }
        }
    }

    /**
     * Something throws it up, or down [m/s].
     */
    void toss(final double speed) {
        RigidBodyHandle.of(this.craft).addLinearAndAngularVelocity(new Vector3d(0.0, speed, 0.0), new Vector3d());
        for (final Head head : this.heads) {
            if (SubLevelContainer.getContainer(this.level).getSubLevel(this.mount(head).getSubLevelID()) instanceof final ServerSubLevel rotor) {
                RigidBodyHandle.of(rotor).addLinearAndAngularVelocity(new Vector3d(0.0, speed, 0.0), new Vector3d());
            }
        }
    }

    void blow(final double x, final double y, final double z) {
        final Vector3d rate = this.craft.logicalPose().transformNormal(new Vector3d(x, y, z));
        RigidBodyHandle.of(this.craft).addLinearAndAngularVelocity(new Vector3d(), rate);
        for (final Head head : this.heads) {
            if (SubLevelContainer.getContainer(this.level).getSubLevel(this.mount(head).getSubLevelID()) instanceof final ServerSubLevel rotor) {
                final Vector3d arm = new Vector3d(rotor.logicalPose().position()).sub(this.craft.logicalPose().position());
                RigidBodyHandle.of(rotor).addLinearAndAngularVelocity(new Vector3d(rate).cross(arm), rate);
            }
        }
    }

    double height() {
        return this.craft.logicalPose().transformPosition(new Vector3d(this.plot.getX() + this.ground.getX() + 0.5, this.plot.getY() + this.ground.getY() + 2.0,
                this.plot.getZ() + this.ground.getZ() + 0.5)).y - this.ground.getY();
    }

    /**
     * @return angle between its mast and the vertical [deg]
     */
    double lean() {
        final Vector3d up = this.craft.logicalPose().transformNormal(new Vector3d(0.0, 1.0, 0.0));
        return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, up.y))));
    }

    /**
     * @return where its north points, seen from above, clockwise [deg]
     */
    double heading() {
        final Vector3d north = this.craft.logicalPose().transformNormal(new Vector3d(0.0, 0.0, -1.0));
        return Math.toDegrees(Math.atan2(north.x, -north.z));
    }

    Vector3d rate() {
        return this.craft.logicalPose().transformNormalInverse(RigidBodyHandle.of(this.craft).getAngularVelocity(new Vector3d()));
    }

    /**
     * @param height where the computer should hold it
     */
    void held(final String when, final double height, final double lean, final StringBuilder all) {
        this.note(when, all);
        this.helper.assertTrue(Math.abs(this.height() - height) < 0.3 && this.lean() < lean && Math.hypot(this.rate().x, this.rate().z) < 0.05,
                "the drone should stand level at a height of " + height + ", " + when + ":" + all);
    }

    void note(final String when, final StringBuilder all) {
        this.helper.assertTrue(!this.craft.isRemoved() && this.thrustRing(this.heads.getFirst()) != null, "the drone should still be there, " + when + ":" + all);
        final StringBuilder pitch = new StringBuilder();
        this.heads.forEach(head -> pitch.append(String.format(Locale.ROOT, " %.2f", this.thrustRing(head).getCollectiveDegrees())));
        final Vector3d rate = this.rate();
        final Vector3d speed = RigidBodyHandle.of(this.craft).getLinearVelocity(new Vector3d());
        final Vector3dc at = this.craft.logicalPose().position();
        all.append(String.format(Locale.ROOT, "%n%s: height %.2f, leans %.2f°, heading %.2f°, turns %.2f°/s, tilts %.3f rad/s, climbs %.2f, %.1f %.1f away at %.2f %.2f m/s, mass %.1f at %s, pitch%s", when, this.height(), this.lean(),
                this.heading(), Math.toDegrees(rate.y), Math.hypot(rate.x, rate.z), speed.y, at.x() - this.ground.getX(), at.z() - this.ground.getZ(), speed.x, speed.z,
                this.craft.getMassTracker().getMass(), this.middle(), pitch));
    }

    /**
     * @return where its center of mass is, from the middle of the block under the cabin
     */
    private String middle() {
        final Vector3dc middle = this.craft.getMassTracker().getCenterOfMass();
        final BlockPos from = this.on(BlockPos.ZERO);
        return String.format(Locale.ROOT, "%.2f %.2f %.2f", middle.x() - from.getX() - 0.5, middle.y() - from.getY() - 0.5, middle.z() - from.getZ() - 0.5);
    }

    void remove() {
        final SubLevelContainer container = SubLevelContainer.getContainer(this.level);
        for (final SubLevel left : List.copyOf(container.getAllSubLevels())) {
            if (!left.isRemoved()) {
                container.removeSubLevel(left, SubLevelRemovalReason.REMOVED);
            }
        }
    }
}
