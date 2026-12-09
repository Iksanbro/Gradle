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
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollOptionBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.PlateLinks;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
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
    private static final BehaviourType<?> THRUST_DIRECTION_TYPE = new BehaviourType<>("aeroswashplate_thrust_direction");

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
    private static final double CYCLIC_REGULARISATION = 0.003;
    /**
     * Cyclic pitch below about this much is taken as noise, not as a command [rad]
     */
    private static final double CYCLIC_DEAD_ZONE = Math.toRadians(0.3);
    private static final double MAX_DISK_TILT = Math.toRadians(30.0);

    // assigned from addBehaviours (called by the super constructor): no field initializer!
    private KeyedScrollOptionBehaviour<ThrustHandedness> handedness;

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
    private final Vector3d diskU = new Vector3d();
    private final Vector3d diskV = new Vector3d();
    private final Vector3d tiltAxis = new Vector3d();
    private double tiltAngle;
    private double flapping;
    private int cyclicSign;

    // statistics of the current tick
    private double stepThrust;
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
    // how the torque about the axis grows with the pitch of every blade [per rad], summed and averaged like the torque
    private double stepTorqueSlope;
    private double torqueSlopeSum;
    private double axialTorqueSlope;
    // air density at the craft, relative to sea level (Sable's air pressure)
    private double airDensity = 1.0;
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

    public SwivelPropellerBearingBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);

        this.handedness = new KeyedScrollOptionBehaviour<>(ThrustHandedness.class,
                Component.translatable(AeroSwashplate.MOD_ID + ".scroll_option.thrust_direction"), this,
                new ThrustDirectionSlot(), THRUST_DIRECTION_TYPE, "ThrustDirection");
        behaviours.add(this.handedness);
    }

    public ThrustHandedness getThrustHandedness() {
        return this.handedness.get();
    }

    /**
     * @return whether this rotor is the mirror image of the other rotor of a coaxial pair: the repeater ring under it
     * reverses the shaft, so the rotor pushes with the other handedness than the one set on it
     */
    public boolean isMirrored() {
        final RepeaterRingBlockEntity repeater = this.getRepeaterRing();
        return repeater != null && repeater.isReversing();
    }

    /**
     * @return +1 or -1: the handedness the rotor really pushes with
     */
    private int handednessSign(@Nullable final RingStack rings) {
        final boolean mirrored = rings != null && rings.repeater() != null && rings.repeater().isReversing();
        return mirrored ? -this.handedness.get().sign : this.handedness.get().sign;
    }

    /**
     * The upper rotor of a coaxial pair turns the other way: it needs the other handedness to push the same way.
     */
    public void setThrustHandedness(final ThrustHandedness value) {
        this.handedness.setValue(value.ordinal());
    }

    // ------------------------------------------------------------------------------------------------------------
    // game tick
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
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
            this.torqueSlopeSum = 0.0;
            this.axialTorqueSlope = 0.0;
            this.tiltMoment.zero();
            this.forceSum.zero();
            this.thrustVector.zero();
            this.cyclic.reset();
            this.tiltAngle = 0.0;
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
        this.axialTorqueSlope = this.thrustSamples > 0 ? this.torqueSlopeSum / this.thrustSamples : 0.0;
        this.torqueSlopeSum = 0.0;
        final double rate = this.poseSpinValid ? this.poseSpinRate
                : this.spinRateSamples > 0 ? this.spinRateSum / this.spinRateSamples : 0.0;
        this.thrustSum = 0.0;
        this.thrustSamples = 0;
        this.spinRateSum = 0.0;
        this.spinRateSamples = 0;
        this.publish((float) thrust, this.stepElements, (float) (rate * 60.0 / (2.0 * Math.PI)));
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
                || Math.abs(rpm - this.displayRpm) > 0.5f;

        this.displayThrust = thrust;
        this.displayElements = elements;
        this.displayRpm = rpm;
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
     * Computes and queues the aerodynamic forces of every blade element of this rotor.
     * Called once per physics sub-step by {@link RotorAerodynamics}.
     */
    protected void applyAerodynamics(final double timeStep) {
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

        // Rotation speed of the rotor relative to the bearing. Measured from the pose when possible: the velocity
        // Sable reports for a rotor held by a loaded bearing constraint is off (it under-reports the servo driven
        // spin and shows wobble that the rotor does not really do).
        double rate = rotorHandle.getAngularVelocity(this.direction).dot(this.axis) - this.angular.dot(this.axis);
        this.spinRateSum += rate;
        this.spinRateSamples++;
        if (this.poseSpinValid) {
            rate = this.poseSpinRate;
        }
        this.spinRate = rate;
        if (Math.abs(rate) > SPIN_THRESHOLD) {
            this.spinSign = rate > 0.0 ? 1 : -1;
        } else if (this.spinSign == 0) {
            this.spinSign = this.cogSpinSign();
        }

        final RingStack rings = this.getRings();
        final int sign = this.effectiveSpinSign() * this.handednessSign(rings);
        this.thrustRef.set(this.axis).mul(sign);
        this.updateDisk(body, sign, timeStep);

        SwashplateState swash = rings != null ? rings.state() : null;
        if (swash != null && swash.isNeutral()) {
            swash = null;
        }
        final double phase = rings != null ? Math.toRadians(rings.phaseDegrees()) : 0.0;

        final BladeElementModel.Params params = AeroConfig.bladeParams();
        final int budget = AeroConfig.maxBladeElements();

        // One air for the whole craft: Sable thins the air with height (its atmosphere is a few hundred blocks high),
        // and every rotor of a craft works in the air at the craft, so that two rotors a few blocks apart (a coaxial
        // pair) get the same air, as they do in reality.
        this.airDensity = DimensionPhysicsData.getAirPressure(level, body != null ? body.logicalPose().position() : this.hub);

        this.stepThrust = 0.0;
        this.stepTorqueSlope = 0.0;
        this.stepForce.zero();
        this.stepMoment.zero();
        this.stepElements = 0;
        int evaluated = this.applyToSubLevel(level, rotor, rotor, swash, phase, body, params, timeStep, 0, budget);

        for (final UUID bladeId : this.blades) {
            if (evaluated >= budget) {
                break;
            }
            if (container.getSubLevel(bladeId) instanceof final ServerSubLevel blade && blade != rotor && !blade.isRemoved()) {
                // blades get their pitch physically from their bearing, no virtual swashplate pitch
                evaluated = this.applyToSubLevel(level, blade, rotor, null, 0.0, body, params, timeStep, evaluated, budget);
            }
        }

        this.thrustSum += this.stepThrust;
        this.thrustSamples++;
        this.torqueSlopeSum += this.stepTorqueSlope;
        this.forceSum.add(this.stepForce);
        // only the part that tilts the rotor disk, not the drag torque about the axis
        this.axialTorqueSum += this.stepMoment.dot(this.axis);
        this.stepMoment.fma(-this.stepMoment.dot(this.axis), this.axis);
        this.momentSum.add(this.stepMoment);
    }

    /**
     * Evaluates the sails of {@code source} and queues their forces on the rotor.
     * <p>
     * The velocity of a sail is that of a point turning about the bearing axis at {@link #spinRate}, carried along by
     * the block the bearing sits on ({@link #linear}, {@link #angular}, {@link #bodyCenter}).
     * The sails of a blade (a sub-level hanging on a blade pitch bearing) take their position and pitch from the
     * blade, but their force goes to the rotor: the blade is held rigidly by its bearing except for the pitch, and a
     * light blade body would start to shake under forces this large.
     *
     * @return the number of elements evaluated so far
     */
    private int applyToSubLevel(final Level level, final ServerSubLevel source, final ServerSubLevel rotor,
                                @Nullable final SwashplateState swash, final double phase, @Nullable final SubLevel body,
                                final BladeElementModel.Params params, final double timeStep,
                                int evaluated, final int budget) {
        final Pose3d sourcePose = source.logicalPose();
        final Pose3d rotorPose = rotor.logicalPose();

        QueuedForceGroup forceGroup = null;

        for (final BlockSubLevelLiftProvider.LiftProviderContext sail : source.getPlot().getLiftProviders()) {
            if (evaluated >= budget) {
                break;
            }
            evaluated++;

            final BlockPos pos = sail.pos();
            this.localPos.set(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            sourcePose.transformPosition(this.localPos, this.worldPos);

            final Vec3 dir = sail.dir();
            this.normal.set(dir.x, dir.y, dir.z);
            sourcePose.transformNormal(this.normal);
            if (this.normal.lengthSquared() < 1.0e-8) {
                continue;
            }
            this.normal.normalize();

            // velocity of the sail through the (still) air:
            // body linear + body angular x (p - body center) + spin * axis x (p - hub)
            this.relative.set(this.worldPos).sub(this.bodyCenter);
            this.angular.cross(this.relative, this.velocity).add(this.linear);
            this.relative.set(this.worldPos).sub(this.hub);
            this.direction.set(this.axis).cross(this.relative).mul(this.spinRate);
            this.velocity.add(this.direction);

            final double extraPitch = swash != null
                    ? Math.toRadians(this.pitchAt(this.worldPos, swash, phase, body, 0.0))
                    : 0.0;
            final double pressure = this.airDensity;

            // direction of the element in the disk, in the coordinates of the cyclic fit
            this.relative.set(this.worldPos).sub(this.hub);
            this.relative.fma(-this.relative.dot(this.axis), this.axis);
            final double radius = this.relative.length();
            final double du = radius > 1.0e-6 ? this.relative.dot(this.diskU) / radius : 0.0;
            final double dv = radius > 1.0e-6 ? this.relative.dot(this.diskV) / radius : 0.0;
            // a flapping blade rises where it has more pitch, until it lifts like the others
            final double flap = this.flapping * this.cyclic.cyclicAt(du, dv);

            if (!BladeElementModel.compute(this.worldPos, this.normal, this.hub, this.axis, this.thrustRef, this.velocity,
                    extraPitch, flap, pressure, params, this.result)) {
                continue;
            }

            // the pitch of every blade, whatever turned it, feeds the cyclic fit
            final double cos = Math.cos(this.result.geometricPitch);
            this.cyclic.add(du, dv, this.result.pitch, this.result.radius * cos * cos);

            // the rotor disk is tilted, and its forces with it
            if (this.tiltAngle > 0.0) {
                BladeElementModel.rotateAbout(this.result.force, this.tiltAxis, this.tiltAngle);
            }

            this.stepThrust += this.result.thrust;
            this.stepTorqueSlope += this.result.axialTorqueSlope;
            this.stepForce.add(this.result.force);
            this.stepElements++;
            // moment += (p - hub) x force
            this.relative.set(this.worldPos).sub(this.hub).cross(this.result.force);
            this.stepMoment.add(this.relative);

            // forces are queued as impulses, in the local frame of the rotor
            this.impulse.set(this.result.force).mul(timeStep);
            rotorPose.transformNormalInverse(this.impulse);
            if (source != rotor) {
                rotorPose.transformPositionInverse(this.worldPos, this.localPos);
            }

            if (forceGroup == null) {
                forceGroup = rotor.getOrCreateQueuedForceGroup(ForceGroups.PROPULSION.get());
            }
            forceGroup.applyAndRecordPointForce(new Vector3d(this.localPos), new Vector3d(this.impulse));
        }

        return evaluated;
    }

    /**
     * Fits the cyclic pitch of the blades and tilts the rotor disk accordingly.
     */
    private void updateDisk(@Nullable final SubLevel body, final int sign, final double timeStep) {
        // the pitch is measured relative to the thrust direction, so the fit starts over when that flips
        if (sign != this.cyclicSign) {
            this.cyclic.reset();
            this.cyclicSign = sign;
        }
        this.cyclic.decay(Math.exp(-timeStep / CYCLIC_TIME_CONSTANT));
        this.cyclic.solve(CYCLIC_REGULARISATION);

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

        // The disk rises on the side with more pitch, so the thrust tilts away from it: rotating about
        // (cyclic x thrustRef) turns thrustRef towards -cyclic.
        this.flapping = AeroConfig.flapping();
        this.tiltAxis.set(this.diskU).mul(this.cyclic.cyclicU()).fma(this.cyclic.cyclicV(), this.diskV);
        final double amplitude = this.tiltAxis.length();
        // The blades never follow their links perfectly: a few tenths of a degree of cyclic pitch come and go with
        // level rings and would sway the craft. A soft dead zone takes that out and leaves real cyclic pitch as it is.
        final double kept = amplitude * amplitude / (amplitude * amplitude + CYCLIC_DEAD_ZONE * CYCLIC_DEAD_ZONE);
        this.tiltAngle = Math.min(this.flapping * amplitude * kept, MAX_DISK_TILT);
        if (this.tiltAngle > 1.0e-6) {
            this.tiltAxis.div(amplitude).cross(this.thrustRef).normalize();
        } else {
            this.tiltAngle = 0.0;
        }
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
        return Math.toDegrees(this.cyclic.amplitude());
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
        u.mul(this.cyclic.cyclicU()).fma(this.cyclic.cyclicV(), v);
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
     * @return how much the torque about the bearing facing ({@link #getAxialTorque()}) grows if every blade gets one
     * radian more pitch, from the blade element model at the current state. Server side.
     */
    public double getAxialTorqueSlope() {
        return this.axialTorqueSlope;
    }

    /**
     * @return air density at the craft, 1 at sea level (Sable's air pressure). The thrust and the torque of the rotor
     * are in proportion to it.
     */
    public double getAirDensity() {
        return this.level != null && this.level.isClientSide ? this.displayDensity : this.airDensity;
    }

    /**
     * @return moment of inertia of the rotor and its blades about a line [mass * m^2]. Server side.
     */
    public double rotorInertiaAbout(final Vector3dc point, final Vector3dc unitAxis) {
        final Level level = this.getLevel();
        final UUID rotorId = this.getSubLevelID();
        if (level == null || level.isClientSide || rotorId == null) {
            return 0.0;
        }
        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return 0.0;
        }
        double inertia = inertiaAbout(container.getSubLevel(rotorId), point, unitAxis);
        for (final UUID blade : this.blades) {
            inertia += inertiaAbout(container.getSubLevel(blade), point, unitAxis);
        }
        return inertia;
    }

    /**
     * @return moment of inertia of a sub-level about a world line [mass * m^2], 0 for none
     */
    public static double inertiaAbout(@Nullable final SubLevel subLevel, final Vector3dc point, final Vector3dc unitAxis) {
        if (!(subLevel instanceof final ServerSubLevel sub) || sub.isRemoved() || sub.getMassTracker() == null) {
            return 0.0;
        }
        final Pose3d pose = sub.logicalPose();
        final Vector3d local = pose.transformNormalInverse(new Vector3d(unitAxis));
        final double own = sub.getMassTracker().getInertiaTensor().transform(new Vector3d(local)).dot(local);
        final Vector3d center = pose.transformPosition(new Vector3d(sub.getMassTracker().getCenterOfMass()));
        center.sub(point);
        center.fma(-center.dot(unitAxis), unitAxis);
        return Math.max(0.0, own) + sub.getMassTracker().getMass() * center.lengthSquared();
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
        }
        if (clientPacket) {
            this.displayThrust = compound.getFloat("RotorThrust");
            this.displayElements = compound.getInt("RotorElements");
            this.displayRpm = compound.getFloat("RotorRpm");
            this.displayDensity = compound.contains("AirDensity") ? compound.getFloat("AirDensity") : 1.0f;
            this.displayTilt = compound.getFloat("RotorTilt");
            this.displayTiltSide = compound.contains("RotorTiltSide") ? compound.getByte("RotorTiltSide") : -1;
            this.displayThrustTilt = compound.getFloat("RotorThrustTilt");
            this.displayThrustTiltSide = compound.contains("RotorThrustTiltSide") ? compound.getByte("RotorThrustTiltSide") : -1;
        }
    }

    /**
     * Thrust direction selector, on the side faces next to Simulated's locking selector.
     */
    private static class ThrustDirectionSlot extends CenteredSideValueBoxTransform {
        ThrustDirectionSlot() {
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
