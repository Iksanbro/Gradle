package io.github.iksanbro.aeroswashplate.content.mount;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import dev.simulated_team.simulated.content.entities.honey_glue.HoneyGlueEntity;
import dev.simulated_team.simulated.index.SimSoundEvents;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import io.github.iksanbro.aeroswashplate.content.compact.CompactAssemblyContraption;
import io.github.iksanbro.aeroswashplate.content.compact.CompactRotorBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.mixin.SimAssemblyHelperInvoker;
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Rotor mount: the shaft runs through it (both ends) and turns its hub, like a compact rotor bearing. Each of the four
 * other sides is a free bearing: whatever is attached there becomes a blade of its own that can turn about that side.
 * Pitch links from connectors on the blades to a swashplate ring set their angle.
 */
public class RotorMountBlockEntity extends CompactRotorBearingBlockEntity {
    /**
     * The mass of the blades on the craft, and the craft it is given to
     */
    private final BladeMass bladeMass = new BladeMass(() -> !this.isRemoved() && this.isAssembled());
    private @Nullable ServerSubLevel bladeMassOn;

    public RotorMountBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        // the blades get their pitch from their links: there are no sails on the hub that a sail pitch could turn
        behaviours.remove(this.sailPitchBehaviour());
    }

    /**
     * @return the hub of the assembled rotor, if it is loaded
     */
    public @Nullable RotorMountHubBlockEntity getHub() {
        final Level level = this.getLevel();
        final BlockPos platePos = this.getPlatePos();
        return level != null && platePos != null && level.getBlockEntity(platePos) instanceof final RotorMountHubBlockEntity hub
                ? hub : null;
    }

    @Override
    protected double bladePitchCorrection(final java.util.UUID blade, final dev.ryanhcode.sable.sublevel.ServerSubLevel rotor,
                                          final org.joml.Vector3d axisOut) {
        final RotorMountHubBlockEntity hub = this.getHub();
        return hub != null ? hub.pitchCorrection(blade, rotor, axisOut) : 0.0;
    }

    /**
     * After every physics step: the blades back where their bearings hold them (see the hub).
     */
    @Override
    public void afterPhysicsStep(final double timeStep) {
        final RotorMountHubBlockEntity hub = this.getHub();
        if (hub != null) {
            // the rotor has turned on: the links (and the blades) stand where they are now
            hub.updateHinges(timeStep);
            hub.placeBlades(timeStep);
        }
    }

    @Override
    protected boolean idealBladeFrame(final java.util.UUID blade, final org.joml.Vector3d rotorAnchorOut,
                                      final org.joml.Vector3d bladeAnchorOut, final org.joml.Quaterniond rotationOut) {
        final RotorMountHubBlockEntity hub = this.getHub();
        return hub != null && hub.idealBladeFrame(blade, rotorAnchorOut, bladeAnchorOut, rotationOut);
    }

    /**
     * The blades only show the rotor turning (the hub carries them along): the craft carries their mass and feels their
     * air forces and their spin directly.
     */
    @Override
    protected boolean loadsOnCraft() {
        return true;
    }

    /**
     * The hub turns inside this block, about the axis, by the drive.
     */
    @Override
    protected boolean craftFrameOfRotor(final ServerSubLevel rotor, final SubLevel body, final org.joml.Quaterniond twistOut,
                                        final Vector3d rotorCenterOut, final Vector3d craftCenterOut) {
        final BlockPos plate = this.getPlatePos();
        if (plate == null) {
            return false;
        }
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final org.joml.Quaterniond relative = new org.joml.Quaterniond(body.logicalPose().orientation()).conjugate()
                .mul(rotor.logicalPose().orientation());
        final double along = relative.x * facing.getStepX() + relative.y * facing.getStepY() + relative.z * facing.getStepZ();
        twistOut.fromAxisAngleRad(facing.getStepX(), facing.getStepY(), facing.getStepZ(), 2.0 * Math.atan2(along, relative.w));
        // the hub turns inside the mount: the middle of the hub (in the rotor) is the middle of this block
        rotorCenterOut.set(plate.getX() + 0.5, plate.getY() + 0.5, plate.getZ() + 0.5);
        final BlockPos pos = this.getBlockPos();
        craftCenterOut.set(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        return true;
    }

    @Override
    protected double carriedAxialInertia() {
        final RotorMountHubBlockEntity hub = this.getHub();
        return hub != null ? hub.getBladeAxialInertia() : 0.0;
    }

    @Override
    protected double carriedHubMoment() {
        final RotorMountHubBlockEntity hub = this.getHub();
        return hub != null ? hub.getBladeHubMoment() : 0.0;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.getLevel() instanceof ServerLevel) {
            this.updateBladeMass();
        }
    }

    @Override
    public void invalidate() {
        this.releaseBladeMass();
        super.invalidate();
    }

    @Override
    public void remove() {
        this.releaseBladeMass();
        super.remove();
    }

    /**
     * Gives the craft the mass of the blades, as a disk spinning about the rotor axis (see
     * {@link RotorMountHubBlockEntity#getBladeAxialInertia}): Sable adds it to the craft like the mass of a contraption.
     */
    private void updateBladeMass() {
        final RotorMountHubBlockEntity hub = this.getHub();
        final ServerSubLevel craft = Sable.HELPER.getContaining(this) instanceof final ServerSubLevel found && !found.isRemoved()
                ? found : null;
        if (!this.isAssembled() || hub == null || craft == null || !(hub.getBladeMass() > 0.0)) {
            this.releaseBladeMass();
            return;
        }
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final Vector3d axis = new Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        final BlockPos front = this.getBlockPos().relative(facing);
        final Vector3d center = new Vector3d(front.getX() + 0.5, front.getY() + 0.5, front.getZ() + 0.5)
                .fma(hub.getBladeHeight(), axis);
        final double across = hub.getBladeCrossInertia();
        final double along = hub.getBladeAxialInertia();
        final org.joml.Matrix3d inertia = new org.joml.Matrix3d().scaling(across);
        inertia.m00 += (along - across) * axis.x * axis.x;
        inertia.m11 += (along - across) * axis.y * axis.y;
        inertia.m22 += (along - across) * axis.z * axis.z;
        this.bladeMass.set(hub.getBladeMass(), center, inertia);
        if (this.bladeMassOn != craft || !craft.getPlot().getContraptions().contains(this.bladeMass)) {
            this.releaseBladeMass();
            craft.getPlot().addContraption(this.bladeMass);
            this.bladeMassOn = craft;
        }
    }

    private void releaseBladeMass() {
        if (this.bladeMassOn != null) {
            this.bladeMassOn.getPlot().removeContraption(this.bladeMass);
            this.bladeMassOn = null;
        }
    }

    /**
     * The blades take the pitch their links give them where the rotor stands now, before the air sees them. At top
     * speed the rotor turns 38° in a physics step: with the pitch of the step before, the cyclic pitch came a step late,
     * turned along with each rotor (one way for the lower rotor of a coaxial pair, the other way for the upper one), and
     * the craft tilted to the side of where it was steered.
     */
    @Override
    protected void measureBlades(final double timeStep) {
        final RotorMountHubBlockEntity hub = this.getHub();
        if (hub != null) {
            hub.updateHinges(timeStep);
        }
        super.measureBlades(timeStep);
    }

    @Override
    protected void pushCraft(final double timeStep) {
        super.pushCraft(timeStep);
        final RotorMountHubBlockEntity hub = this.getHub();
        if (hub != null) {
            hub.holdBlades(timeStep);
        }
    }

    @Override
    public boolean addToGoggleTooltip(final List<Component> tooltip, final boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        final RotorMountHubBlockEntity hub = this.getHub();
        if (hub == null || hub.getHinges().isEmpty()) {
            return true;
        }
        tooltip.add(Component.literal("    ").append(Component.translatable(AeroSwashplate.MOD_ID + ".mount.title")
                .withStyle(ChatFormatting.WHITE)));
        for (final BladeHinge hinge : hub.getHinges()) {
            final Component state = hinge.isDriven()
                    ? Component.translatable(AeroSwashplate.MOD_ID + ".mount.blade_linked",
                    String.format(Locale.ROOT, "%.1f", Math.toDegrees(hinge.angle())))
                    : Component.translatable(AeroSwashplate.MOD_ID + ".mount.blade_free");
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".mount.blade",
                    Component.translatable(AeroSwashplate.MOD_ID + ".direction." + hinge.side().getName()), state)
                    .withStyle(ChatFormatting.GRAY)));
            if (hinge.isDriven() && hinge.edge() < 0 && this.getRepeaterRing() == null) {
                tooltip.add(Component.literal("       ").append(Component.translatable(AeroSwashplate.MOD_ID + ".mount.trailing_edge")
                        .withStyle(ChatFormatting.GOLD)));
            }
        }
        return true;
    }

    // ------------------------------------------------------------------------------------------------------------
    // assembly
    // ------------------------------------------------------------------------------------------------------------

    private record BladePlan(Direction side, BlockPos first, Collection<BlockPos> blocks, List<SuperGlueEntity> glues,
                             List<HoneyGlueEntity> honeyGlues) {
    }

    @Override
    public void assemble() {
        if (!(this.getLevel() instanceof final ServerLevel level)) {
            return;
        }
        final BlockPos pos = this.getBlockPos();
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);

        // every side is a blade of its own
        final List<BladePlan> plans = new ArrayList<>();
        try {
            final Set<BlockPos> claimed = new HashSet<>();
            for (final Direction side : Direction.values()) {
                if (side.getAxis() == facing.getAxis()) {
                    continue;
                }
                final BlockPos start = pos.relative(side);
                if (level.getBlockState(start).isAir() || claimed.contains(start)) {
                    continue;
                }
                final CompactAssemblyContraption contraption = new CompactAssemblyContraption(pos, facing.getAxis());
                contraption.searchMovedStructure(level, start);
                final List<BlockPos> blocks = new ArrayList<>(contraption.getBlocks());
                blocks.removeAll(claimed);
                if (blocks.isEmpty() || !blocks.contains(start)) {
                    continue;
                }
                claimed.addAll(blocks);
                plans.add(new BladePlan(side, start, blocks, new ArrayList<>(contraption.getGlues()),
                        new ArrayList<>(contraption.getHoneyGlues())));
            }
        } catch (final AssemblyException exception) {
            this.lastException = exception;
            this.sendData();
            return;
        }

        // the hub alone becomes the rotor (Simulated does the same for a swivel bearing with nothing attached)
        final ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        final Pose3d pose = new Pose3d();
        pose.position().set(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        final ServerSubLevel rotor = (ServerSubLevel) container.allocateNewSubLevel(pose);
        final ServerLevelPlot plot = rotor.getPlot();
        final ChunkPos centerChunk = plot.getCenterChunk();
        plot.newEmptyChunk(centerChunk);
        final BlockState hubState = AeroRegistry.ROTOR_MOUNT_HUB.get().defaultBlockState()
                .setValue(SwivelBearingPlateBlock.FACING, facing);
        plot.getEmbeddedLevelAccessor().setBlock(BlockPos.ZERO, hubState, 3);
        final BlockPos center = plot.getCenterBlock();
        final Vector3dc centerOfMass = rotor.getMassTracker().getCenterOfMass();
        final Vector3d position = new Vector3d(pos.getX(), pos.getY(), pos.getZ());
        if (centerOfMass != null) {
            position.add(centerOfMass.x() - center.getX(), centerOfMass.y() - center.getY(), centerOfMass.z() - center.getZ());
        } else {
            position.add(0.5, 0.5, 0.5);
            rotor.logicalPose().rotationPoint().set(center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5);
        }
        rotor.logicalPose().position().set(position);
        final BlockPos offset = center.subtract(pos);
        final SubLevelPhysicsSystem system = container.physicsSystem();
        final PhysicsPipeline pipeline = system.getPipeline();
        final SubLevel body = Sable.HELPER.getContaining(this);
        if (body != null) {
            SubLevelAssemblyHelper.kickFromContainingSubLevel(level, system, pipeline, rotor, body);
            rotor.logicalPose().orientation().set(body.logicalPose().orientation());
        }
        pipeline.teleport(rotor, rotor.logicalPose().position(), rotor.logicalPose().orientation());
        rotor.updateLastPose();

        // the blades, each a sub-level of its own
        final List<BladeHinge> hinges = new ArrayList<>();
        for (final BladePlan plan : plans) {
            final BladeHinge hinge = this.assembleBlade(level, plan, center);
            if (hinge != null) {
                hinges.add(hinge);
            }
        }
        level.playSound(null, pos, SimSoundEvents.SIMULATED_CONTRAPTION_MOVES.event(), SoundSource.BLOCKS, 1.0f, 1.0f);
        this.lastException = null;
        this.sendData();

        // the hub is the link plate of the swivel bearing that turns the rotor
        level.setBlockAndUpdate(pos, this.getBlockState().setValue(SwivelBearingBlock.ASSEMBLED, true));
        final BlockPos platePos = pos.offset(offset);
        if (!level.getBlockState(platePos).is(AeroRegistry.ROTOR_MOUNT_HUB.get())) {
            level.setBlockAndUpdate(platePos, hubState);
        }
        this.setSubLevelID(rotor.getUniqueId());
        if (level.getBlockEntity(platePos) instanceof final SwivelBearingPlateBlockEntity plate) {
            plate.setParent(this);
            this.setPlatePos(platePos);
        }
        final BlockPos front = pos.relative(facing).offset(offset);
        ((SwivelBearingBlockEntityAccessor) this).aeroswashplate$attachConstraints(rotor,
                new Vector3d(front.getX() + 0.5, front.getY() + 0.5, front.getZ() + 0.5));

        if (level.getBlockEntity(platePos) instanceof final RotorMountHubBlockEntity hub) {
            hub.setHinges(hinges);
        }
        this.attachKinetics();
    }

    private @Nullable BladeHinge assembleBlade(final ServerLevel level, final BladePlan plan, final BlockPos hubCenter) {
        final Collection<BlockPos> blocks = plan.blocks();
        final BoundingBox3i bounds = BoundingBox3i.from(blocks);
        final List<AABB> contraptionGlue = new ObjectArrayList<>();
        SimAssemblyHelperInvoker.aeroswashplate$disassembleCreateContraptions(level, bounds, blocks, true, contraptionGlue);

        final ServerSubLevel blade = SubLevelAssemblyHelper.assembleBlocks(level, plan.first(), blocks, bounds);
        if (blade == null) {
            return null;
        }
        final BlockPos offset = blade.getPlot().getCenterBlock().subtract(plan.first());
        final Vec3 move = Vec3.atLowerCornerOf(offset);
        for (final AABB box : contraptionGlue) {
            level.addFreshEntity(new SuperGlueEntity(level, box.move(move)));
        }
        for (final SuperGlueEntity glue : plan.glues()) {
            glue.remove(Entity.RemovalReason.KILLED);
            level.addFreshEntity(new SuperGlueEntity(level, glue.getBoundingBox().move(move)));
        }
        for (final HoneyGlueEntity glue : plan.honeyGlues()) {
            glue.remove(Entity.RemovalReason.KILLED);
            final AABB box = glue.getBoundingBox().move(move);
            final HoneyGlueEntity copy = new HoneyGlueEntity(level, box);
            level.addFreshEntity(copy);
            copy.setBoundsAndSync(box);
        }

        final Direction side = plan.side();
        final double half = 0.5;
        final Vector3d rotorAnchor = new Vector3d(hubCenter.getX() + 0.5 + side.getStepX() * half,
                hubCenter.getY() + 0.5 + side.getStepY() * half, hubCenter.getZ() + 0.5 + side.getStepZ() * half);
        final BlockPos pos = this.getBlockPos();
        final Vector3d bladeAnchor = new Vector3d(pos.getX() + offset.getX() + 0.5 + side.getStepX() * half,
                pos.getY() + offset.getY() + 0.5 + side.getStepY() * half, pos.getZ() + offset.getZ() + 0.5 + side.getStepZ() * half);
        return new BladeHinge(side, blade.getUniqueId(), rotorAnchor, bladeAnchor, pos.relative(side).offset(offset));
    }

    @Override
    public void disassemble() {
        if (this.isRemoved() || !(this.getLevel() instanceof final ServerLevel level)) {
            return;
        }
        // the blades go back to their sides first, then the hub goes back into the mount
        final RotorMountHubBlockEntity hub = this.getHub();
        if (hub != null) {
            final SubLevelContainer container = SubLevelContainer.getContainer(level);
            for (final BladeHinge hinge : hub.takeHinges()) {
                final SubLevel blade = container != null ? container.getSubLevel(hinge.blade) : null;
                if (blade != null && !blade.isRemoved()) {
                    SimAssemblyHelper.disassembleSubLevel(level, blade, hinge.bladeHome, this.getBlockPos().relative(hinge.side),
                            Rotation.NONE, false);
                }
            }
        }
        super.disassemble();
    }
}
