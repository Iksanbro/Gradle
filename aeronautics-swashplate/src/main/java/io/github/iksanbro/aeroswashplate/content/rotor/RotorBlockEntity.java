package io.github.iksanbro.aeroswashplate.content.rotor;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockSubLevelLiftProvider;
import dev.ryanhcode.sable.api.physics.force.ForceGroups;
import dev.ryanhcode.sable.api.physics.force.QueuedForceGroup;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlock;
import io.github.iksanbro.aeroswashplate.AeroConfig;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingStack;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.EarlyTicks;
import io.github.iksanbro.aeroswashplate.foundation.Figures;
import io.github.iksanbro.aeroswashplate.foundation.MastTurn;
import io.github.iksanbro.aeroswashplate.foundation.PlateLinks;
import io.github.iksanbro.aeroswashplate.foundation.QuarterTurns;
import io.github.iksanbro.aeroswashplate.foundation.Saved;
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A rotor as the air and its craft feel it. The block that turns it is the
 * {@link RotorMountBlockEntity rotor mount}: a swivel bearing of Simulated
 * whose shaft turns a hub with the blades on it.
 * <ul>
 *     <li>Every symmetric sail of the blades is a blade element: its force is computed from its real speed and real
 *     orientation, so turning a blade changes its thrust ({@link BladeElementModel}).</li>
 *     <li>The disk of the blades tilts after their cyclic pitch and takes the thrust with it. It is a gyroscope that
 *     steadies the craft ({@link RotorDisk}).</li>
 *     <li>The loads of the rotor go straight to the craft it is mounted on: the air forces on its blades and the torque that
 *     spins it up ({@link #applyRotorInertia}). The hub and the blades only show the rotor turning, the craft feels it.
 *     Sable's bearing servo hands the torque of a loaded rotor on to the craft only in part (the craft was even pulled round
 *     with the rotor); a propeller of Create Aeronautics, too, pushes its craft directly.</li>
 *     <li>Where a rotor stands in the world, the ground holds it. Its loads must not go to the hub instead: the hub weighs
 *     next to nothing, and the torque of the air, which is that at the spin of the last tick, turned it back by more than it
 *     was too fast. Above 12 degrees of pitch the spin swung from side to side by hundreds of RPM, and the thrust with it.</li>
 * </ul>
 */
public abstract class RotorBlockEntity extends SwivelBearingBlockEntity {
    private static final double TICKS_PER_SECOND = 20.0;
    /**
     * Time over which the cyclic pitch of the blades is fitted [s]. A rotor with few blades needs a part of a
     * revolution to show its pitch all around the disk.
     */
    private static final double CYCLIC_TIME_CONSTANT = 0.25;
    /**
     * With blades covering the disk better than this at every moment the cyclic pitch is known at once, without looking
     * back (see {@link CyclicEstimator#coverage})
     */
    private static final double COVERED = 0.1;
    private static final double CYCLIC_REGULARISATION = 0.003;
    private static final double MAX_DISK_TILT = Math.toRadians(30.0);
    /**
     * The disk never lags further behind its mast than this [rad]
     */
    private static final double MAX_DISK_LAG = Math.toRadians(15.0);

    private final EarlyTicks earlyTicks = new EarlyTicks();
    /**
     * The blades, sub-levels of their own, refreshed every tick
     */
    private final List<UUID> blades = new ArrayList<>();

    // rotor frame in world space, updated every physics sub-step
    private final Vector3d axis = new Vector3d();
    private final Vector3d hub = new Vector3d();
    private boolean frameValid;
    private double spinRate;

    // Cyclic pitch of the blades and the resulting tilt of the rotor disk. The disk basis is fixed to the block the
    // bearing sits on, in world space it is updated every physics sub-step.
    private final CyclicEstimator cyclic = new CyclicEstimator();
    // the same from the blades as they stand in this step only
    private final CyclicEstimator cyclicNow = new CyclicEstimator();
    private double cyclicU;
    private double cyclicV;
    private double bladeCollective;
    /**
     * Time constant the cyclic pitch is known with [s], 0 for at once
     */
    private double cyclicTime = CYCLIC_TIME_CONSTANT;
    private boolean relieveNow;
    private final Vector3d diskU = new Vector3d();
    private final Vector3d diskV = new Vector3d();
    private final Vector3d tiltAxis = new Vector3d();
    private double tiltAngle;
    /**
     * The normal of the rotor disk in world space: it follows the mast and the cyclic pitch a little late (see
     * {@link RotorDisk}), and the thrust turns with it: the rotation from the axis to it
     */
    private final Vector3d diskNormal = new Vector3d();
    private boolean diskValid;
    private final Vector3d diskTurnAxis = new Vector3d();
    private double diskTurnAngle;
    /**
     * How the disk follows the mast [s] and how hard it pulls the craft after it [Nm/rad], see {@link RotorDisk}
     */
    private double diskTime;
    private double hubStiffness;
    private double flapping;

    // statistics of the current tick
    private double stepThrust;
    /**
     * The part of it that sails make which the craft carries along more than the rotor turns them, by standing across the air like any other sail
     */
    private double stepRestThrust;
    /**
     * Sum of the thrust of the elements without sign, and of their height along the axis weighted by it (for the center of
     * the thrust, see {@link #tiltThrust})
     */
    private double stepThrustWeight;
    private double stepThrustHeight;
    /**
     * Moment the blades' own lift makes per radian of cyclic pitch that the disk has not followed [Nm/rad]
     */
    private double stepBladeMoment;
    /**
     * Thrust the rotor loses per speed it climbs with [pN s/m], and the moment that slows a turn across its axis [Nm s/rad]
     */
    private double stepClimbDamping;
    private double stepTurnDamping;
    /**
     * What the drag of its blades slows the rotor down with when it moves across its axis, for its speed [pN s/m]
     */
    private double stepSideDamping;
    /**
     * Speed of the rotor through the air along its axis [m/s], the pitch the rotors of the craft share [rad], and what the
     * air streaming through the disk does with both to the lift coefficient of the blades, and by how much per speed (see
     * {@link BladeElementModel#throughFlow})
     */
    private double climbing;
    private double craftPitch;
    private double throughFlow;
    private double throughFlowDamping;
    /**
     * Radii of the sails that work, for their mean speed [m]
     */
    private double stepRadiusSum;
    private int stepRadiusCount;
    /**
     * All sails of the rotor, however they stand, and their radii added up [m]: how strong each of them is depends on that
     */
    private int stepSails;
    private double stepSailRadiusSum;
    /**
     * Squares of the radii of the sails that work, added up [m^2]: the torque of their drag goes with that
     */
    private double stepRadiusSquareSum;
    /**
     * Both sums, with how much of a blade each sail is at the speed the craft flies with ({@link BladeElementModel#bladeShare})
     */
    private double stepShareSum;
    private double stepShareSquareSum;
    /**
     * What the rotor can do at the speed it has, from the last step: its thrust with 10 degrees of pitch [pN], and the drag
     * torque about its axis without pitch, and per square of the sine of its pitch [Nm]
     */
    private double power;
    private double profileTorque;
    private double pitchTorque;
    // total aerodynamic force, in world space
    private final Vector3d stepForce = new Vector3d();
    private final Vector3d forceSum = new Vector3d();
    // averaged force of the last tick, in the frame of the block the bearing sits on
    private final Vector3d thrustVector = new Vector3d();
    // aerodynamic moment about the hub, in world space
    private final Vector3d stepMoment = new Vector3d();
    private final Vector3d momentSum = new Vector3d();
    // averaged tilting moment of the last tick, in the frame of the block the bearing sits on
    private final Vector3d tiltMoment = new Vector3d();
    private int stepElements;
    // aerodynamic torque about the rotor axis (the drag the drive works against), summed over the sub-steps of a tick
    private double axialTorqueSum;
    private double axialTorque;
    // density of the air the rotor works in, relative to sea level (Sable's air pressure), see RotorAerodynamics#shareAir
    private double airDensity = 1.0;
    /**
     * Middle of the sails above the bearing, along its axis, from the last step [m]
     */
    private double rotorHeight;
    private double stepHeightSum;
    private double stepHeightWeight;
    private double thrustSum;
    private int thrustSamples;
    private double spinRateSum;
    private int spinRateSamples;

    // Rotor speed measured from its pose between two game ticks. The servo of the swivel bearing partly drives the
    // rotor through position correction, so the velocity of the rigid body under-reports how fast it really turns.
    private final Quaterniond lastRelative = new Quaterniond();
    private final Quaterniond scratchRotation = new Quaterniond();
    private boolean hasLastRelative;
    private boolean poseSpinValid;
    private double poseSpinRate;

    // shown in goggles, synced to the client
    private float displayThrust;
    private int displayElements;
    private float displayTilt;
    // 3D data value of the side of the rotor disk lifted by the tilting moment, -1 for none
    private byte displayTiltSide = -1;
    private float displayThrustTilt;
    // 3D data value of the side the thrust is tilted towards, -1 for none
    private byte displayThrustTiltSide = -1;
    private float displayRpm;
    // the air the rotor works in, by the air at the bearing itself: the rotors of a craft share the air at the highest one
    private float displayAirShare = 1.0f;
    // [Nm/rad]
    private float displayGyroscope;
    /**
     * What the clients were told last
     */
    private Shown shown = Shown.NOTHING;

    // scratch objects for the physics thread
    private final BladeElementModel.Result result = new BladeElementModel.Result();
    private final Vector3d velocity = new Vector3d();
    private final Vector3d relative = new Vector3d();
    // motion of the block the bearing sits on (zero in the world)
    private final Vector3d linear = new Vector3d();
    private final Vector3d angular = new Vector3d();
    private final Vector3d bodyCenter = new Vector3d();
    private final Vector3d impulse = new Vector3d();
    private final Vector3d direction = new Vector3d();
    /**
     * The sails as they stand in this step, the first {@link #sailCount} of the list
     */
    private final List<Sail> sails = new ArrayList<>();
    private int sailCount;
    /**
     * Where the body is whose sails are looked at
     */
    private final Placement placement = new Placement();
    /**
     * The spin of the rotor in the last step [rad/s] (see {@link #applyRotorInertia}), NaN for none
     */
    private double lastDrivenSpin = Double.NaN;
    /**
     * Where the rotor is on its craft, from {@link #craftFrameOfRotor}: the turn of the rotor about the bearing axis,
     * and a point of the rotor (in its plot) with the point of the craft it sits on when the rotor is not turned
     */
    private boolean craftFrame;
    private final Quaterniond frameTwist = new Quaterniond();
    private final Vector3d frameRotorCenter = new Vector3d();
    private final Vector3d frameCraftCenter = new Vector3d();
    /**
     * The frame of a blade that stands where its link holds it, see {@link #idealBladeFrame}
     */
    private final Vector3d idealRotorAnchor = new Vector3d();
    private final Vector3d idealBladeAnchor = new Vector3d();
    private final Quaterniond idealRotation = new Quaterniond();
    /**
     * How the blocks of the craft were turned since the rotor was assembled, see {@link #turnedSinceAssembly}
     */
    private Rotation turned = Rotation.NONE;

    /**
     * Sails that work as blades of a rotor: Simulated's symmetric sails (tag {@code aeroswashplate:blade_sails})
     */
    public static final TagKey<Block> BLADE_SAILS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(AeroSwashplate.MOD_ID, "blade_sails"));

    /**
     * @return whether a block on a rotor or a blade is a blade element
     */
    public static boolean isBladeSail(final BlockState state) {
        return state.is(BLADE_SAILS);
    }

    protected RotorBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    /**
     * @return whether this rotor is the upper one of a coaxial pair whose repeater ring reverses the shaft: it turns the
     * other way, its blades are the mirror image of those of the lower rotor
     */
    public boolean isMirrored() {
        final RepeaterRingBlockEntity repeater = this.getRepeaterRing();
        return repeater != null && repeater.isReversing();
    }

    // ------------------------------------------------------------------------------------------------------------
    // what the mount knows of its rotor
    // ------------------------------------------------------------------------------------------------------------

    /**
     * Adds the sub-levels of the blades on the rotor to {@code out}.
     */
    protected abstract void collectBlades(List<UUID> out);

    /**
     * @return the spin of the rotor relative to the block it is mounted on as its drive sets it, about the bearing facing
     * [rad/s], or NaN if it is not assembled
     */
    protected abstract double drivenSpinRate();

    /**
     * @return the moment of inertia of the blades about the rotor axis [kpg m^2]: the craft carries them
     */
    protected abstract double carriedAxialInertia();

    /**
     * @return how hard the blades can turn the craft by their pull outwards: half the sum over the blades of mass, distance
     * of its center from its hinge and distance of the hinge from the axis [kpg m^2]
     */
    protected abstract double carriedHubMoment();

    /**
     * Where the rotor is on its craft, for the air: on the axis of its bearing, turned by its drive. The rotor body is
     * held there by the bearing servo, which gives a little: at top speed, while the craft tilts quickly, the hub sat up
     * to a tenth of a block off the axis and leaned a little, each rotor of a coaxial pair by its own amount, and
     * the large forces of the blades taken where the hub was gave a torque about the axis that the two rotors did not
     * cancel. The hub only carries the blades along: they are taken where they belong.
     *
     * @param twistOut       set to the turn of the rotor about the bearing axis, in the frame of the craft
     * @param rotorCenterOut set to a point of the rotor, in the coordinates of its plot
     * @param craftCenterOut set to the point of the craft it sits on with the rotor not turned, in the craft's plot
     * @return false while that is not known: the rotor is taken where its body is
     */
    protected abstract boolean craftFrameOfRotor(ServerSubLevel rotor, SubLevel body, Quaterniond twistOut,
                                                 Vector3d rotorCenterOut, Vector3d craftCenterOut);

    /**
     * Where a blade held by a link stands, as a rigid blade would: hinged on the rotor at {@code rotorAnchorOut} (in the
     * frame of the rotor), at {@code bladeAnchorOut} of its own frame, turned by {@code rotationOut} relative to the
     * rotor. The physical blade follows that closely, but at high speed it shakes a little on its bearing; the air sees
     * the blade where its link holds it, so the two rotors of a coaxial pair get the same forces.
     *
     * @return false for a blade not held by a link: its own pose is used
     */
    protected abstract boolean idealBladeFrame(UUID blade, Vector3d rotorAnchorOut, Vector3d bladeAnchorOut, Quaterniond rotationOut);

    /**
     * Called once after every physics step: the mount puts the blades where they are drawn.
     */
    protected abstract void afterPhysicsStep(double timeStep);

    // ------------------------------------------------------------------------------------------------------------
    // game tick
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public void onLoad() {
        super.onLoad();
        EarlyTicks.registerActor(this);
    }

    /**
     * Once per tick on a craft, before Sable moves it: a rotor of a craft that was just loaded is held and driven from the
     * first moment (see {@link EarlyTicks}).
     */
    @Override
    public void sable$tick(final ServerSubLevel craft) {
        // (nothing is taken apart or put together here: Sable is going over its sub-levels)
        if (this.level != null && !this.isRemoved() && this.isAssembled() && !this.assembleNextTick) {
            this.earlyTicks.tickEarly(this.level.getGameTime(), this::tick);
        }
    }

    @Override
    public void tick() {
        this.earlyTicks.ticked();
        super.tick();

        final Level level = this.getLevel();
        if (level == null || level.isClientSide) {
            return;
        }

        final UUID rotorId = this.getSubLevelID();
        if (this.isRemoved() || !this.isAssembled() || rotorId == null) {
            RotorRegistry.unregister(this);
            this.blades.clear();
            this.frameValid = false;
            this.spinRate = 0.0;
            this.thrustSum = 0.0;
            this.thrustSamples = 0;
            this.spinRateSum = 0.0;
            this.spinRateSamples = 0;
            this.hasLastRelative = false;
            this.poseSpinValid = false;
            this.momentSum.zero();
            this.axialTorqueSum = 0.0;
            this.axialTorque = 0.0;
            this.tiltMoment.zero();
            this.forceSum.zero();
            this.thrustVector.zero();
            this.cyclic.reset();
            this.cyclicU = this.cyclicV = this.bladeCollective = 0.0;
            this.tiltAngle = 0.0;
            this.hubStiffness = 0.0;
            this.stepBladeMoment = 0.0;
            this.diskValid = false;
            this.diskTurnAngle = 0.0;
            this.publish(0.0f, 0, 0.0f);
            return;
        }

        RotorRegistry.register(this, rotorId);
        RotorRegistry.markManaged(level, rotorId);
        this.blades.clear();
        this.collectBlades(this.blades);
        for (final UUID blade : this.blades) {
            RotorRegistry.markManaged(level, blade);
        }
        // (the blades by the hub that carries them)
        if (level instanceof final ServerLevel serverLevel && this.getRotor() instanceof final ServerSubLevel rotor) {
            RotorColliders.claim(serverLevel, rotor);
        }

        this.measurePoseSpin(level, rotorId);

        // averaged over the physics sub-steps of the last tick
        final double thrust = this.thrustSamples > 0 ? this.thrustSum / this.thrustSamples : 0.0;
        if (this.thrustSamples > 0) {
            this.tiltMoment.set(this.momentSum).div(this.thrustSamples);
            this.thrustVector.set(this.forceSum).div(this.thrustSamples);
            final SubLevel body = Sable.HELPER.getContaining(this);
            if (body != null) {
                body.logicalPose().transformNormalInverse(this.tiltMoment);
                body.logicalPose().transformNormalInverse(this.thrustVector);
            }
        } else {
            this.tiltMoment.zero();
            this.thrustVector.zero();
        }
        this.momentSum.zero();
        this.forceSum.zero();
        this.axialTorque = this.thrustSamples > 0 ? this.axialTorqueSum / this.thrustSamples : 0.0;
        this.axialTorqueSum = 0.0;
        final double rate = this.poseSpinValid ? this.poseSpinRate
                : this.spinRateSamples > 0 ? this.spinRateSum / this.spinRateSamples : 0.0;
        this.thrustSum = 0.0;
        this.thrustSamples = 0;
        this.spinRateSum = 0.0;
        this.spinRateSamples = 0;
        this.publish((float) thrust, this.stepElements, (float) (rate * 60.0 / (2.0 * Math.PI)));
    }

    /**
     * @return the body that turns on this bearing, null while it is not loaded
     */
    final @Nullable SubLevel getRotor() {
        final Level level = this.getLevel();
        final SubLevelContainer container = level != null ? SubLevelContainer.getContainer(level) : null;
        final SubLevel rotor = container != null && this.getSubLevelID() != null ? container.getSubLevel(this.getSubLevelID()) : null;
        return rotor == null || rotor.isRemoved() ? null : rotor;
    }

    /**
     * @return how far the rotor stands turned about the bearing facing, relative to the block the bearing sits on [deg],
     * NaN while it is not loaded
     */
    protected double rotorAngleDegrees() {
        final SubLevel rotor = this.getRotor();
        if (rotor == null) {
            return Double.NaN;
        }
        final SubLevel body = Sable.HELPER.getContaining(this);
        final Quaterniond relative = body != null ? new Quaterniond(body.logicalPose().orientation()).conjugate() : new Quaterniond();
        relative.mul(rotor.logicalPose().orientation());
        return Math.toDegrees(MastTurn.angle(relative, this.mastTurn(), vector(this.getBlockState().getValue(SwivelBearingBlock.FACING))));
    }

    /**
     * @return the way the hub faces among the blocks of the rotor: as this block did when the rotor was assembled. It is another one if
     * the blocks of the craft were turned since, see {@link MastTurn}.
     */
    public final Direction getHubFacing() {
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final BlockPos plate = this.getPlatePos();
        if (this.level == null || plate == null || !this.isAssembled()) {
            return facing;
        }
        final BlockState hub = this.level.getBlockState(plate);
        return hub.getBlock() instanceof SwivelBearingPlateBlock ? hub.getValue(SwivelBearingPlateBlock.FACING) : facing;
    }

    /**
     * @return what takes a direction among the blocks of the rotor to the one among those of the craft, with the rotor at angle 0 (see
     * {@link MastTurn})
     */
    public final Quaterniond mastTurn() {
        return MastTurn.between(vector(this.getHubFacing()), vector(this.getBlockState().getValue(SwivelBearingBlock.FACING)));
    }

    /**
     * @return how the blocks of the craft were turned since the rotor was assembled. It goes back between them turned the same way.
     */
    public final Rotation turnedSinceAssembly() {
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final Direction hub = this.getHubFacing();
        if (facing.getAxis().isHorizontal() && hub.getAxis().isHorizontal()) {
            for (final Rotation rotation : Rotation.values()) {
                if (rotation.rotate(hub) == facing) {
                    return rotation;
                }
            }
        }
        // (an upright mast faces the same way after every turn)
        return this.turned;
    }

    /**
     * The blocks of the craft were turned, the rotor stays as it is (or is turned as a body).
     */
    public final void turn(final Rotation rotation) {
        this.turned = this.isAssembled() ? this.turned.getRotated(rotation) : Rotation.NONE;
        this.setChanged();
    }

    /**
     * The rotor was assembled or taken apart: its blocks face the same way as those of the craft.
     */
    protected final void forgetTurns() {
        this.turned = Rotation.NONE;
    }

    /**
     * The joint measures its angle between a direction on the bearing and one on the hub that only depend on where the two face.
     *
     * @return the angle of the joint with the rotor at angle 0 [deg]
     */
    protected final double jointOffset() {
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final Direction hub = this.getHubFacing();
        if (facing == hub) {
            return 0.0;
        }
        // (up stays up when blocks are turned)
        return 90.0 * (QuarterTurns.between(facing, QuarterTurns.jointZero(facing), Direction.UP)
                - QuarterTurns.between(hub, QuarterTurns.jointZero(hub), Direction.UP));
    }

    private static Vector3d vector(final Direction direction) {
        return new Vector3d(direction.getStepX(), direction.getStepY(), direction.getStepZ());
    }

    /**
     * Measures how far the rotor turned about the bearing axis, relative to the block the bearing sits on,
     * since the last game tick.
     */
    private void measurePoseSpin(final Level level, final UUID rotorId) {
        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        final SubLevel rotor = container != null ? container.getSubLevel(rotorId) : null;
        if (rotor == null) {
            this.hasLastRelative = false;
            this.poseSpinValid = false;
            return;
        }

        // orientation of the rotor in the frame of the bearing
        final Quaterniond relative = this.scratchRotation;
        final SubLevel body = Sable.HELPER.getContaining(this);
        if (body != null) {
            body.logicalPose().orientation().conjugate(relative);
        } else {
            relative.identity();
        }
        relative.mul(rotor.logicalPose().orientation());

        if (this.hasLastRelative) {
            // rotation since the last tick, in the frame of the bearing, and its twist about the bearing axis
            final Quaterniond delta = new Quaterniond(this.lastRelative).conjugate().premul(relative);
            if (delta.w < 0.0) {
                delta.set(-delta.x, -delta.y, -delta.z, -delta.w);
            }
            final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
            final double along = delta.x * facing.getStepX() + delta.y * facing.getStepY() + delta.z * facing.getStepZ();
            final double angle = 2.0 * Math.atan2(along, delta.w);
            this.poseSpinRate = angle * TICKS_PER_SECOND;
            this.poseSpinValid = true;
        }
        this.lastRelative.set(relative);
        this.hasLastRelative = true;
    }

    /**
     * What the goggles show of a rotor
     */
    private record Shown(float thrust, int elements, float rpm, float airShare, float gyroscope, float tilt, byte tiltSide, float thrustTilt,
                         byte thrustTiltSide) {
        static final Shown NOTHING = new Shown(0.0f, 0, 0.0f, 1.0f, 0.0f, 0.0f, (byte) -1, 0.0f, (byte) -1);

        /**
         * @param air density of the air at the bearing now
         * @return whether nobody would miss the difference
         */
        boolean isLike(final Shown now, final double air) {
            return this.elements == now.elements && this.tiltSide == now.tiltSide && this.thrustTiltSide == now.thrustTiltSide
                    && isLike(this.thrust, now.thrust, 1.0f, 0.02f) && isLike(this.rpm, now.rpm, 0.5f, 0.0f)
                    && Math.abs(this.airShare - now.airShare) * air <= 0.005 && isLike(this.gyroscope, now.gyroscope, 5.0f, 0.02f)
                    && isLike(this.tilt, now.tilt, 1.0f, 0.05f) && isLike(this.thrustTilt, now.thrustTilt, 0.25f, 0.0f);
        }

        private static boolean isLike(final float one, final float other, final float most, final float part) {
            return Math.abs(one - other) <= Math.max(most, part * Math.abs(one));
        }
    }

    private void publish(final float thrust, final int elements, final float rpm) {
        this.displayThrust = thrust;
        this.displayElements = elements;
        this.displayRpm = rpm;
        this.displayGyroscope = (float) this.hubStiffness;
        this.displayTilt = (float) this.tiltMoment.length();
        final Direction side = this.getTiltSide();
        this.displayTiltSide = (byte) (side != null ? side.get3DDataValue() : -1);
        this.displayThrustTilt = (float) this.getThrustTiltDegrees();
        final Direction thrustSide = this.getThrustTiltSide();
        this.displayThrustTiltSide = (byte) (thrustSide != null ? thrustSide.get3DDataValue() : -1);

        if (this.level != null && this.level.getGameTime() % 10 == 0) {
            // (against what they know, not against the last tick: what changes slowly changes, too)
            final double air = this.airAtBearing();
            this.displayAirShare = this.isAssembled() && air > 0.0 ? (float) (this.airDensity / air) : 1.0f;
            final Shown now = new Shown(this.displayThrust, this.displayElements, this.displayRpm, this.displayAirShare, this.displayGyroscope,
                    this.displayTilt, this.displayTiltSide, this.displayThrustTilt, this.displayThrustTiltSide);
            if (!this.shown.isLike(now, air)) {
                this.shown = now;
                this.sendData();
            }
        }
    }

    @Override
    public void invalidate() {
        super.invalidate();
        RotorRegistry.unregister(this);
    }

    @Override
    public void remove() {
        RotorRegistry.unregister(this);
        super.remove();
    }

    // ------------------------------------------------------------------------------------------------------------
    // physics sub-step
    // ------------------------------------------------------------------------------------------------------------

    /**
     * What the second half of a sub-step needs from the first one, next to the {@link #sails}
     *
     * @param craft takes the loads of the rotor, null where it stands in the world: the ground takes them
     */
    private record Step(@Nullable ServerSubLevel craft, BladeElementModel.Params params) {
    }

    /**
     * A sail of the rotor as it stands in a sub-step
     */
    private static final class Sail {
        final BladeElementModel.Element element = new BladeElementModel.Element();
        /**
         * Its place in the world, and on the craft that takes the loads of the rotor (if there is one)
         */
        final Vector3d world = new Vector3d();
        final Vector3d onCraft = new Vector3d();
        /**
         * The normal of its plate in the world
         */
        final Vector3d normal = new Vector3d();
        /**
         * The speed the rotor gives it, as a vector and as a number that is negative while the rotor turns the other way [m/s]
         */
        final Vector3d turning = new Vector3d();
        double speed;
        /**
         * Its direction in the disk, in the coordinates of the cyclic fit
         */
        double du;
        double dv;
        /**
         * Its drag as a sail like any other on a craft [pN / (m/s)], NaN without one
         */
        double drag;
    }

    /**
     * Takes the blocks of a body to where they are in the world, and on the craft if that is known better than by way of the world.
     */
    private static final class Placement {
        /**
         * A point of the body, in the coordinates of its plot, where it is, and how the body is turned around it
         */
        final Vector3d point = new Vector3d();
        final Vector3d world = new Vector3d();
        final Matrix3d toWorld = new Matrix3d();
        boolean craftKnown;
        final Vector3d onCraft = new Vector3d();
        final Matrix3d toCraft = new Matrix3d();
        private final Quaterniond rotation = new Quaterniond();

        /**
         * A body where its pose has it
         */
        void of(final Pose3dc pose) {
            this.point.set(pose.rotationPoint());
            this.world.set(pose.position());
            this.turned(pose);
            this.craftKnown = false;
        }

        /**
         * @return how something with that pose is turned (and scaled)
         */
        private Matrix3d turned(final Pose3dc pose) {
            return this.toWorld.rotation(this.rotation.set(pose.orientation()).normalize()).scale(pose.scale());
        }
    }

    private @Nullable Step step;

    /**
     * First half of a physics sub-step: where the rotor is, how it moves, and how its blades stand.
     * {@link RotorAerodynamics} has all rotors do that before the first of them pushes its craft.
     */
    protected void measureBlades(final double timeStep) {
        this.step = null;
        final Level level = this.getLevel();
        final UUID rotorId = this.getSubLevelID();
        if (level == null || level.isClientSide || this.isRemoved() || !this.isAssembled() || rotorId == null) {
            return;
        }

        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !(container.getSubLevel(rotorId) instanceof final ServerSubLevel rotor) || rotor.isRemoved()) {
            return;
        }

        final RigidBodyHandle rotorHandle = RigidBodyHandle.of(rotor);
        if (rotorHandle == null) {
            return;
        }

        final SubLevel body = Sable.HELPER.getContaining(this);
        this.updateFrame(body);

        // motion of the block the bearing sits on
        this.linear.zero();
        this.angular.zero();
        this.bodyCenter.zero();
        if (body instanceof final ServerSubLevel serverBody) {
            final RigidBodyHandle bodyHandle = RigidBodyHandle.of(serverBody);
            if (bodyHandle != null) {
                bodyHandle.getLinearVelocity(this.linear);
                bodyHandle.getAngularVelocity(this.angular);
                this.bodyCenter.set(body.logicalPose().position());
            }
        }
        this.relative.set(this.hub).sub(this.bodyCenter);
        this.climbing = this.angular.cross(this.relative, this.velocity).add(this.linear).dot(this.axis);

        // Rotation speed of the rotor relative to the bearing. Measured from the pose when possible: the velocity
        // Sable reports for a rotor held by a loaded bearing constraint is off (it under-reports the servo driven
        // spin and shows wobble that the rotor does not really do).
        double rate = rotorHandle.getAngularVelocity(this.direction).dot(this.axis) - this.angular.dot(this.axis);
        this.spinRateSum += rate;
        this.spinRateSamples++;
        if (this.poseSpinValid) {
            rate = this.poseSpinRate;
        } else if (!Double.isNaN(this.drivenSpinRate())) {
            // just loaded: it turns as its drive turns it
            rate = this.drivenSpinRate();
        }
        this.spinRate = rate;

        final ServerSubLevel craft = body instanceof final ServerSubLevel found && !found.isRemoved() && found != rotor ? found : null;
        this.craftFrame = body != null && this.craftFrameOfRotor(rotor, body, this.frameTwist, this.frameRotorCenter, this.frameCraftCenter);

        // First the pitch of all blades, then their forces: a flapping blade rises where it has more pitch and does not
        // lift harder there. The disk leans instead (see RotorDisk). When the pitch was looked for in the past, the
        // blades pushed the craft with their full lift until that was found: every change of the cyclic pitch gave the
        // craft a kick, and taking the pitch away kicked it back.
        this.updateDiskBasis(body);
        this.cyclicNow.reset();
        this.cyclic.decay(Math.exp(-timeStep / CYCLIC_TIME_CONSTANT));
        this.stepHeightSum = 0.0;
        this.stepHeightWeight = 0.0;
        this.stepRadiusSum = 0.0;
        this.stepRadiusCount = 0;
        this.stepSails = 0;
        this.stepSailRadiusSum = 0.0;
        this.stepRadiusSquareSum = 0.0;
        this.lookAtSails(container, rotor, body, craft);
        final BladeElementModel.Params params = AeroConfig.bladeParams(this.stepSails, this.stepSailRadiusSum);
        if (this.stepHeightWeight > 0.0) {
            this.rotorHeight = this.stepHeightSum / this.stepHeightWeight;
        }
        this.solveCyclic();
        this.craftPitch = this.getSharedPitch();
        this.step = new Step(craft, params);

        this.power = this.airDensity * this.getLiftWeight();
        final double swirl = this.airDensity * params.liftPerSpeed() * params.normalisation() * params.inPlaneFactor()
                * Math.abs(this.spinRate) * this.stepRadiusSquareSum;
        this.profileTorque = swirl * params.profileDrag();
        this.pitchTorque = swirl * params.inducedDrag();
    }

    /**
     * Second half of a physics sub-step: computes and queues the aerodynamic forces of every blade element of this rotor.
     */
    protected void pushCraft(final double timeStep) {
        final Step now = this.step;
        this.step = null;
        if (now == null) {
            return;
        }
        final ServerSubLevel craft = now.craft();
        this.updateThroughFlow();
        // (the moment of the air is that of the last step)
        this.updateGyroscope(this.stepBladeMoment);
        this.updateDisk(timeStep);

        this.stepThrust = 0.0;
        this.stepThrustWeight = 0.0;
        this.stepThrustHeight = 0.0;
        this.stepBladeMoment = 0.0;
        this.stepClimbDamping = 0.0;
        this.stepTurnDamping = 0.0;
        this.stepSideDamping = 0.0;
        this.stepRestThrust = 0.0;
        this.stepShareSum = 0.0;
        this.stepShareSquareSum = 0.0;
        this.stepForce.zero();
        this.stepMoment.zero();
        this.stepElements = 0;
        this.pushSails(now.params(), craft, timeStep);
        this.tiltThrust(craft, timeStep);
        if (craft != null) {
            this.pullHub(craft, timeStep);
            this.applyRotorInertia(craft, timeStep);
        } else {
            this.lastDrivenSpin = Double.NaN;
        }

        this.thrustSum += this.stepThrust;
        this.thrustSamples++;
        this.forceSum.add(this.stepForce);
        // only the part that tilts the rotor disk, not the drag torque about the axis
        this.axialTorqueSum += this.stepMoment.dot(this.axis);
        this.stepMoment.fma(-this.stepMoment.dot(this.axis), this.axis);
        this.momentSum.add(this.stepMoment);
    }

    /**
     * Looks how the sails of the rotor and of its blades stand, for the forces on them and for the pitch they have together.
     */
    private void lookAtSails(final SubLevelContainer container, final ServerSubLevel rotor, @Nullable final SubLevel body,
                             @Nullable final ServerSubLevel craft) {
        this.sailCount = 0;
        final int budget = AeroConfig.maxBladeElements();
        this.placement.of(rotor.logicalPose());
        this.lookAtSails(rotor, craft, budget);
        for (final UUID bladeId : this.blades) {
            if (this.sailCount >= budget) {
                break;
            }
            if (container.getSubLevel(bladeId) instanceof final ServerSubLevel blade && blade != rotor && !blade.isRemoved()) {
                if (this.idealBladeFrame(bladeId, this.idealRotorAnchor, this.idealBladeAnchor, this.idealRotation)) {
                    this.placeIdealBlade(rotor, body);
                } else {
                    this.placement.of(blade.logicalPose());
                }
                this.lookAtSails(blade, craft, budget);
            }
        }
    }

    /**
     * A blade where its link holds it: through the hinge into the frame of the rotor, and from there onto the craft, on the axis of the
     * bearing (see {@link #craftFrameOfRotor}).
     */
    private void placeIdealBlade(final ServerSubLevel rotor, @Nullable final SubLevel body) {
        final Placement blade = this.placement;
        blade.point.set(this.idealBladeAnchor);
        blade.craftKnown = this.craftFrame && body != null;
        if (blade.craftKnown) {
            this.frameTwist.transform(blade.onCraft.set(this.idealRotorAnchor).sub(this.frameRotorCenter)).add(this.frameCraftCenter);
            blade.toCraft.rotation(this.frameTwist.mul(this.idealRotation, blade.rotation).normalize());
            body.logicalPose().transformPosition(blade.onCraft, blade.world);
            blade.turned(body.logicalPose()).mul(blade.toCraft);
        } else {
            rotor.logicalPose().transformPosition(this.idealRotorAnchor, blade.world);
            blade.turned(rotor.logicalPose()).rotate(this.idealRotation);
        }
    }

    /**
     * Adds the sails of {@code source} (a blade, or the hub with what someone built on it), which is where {@link #placement} has it.
     */
    private void lookAtSails(final ServerSubLevel source, @Nullable final ServerSubLevel craft, final int budget) {
        for (final BlockSubLevelLiftProvider.LiftProviderContext context : source.getPlot().getLiftProviders()) {
            if (this.sailCount >= budget) {
                return;
            }
            // only symmetric sails are blades: a symmetric profile can push both ways (reverse thrust)
            if (!isBladeSail(context.state())) {
                continue;
            }
            if (this.sailCount == this.sails.size()) {
                this.sails.add(new Sail());
            }
            final Sail sail = this.sails.get(this.sailCount);
            final Vec3 dir = context.dir();
            this.placement.toWorld.transform(dir.x, dir.y, dir.z, sail.normal);
            final double length = sail.normal.length();
            if (length < 1.0e-4) {
                continue;
            }
            sail.normal.div(length);
            this.sailCount++;

            final BlockPos pos = context.pos();
            final Vector3d offset = this.relative.set(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).sub(this.placement.point);
            this.placement.toWorld.transform(offset, sail.world).add(this.placement.world);
            if (this.placement.craftKnown) {
                this.placement.toCraft.transform(offset, sail.onCraft).add(this.placement.onCraft);
            } else if (craft != null) {
                craft.logicalPose().transformPositionInverse(sail.world, sail.onCraft);
            }
            sail.drag = context.state().getBlock() instanceof final BlockSubLevelLiftProvider provider ? provider.sable$getParallelDragScalar() : Double.NaN;

            final BladeElementModel.Element element = sail.element;
            element.place(sail.world, sail.normal, this.hub, this.axis);
            final double radius = element.radius();
            sail.speed = this.spinRate * radius;
            sail.turning.set(this.axis).cross(sail.world.sub(this.hub, this.relative)).mul(this.spinRate);
            sail.du = element.towards(this.diskU);
            sail.dv = element.towards(this.diskV);

            this.stepHeightSum += radius * element.height();
            this.stepHeightWeight += radius;
            this.stepSails++;
            this.stepSailRadiusSum += radius;
            // the pitch of every blade, whatever turned it, feeds the cyclic fit (it is that against the way the rotor turns it, whatever the
            // craft does)
            if (element.works(sail.speed)) {
                final double pitch = element.pitch(sail.speed);
                final double cos = Math.cos(pitch);
                final double weight = radius * cos * cos;
                this.stepRadiusSum += radius;
                this.stepRadiusSquareSum += radius * radius;
                this.stepRadiusCount++;
                this.cyclic.add(sail.du, sail.dv, pitch, weight);
                this.cyclicNow.add(sail.du, sail.dv, pitch, weight);
            }
        }
    }

    /**
     * Finds the force on every sail and queues it on the craft.
     * <p>
     * The velocity of a sail is that of a point turning about the bearing axis at {@link #spinRate}, carried along by
     * the block the bearing sits on ({@link #linear}, {@link #angular}, {@link #bodyCenter}) except along that axis
     * ({@link #climbing}).
     *
     * @param craft takes the forces, null where the rotor stands in the world
     */
    private void pushSails(final BladeElementModel.Params params, @Nullable final ServerSubLevel craft, final double timeStep) {
        // (forces are only kept one by one while someone looks at them)
        final boolean kept = craft != null && craft.isTrackingIndividualQueuedForces();
        QueuedForceGroup forceGroup = null;
        for (int i = 0; i < this.sailCount; i++) {
            final Sail sail = this.sails.get(i);

            // velocity of the sail through the (still) air:
            // body linear + body angular x (p - body center) + spin * axis x (p - hub)
            // less what the whole rotor does along its axis: that is up to all blades together (see throughFlow)
            this.angular.cross(sail.world.sub(this.bodyCenter, this.relative), this.velocity).add(this.linear).fma(-this.climbing, this.axis);
            final double share = BladeElementModel.bladeShare(Math.abs(sail.speed), this.velocity.length());
            this.velocity.add(sail.turning);
            // A craft that flies faster than a blade turns carries it backwards through the air on one side: seen from the air
            // everything that is pitch is the other way round there.
            final double ahead = this.velocity.dot(sail.turning) < 0.0 ? -1.0 : 1.0;
            // a flapping blade rises where it has more pitch, until it lifts like the others
            final double flap = ahead * this.flapping * this.reliefAt(sail.du, sail.dv);

            final boolean moves = BladeElementModel.compute(sail.element, this.axis, this.velocity, flap, this.throughFlow, this.airDensity,
                    params, this.result);
            if (share < 1.0 && !Double.isNaN(sail.drag)) {
                final double byBlade = moves ? share * this.result.thrust : 0.0;
                BladeElementModel.rest(sail.normal, this.velocity, this.axis, share, sail.drag, this.airDensity, this.result);
                this.stepRestThrust += this.result.thrust - byBlade;
            } else if (!moves) {
                continue;
            }

            final double radius = sail.element.radius();
            this.stepShareSum += share * radius;
            this.stepShareSquareSum += share * radius * radius;
            this.stepThrust += this.result.thrust;
            this.stepThrustWeight += Math.abs(this.result.thrust);
            this.stepThrustHeight += Math.abs(this.result.thrust) * sail.element.height();
            this.stepBladeMoment += 0.5 * radius * this.result.thrustSlope;
            this.stepClimbDamping += this.result.thrustPerLift * this.throughFlowDamping;
            this.stepTurnDamping += 0.5 * radius * radius * this.result.thrustSlope / Math.max(0.1, Math.abs(sail.speed));
            // (the drag grows evenly with the speed, and half of the blades move across that way)
            this.stepSideDamping += Math.max(0.0, -0.5 * this.result.force.dot(sail.turning) / Math.max(1.0e-3, sail.speed * sail.speed));
            this.stepForce.add(this.result.force);
            this.stepElements++;
            // moment += (p - hub) x force
            this.stepMoment.add(sail.world.sub(this.hub, this.relative).cross(this.result.force));

            // forces are queued as impulses, in the local frame of the craft
            if (craft != null) {
                craft.logicalPose().transformNormalInverse(this.result.force, this.impulse).mul(timeStep);
                if (forceGroup == null) {
                    forceGroup = craft.getOrCreateQueuedForceGroup(ForceGroups.PROPULSION.get());
                }
                forceGroup.applyAndRecordPointForce(kept ? new Vector3d(sail.onCraft) : sail.onCraft, kept ? new Vector3d(this.impulse) : this.impulse);
            }
        }
    }

    /**
     * The tilted disk tilts the thrust of the rotor: the thrust of all its blades turns with the disk, at the center of
     * the thrust on the rotor axis. Each blade on its hinge tilts its lift along its own radius and along its flapping
     * motion, which together tilt the total thrust and leave the torque about the shaft as it is. Turning the force of
     * every blade with the disk instead gave the blades on either side a push along their way round wherever their thrust
     * was not alike (while the cyclic pitch changed): a torque about the shaft of the same sign for both rotors of a
     * coaxial pair, which turned the craft.
     */
    private void tiltThrust(@Nullable final ServerSubLevel carrier, final double timeStep) {
        if (this.diskTurnAngle <= 0.0 || this.stepThrust == 0.0) {
            return;
        }
        final Vector3d thrust = new Vector3d(this.axis).mul(this.stepThrust);
        final Vector3d tilted = new Vector3d(thrust);
        BladeElementModel.rotateAbout(tilted, this.diskTurnAxis, this.diskTurnAngle);
        final Vector3d change = tilted.sub(thrust);
        final double height = this.stepThrustWeight > 0.0 ? this.stepThrustHeight / this.stepThrustWeight : 0.0;
        final Vector3d at = new Vector3d(this.hub).fma(height, this.axis);
        this.stepForce.add(change);
        this.stepMoment.add(new Vector3d(at).sub(this.hub).cross(change));
        if (carrier == null) {
            return;
        }
        final Pose3d carrierPose = carrier.logicalPose();
        final Vector3d local = carrierPose.transformPositionInverse(at, new Vector3d());
        final Vector3d impulse = carrierPose.transformNormalInverse(change.mul(timeStep, new Vector3d()));
        carrier.getOrCreateQueuedForceGroup(ForceGroups.PROPULSION.get()).applyAndRecordPointForce(local, impulse);
    }

    /**
     * The blades pull outwards in the plane of their disk: when that is not square to the mast they turn the craft after
     * it (see {@link RotorDisk#hubStiffness}).
     */
    private void pullHub(final ServerSubLevel craft, final double timeStep) {
        if (!(this.hubStiffness > 0.0) || this.diskTurnAngle <= 0.0) {
            return;
        }
        // (for huge blades on a tiny craft: no harder than a step of the simulation can follow)
        final Vector3d turn = craft.logicalPose().transformNormalInverse(new Vector3d(this.diskTurnAxis));
        final double inertia = craft.getMassTracker().getInertiaTensor().transform(turn, new Vector3d()).dot(turn);
        final double stiffness = Math.min(this.hubStiffness, 0.25 * inertia / (timeStep * timeStep));
        final double moment = stiffness * this.diskTurnAngle;
        this.stepMoment.fma(moment, this.diskTurnAxis);
        craft.getOrCreateQueuedForceGroup(ForceGroups.PROPULSION.get()).getForceTotal().applyAngularImpulse(turn.mul(moment * timeStep));
    }

    /**
     * The momentum the drive gives the rotor, taken from the craft (see {@link RotorGyro}).
     */
    private void applyRotorInertia(final ServerSubLevel craft, final double timeStep) {
        final double inertia = this.carriedAxialInertia();
        final double driven = this.drivenSpinRate();
        final double spin = Double.isNaN(driven) ? this.spinRate : driven;
        if (!(inertia > 0.0) || Double.isNaN(spin)) {
            this.lastDrivenSpin = Double.NaN;
            return;
        }
        final Vector3d impulse = RotorGyro.craftImpulse(this.axis, inertia, spin, this.lastDrivenSpin, new Vector3d());
        this.lastDrivenSpin = spin;
        craft.logicalPose().transformNormalInverse(impulse);
        craft.getOrCreateQueuedForceGroup(ForceGroups.PROPULSION.get()).getForceTotal().applyAngularImpulse(impulse);
    }

    /**
     * How far the rotor is from where {@link #craftFrameOfRotor} takes it, for tests: points of the rotor at its hub and
     * two blocks out from it on four sides, where the rotor body has them against where the craft frame puts them.
     *
     * @return the largest distance [blocks], NaN for a rotor taken where its body is
     */
    public double craftFrameError() {
        final Level level = this.getLevel();
        final SubLevelContainer container = level != null ? SubLevelContainer.getContainer(level) : null;
        final SubLevel body = level != null ? Sable.HELPER.getContaining(this) : null;
        if (container == null || body == null || this.getSubLevelID() == null
                || !(container.getSubLevel(this.getSubLevelID()) instanceof final ServerSubLevel rotor)) {
            return Double.NaN;
        }
        final Quaterniond twist = new Quaterniond();
        final Vector3d rotorCenter = new Vector3d();
        final Vector3d craftCenter = new Vector3d();
        if (!this.craftFrameOfRotor(rotor, body, twist, rotorCenter, craftCenter)) {
            return Double.NaN;
        }
        double worst = 0.0;
        for (final Direction side : Direction.values()) {
            if (side.getAxis() == this.getBlockState().getValue(SwivelBearingBlock.FACING).getAxis()) {
                continue;
            }
            for (final int out : new int[]{0, 2}) {
                final Vector3d offset = new Vector3d(side.getStepX(), side.getStepY(), side.getStepZ()).mul(out);
                final Vector3d viaRotor = rotor.logicalPose().transformPosition(new Vector3d(rotorCenter).add(offset));
                final Vector3d viaCraft = body.logicalPose().transformPosition(twist.transform(new Vector3d(offset)).add(craftCenter));
                worst = Math.max(worst, viaRotor.distance(viaCraft));
            }
        }
        return worst;
    }

    /**
     * The two directions across the mast the cyclic pitch is given in, fixed to the craft.
     */
    private void updateDiskBasis(@Nullable final SubLevel body) {
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        if (facing.getAxis() == Direction.Axis.Y) {
            this.diskU.set(1.0, 0.0, 0.0);
        } else {
            this.diskU.set(0.0, 1.0, 0.0);
        }
        this.diskV.set(facing.getStepX(), facing.getStepY(), facing.getStepZ()).cross(this.diskU);
        if (body != null) {
            body.logicalPose().transformNormal(this.diskU);
            body.logicalPose().transformNormal(this.diskV);
        }
        this.flapping = AeroConfig.flapping();
    }

    /**
     * The cyclic pitch of the blades: as they stand now when they cover the disk (three blades or more), over the last
     * part of a turn for a rotor with one or two blades, which show only one direction at a time.
     */
    private void solveCyclic() {
        final double coverage = this.cyclicNow.coverage();
        this.cyclicNow.solve(1.0e-6);
        final boolean covered = coverage > COVERED;
        final CyclicEstimator fit;
        if (covered) {
            fit = this.cyclicNow;
        } else {
            this.cyclic.solve(CYCLIC_REGULARISATION);
            fit = this.cyclic;
        }
        this.cyclicU = fit.cyclicU();
        this.cyclicV = fit.cyclicV();
        this.bladeCollective = fit.collective();
        this.cyclicTime = covered ? 0.0 : CYCLIC_TIME_CONSTANT;
        // two blades show at once how much more pitch one has than the other
        this.relieveNow = covered || this.cyclicNow.spread() > 0.3;
    }

    /**
     * @return the pitch a flapping blade gives way to in a direction of the disk
     */
    private double reliefAt(final double du, final double dv) {
        return this.relieveNow ? this.cyclicNow.cyclicAt(du, dv) : this.cyclicU * du + this.cyclicV * dv;
    }

    /**
     * @return the pitch all blades of the rotor share, as they stand in this step: positive pushes along the bearing facing [rad]
     */
    double getSharedPitch() {
        return this.relieveNow ? this.cyclicNow.collective() : this.cyclicNow.collectiveWithout(this.cyclicU, this.cyclicV);
    }

    /**
     * @return how much the rotor lifts per pitch, compared to others in the same air: its thrust at 10 degrees [pN]
     */
    double getLiftWeight() {
        return this.step != null ? this.step.params().liftPerSpeed() * Math.abs(this.spinRate) * this.stepRadiusSum : 0.0;
    }

    /**
     * @param pitch the pitch the rotors of the craft share that push along the same line as this one, see
     *              {@link RotorAerodynamics} [rad]
     */
    void setCraftPitch(final double pitch) {
        this.craftPitch = pitch;
    }

    /**
     * What the air does that streams through the disk while the craft climbs, sinks or flies ahead leaning.
     */
    private void updateThroughFlow() {
        final double mean = this.meanSpeed();
        this.throughFlow = BladeElementModel.throughFlow(this.craftPitch, this.climbing, mean, AeroConfig.windmill());
        this.throughFlowDamping = BladeElementModel.throughFlowDamping(this.craftPitch, this.climbing, mean, AeroConfig.windmill());
    }

    /**
     * @return mean speed the rotor gives its sails [m/s]
     */
    private double meanSpeed() {
        return this.stepRadiusCount > 0 ? Math.abs(this.spinRate) * this.stepRadiusSum / this.stepRadiusCount : 0.0;
    }

    /**
     * What the rotor is as a gyroscope at its speed, from the mass of its blades and the air on them.
     *
     * @param airMoment moment of the air per radian of cyclic pitch in the last step [Nm/rad]
     */
    private void updateGyroscope(final double airMoment) {
        final double inertia = this.carriedAxialInertia();
        final double spin = Math.abs(this.spinRate);
        if (!(inertia > 0.0)) {
            // the blades are part of the rotor body: the physics engine turns them with it, their gyroscope is real
            this.diskTime = spin > 1.0e-3 ? RotorDisk.LAG / spin : 0.0;
            this.hubStiffness = 0.0;
            return;
        }
        final double strength = AeroConfig.gyroscope();
        this.diskTime = RotorDisk.followTime(strength * inertia, spin, airMoment);
        this.hubStiffness = RotorDisk.hubStiffness(strength * this.carriedHubMoment(), spin);
    }

    /**
     * Tilts the rotor disk after the cyclic pitch of the blades.
     */
    private void updateDisk(final double timeStep) {
        // The disk rises on the side with more pitch, so the thrust tilts away from it: rotating about
        // (cyclic x axis) turns the axis towards -cyclic.
        this.tiltAxis.set(this.diskU).mul(this.cyclicU).fma(this.cyclicV, this.diskV);
        final double amplitude = this.tiltAxis.length();
        this.tiltAngle = Math.min(this.flapping * amplitude, MAX_DISK_TILT);
        if (this.tiltAngle > 1.0e-6) {
            this.tiltAxis.div(amplitude).cross(this.axis).normalize();
        } else {
            this.tiltAngle = 0.0;
        }

        // where the mast and the cyclic pitch put the disk; the disk itself follows a little late (a gyroscope)
        final Vector3d target = new Vector3d(this.axis);
        BladeElementModel.rotateAbout(target, this.tiltAxis, this.tiltAngle);
        if (!this.diskValid) {
            this.diskNormal.set(target);
            this.diskValid = true;
        }
        RotorDisk.follow(this.diskNormal, target, this.diskTime, timeStep, MAX_DISK_LAG);
        this.axis.cross(this.diskNormal, this.diskTurnAxis);
        final double sin = this.diskTurnAxis.length();
        final double cos = this.axis.dot(this.diskNormal);
        this.diskTurnAngle = Math.atan2(sin, cos);
        if (sin > 1.0e-9) {
            this.diskTurnAxis.div(sin);
        } else {
            this.diskTurnAngle = 0.0;
        }
    }

    /**
     * What a ring that holds the angle of the craft, or a flight computer ({@link RotorHead}), needs to know of a rotor, from
     * its last step, in world space
     */
    public static final class ControlSample {
        /**
         * Thrust along the axis, and where it acts, from the center of mass of what the rotor sits on. (Where the rotor
         * was in the last step says little about where it is from a craft that has moved on since.)
         */
        public double thrust;
        public final Vector3d from = new Vector3d();
        /**
         * The part of the thrust that is not a matter of the pitch: the craft flies about as fast as its blades turn then, and carries them through the
         * air like any other sail [pN]
         */
        public double rests;
        public final Vector3d axis = new Vector3d();
        /**
         * What the air did to its blades altogether [pN]
         */
        public final Vector3d force = new Vector3d();
        /**
         * What all of that did to the craft about its center of mass, but for the torque of the shaft [Nm]
         */
        public final Vector3d moment = new Vector3d();
        /**
         * How far the disk is turned from the mast, and the cyclic pitch it follows, as the turn it makes [rad]
         */
        public final Vector3d diskTilt = new Vector3d();
        public final Vector3d diskPitch = new Vector3d();
        /**
         * see {@link #stepBladeMoment}
         */
        public double bladeMoment;
        /**
         * see {@link #stepClimbDamping}
         */
        public double climbDamping;
        public double turnDamping;
        /**
         * see {@link #stepSideDamping}
         */
        public double sideDamping;
        /**
         * How hard the disk pulls the craft after it [Nm/rad], and how it follows the mast [s]
         */
        public double hubStiffness;
        public double diskTime;
        /**
         * How late the disk knows the cyclic pitch [s], 0 for at once
         */
        public double cyclicTime;
        public double spin;
        /**
         * Thrust with 10 degrees of pitch in the air it works in [pN], as fast as the craft flies and standing still, and the pitch its blades
         * share [rad]
         */
        public double power;
        public double still;
        /**
         * How fast its blades go through the air for how fast they go round on the craft, which turns too
         */
        public double faster;
        public double pitch;
        /**
         * Speed along its axis, and the mean one it gives its sails [m/s]
         */
        public double climbing;
        public double turning;
        /**
         * Which way it turns about its axis: 1, right-handed, or -1
         */
        public int sense;
        /**
         * Drag torque about its axis: without pitch, and per square of the sine of the pitch [Nm]
         */
        public double profileTorque;
        public double pitchTorque;
    }

    /**
     * @return whether the rotor worked in the last step: {@code out} is set then
     */
    public boolean sampleControl(final ControlSample out) {
        if (this.isRemoved() || !this.frameValid || !this.diskValid || this.stepElements == 0) {
            return false;
        }
        out.thrust = this.stepThrust;
        out.rests = this.stepRestThrust;
        out.axis.set(this.axis);
        out.from.set(this.hub).sub(this.bodyCenter)
                .fma(this.stepThrustWeight > 0.0 ? this.stepThrustHeight / this.stepThrustWeight : 0.0, this.axis);
        out.force.set(this.stepForce);
        // (what turns the rotor about its axis is not part of the moment, see pushCraft)
        out.moment.set(this.hub).sub(this.bodyCenter).cross(this.stepForce).add(this.stepMoment);
        out.diskTilt.set(this.diskTurnAxis).mul(this.diskTurnAngle);
        if (this.tiltAngle > 0.0) {
            out.diskPitch.set(this.tiltAxis).mul(this.tiltAngle);
        } else {
            out.diskPitch.zero();
        }
        out.bladeMoment = this.stepBladeMoment;
        out.climbDamping = this.stepClimbDamping;
        out.turnDamping = this.stepTurnDamping;
        out.sideDamping = this.stepSideDamping;
        out.hubStiffness = this.hubStiffness;
        out.diskTime = this.diskTime;
        out.cyclicTime = this.cyclicTime;
        out.spin = Math.abs(this.spinRate);
        final double share = this.stepRadiusSum > 0.0 ? Math.min(1.0, this.stepShareSum / this.stepRadiusSum) : 1.0;
        final double shareOfTorque = this.stepRadiusSquareSum > 0.0 ? Math.min(1.0, this.stepShareSquareSum / this.stepRadiusSquareSum) : 1.0;
        // (a craft that turns about the mast carries the blades of one rotor faster through the air, and slower those of one that goes round the other way)
        out.faster = out.spin > 1.0e-3 ? Math.max(0.0, 1.0 + this.angular.dot(this.axis) / this.spinRate) : 1.0;
        out.power = share * out.faster * this.power;
        out.still = this.power;
        out.pitch = this.getSharedPitch();
        out.climbing = this.climbingNow();
        out.turning = this.meanSpeed();
        out.sense = this.spinRate < 0.0 ? -1 : 1;
        out.profileTorque = shareOfTorque * this.profileTorque;
        out.pitchTorque = shareOfTorque * this.pitchTorque;
        return true;
    }

    /**
     * @return how fast the rotor goes along its axis [m/s]. Since the blades were measured the craft has got faster or slower, and has leaned over
     * or back, and with the little pitch a light craft hovers with, that is a good part of the thrust.
     */
    private double climbingNow() {
        if (!(Sable.HELPER.getContaining(this) instanceof final ServerSubLevel body) || body.isRemoved()) {
            return this.climbing;
        }
        final RigidBodyHandle handle = RigidBodyHandle.of(body);
        if (handle == null) {
            return this.climbing;
        }
        final Pose3d pose = body.logicalPose();
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final Vector3d along = pose.transformNormal(new Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ())).normalize();
        final Vector3d from = pose.transformPosition(new Vector3d(this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.5, this.worldPosition.getZ() + 0.5))
                .sub(pose.position());
        return handle.getAngularVelocity(new Vector3d()).cross(from).add(handle.getLinearVelocity(new Vector3d())).dot(along);
    }

    /**
     * Whether the blades take the cyclic pitch of the ring the way it means it (1) or the other way round (-1), as
     * blades linked on their trailing edge do: from what the ring asked for and what the blades then did.
     */
    private double cyclicAnswer = 1.0;
    private boolean cyclicTried;
    private final Vector3d askedPitch = new Vector3d();

    /**
     * @param asked     the cyclic pitch the ring gave in the last step, as the turn it should make, world space [rad]
     * @param diskPitch what the disk then followed ({@link ControlSample#diskPitch})
     */
    public int followsCyclic(final Vector3dc asked, final Vector3dc diskPitch, final double timeStep) {
        final double keep = this.cyclicTime > 0.0 ? Math.exp(-timeStep / this.cyclicTime) : 0.0;
        this.askedPitch.mul(keep).fma(1.0 - keep, asked);
        final double size = this.askedPitch.lengthSquared();
        if (size > Math.toRadians(0.3) * Math.toRadians(0.3)) {
            final double same = Math.max(-1.0, Math.min(1.0, this.askedPitch.dot(diskPitch) / size));
            this.cyclicAnswer += 0.2 * (same - this.cyclicAnswer);
            this.cyclicTried = true;
        } else if (!this.cyclicTried) {
            // before the first cyclic pitch: as they take the collective pitch
            final RingStack rings = this.getRings();
            final double raised = rings != null ? rings.state().collectiveDeg() : 0.0;
            final double pitched = Math.toDegrees(this.bladeCollective);
            if (Math.abs(raised) > 0.3 && Math.abs(pitched) > 0.3) {
                this.cyclicAnswer = Math.signum(raised * pitched);
            }
        }
        return this.cyclicAnswer < 0.0 ? -1 : 1;
    }

    /**
     * @return the tilt ring that tilts this rotor (directly or through a repeater ring) if it holds the angle of the craft
     */
    public @Nullable SwashplateBlockEntity getHoldingRing() {
        final RingStack rings = this.getRings();
        final SwashplateBlockEntity ring = rings != null ? rings.first().tiltRing() : null;
        return ring != null && ring.isHoldingAngle() && !ring.isLed() ? ring : null;
    }

    /**
     * @return density of the air in the middle of the rotor, relative to sea level: 0 where the atmosphere of the dimension
     * ends and above; NaN without a rotor
     */
    double airAtRotor(@Nullable final SubLevel body) {
        final Level level = this.getLevel();
        if (level == null || level.isClientSide || this.isRemoved() || !this.isAssembled()) {
            return Double.NaN;
        }
        this.updateFrame(body);
        return DimensionPhysicsData.getAirPressure(level, new Vector3d(this.hub).fma(this.rotorHeight, this.axis));
    }

    void setAirDensity(final double density) {
        this.airDensity = density;
    }

    /**
     * Updates the rotor axis and hub in world space.
     */
    private void updateFrame(@Nullable final SubLevel body) {
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        this.axis.set(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        this.hub.set(this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.5, this.worldPosition.getZ() + 0.5);

        if (body != null) {
            final Pose3d pose = body.logicalPose();
            pose.transformPosition(this.hub);
            pose.transformNormal(this.axis);
            this.axis.normalize();
        }
        this.frameValid = true;
    }

    @Override
    public float propagateRotationTo(final KineticBlockEntity target,
                                     final BlockState stateFrom, final BlockState stateTo, final BlockPos diff,
                                     final boolean connectedViaAxes, final boolean connectedViaCogs) {
        if (PlateLinks.isForeignPlate(target, this.getPlatePos())) {
            return 0.0f;
        }
        return super.propagateRotationTo(target, stateFrom, stateTo, diff, connectedViaAxes, connectedViaCogs);
    }

    @Override
    public boolean isCustomConnection(final KineticBlockEntity other,
                                      final BlockState state, final BlockState otherState) {
        return !PlateLinks.isForeignPlate(other, this.getPlatePos()) && super.isCustomConnection(other, state, otherState);
    }

    // ------------------------------------------------------------------------------------------------------------
    // what the rotor did in the last tick
    // ------------------------------------------------------------------------------------------------------------

    /**
     * @return average thrust of the last tick, along the thrust direction (server: live, client: synced)
     */
    public float getRotorThrust() {
        return this.displayThrust;
    }

    /**
     * @return the side of the rotor disk that the aerodynamic moment lifts, in the frame of the block the bearing
     * sits on, or {@code null} if the rotor is balanced. Server side.
     */
    @Nullable
    public Direction getTiltSide() {
        final double moment = this.tiltMoment.length();
        if (moment < 1.0 || moment < 0.02 * Math.abs(this.displayThrust)) {
            return null;
        }
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        // a moment M lifts the side axis x M
        final Vector3d side = new Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ()).cross(this.tiltMoment);
        return Direction.getNearest(side.x, side.y, side.z);
    }

    /**
     * @return how far the aerodynamic force of the last tick is tilted away from the rotor axis [deg]. Server side.
     */
    public double getThrustTiltDegrees() {
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final double along = Math.abs(this.thrustVector.x * facing.getStepX() + this.thrustVector.y * facing.getStepY()
                + this.thrustVector.z * facing.getStepZ());
        final double total = this.thrustVector.length();
        if (total < 1.0) {
            return 0.0;
        }
        return Math.toDegrees(Math.acos(Math.min(1.0, along / total)));
    }

    /**
     * @return the side the thrust is tilted towards, in the frame of the block the bearing sits on, or {@code null}
     * if it is (almost) along the axis. Server side.
     */
    @Nullable
    public Direction getThrustTiltSide() {
        if (this.getThrustTiltDegrees() < 0.5) {
            return null;
        }
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final Vector3d lateral = new Vector3d(this.thrustVector);
        lateral.fma(-(lateral.x * facing.getStepX() + lateral.y * facing.getStepY() + lateral.z * facing.getStepZ()),
                new Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ()));
        return Direction.getNearest(lateral.x, lateral.y, lateral.z);
    }

    /**
     * @return the largest cyclic pitch of the blades [deg], whatever turned them. Server side.
     */
    public double getCyclicPitchDegrees() {
        return Math.toDegrees(Math.hypot(this.cyclicU, this.cyclicV));
    }

    /**
     * @return the side of the disk where the blades have the most pitch, in the frame of the block the bearing sits
     * on, or {@code null} without cyclic pitch. Server side.
     */
    @Nullable
    public Direction getCyclicSide() {
        if (this.getCyclicPitchDegrees() < 0.25) {
            return null;
        }
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final Vector3d u = facing.getAxis() == Direction.Axis.Y ? new Vector3d(1, 0, 0) : new Vector3d(0, 1, 0);
        final Vector3d v = new Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ()).cross(u);
        u.mul(this.cyclicU).fma(this.cyclicV, v);
        return Direction.getNearest(u.x, u.y, u.z);
    }

    /**
     * @return aerodynamic torque on the rotor about the bearing facing, averaged over the last tick. The drive holds
     * the rotor against it and passes it on to the block the bearing sits on: the two rotors of a coaxial pair cancel
     * when they are equal and opposite. Server side.
     */
    public double getAxialTorque() {
        return this.axialTorque;
    }

    /**
     * @return air density at the craft, 1 at sea level (Sable's air pressure). The thrust and the torque of the rotor
     * are in proportion to it.
     */
    public double getAirDensity() {
        return this.level != null && this.level.isClientSide ? this.displayAirShare * this.airAtBearing() : this.airDensity;
    }

    /**
     * @return density of the air at the bearing itself. The clients know it, too: a craft that climbs does not have to tell them
     */
    private double airAtBearing() {
        final Vector3d at = new Vector3d(this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.5, this.worldPosition.getZ() + 0.5);
        final SubLevel craft = Sable.HELPER.getContaining(this);
        if (craft != null) {
            craft.logicalPose().transformPosition(at);
        }
        return DimensionPhysicsData.getAirPressure(this.level, at);
    }

    /**
     * @return how hard the rotor holds its craft as a gyroscope [Nm per degree between the disk and the mast]
     */
    public double getGyroscope() {
        return Math.toRadians(this.level != null && this.level.isClientSide ? this.displayGyroscope : this.hubStiffness);
    }

    /**
     * @return rotor speed relative to the bearing [RPM, signed about the bearing facing]
     */
    public float getRotorRpm() {
        return this.displayRpm;
    }

    /**
     * @return number of sails that produced a force in the last physics sub-step
     */
    public int getWorkingSails() {
        return this.displayElements;
    }

    /**
     * @return the swashplate rings on the shaft of this rotor, on either end of it: the upper ring next to the mount and the
     * lower ring next to that, or just one of them
     */
    public @Nullable RingStack getRings() {
        final Level level = this.getLevel();
        if (level == null || !this.getBlockState().hasProperty(SwivelBearingBlock.FACING)) {
            return null;
        }
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final RingStack behind = RingStack.find(level, this.worldPosition, facing.getOpposite());
        return behind != null ? behind : RingStack.find(level, this.worldPosition, facing);
    }

    /**
     * @return the lower ring (redstone servos, cyclic pitch)
     */
    public @Nullable SwashplateBlockEntity getSwashplate() {
        final RingStack rings = this.getRings();
        return rings != null ? rings.lower() : null;
    }

    /**
     * @return the repeater ring (upper rotor of a coaxial pair)
     */
    public @Nullable RepeaterRingBlockEntity getRepeaterRing() {
        final RingStack rings = this.getRings();
        return rings != null ? rings.repeater() : null;
    }

    /**
     * @return the upper ring (collective pitch)
     */
    public @Nullable UpperRingBlockEntity getUpperRing() {
        final RingStack rings = this.getRings();
        return rings != null ? rings.upper() : null;
    }

    // ------------------------------------------------------------------------------------------------------------
    // goggles & sync
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public boolean addToGoggleTooltip(final List<Component> tooltip, final boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);

        tooltip.add(Component.literal("    ").append(Component.translatable(AeroSwashplate.MOD_ID + ".rotor.title")
                .withStyle(ChatFormatting.WHITE)));

        if (!this.isAssembled()) {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".rotor.not_assembled")
                    .withStyle(ChatFormatting.DARK_GRAY)));
            return true;
        }

        tooltip.add(line("rotor.rpm", Figures.figure(Math.abs(this.displayRpm), 0)));
        tooltip.add(line("rotor.thrust", Figures.figure(this.displayThrust, 0)));
        tooltip.add(line("rotor.air_density", Figures.figure(this.getAirDensity() * 100.0, 0) + "%"));
        tooltip.add(line("rotor.blades", String.valueOf(this.displayElements)));
        if (this.displayGyroscope > 0.0f) {
            tooltip.add(line("rotor.gyroscope", Figures.figure(this.getGyroscope(), this.getGyroscope() < 10.0 ? 1 : 0)));
        }
        if (this.displayThrustTiltSide >= 0) {
            final Direction side = Direction.from3DDataValue(this.displayThrustTiltSide);
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".rotor.thrust_tilt",
                    Figures.figure(this.displayThrustTilt, 1),
                    Component.translatable(AeroSwashplate.MOD_ID + ".direction." + side.getSerializedName()))
                    .withStyle(ChatFormatting.GRAY)));
        }
        if (this.displayTiltSide >= 0) {
            final Direction side = Direction.from3DDataValue(this.displayTiltSide);
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".rotor.tilt",
                    Figures.figure(this.displayTilt, 0),
                    Component.translatable(AeroSwashplate.MOD_ID + ".direction." + side.getSerializedName()))
                    .withStyle(ChatFormatting.GRAY)));
        }

        final RingStack rings = this.getRings();
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID
                        + (rings != null ? ".rotor.swashplate_linked" : ".rotor.no_swashplate"))
                .withStyle(rings != null ? ChatFormatting.GRAY : ChatFormatting.DARK_GRAY)));
        if (rings != null && rings.repeater() != null && rings.repeater().isReversing()) {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".rotor.mirrored")
                    .withStyle(ChatFormatting.GRAY)));
        }
        return true;
    }

    private static Component line(final String key, final String value) {
        return Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + "." + key,
                Component.literal(value).withStyle(ChatFormatting.AQUA)).withStyle(ChatFormatting.GRAY));
    }

    @Override
    protected void write(final CompoundTag compound, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(compound, registries, clientPacket);
        // (the clients need it, too: they save the schematics)
        if (this.turned != Rotation.NONE) {
            compound.putInt("TurnedSinceAssembly", this.turned.ordinal());
        }
        if (clientPacket) {
            compound.putFloat("RotorThrust", this.displayThrust);
            compound.putInt("RotorElements", this.displayElements);
            compound.putFloat("RotorRpm", this.displayRpm);
            compound.putFloat("RotorGyroscope", this.displayGyroscope);
            compound.putFloat("AirShare", this.displayAirShare);
            compound.putFloat("RotorTilt", this.displayTilt);
            compound.putByte("RotorTiltSide", this.displayTiltSide);
            compound.putFloat("RotorThrustTilt", this.displayThrustTilt);
            compound.putByte("RotorThrustTiltSide", this.displayThrustTiltSide);
        }
    }

    @Override
    protected void read(final CompoundTag compound, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(compound, registries, clientPacket);
        final SwivelBearingBlockEntityAccessor self = (SwivelBearingBlockEntityAccessor) this;
        self.aeroswashplate$setTargetAngle(Saved.sound(self.aeroswashplate$getTargetAngle(), 360.0));
        this.turned = Rotation.values()[compound.getInt("TurnedSinceAssembly") & 3];
        if (!clientPacket) {
            // Within a tick the servo goal moves from the target of the last tick to this one. Simulated does not save
            // the last one: loaded, it was 0 until the bearing ticked, and a rotor whose hub reached the physics before
            // that was yanked to 0 and back within a step. A light hub on a stiff servo spun off at hundreds of radians
            // per second or stopped dead, and the rotor never turned again after its chunk was loaded.
            self.aeroswashplate$setLastTargetAngle(self.aeroswashplate$getTargetAngle());
        }
        if (clientPacket) {
            this.displayThrust = compound.getFloat("RotorThrust");
            this.displayElements = compound.getInt("RotorElements");
            this.displayRpm = compound.getFloat("RotorRpm");
            this.displayGyroscope = compound.getFloat("RotorGyroscope");
            this.displayAirShare = compound.contains("AirShare") ? compound.getFloat("AirShare") : 1.0f;
            this.displayTilt = compound.getFloat("RotorTilt");
            this.displayTiltSide = compound.contains("RotorTiltSide") ? compound.getByte("RotorTiltSide") : -1;
            this.displayThrustTilt = compound.getFloat("RotorThrustTilt");
            this.displayThrustTiltSide = compound.contains("RotorThrustTiltSide") ? compound.getByte("RotorThrustTiltSide") : -1;
        }
    }
}
