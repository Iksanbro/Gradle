package io.github.iksanbro.aeroswashplate.content.mount;

import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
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
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import dev.simulated_team.simulated.content.entities.honey_glue.HoneyGlueEntity;
import dev.simulated_team.simulated.index.SimSoundEvents;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.Figures;
import io.github.iksanbro.aeroswashplate.foundation.Found;
import io.github.iksanbro.aeroswashplate.foundation.MastTurn;
import io.github.iksanbro.aeroswashplate.foundation.PlateLinks;
import io.github.iksanbro.aeroswashplate.foundation.Saved;
import io.github.iksanbro.aeroswashplate.mixin.SimAssemblyHelperInvoker;
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Rotor mount.
 * <ul>
 *     <li>A shaft runs straight through the mount along its axis (both ends) and keeps turning whatever is behind.</li>
 *     <li>The same shaft turns the rotor: its hub follows the angle of the shaft, like a swivel bearing follows its
 *     cogwheel. The mount assembles when the shaft starts turning (or with an empty hand).</li>
 *     <li>Each of the four other sides is a free bearing: whatever is attached there becomes a blade of its own that can turn
 *     about that side. Pitch links from connectors on the blades to a swashplate ring set their angle.</li>
 *     <li>The rings of the swashplate can sit on either end of the shaft.</li>
 * </ul>
 * Internally it is a swivel bearing whose link plate, the {@link RotorMountHubBlock hub}, sits in the rotor at the place of
 * the mount itself, exactly like Simulated does it. What the blades do in the air is up to {@link RotorBlockEntity}.
 */
public class RotorMountBlockEntity extends RotorBlockEntity implements TransformableBlockEntity {
    /**
     * How fast the rotor follows a change of the shaft speed: from standstill to the speed of the shaft, or from that speed
     * to a stop, in this many ticks. A rotor that jumped to full speed in one tick would be yanked by its stiff servo, and
     * the physics would not do that alike for the two rotors of a coaxial pair: the craft would get a kick. Real rotors spin
     * up gently.
     */
    private static final double SPIN_UP_TICKS = 20.0;
    /**
     * No shaft turns faster than this, whatever the settings of Create say [RPM]
     */
    private static final double MOST_SPEED = 1.0e4;
    /**
     * Speed the rotor is driven at now [RPM], following the shaft
     */
    private double rotorSpeed;
    /**
     * The shaft speed it follows, and by how much it changes its own in a tick to get there [RPM]
     */
    private float followed = Float.NaN;
    private double change;
    /**
     * How far the rotor hangs behind the angle its servo turns it to [deg]
     */
    private double servoLag;
    /**
     * Just loaded: the servo goes on from where the rotor stands, see {@link #resumeServo}
     */
    private boolean resume;
    /**
     * Whether this block entity was loaded from saved data
     */
    private boolean loaded;
    /**
     * While the tooltip is put together, see {@link #getExtraKinetics}
     */
    private boolean describing;
    /**
     * The mass of the blades on the craft, and the craft it is given to
     */
    private final BladeMass bladeMass = new BladeMass(() -> !this.isRemoved() && this.isAssembled());
    private @Nullable ServerSubLevel bladeMassOn;
    private final Found<RotorMountHubBlockEntity> plate = new Found<>();

    public RotorMountBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        // the rotor always holds the angle of the shaft: no locking setting
        final ScrollOptionBehaviour<SwivelBearingBlockEntity.LockingSetting> locking =
                ((SwivelBearingBlockEntityAccessor) this).aeroswashplate$getLockedDefaultOption();
        if (locking != null) {
            locking.setValue(SwivelBearingBlockEntity.LockingSetting.LOCKED_ALWAYS.ordinal());
            behaviours.remove(locking);
        }
    }

    /**
     * A schematic of a craft that stands in the world is turned: its rotors are bodies of their own and are not turned as blocks. (With
     * bodies in it, it can not be mirrored.)
     */
    @Override
    public void transform(final BlockEntity blockEntity, final StructureTransform transform) {
        if (transform.rotationAxis == Direction.Axis.Y && transform.rotation != null) {
            this.turn(transform.rotation);
        }
    }

    /**
     * @return the hub of the assembled rotor, if it is loaded
     */
    public @Nullable RotorMountHubBlockEntity getHub() {
        final Level level = this.getLevel();
        final BlockPos platePos = this.getPlatePos();
        if (level == null || platePos == null) {
            return null;
        }
        final RotorMountHubBlockEntity known = this.plate.get(level);
        if (known != null && known.getBlockPos().equals(platePos)) {
            return known;
        }
        return level.getBlockEntity(platePos) instanceof final RotorMountHubBlockEntity found ? this.plate.keep(level, found) : null;
    }

    // ------------------------------------------------------------------------------------------------------------
    // driven by the shaft
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        if (this.level != null && !this.level.isClientSide && this.isAssembled()
                && !PlateLinks.letGoOfForeignPlate(this, this.loaded)) {
            this.resumeServo();
        }
        super.tick();
        if (this.level instanceof final ServerLevel serverLevel) {
            this.turnRotor(serverLevel);
            this.updateBladeMass();
        }
    }

    private void turnRotor(final ServerLevel level) {
        if (!this.isAssembled()) {
            this.resume = false;
            this.rotorSpeed = 0.0;
            this.followed = Float.NaN;
            return;
        }
        // a hub whose plot came back from disk does not tick at once
        if (PlateLinks.claimPlate(this) instanceof final RotorMountHubBlockEntity hub) {
            hub.tickEarly();
        }
        final SubLevelPhysicsSystem system = SubLevelPhysicsSystem.get(level);
        if (system != null && system.getPaused()) {
            return;
        }

        // Not limited like the cogwheel of a swivel bearing: the rotor keeps up with any shaft speed of Create
        final SwivelBearingBlockEntityAccessor self = (SwivelBearingBlockEntityAccessor) this;
        final float shaft = (float) Saved.sound(this.getSpeed(), MOST_SPEED);
        if (shaft != this.followed) {
            // (by the faster of the two: a shaft that stops takes its rotor along, which else would carry the craft on)
            this.change = Math.max(1.0, Math.max(Math.abs(shaft), Math.abs(this.rotorSpeed)) / SPIN_UP_TICKS);
            this.followed = shaft;
        }
        this.rotorSpeed += Math.max(-this.change, Math.min(this.change, shaft - this.rotorSpeed));
        final double speed = this.rotorSpeed;
        if (speed == 0.0) {
            return;
        }

        // the rotor turns with the shaft: right-handed about the positive axis for positive speed, like Create renders it
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final double step = convertToAngular((float) speed) * facing.getAxisDirection().getStep();
        self.aeroswashplate$setTargetAngle((self.aeroswashplate$getTargetAngle() + step) % 360.0);
        PlateLinks.wakeUp(this);
    }

    /**
     * A craft can be saved between the tick of its blocks and the step that moves it: the angle the servo turns the rotor to
     * was then a tick ahead of the rotor (77 degrees at 256 RPM), and after loading the rotor raced after it, with three
     * times the thrust for a moment. A rotor that was just loaded goes on from the angle it stands at.
     */
    private void resumeServo() {
        final double angle = this.rotorAngleDegrees() + this.jointOffset();
        if (Double.isNaN(angle)) {
            return;
        }
        final SwivelBearingBlockEntityAccessor self = (SwivelBearingBlockEntityAccessor) this;
        if (this.resume) {
            this.resume = false;
            self.aeroswashplate$setTargetAngle((angle + this.servoLag) % 360.0);
        } else {
            this.servoLag = Mth.wrapDegrees(self.aeroswashplate$getTargetAngle() - angle);
        }
    }

    @Override
    protected double drivenSpinRate() {
        if (!this.isAssembled()) {
            return Double.NaN;
        }
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        return Math.toRadians(convertToAngular((float) this.rotorSpeed) * facing.getAxisDirection().getStep() * 20.0);
    }

    @Override
    public void onSpeedChanged(final float previousSpeed) {
        super.onSpeedChanged(previousSpeed);
        // like the cogwheel of a swivel bearing: a shaft that starts turning assembles the rotor
        if (this.level != null && !this.level.isClientSide && this.getSpeed() != 0.0f && !this.isAssembled()) {
            this.assembleNextTick = true;
        }
    }

    @Override
    public float calculateStressApplied() {
        // the load is on the shaft (a swivel bearing has it on its cogwheel)
        final float impact = (float) BlockStressValues.getImpact(this.getBlockState().getBlock());
        this.lastStressApplied = impact;
        return impact;
    }

    // ------------------------------------------------------------------------------------------------------------
    // the blades
    // ------------------------------------------------------------------------------------------------------------

    @Override
    protected void collectBlades(final List<UUID> out) {
        final RotorMountHubBlockEntity hub = this.getHub();
        if (hub != null) {
            for (final BladeHinge hinge : hub.getHinges()) {
                out.add(hinge.blade());
            }
        }
    }

    @Override
    protected boolean idealBladeFrame(final UUID blade, final Vector3d rotorAnchorOut, final Vector3d bladeAnchorOut,
                                      final Quaterniond rotationOut) {
        final RotorMountHubBlockEntity hub = this.getHub();
        return hub != null && hub.idealBladeFrame(blade, rotorAnchorOut, bladeAnchorOut, rotationOut);
    }

    /**
     * The hub turns inside this block, about the axis, by the drive.
     */
    @Override
    protected boolean craftFrameOfRotor(final ServerSubLevel rotor, final SubLevel body, final Quaterniond twistOut,
                                        final Vector3d rotorCenterOut, final Vector3d craftCenterOut) {
        final BlockPos plate = this.getPlatePos();
        if (plate == null) {
            return false;
        }
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final Quaterniond relative = new Quaterniond(body.logicalPose().orientation()).conjugate()
                .mul(rotor.logicalPose().orientation());
        final Vector3d axis = new Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        final Quaterniond turn = this.mastTurn();
        twistOut.fromAxisAngleRad(axis.x, axis.y, axis.z, MastTurn.angle(relative, turn, axis)).mul(turn);
        // the hub turns inside the mount: the middle of the hub (in the rotor) is the middle of this block
        rotorCenterOut.set(plate.getX() + 0.5, plate.getY() + 0.5, plate.getZ() + 0.5);
        final BlockPos pos = this.getBlockPos();
        craftCenterOut.set(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        return true;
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
            hub.updateHinges();
        }
        super.measureBlades(timeStep);
    }

    /**
     * The blades where the hub holds them (see there).
     */
    @Override
    protected void afterPhysicsStep(final double timeStep) {
        final RotorMountHubBlockEntity hub = this.getHub();
        if (hub != null) {
            // the rotor has turned on: the links (and the blades) stand where they are now
            hub.updateHinges();
            hub.holdBlades();
        }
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
        // (the hub turns inside this block)
        final BlockPos pos = this.getBlockPos();
        final Vector3d center = new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)
                .fma(hub.getBladeHeight(), axis);
        final double across = hub.getBladeCrossInertia();
        final double along = hub.getBladeAxialInertia();
        final Matrix3d inertia = new Matrix3d().scaling(across);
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

    // ------------------------------------------------------------------------------------------------------------
    // goggles & saving
    // ------------------------------------------------------------------------------------------------------------

    /**
     * @return the cogwheel of a swivel bearing. This block has none to be seen, so the goggles do not tell about it.
     */
    @Override
    public @Nullable KineticBlockEntity getExtraKinetics() {
        return this.describing ? null : super.getExtraKinetics();
    }

    @Override
    public boolean addToGoggleTooltip(final List<Component> tooltip, final boolean isPlayerSneaking) {
        this.describing = true;
        try {
            super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        } finally {
            this.describing = false;
        }
        final RotorMountHubBlockEntity hub = this.getHub();
        if (hub == null || hub.getHinges().isEmpty()) {
            return true;
        }
        tooltip.add(Component.literal("    ").append(Component.translatable(AeroSwashplate.MOD_ID + ".mount.title")
                .withStyle(ChatFormatting.WHITE)));
        for (final BladeHinge hinge : hub.getHinges()) {
            final Component state = hinge.isDriven()
                    ? Component.translatable(AeroSwashplate.MOD_ID + ".mount.blade_linked",
                    Figures.figure(Math.toDegrees(hinge.angle()), 1))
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

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (!clientPacket) {
            tag.putDouble("RotorSpeed", this.rotorSpeed);
            tag.putDouble("ServoLag", this.servoLag);
        }
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (!clientPacket) {
            this.loaded = true;
            // a rotor loaded at speed keeps that speed
            this.rotorSpeed = Saved.number(tag, "RotorSpeed", MOST_SPEED);
            if (tag.contains("ServoLag")) {
                this.servoLag = Saved.number(tag, "ServoLag", 180.0);
                this.resume = true;
            }
        }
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
        final Set<Direction> sides = EnumSet.noneOf(Direction.class);
        for (final Direction side : Direction.values()) {
            if (side.getAxis() != facing.getAxis() && !level.getBlockState(pos.relative(side)).isAir()) {
                sides.add(side);
            }
        }
        final List<BladePlan> plans = new ArrayList<>();
        try {
            final Set<BlockPos> claimed = new HashSet<>();
            for (final Direction side : sides) {
                final BlockPos start = pos.relative(side);
                if (claimed.contains(start)) {
                    continue;
                }
                final BladeAssemblyContraption contraption = BladeAssemblyContraption.gather(level, pos, facing.getAxis(), side, sides);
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
        this.leaveSharedGlue(plans);
        for (final BladePlan plan : plans) {
            for (final BlockPos block : plan.blocks()) {
                if (level.getBlockEntity(block) instanceof final LinkConnectorBlockEntity connector) {
                    // the last moment to see what is where: from now on the links go by ids
                    connector.settle();
                }
            }
        }

        this.forgetTurns();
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

    /**
     * Glue that holds more than one blade, or a blade and the mount, stays where it is instead of going along with one of
     * them: the next assembly then finds it as it was.
     */
    private void leaveSharedGlue(final List<BladePlan> plans) {
        final BlockPos pos = this.getBlockPos();
        final Set<Entity> seen = new HashSet<>();
        final Set<Entity> shared = new HashSet<>();
        for (final BladePlan plan : plans) {
            for (final SuperGlueEntity glue : plan.glues()) {
                if (glue.contains(pos) || !seen.add(glue)) {
                    shared.add(glue);
                }
            }
            for (final HoneyGlueEntity glue : plan.honeyGlues()) {
                if (glue.contains(pos) || !seen.add(glue)) {
                    shared.add(glue);
                }
            }
        }
        for (final BladePlan plan : plans) {
            plan.glues().removeIf(shared::contains);
            plan.honeyGlues().removeIf(shared::contains);
        }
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
        return new BladeHinge(side, blade.getUniqueId(), hubCenter, this.getBlockPos().relative(side).offset(offset));
    }

    @Override
    public void disassemble() {
        if (this.isRemoved() || !(this.getLevel() instanceof final ServerLevel level)) {
            return;
        }
        // the blades go back to their sides first, then the hub goes back into the mount
        final Rotation turned = this.turnedSinceAssembly();
        final RotorMountHubBlockEntity hub = this.getHub();
        if (hub != null) {
            final SubLevelContainer container = SubLevelContainer.getContainer(level);
            for (final BladeHinge hinge : hub.takeHinges()) {
                final SubLevel blade = container != null ? container.getSubLevel(hinge.blade) : null;
                if (blade != null && !blade.isRemoved()) {
                    SimAssemblyHelper.disassembleSubLevel(level, blade, hinge.bladeHome,
                            this.getBlockPos().relative(turned.rotate(hinge.side)), turned, false);
                }
            }
        }
        super.disassemble();
        this.forgetTurns();
    }
}
