package io.github.iksanbro.aeroswashplate.content.rotor;

import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.CenteredSideValueBoxTransform;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockSubLevelLiftProvider;
import dev.ryanhcode.sable.api.physics.force.ForceGroups;
import dev.ryanhcode.sable.api.physics.force.QueuedForceGroup;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroConfig;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.pitch.BladePitchBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingStack;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateState;
import io.github.iksanbro.aeroswashplate.foundation.EarlyTicks;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollValueBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.PlateLinks;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Swivel bearing + propeller bearing.
 * <ul>
 *     <li>The cogwheel turns the assembled structure (inherited from Simulated's swivel bearing, a physical servo).</li>
 *     <li>The shaft passes through the bearing into the structure (inherited).</li>
 *     <li>Every sail of the structure, and of blades hinged on it with swivel / blade pitch bearings, is a blade
 *     element: its force is computed from its real speed and real orientation, so rotating a blade changes its
 *     thrust ({@link BladeElementModel}).</li>
 *     <li>A {@link SwashplateBlockEntity swashplate} directly behind the bearing adds collective and cyclic pitch.</li>
 * </ul>
 */
public class SwivelPropellerBearingBlockEntity extends SwivelBearingBlockEntity {
    private static final BehaviourType<?> SAIL_PITCH_TYPE = new BehaviourType<>("aeroswashplate_sail_pitch");

    /**
     * Below this relative angular speed [rad/s] the last known direction of rotation is kept
     */
    private static final double SPIN_THRESHOLD = 0.05;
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
    /**
     * Cyclic pitch below about this much is taken as noise, not as a command [rad]
     */
    private static final double CYCLIC_DEAD_ZONE = Math.toRadians(0.3);
    private static final double MAX_DISK_TILT = Math.toRadians(30.0);
    /**
     * The disk never lags further behind its mast than this [rad]
     */
    private static final double MAX_DISK_LAG = Math.toRadians(15.0);

    // assigned from addBehaviours (called by the super constructor): no field initializer!
    // assigned from addBehaviours (called by the super constructor): no field initializer!
    private KeyedScrollValueBehaviour sailPitch;

    private final EarlyTicks earlyTicks = new EarlyTicks();
    /**
     * Sub-levels hinged on the rotor (blades), refreshed every tick
     */
    private final List<UUID> blades = new ArrayList<>();
    /**
     * The rotor whose blade pitch bearings were already assembled together with it.
     */
    @Nullable
    private UUID autoAssembledRotor;

    // rotor frame in world space, updated every physics sub-step
    private final Vector3d axis = new Vector3d();
    private final Vector3d hub = new Vector3d();
    private final Vector3d thrustRef = new Vector3d();
    private boolean frameValid;
    private int spinSign;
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
     * {@link RotorDisk}), and its forces turn with it: the rotation from the thrust reference to it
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
    private int cyclicSign;

    // statistics of the current tick
    private double stepThrust;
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
     * Speed of the rotor through the air along its axis [m/s], the pitch the rotors of the craft share [rad], and what the
     * air streaming through the disk does with both to the lift coefficient of the blades, and by how much per speed (see
     * {@link BladeElementModel#throughFlow})
     */
    private double climbing;
    private double craftPitch;
    private double throughFlow;
    private double throughFlowDamping;
    /**
     * Radii of the sails, for their mean speed [m]
     */
    private double stepRadiusSum;
    private int stepRadiusCount;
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
    private float displayDensity = 1.0f;
    // [Nm/rad]
    private float displayGyroscope;
    private boolean displayDirty;

    // scratch objects for the physics thread
    private final BladeElementModel.Result result = new BladeElementModel.Result();
    private final Vector3d localPos = new Vector3d();
    private final Vector3d worldPos = new Vector3d();
    private final Vector3d normal = new Vector3d();
    private final Vector3d velocity = new Vector3d();
    private final Vector3d relative = new Vector3d();
    // motion of the block the bearing sits on (zero in the world)
    private final Vector3d linear = new Vector3d();
    private final Vector3d angular = new Vector3d();
    private final Vector3d bodyCenter = new Vector3d();
    private final Vector3d impulse = new Vector3d();
    private final Vector3d direction = new Vector3d();
    // the speed the rotor gives the sail being evaluated
    private final Vector3d turning = new Vector3d();
    // the blade being evaluated stands this far [rad] from where its pitch link holds it, about this world axis
    private final Vector3d pitchAxis = new Vector3d();
    private double pitchCorrection;
    /**
     * Whether the blade being evaluated stands where its link holds it ({@link #idealBladeFrame}), and that frame
     */
    private boolean idealBlade;
    /**
     * Where the loads of the rotor go in this step: the craft (see {@link #loadsOnCraft}) or the rotor itself, null for the
     * ground
     */
    private @Nullable ServerSubLevel loadCarrier;
    /**
     * The spin of the rotor in the last step [rad/s] (see {@link #applyRotorInertia}), NaN for none
     */
    private double lastDrivenSpin = Double.NaN;
    private final Vector3d idealRotorAnchor = new Vector3d();
    /**
     * Where the rotor is on its craft, from {@link #craftFrameOfRotor}: the turn of the rotor about the bearing axis,
     * and a point of the rotor (in its plot) with the point of the craft it sits on when the rotor is not turned
     */
    private boolean craftFrame;
    private final Quaterniond frameTwist = new Quaterniond();
    private final Vector3d frameRotorCenter = new Vector3d();
    private final Vector3d frameCraftCenter = new Vector3d();
    private final Vector3d idealBladeAnchor = new Vector3d();
    private final Quaterniond idealRotation = new Quaterniond();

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

    public SwivelPropellerBearingBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);

        this.sailPitch = new KeyedScrollValueBehaviour(
                Component.translatable(AeroSwashplate.MOD_ID + ".scroll_option.sail_pitch"), this,
                new SailPitchSlot(), SAIL_PITCH_TYPE, "SailPitch");
        this.sailPitch.between(-45, 45);
        this.sailPitch.value = 0;
        this.sailPitch.withFormatter(v -> v + "°");
        behaviours.add(this.sailPitch);
    }

    /**
     * @return the behaviour of the sail pitch setting, for subclasses without sails on the rotor (they remove it)
     */
    protected KeyedScrollValueBehaviour sailPitchBehaviour() {
        return this.sailPitch;
    }

    /**
     * @return the pitch every sail on the rotor itself gets, like a fixed-pitch propeller [deg]: positive pushes along
     * the bearing facing, negative the other way (reverse thrust). Blades on bearings get their pitch from those.
     */
    public int getSailPitch() {
        return this.sailPitch != null ? this.sailPitch.getValue() : 0;
    }

    public void setSailPitch(final int degrees) {
        this.sailPitch.setValue(degrees);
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
        // Swivel bearings assemble when their cogwheel starts turning, which is awkward for bearings riding on a
        // rotor. The blade pitch bearings on a freshly assembled rotor are therefore assembled together with it.
        final boolean freshRotor = !rotorId.equals(this.autoAssembledRotor);
        this.refreshBlades(level, rotorId, freshRotor);
        if (freshRotor) {
            this.autoAssembledRotor = rotorId;
            this.setChanged();
        }
        for (final UUID blade : this.blades) {
            RotorRegistry.markManaged(level, blade);
        }
        this.keepOutOfCollisions(level, rotorId);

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
     * A rotor with blades on it, or with sails that are blades themselves, collides with nothing (see {@link RotorColliders}).
     * Whatever else someone lets turn on this bearing does.
     */
    private void keepOutOfCollisions(final Level level, final UUID rotorId) {
        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !(level instanceof final ServerLevel serverLevel)) {
            return;
        }
        final List<ServerSubLevel> parts = new ArrayList<>(this.blades.size() + 1);
        boolean blades = false;
        for (int i = -1; i < this.blades.size(); i++) {
            if (container.getSubLevel(i < 0 ? rotorId : this.blades.get(i)) instanceof final ServerSubLevel part && !part.isRemoved()) {
                parts.add(part);
                blades = blades || hasBladeSail(part);
            }
        }
        if (blades) {
            parts.forEach(part -> RotorColliders.claim(serverLevel, part));
        }
    }

    private static boolean hasBladeSail(final ServerSubLevel part) {
        for (final BlockSubLevelLiftProvider.LiftProviderContext sail : part.getPlot().getLiftProviders()) {
            if (isBladeSail(sail.state())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Collects the sub-levels attached to the rotor through swivel bearings (blades).
     */
    private void refreshBlades(final Level level, final UUID rotorId, final boolean assemblePitchBearings) {
        this.blades.clear();

        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !(container.getSubLevel(rotorId) instanceof final ServerSubLevel rotor)) {
            return;
        }

        // Scan the block entities of the rotor plot. (Sable's list of plot actors is filled on block changes and can
        // miss block entities that were moved into the plot during assembly.)
        for (final PlotChunkHolder holder : rotor.getPlot().getLoadedChunks()) {
            for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                if (assemblePitchBearings && blockEntity instanceof final BladePitchBearingBlockEntity pitch
                        && !pitch.isRemoved() && !pitch.isAssembled()) {
                    pitch.assembleNextTick = true;
                }
                // the blades on the free bearings of a rotor mount
                if (blockEntity instanceof final RotorMountHubBlockEntity hub && !hub.isRemoved()) {
                    for (final BladeHinge hinge : hub.getHinges()) {
                        if (!hinge.blade().equals(rotorId) && !this.blades.contains(hinge.blade())) {
                            this.blades.add(hinge.blade());
                        }
                    }
                }
                // a propeller bearing on the rotor drives its own rotor
                if (blockEntity instanceof final SwivelBearingBlockEntity swivel
                        && !(blockEntity instanceof SwivelPropellerBearingBlockEntity)
                        && !swivel.isRemoved() && swivel.isAssembled()) {
                    final UUID blade = swivel.getSubLevelID();
                    if (blade != null && !blade.equals(rotorId) && !this.blades.contains(blade)) {
                        this.blades.add(blade);
                    }
                }
            }
        }
    }

    /**
     * @return how far the rotor stands turned about the bearing facing, relative to the block the bearing sits on [deg],
     * NaN while it is not loaded
     */
    protected double rotorAngleDegrees() {
        final Level level = this.getLevel();
        final SubLevelContainer container = level != null ? SubLevelContainer.getContainer(level) : null;
        final SubLevel rotor = container != null && this.getSubLevelID() != null ? container.getSubLevel(this.getSubLevelID()) : null;
        if (rotor == null || rotor.isRemoved()) {
            return Double.NaN;
        }
        final SubLevel body = Sable.HELPER.getContaining(this);
        final Quaterniond relative = body != null ? new Quaterniond(body.logicalPose().orientation()).conjugate() : new Quaterniond();
        relative.mul(rotor.logicalPose().orientation());
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final double along = relative.x * facing.getStepX() + relative.y * facing.getStepY() + relative.z * facing.getStepZ();
        return Math.toDegrees(2.0 * Math.atan2(along, relative.w));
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

    private void publish(final float thrust, final int elements, final float rpm) {
        final float tilt = (float) this.tiltMoment.length();
        final Direction side = this.getTiltSide();
        final byte tiltSide = (byte) (side != null ? side.get3DDataValue() : -1);

        final float thrustTilt = (float) this.getThrustTiltDegrees();
        final Direction thrustSide = this.getThrustTiltSide();
        final byte thrustTiltSide = (byte) (thrustSide != null ? thrustSide.get3DDataValue() : -1);

        final boolean changed = elements != this.displayElements
                || tiltSide != this.displayTiltSide
                || thrustTiltSide != this.displayThrustTiltSide
                || Math.abs(thrustTilt - this.displayThrustTilt) > 0.25f
                || Math.abs(tilt - this.displayTilt) > Math.max(1.0f, Math.abs(this.displayTilt) * 0.05f)
                || Math.abs(thrust - this.displayThrust) > Math.max(1.0f, Math.abs(this.displayThrust) * 0.02f)
                || Math.abs(rpm - this.displayRpm) > 0.5f
                || Math.abs(this.hubStiffness - this.displayGyroscope) > Math.max(5.0, this.displayGyroscope * 0.02);

        this.displayThrust = thrust;
        this.displayElements = elements;
        this.displayRpm = rpm;
        this.displayGyroscope = (float) this.hubStiffness;
        this.displayTilt = tilt;
        this.displayTiltSide = tiltSide;
        this.displayThrustTilt = thrustTilt;
        this.displayThrustTiltSide = thrustTiltSide;
        this.displayDirty |= changed;

        if (this.displayDirty && this.level != null && this.level.getGameTime() % 10 == 0) {
            this.displayDirty = false;
            this.sendData();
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
     * What the second half of a sub-step needs from the first one
     */
    private record Step(SubLevelContainer container, ServerSubLevel rotor, @Nullable SubLevel body, @Nullable ServerSubLevel craft,
                        @Nullable SwashplateState swash, double phase, BladeElementModel.Params params, int budget) {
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
        if (Math.abs(rate) > SPIN_THRESHOLD) {
            this.spinSign = rate > 0.0 ? 1 : -1;
        } else if (this.spinSign == 0) {
            this.spinSign = this.cogSpinSign();
        }

        final RingStack rings = this.getRings();
        // Positive pitch pushes along the bearing facing, whichever way the rotor turns: the virtual pitch of sails
        // on the rotor itself is that of mirrored blades when it turns the other way. Real blades push the way their
        // angle and their motion make them push.
        final int sign = 1;
        this.thrustRef.set(this.axis);

        SwashplateState swash = rings != null ? rings.state() : null;
        if (swash != null && swash.isNeutral()) {
            swash = null;
        }
        final double phase = rings != null ? Math.toRadians(rings.phaseDegrees()) : 0.0;

        final BladeElementModel.Params params = AeroConfig.bladeParams();
        final int budget = AeroConfig.maxBladeElements();

        final ServerSubLevel craft = body instanceof final ServerSubLevel found && !found.isRemoved() && found != rotor ? found : null;
        this.craftFrame = body != null && this.craftFrameOfRotor(rotor, body, this.frameTwist, this.frameRotorCenter, this.frameCraftCenter);

        // First the pitch of all blades, then their forces: a flapping blade rises where it has more pitch and does not
        // lift harder there. The disk leans instead (see RotorDisk). When the pitch was looked for in the past, the
        // blades pushed the craft with their full lift until that was found: every change of the cyclic pitch gave the
        // craft a kick, and taking the pitch away kicked it back.
        this.updateDiskBasis(body, sign);
        this.cyclicNow.reset();
        this.cyclic.decay(Math.exp(-timeStep / CYCLIC_TIME_CONSTANT));
        this.stepHeightSum = 0.0;
        this.stepHeightWeight = 0.0;
        this.stepRadiusSum = 0.0;
        this.stepRadiusCount = 0;
        this.applyToBlades(level, container, rotor, swash, phase, body, params, timeStep, budget, true);
        if (this.stepHeightWeight > 0.0) {
            this.rotorHeight = this.stepHeightSum / this.stepHeightWeight;
        }
        this.solveCyclic();
        this.craftPitch = this.getSharedPitch();
        this.step = new Step(container, rotor, body, craft, swash, phase, params, budget);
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
        this.loadCarrier = this.loadsOnCraft() ? craft : now.rotor();
        this.updateThroughFlow();
        // (the moment of the air is that of the last step)
        this.updateGyroscope(this.stepBladeMoment);
        this.updateDisk(this.getHoldingRing() != null, timeStep);

        this.stepThrust = 0.0;
        this.stepThrustWeight = 0.0;
        this.stepThrustHeight = 0.0;
        this.stepBladeMoment = 0.0;
        this.stepClimbDamping = 0.0;
        this.stepTurnDamping = 0.0;
        this.stepForce.zero();
        this.stepMoment.zero();
        this.stepElements = 0;
        this.applyToBlades(this.getLevel(), now.container(), now.rotor(), now.swash(), now.phase(), now.body(), now.params(), timeStep, now.budget(), false);
        this.tiltThrust(this.loadCarrier, timeStep);
        if (this.loadsOnCraft() && craft != null) {
            this.pullHub(craft, timeStep);
            this.applyRotorInertia(craft, timeStep);
        } else {
            this.lastDrivenSpin = Double.NaN;
        }
        this.loadCarrier = null;

        this.thrustSum += this.stepThrust;
        this.thrustSamples++;
        this.forceSum.add(this.stepForce);
        // only the part that tilts the rotor disk, not the drag torque about the axis
        this.axialTorqueSum += this.stepMoment.dot(this.axis);
        this.stepMoment.fma(-this.stepMoment.dot(this.axis), this.axis);
        this.momentSum.add(this.stepMoment);
    }

    /**
     * Goes over the sails of the rotor and of its blades.
     *
     * @param measure only to find their pitch
     */
    private void applyToBlades(final Level level, final SubLevelContainer container, final ServerSubLevel rotor, @Nullable final SwashplateState swash,
                               final double phase, @Nullable final SubLevel body, final BladeElementModel.Params params, final double timeStep,
                               final int budget, final boolean measure) {
        this.pitchCorrection = 0.0;
        this.idealBlade = false;
        int evaluated = this.applyToSubLevel(level, rotor, rotor, swash, phase, body, params, timeStep, 0, budget, measure);
        for (final UUID bladeId : this.blades) {
            if (evaluated >= budget) {
                break;
            }
            if (container.getSubLevel(bladeId) instanceof final ServerSubLevel blade && blade != rotor && !blade.isRemoved()) {
                // blades get their pitch physically from their bearing, no virtual swashplate pitch
                this.idealBlade = this.idealBladeFrame(bladeId, this.idealRotorAnchor, this.idealBladeAnchor, this.idealRotation);
                this.pitchCorrection = this.idealBlade ? 0.0 : this.bladePitchCorrection(bladeId, rotor, this.pitchAxis);
                evaluated = this.applyToSubLevel(level, blade, rotor, null, 0.0, body, params, timeStep, evaluated, budget, measure);
            }
        }
        this.pitchCorrection = 0.0;
        this.idealBlade = false;
    }

    /**
     * A blade held by a pitch link stands where the link holds it: the link is a rigid rod. The bearing that turns the
     * blade is a stiff servo and stays a few tenths of a degree away from that, by different amounts on different
     * rotors; the air sees the blade at the angle of its link.
     *
     * @param axisOut set to the axis the blade turns about, in world space
     * @return how far the blade has to turn about it to stand at the angle of its link [rad], 0 for none
     */
    protected double bladePitchCorrection(final UUID blade, final ServerSubLevel rotor, final Vector3d axisOut) {
        return 0.0;
    }

    /**
     * Whether the loads of this rotor go straight to the craft it is mounted on: the air forces on its blades and the
     * torque that spins it up (see {@link #applyRotorInertia}). So it is for a rotor whose blades
     * are carried along by its hub: the hub and the blades only show the rotor turning, the craft feels it. Sable's
     * bearing servo hands the torque of a loaded rotor on to the craft only in part (the craft was even pulled round
     * with the rotor); a propeller of Create Aeronautics, too, pushes its craft directly.
     * <p>
     * Where such a rotor stands in the world, the ground holds it. Its loads must not go to the hub instead: the hub weighs next
     * to nothing, and the torque of the air, which is that at the spin of the last tick, turned it back by more than it was
     * too fast. Above 12 degrees of pitch the spin swung from side to side by hundreds of RPM, and the thrust with it.
     */
    protected boolean loadsOnCraft() {
        return false;
    }

    /**
     * @return the moment of inertia about the rotor axis of what turns with it that the craft carries (see
     * {@link #loadsOnCraft}) [kpg m^2]
     */
    protected double carriedAxialInertia() {
        return 0.0;
    }

    /**
     * @return how hard the blades the craft carries can turn it by their pull outwards: half the sum over the blades of
     * mass, distance of its center from its hinge and distance of the hinge from the axis [kpg m^2]
     */
    protected double carriedHubMoment() {
        return 0.0;
    }

    /**
     * @return the spin of the rotor relative to the bearing as its drive sets it, about the bearing facing [rad/s], or
     * NaN to use the measured spin
     */
    protected double drivenSpinRate() {
        return Double.NaN;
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
        final Vector3d thrust = new Vector3d(this.thrustRef).mul(this.stepThrust);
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
     * Where the rotor is on its craft, for the air: on the axis of its bearing, turned by its drive. The rotor body is
     * held there by the bearing servo, which gives a little: at top speed, while the craft tilts quickly, the hub sat up
     * to a tenth of a block off the axis and leaned a little, each rotor of a coaxial pair by its own amount, and
     * the large forces of the blades taken where the hub was gave a torque about the axis that the two rotors did not
     * cancel. A rotor whose blades the hub only carries along is taken where it belongs.
     *
     * @param twistOut       set to the turn of the rotor about the bearing axis, in the frame of the craft
     * @param rotorCenterOut set to a point of the rotor, in the coordinates of its plot
     * @param craftCenterOut set to the point of the craft it sits on with the rotor not turned, in the craft's plot
     * @return false to take the rotor where its body is
     */
    protected boolean craftFrameOfRotor(final ServerSubLevel rotor, final SubLevel body, final Quaterniond twistOut,
                                        final Vector3d rotorCenterOut, final Vector3d craftCenterOut) {
        return false;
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
     * Called once after every physics step, for rotors that carry blades along themselves.
     */
    public void afterPhysicsStep(final double timeStep) {
    }

    /**
     * Where a blade held by a link stands, as a rigid blade would: hinged on the rotor at {@code rotorAnchorOut} (in the
     * frame of the rotor), at {@code bladeAnchorOut} of its own frame, turned by {@code rotationOut} relative to the
     * rotor. The physical blade follows that closely, but at high speed it shakes a little on its bearing; the air sees
     * the blade where its link holds it, so the two rotors of a coaxial pair get the same forces.
     *
     * @return false for a blade not held by a link: its own pose is used
     */
    protected boolean idealBladeFrame(final UUID blade, final Vector3d rotorAnchorOut, final Vector3d bladeAnchorOut,
                                      final Quaterniond rotationOut) {
        return false;
    }

    /**
     * Evaluates the sails of {@code source} and queues their forces on the rotor.
     * <p>
     * The velocity of a sail is that of a point turning about the bearing axis at {@link #spinRate}, carried along by
     * the block the bearing sits on ({@link #linear}, {@link #angular}, {@link #bodyCenter}) except along that axis
     * ({@link #climbing}).
     * The sails of a blade (a sub-level hanging on a blade pitch bearing) take their position and pitch from the
     * blade, but their force goes to the rotor: the blade is held rigidly by its bearing except for the pitch, and a
     * light blade body would start to shake under forces this large.
     *
     * @param measure only takes the pitch of the sails into the cyclic fit, without any force
     * @return the number of elements evaluated so far
     */
    private int applyToSubLevel(final Level level, final ServerSubLevel source, final ServerSubLevel rotor,
                                @Nullable final SwashplateState swash, final double phase, @Nullable final SubLevel body,
                                final BladeElementModel.Params params, final double timeStep,
                                int evaluated, final int budget, final boolean measure) {
        final Pose3d sourcePose = source.logicalPose();
        final Pose3d rotorPose = rotor.logicalPose();

        QueuedForceGroup forceGroup = null;

        for (final BlockSubLevelLiftProvider.LiftProviderContext sail : source.getPlot().getLiftProviders()) {
            if (evaluated >= budget) {
                break;
            }
            // only symmetric sails are blades: a symmetric profile can push both ways (reverse thrust)
            if (!isBladeSail(sail.state())) {
                continue;
            }
            evaluated++;

            final BlockPos pos = sail.pos();
            this.localPos.set(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            final Vec3 dir = sail.dir();
            this.normal.set(dir.x, dir.y, dir.z);
            if (source != rotor && this.idealBlade) {
                // through the hinge into the frame of the rotor
                this.localPos.sub(this.idealBladeAnchor);
                this.idealRotation.transform(this.localPos).add(this.idealRotorAnchor);
                this.idealRotation.transform(this.normal);
                if (this.craftFrame && body != null) {
                    // and from the rotor into the craft, on the axis of the bearing (see craftFrameOfRotor)
                    final Pose3d bodyPose = body.logicalPose();
                    this.localPos.sub(this.frameRotorCenter);
                    this.frameTwist.transform(this.localPos).add(this.frameCraftCenter);
                    bodyPose.transformPosition(this.localPos, this.worldPos);
                    this.frameTwist.transform(this.normal);
                    bodyPose.transformNormal(this.normal);
                } else {
                    rotorPose.transformPosition(this.localPos, this.worldPos);
                    rotorPose.transformNormal(this.normal);
                }
            } else {
                sourcePose.transformPosition(this.localPos, this.worldPos);
                sourcePose.transformNormal(this.normal);
            }
            if (this.normal.lengthSquared() < 1.0e-8) {
                continue;
            }
            this.normal.normalize();
            if (this.pitchCorrection != 0.0) {
                BladeElementModel.rotateAbout(this.normal, this.pitchAxis, this.pitchCorrection);
            }

            // velocity of the sail through the (still) air:
            // body linear + body angular x (p - body center) + spin * axis x (p - hub)
            // less what the whole rotor does along its axis: that is up to all blades together (see throughFlow)
            this.relative.set(this.worldPos).sub(this.bodyCenter);
            this.angular.cross(this.relative, this.velocity).add(this.linear).fma(-this.climbing, this.axis);
            final double carried = this.velocity.length();
            this.relative.set(this.worldPos).sub(this.hub);
            this.turning.set(this.axis).cross(this.relative).mul(this.spinRate);
            final double share = BladeElementModel.bladeShare(this.turning.length(), carried);
            this.velocity.add(this.turning);
            // A craft that flies faster than a blade turns carries it backwards through the air on one side: seen from the air
            // everything that is pitch is the other way round there.
            final double ahead = !measure && this.velocity.dot(this.turning) < 0.0 ? -1.0 : 1.0;

            // virtual pitch for sails on the rotor itself: the swashplate and the fixed sail pitch of the bearing
            final double extraPitch = source == rotor
                    ? ahead * Math.toRadians((swash != null ? this.pitchAt(this.worldPos, swash, phase, body, 0.0) : 0.0) + this.getSailPitch())
                    : 0.0;
            final double pressure = this.airDensity;

            // direction of the element in the disk, in the coordinates of the cyclic fit
            this.relative.set(this.worldPos).sub(this.hub);
            final double height = this.relative.dot(this.axis);
            this.relative.fma(-height, this.axis);
            final double radius = this.relative.length();
            if (measure) {
                this.stepHeightSum += radius * height;
                this.stepHeightWeight += radius;
            }
            final double du = radius > 1.0e-6 ? this.relative.dot(this.diskU) / radius : 0.0;
            final double dv = radius > 1.0e-6 ? this.relative.dot(this.diskV) / radius : 0.0;
            // a flapping blade rises where it has more pitch, until it lifts like the others
            final double flap = measure ? 0.0 : ahead * this.flapping * this.reliefAt(du, dv);

            // (the pitch of a blade is that against the way the rotor turns it, whatever the craft does)
            final boolean moves = BladeElementModel.compute(this.worldPos, this.normal, this.hub, this.axis, this.thrustRef,
                    measure ? this.turning : this.velocity, extraPitch, flap, measure ? 0.0 : this.throughFlow, pressure, params, this.result);
            if (!measure && share < 1.0 && sail.state().getBlock() instanceof final BlockSubLevelLiftProvider provider) {
                BladeElementModel.rest(this.normal, this.velocity, this.thrustRef, share, provider.sable$getParallelDragScalar(), pressure, this.result);
            } else if (!moves) {
                continue;
            }

            if (measure) {
                // the pitch of every blade, whatever turned it, feeds the cyclic fit
                final double cos = Math.cos(this.result.geometricPitch);
                final double weight = this.result.radius * cos * cos;
                this.stepRadiusSum += this.result.radius;
                this.stepRadiusCount++;
                this.cyclic.add(du, dv, this.result.pitch, weight);
                this.cyclicNow.add(du, dv, this.result.pitch, weight);
                continue;
            }

            this.stepThrust += this.result.thrust;
            this.stepThrustWeight += Math.abs(this.result.thrust);
            this.stepThrustHeight += Math.abs(this.result.thrust) * new Vector3d(this.worldPos).sub(this.hub).dot(this.axis);
            this.stepBladeMoment += 0.5 * this.result.radius * this.result.thrustSlope;
            final double across = Math.max(0.1, Math.abs(this.spinRate) * this.result.radius);
            this.stepClimbDamping += this.result.thrustPerLift * this.throughFlowDamping;
            this.stepTurnDamping += 0.5 * this.result.radius * this.result.radius * this.result.thrustSlope / across;
            this.stepForce.add(this.result.force);
            this.stepElements++;
            // moment += (p - hub) x force
            this.relative.set(this.worldPos).sub(this.hub).cross(this.result.force);
            this.stepMoment.add(this.relative);

            // forces are queued as impulses, in the local frame of what carries them (see loadsOnCraft)
            final ServerSubLevel carrier = this.loadCarrier;
            if (carrier == null) {
                continue;
            }
            final Pose3d carrierPose = carrier.logicalPose();
            this.impulse.set(this.result.force).mul(timeStep);
            carrierPose.transformNormalInverse(this.impulse);
            carrierPose.transformPositionInverse(this.worldPos, this.localPos);

            if (forceGroup == null) {
                forceGroup = carrier.getOrCreateQueuedForceGroup(ForceGroups.PROPULSION.get());
            }
            forceGroup.applyAndRecordPointForce(new Vector3d(this.localPos), new Vector3d(this.impulse));
        }

        return evaluated;
    }

    /**
     * The two directions across the mast the cyclic pitch is given in, fixed to the craft.
     */
    private void updateDiskBasis(@Nullable final SubLevel body, final int sign) {
        // the pitch is measured relative to the thrust direction, so the fit starts over when that flips
        if (sign != this.cyclicSign) {
            this.cyclic.reset();
            this.cyclicSign = sign;
        }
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
     * @return how much the rotor lifts per pitch, compared to others in the same air: the speeds of its sails together [m/s]
     */
    double getLiftWeight() {
        return this.step != null ? Math.abs(this.spinRate) * this.stepRadiusSum : 0.0;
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
        final double mean = this.stepRadiusCount > 0 ? Math.abs(this.spinRate) * this.stepRadiusSum / this.stepRadiusCount : 0.0;
        this.throughFlow = BladeElementModel.throughFlow(this.craftPitch, this.climbing, mean);
        this.throughFlowDamping = BladeElementModel.throughFlowDamping(this.craftPitch, this.climbing, mean);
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
    private void updateDisk(final boolean held, final double timeStep) {
        // The disk rises on the side with more pitch, so the thrust tilts away from it: rotating about
        // (cyclic x thrustRef) turns thrustRef towards -cyclic.
        this.tiltAxis.set(this.diskU).mul(this.cyclicU).fma(this.cyclicV, this.diskV);
        final double amplitude = this.tiltAxis.length();
        // Blades on bearings of their own never follow their links perfectly: a few tenths of a degree of cyclic pitch
        // come and go with level rings and would sway the craft. A soft dead zone takes that out and leaves real cyclic
        // pitch as it is. Blades a hub holds stand exactly where they should, and a ring that holds the angle of the
        // craft means every small pitch it gives.
        final double kept = held || this.loadsOnCraft() ? 1.0
                : amplitude * amplitude / (amplitude * amplitude + CYCLIC_DEAD_ZONE * CYCLIC_DEAD_ZONE);
        this.tiltAngle = Math.min(this.flapping * amplitude * kept, MAX_DISK_TILT);
        if (this.tiltAngle > 1.0e-6) {
            this.tiltAxis.div(amplitude).cross(this.thrustRef).normalize();
        } else {
            this.tiltAngle = 0.0;
        }

        // where the mast and the cyclic pitch put the disk; the disk itself follows a little late (a gyroscope)
        final Vector3d target = new Vector3d(this.thrustRef);
        BladeElementModel.rotateAbout(target, this.tiltAxis, this.tiltAngle);
        if (!this.diskValid) {
            this.diskNormal.set(target);
            this.diskValid = true;
        }
        RotorDisk.follow(this.diskNormal, target, this.diskTime, timeStep, MAX_DISK_LAG);
        this.thrustRef.cross(this.diskNormal, this.diskTurnAxis);
        final double sin = this.diskTurnAxis.length();
        final double cos = this.thrustRef.dot(this.diskNormal);
        this.diskTurnAngle = Math.atan2(sin, cos);
        if (sin > 1.0e-9) {
            this.diskTurnAxis.div(sin);
        } else {
            this.diskTurnAngle = 0.0;
        }
    }

    /**
     * What a ring that holds the angle of the craft needs to know of a rotor, from its last step, in world space
     */
    public static final class ControlSample {
        /**
         * Thrust along the axis, and where it acts, from the center of mass of what the rotor sits on. (Where the rotor
         * was in the last step says little about where it is from a craft that has moved on since.)
         */
        public double thrust;
        public final Vector3d from = new Vector3d();
        public final Vector3d axis = new Vector3d();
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
         * How hard the disk pulls the craft after it [Nm/rad], and how it follows the mast [s]
         */
        public double hubStiffness;
        public double diskTime;
        /**
         * How late the disk knows the cyclic pitch [s], 0 for at once
         */
        public double cyclicTime;
        public double spin;
    }

    /**
     * @return whether the rotor worked in the last step: {@code out} is set then
     */
    public boolean sampleControl(final ControlSample out) {
        if (this.isRemoved() || !this.frameValid || !this.diskValid || this.stepElements == 0) {
            return false;
        }
        out.thrust = this.stepThrust;
        out.axis.set(this.axis);
        out.from.set(this.hub).sub(this.bodyCenter)
                .fma(this.stepThrustWeight > 0.0 ? this.stepThrustHeight / this.stepThrustWeight : 0.0, this.axis);
        out.diskTilt.set(this.diskTurnAxis).mul(this.diskTurnAngle);
        if (this.tiltAngle > 0.0) {
            out.diskPitch.set(this.tiltAxis).mul(this.tiltAngle);
        } else {
            out.diskPitch.zero();
        }
        out.bladeMoment = this.stepBladeMoment;
        out.climbDamping = this.stepClimbDamping;
        out.turnDamping = this.stepTurnDamping;
        out.hubStiffness = this.hubStiffness;
        out.diskTime = this.diskTime;
        out.cyclicTime = this.cyclicTime;
        out.spin = Math.abs(this.spinRate);
        return true;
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
        return ring != null && ring.isHoldingAngle() ? ring : null;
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

    /**
     * @return the sign of the cogwheel rotation about the bearing facing, +1 if it is not turning
     */
    private int cogSpinSign() {
        final float speed = this.getExtraKinetics().getSpeed();
        if (speed == 0.0f) {
            return 1;
        }
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        return speed * facing.getAxisDirection().getStep() > 0.0f ? 1 : -1;
    }

    private int effectiveSpinSign() {
        return this.spinSign == 0 ? 1 : this.spinSign;
    }

    /**
     * Swashplate pitch for a point of the rotor.
     *
     * @param world        world position on the rotor
     * @param leadSeconds  how far ahead in time to evaluate (the rotor keeps turning meanwhile)
     * @return pitch [deg]
     */
    private double pitchAt(final Vector3dc world, final SwashplateState swash, final double phase,
                           @Nullable final SubLevel body, final double leadSeconds) {
        final Vector3d dir = this.direction.set(world).sub(this.hub);
        dir.fma(-dir.dot(this.axis), this.axis);
        final double length = dir.length();
        if (length < 1.0e-6) {
            return swash.collectiveDeg();
        }
        dir.div(length);

        // the cyclic maximum is shifted by the phase angle in the direction of rotation
        BladeElementModel.rotateAbout(dir, this.axis, this.spinRate * leadSeconds - this.effectiveSpinSign() * phase);

        if (body != null) {
            body.logicalPose().transformNormalInverse(dir);
        }
        return swash.pitchAt(dir);
    }

    @Override
    public float propagateRotationTo(final com.simibubi.create.content.kinetics.base.KineticBlockEntity target,
                                     final BlockState stateFrom, final BlockState stateTo, final BlockPos diff,
                                     final boolean connectedViaAxes, final boolean connectedViaCogs) {
        if (PlateLinks.isForeignPlate(target, this.getPlatePos())) {
            return 0.0f;
        }
        return super.propagateRotationTo(target, stateFrom, stateTo, diff, connectedViaAxes, connectedViaCogs);
    }

    @Override
    public boolean isCustomConnection(final com.simibubi.create.content.kinetics.base.KineticBlockEntity other,
                                      final BlockState state, final BlockState otherState) {
        return !PlateLinks.isForeignPlate(other, this.getPlatePos()) && super.isCustomConnection(other, state, otherState);
    }

    // ------------------------------------------------------------------------------------------------------------
    // API for blade pitch bearings
    // ------------------------------------------------------------------------------------------------------------

    /**
     * @param worldRoot   world position of a blade root on this rotor
     * @param leadSeconds time to look ahead
     * @return swashplate pitch [deg] for a blade at that position, or {@code NaN} without a swashplate
     */
    public double commandedPitchDegrees(final Vector3dc worldRoot, final double leadSeconds) {
        final RingStack rings = this.getRings();
        if (!this.frameValid || rings == null) {
            return Double.NaN;
        }
        return this.pitchAt(worldRoot, rings.state(), Math.toRadians(rings.phaseDegrees()),
                Sable.HELPER.getContaining(this), leadSeconds);
    }

    /**
     * How a positive blade pitch maps onto the angle of a swivel bearing at {@code worldRoot} facing
     * {@code worldFacing}: +1, -1, or 0 if the bearing does not pitch the blade (it should face along the radius).
     */
    public int pitchBearingSign(final Vector3dc worldRoot, final Vector3dc worldFacing) {
        if (!this.frameValid) {
            return 0;
        }
        final Vector3d radial = new Vector3d(worldRoot).sub(this.hub);
        radial.fma(-radial.dot(this.axis), this.axis);
        if (radial.lengthSquared() < 1.0e-6) {
            return 0;
        }
        radial.normalize();

        final Vector3d motion = new Vector3d(this.axis).cross(radial).mul(this.effectiveSpinSign());
        // rotating the blade about the bearing facing must tilt its normal (thrust reference) back against the motion
        final double alignment = new Vector3d(worldFacing).cross(this.thrustRef).dot(motion.negate());
        if (Math.abs(alignment) < 0.3) {
            return 0;
        }
        return alignment > 0.0 ? 1 : -1;
    }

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
        return this.level != null && this.level.isClientSide ? this.displayDensity : this.airDensity;
    }

    /**
     * @return how hard the rotor holds its craft as a gyroscope [Nm per degree between the disk and the mast]
     */
    public double getGyroscope() {
        return Math.toRadians(this.level != null && this.level.isClientSide ? this.displayGyroscope : this.hubStiffness);
    }

    /**
     * @return magnitude of the tilting moment of the last tick. Server side.
     */
    public double getTiltMoment() {
        return this.tiltMoment.length();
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
     * @return the directions along the shaft the swashplate rings are looked for in: behind the bearing
     */
    protected Direction[] ringDirections() {
        return new Direction[]{this.getBlockState().getValue(SwivelBearingBlock.FACING).getOpposite()};
    }

    /**
     * @return the swashplate rings on the shaft of this bearing: the upper ring next to it and the lower ring next to
     * that, or just one of them
     */
    public @Nullable RingStack getRings() {
        final Level level = this.getLevel();
        if (level == null || !this.getBlockState().hasProperty(SwivelBearingBlock.FACING)) {
            return null;
        }
        for (final Direction direction : this.ringDirections()) {
            final RingStack rings = RingStack.find(level, this.worldPosition, direction);
            if (rings != null) {
                return rings;
            }
        }
        return null;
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

        tooltip.add(line("rotor.rpm", String.format(Locale.ROOT, "%.0f", Math.abs(this.displayRpm))));
        tooltip.add(line("rotor.thrust", String.format(Locale.ROOT, "%.0f", this.displayThrust)));
        tooltip.add(line("rotor.air_density", String.format(Locale.ROOT, "%.0f%%", this.displayDensity * 100.0)));
        tooltip.add(line("rotor.blades", String.valueOf(this.displayElements)));
        if (this.displayGyroscope > 0.0f) {
            tooltip.add(line("rotor.gyroscope", String.format(Locale.ROOT, this.getGyroscope() < 10.0 ? "%.1f" : "%.0f", this.getGyroscope())));
        }
        if (this.displayThrustTiltSide >= 0) {
            final Direction side = Direction.from3DDataValue(this.displayThrustTiltSide);
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".rotor.thrust_tilt",
                    String.format(Locale.ROOT, "%.1f", this.displayThrustTilt),
                    Component.translatable(AeroSwashplate.MOD_ID + ".direction." + side.getSerializedName()))
                    .withStyle(ChatFormatting.GRAY)));
        }
        if (this.displayTiltSide >= 0) {
            final Direction side = Direction.from3DDataValue(this.displayTiltSide);
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".rotor.tilt",
                    String.format(Locale.ROOT, "%.0f", this.displayTilt),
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
        if (!clientPacket && this.autoAssembledRotor != null) {
            compound.putUUID("AutoAssembledRotor", this.autoAssembledRotor);
        }
        if (clientPacket) {
            compound.putFloat("RotorThrust", this.displayThrust);
            compound.putInt("RotorElements", this.displayElements);
            compound.putFloat("RotorRpm", this.displayRpm);
            compound.putFloat("RotorGyroscope", this.displayGyroscope);
            compound.putFloat("AirDensity", (float) this.airDensity);
            compound.putFloat("RotorTilt", this.displayTilt);
            compound.putByte("RotorTiltSide", this.displayTiltSide);
            compound.putFloat("RotorThrustTilt", this.displayThrustTilt);
            compound.putByte("RotorThrustTiltSide", this.displayThrustTiltSide);
        }
    }

    @Override
    protected void read(final CompoundTag compound, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(compound, registries, clientPacket);
        if (!clientPacket) {
            this.autoAssembledRotor = compound.hasUUID("AutoAssembledRotor") ? compound.getUUID("AutoAssembledRotor") : null;
            // Within a tick the servo goal moves from the target of the last tick to this one. Simulated does not save
            // the last one: loaded, it was 0 until the bearing ticked, and a rotor whose hub reached the physics before
            // that was yanked to 0 and back within a step. A light hub on a stiff servo spun off at hundreds of radians
            // per second or stopped dead, and the rotor never turned again after its chunk was loaded.
            final io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor self = (io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor) this;
            self.aeroswashplate$setLastTargetAngle(self.aeroswashplate$getTargetAngle());
        }
        if (clientPacket) {
            this.displayThrust = compound.getFloat("RotorThrust");
            this.displayElements = compound.getInt("RotorElements");
            this.displayRpm = compound.getFloat("RotorRpm");
            this.displayGyroscope = compound.getFloat("RotorGyroscope");
            this.displayDensity = compound.contains("AirDensity") ? compound.getFloat("AirDensity") : 1.0f;
            this.displayTilt = compound.getFloat("RotorTilt");
            this.displayTiltSide = compound.contains("RotorTiltSide") ? compound.getByte("RotorTiltSide") : -1;
            this.displayThrustTilt = compound.getFloat("RotorThrustTilt");
            this.displayThrustTiltSide = compound.contains("RotorThrustTiltSide") ? compound.getByte("RotorThrustTiltSide") : -1;
        }
    }

    /**
     * Sail pitch setting, on the side faces next to Simulated's locking selector.
     */
    private static class SailPitchSlot extends CenteredSideValueBoxTransform {
        SailPitchSlot() {
            super((state, side) -> state.hasProperty(SwivelBearingBlock.FACING)
                    && side.getAxis() != state.getValue(SwivelBearingBlock.FACING).getAxis());
        }

        @Override
        public Vec3 getLocalOffset(final LevelAccessor level, final BlockPos pos, final BlockState state) {
            final Vec3 facing = Vec3.atLowerCornerOf(state.getValue(SwivelBearingBlock.FACING).getNormal());
            final Vec3 sideways = Vec3.atLowerCornerOf(this.getSide().getNormal()).cross(facing);
            return super.getLocalOffset(level, pos, state)
                    .subtract(facing.scale(5 / 16f))
                    .add(sideways.scale(5.5 / 16f));
        }

        @Override
        protected Vec3 getSouthLocation() {
            return VecHelper.voxelSpace(8, 8, 15.75);
        }

        @Override
        public float getScale() {
            return 0.3f;
        }
    }
}
