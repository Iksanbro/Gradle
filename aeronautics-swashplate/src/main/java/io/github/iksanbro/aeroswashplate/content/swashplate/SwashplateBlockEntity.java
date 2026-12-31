package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.gui.AllIcons;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.AeroConfig;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.rotor.AngleHold;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorSum;
import io.github.iksanbro.aeroswashplate.foundation.ControllerLevels;
import io.github.iksanbro.aeroswashplate.foundation.Figures;
import io.github.iksanbro.aeroswashplate.foundation.Found;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollOptionBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollValueBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import io.github.iksanbro.aeroswashplate.foundation.RingFaceSlot;
import io.github.iksanbro.aeroswashplate.foundation.RingLinkBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.Saved;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3dc;
import org.joml.Vector2d;
import org.joml.Vector2dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * The lower ring of the swashplate. Reads redstone on the four faces around its axis and turns it into a
 * {@link SwashplateState} (collective + cyclic blade pitch): that is how the ring stands, and the pitch links of the rotor
 * follow it.
 * <p>
 * Every side face takes its signal directly, and also through a frequency of its own (two items, like Create's
 * redstone link), and any percentage from a controller of another mod ({@link PercentInputs}): the strongest counts.
 * <p>
 * The ring around the middle of the block tilts with the signals (a powered side moves away from the rotor, so the
 * ring leans towards that side, and the thrust and the craft with it; equal signals move the whole ring towards the
 * rotor: collective pitch). Without an {@link UpperRingBlockEntity upper ring}
 * on it, its own upper half turns with the rotor and pitch links attach to it. With one, that ring sets the thrust and this
 * one only tilts: a signal on one face leaves the lift as it is.
 * <p>
 * The ring takes a moment to get to where the signals want it ({@link RingTravel}).
 * <p>
 * In its {@link MixingMode#HOLD_ANGLE angle hold} mode the signals are not cyclic pitch but the angle the craft should
 * have: an {@link AngleHold autopilot} finds the cyclic pitch that brings it there and keeps it there.
 */
public class SwashplateBlockEntity extends RingBlockEntity implements PercentInputs, TransformableBlockEntity {
    private static final BehaviourType<?> MIXING_TYPE = new BehaviourType<>("aeroswashplate_mixing");
    private static final BehaviourType<?> RANGE_TYPE = new BehaviourType<>("aeroswashplate_pitch_range");
    private static final Map<Direction, BehaviourType<?>> LINK_TYPES = new EnumMap<>(Direction.class);
    /**
     * How far a ring that holds the angle of its craft comes down in the time of a full stroke, when no computer raises it any more [deg]
     */
    private static final double LOWERS = 10.0;

    static {
        for (final Direction direction : Direction.values()) {
            LINK_TYPES.put(direction, new BehaviourType<>("aeroswashplate_side_link_" + direction.getName()));
        }
    }

    // assigned from addBehaviours (called by the super constructor): no field initializers!
    private KeyedScrollOptionBehaviour<MixingMode> mixing;
    private KeyedScrollValueBehaviour pitchRange;
    private Map<Direction, RingLinkBehaviour> links;
    private int[] wireless;

    private SwashplateState state;
    // that of the last tick, for the frames in between
    private SwashplateState lastState;
    /**
     * Where the ring stands: collective and cyclic pitch [deg], on its way to what the signals ask for
     */
    private double height;
    private final Vector3d tilt = new Vector3d();
    /**
     * The same as the clients last heard of it, while a computer steers the ring
     */
    private double sentHeight;
    private final Vector3d sentStand = new Vector3d();
    /**
     * Whether it is known where the ring stands. If not (a ring saved by an older version) it stands where its signals want it.
     */
    private boolean stands = true;
    private boolean synced;
    /**
     * The redstone signals of the four side faces, and what controllers of other mods give to them (by the number of the face).
     * The clients get them from the server: some of those controllers give redstone that only the server knows of.
     */
    private final int[] signals = new int[4];
    private boolean signalsChanged;
    private final ControllerLevels controllers = new ControllerLevels(Direction.values().length);
    /**
     * The unit directions to the {@link #sides} of a ring, for each axis
     */
    private static final Map<Direction.Axis, Vector3dc[]> DIRECTIONS = new EnumMap<>(Direction.Axis.class);
    private final Found<UpperRingBlockEntity> upperRing = new Found<>();
    /**
     * Whether the first setting is labelled as the angle to hold, null at first
     */
    private @Nullable Boolean labelledToHold;

    private final AngleHold hold = new AngleHold();
    private final AngleHold.Craft holdCraft = new AngleHold.Craft();
    private final RotorBlockEntity.ControlSample sample = new RotorBlockEntity.ControlSample();
    private final RotorSum rotors = new RotorSum();
    // whether the blades take the cyclic pitch of this ring as it is meant (1) or the other way round (-1)
    private int holdSense = 1;
    private long lastHoldStep = Long.MIN_VALUE / 2;
    private HoldStatus holdStatus = HoldStatus.NO_ROTOR;
    private double tiltDegrees;
    // the cyclic pitch of the angle hold in the frame of the block [deg]: as given, as last sent to the clients
    private final Vector3d heldCyclic = new Vector3d();
    private final Vector3d sentCyclic = new Vector3d();
    private HoldStatus sentStatus = HoldStatus.NO_ROTOR;
    private double sentTilt;
    /**
     * Whether the flight computer that steers this ring leans the craft itself, so that there is no angle to hold
     */
    private boolean led;

    static {
        for (final Direction.Axis axis : Direction.Axis.values()) {
            DIRECTIONS.put(axis, sidesOf(axis).stream().map(side -> new Vector3d(side.getStepX(), side.getStepY(), side.getStepZ())).toArray(Vector3dc[]::new));
        }
    }

    public SwashplateBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);

        // on the casing (the end away from the rotor): frequencies in the row at the end, settings in the row above them
        this.pitchRange = new KeyedScrollValueBehaviour(
                Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.pitch_range"), this,
                new RingFaceSlot(4.4, 5, 0.26f, null), RANGE_TYPE, "PitchRange");
        // negative: the ring and the pitch go the other way
        this.pitchRange.between(-45, 45);
        this.pitchRange.value = 10;
        this.pitchRange.withFormatter(v -> v + "°");
        behaviours.add(this.pitchRange);

        this.mixing = new KeyedScrollOptionBehaviour<>(MixingMode.class,
                Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.mixing"), this,
                new RingFaceSlot(4.4, 11, 0.26f, null), MIXING_TYPE, "Mixing");
        behaviours.add(this.mixing);

        // a frequency for every face (only the side faces are used)
        this.wireless = new int[Direction.values().length];
        this.links = new EnumMap<>(Direction.class);
        for (final Direction side : Direction.values()) {
            final RingLinkBehaviour link = new RingLinkBehaviour(this, LINK_TYPES.get(side), "Link" + capitalize(side.getName()),
                    new RingFaceSlot(1.6, 5, 0.28f, side), new RingFaceSlot(1.6, 11, 0.28f, side),
                    strength -> this.setWireless(side, strength))
                    .titled(Component.translatable(AeroSwashplate.MOD_ID + ".frequency.side",
                            Component.translatable(AeroSwashplate.MOD_ID + ".direction." + side.getName())));
            this.links.put(side, link);
            behaviours.add(link);
        }
    }

    private static String capitalize(final String name) {
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private void setWireless(final Direction side, final int strength) {
        this.wireless[side.ordinal()] = strength;
    }

    @Override
    public List<RingLinkBehaviour> frequencyInputs() {
        final List<RingLinkBehaviour> inputs = new ArrayList<>(4);
        for (final Direction side : this.sides()) {
            inputs.add(this.links.get(side));
        }
        return inputs;
    }

    @Override
    public void tick() {
        super.tick();
        this.lastState = this.state;
        this.updateState();
        if (this.level != null && !this.level.isClientSide && this.tickControllers(this.level.getGameTime(), this.signalsChanged)) {
            this.signalsChanged = false;
            this.sendData();
        }
    }

    /**
     * @return whether the signals set the angle of the craft instead of the cyclic pitch
     */
    public boolean isHoldingAngle() {
        return this.mixing != null && this.mixing.get() == MixingMode.HOLD_ANGLE;
    }

    public void setMixing(final MixingMode mode) {
        this.mixing.setValue(mode.ordinal());
    }

    /**
     * @param degrees pitch at a full signal, in the angle hold mode the angle of the craft at a full signal
     */
    public void setPitchRange(final int degrees) {
        this.pitchRange.setValue(degrees);
    }

    /**
     * @return pitch at a full signal [deg], negative for a ring that works the other way round
     */
    public int getPitchRange() {
        return this.pitchRange.getValue();
    }

    public MixingMode getMixing() {
        return this.mixing.get();
    }

    @Override
    public boolean hasSignal() {
        for (final int signal : this.signals) {
            if (signal > 0) {
                return true;
            }
        }
        if (this.controllers.isEmpty()) {
            return false;
        }
        for (final double level : this.levels()) {
            if (level > 0.0) {
                return true;
            }
        }
        return false;
    }

    @Override
    public @Nullable UpperRingBlockEntity thrustRing() {
        return this.getUpperRing();
    }

    /**
     * A flight computer sets the ring, in every physics step.
     *
     * @param raised collective pitch [deg], positive towards the rotor
     * @param cyclic cyclic pitch in the frame of the block [deg], see {@link SwashplateState}
     */
    public void steer(final double raised, final Vector3dc cyclic, final double timeStep) {
        this.height = steered(this.height, raised, Double.POSITIVE_INFINITY, timeStep);
        final double way = this.tilt.distance(cyclic);
        final double step = steered(0.0, way, Double.POSITIVE_INFINITY, timeStep);
        if (step < way) {
            this.tilt.lerp(cyclic, step / way);
        } else {
            this.tilt.set(cyclic);
        }
        this.stands = true;
        this.state = new SwashplateState(this.height, new Vector3d(this.tilt));
        this.markSteered();
    }

    /**
     * The same for a ring that goes on holding the angle of its craft by itself: the computer only sets its height.
     */
    public void raise(final double raised, final double timeStep) {
        this.height = steered(this.height, raised, Double.POSITIVE_INFINITY, timeStep);
        this.stands = true;
        this.state = new SwashplateState(this.height, new Vector3d(this.heldCyclic));
        this.markSteered();
    }

    /**
     * @param led whether a flight computer leans the craft with this ring from now on, to fly it somewhere. A ring that holds the angle of the
     *            craft leaves that to it.
     */
    public void lead(final boolean led) {
        this.led = led;
    }

    /**
     * @return whether this ring, which holds the angle of its craft, leaves it to a flight computer now
     */
    public boolean isLed() {
        return this.isSteered() && (this.led || this.level != null && this.level.isClientSide);
    }

    /**
     * @return the angle the signals ask for, towards the side it points to, in the frame of the block [rad]
     */
    public Vector3d targetTilt() {
        return new Vector3d(SwashplateState.fromLevels(this.levels(), this.directions(), this.pitchRange.getValue(),
                SwashplateState.Mixing.CYCLIC_ONLY).cyclicDeg()).mul(-Math.PI / 180.0);
    }

    /**
     * @return the unit directions to the {@link #sides}, in their order
     */
    private Vector3dc[] directions() {
        return DIRECTIONS.get(this.getAxis());
    }

    /**
     * @return how strong the signals of the four side faces are, 0..1
     */
    private double[] levels() {
        final double[] levels = new double[this.signals.length];
        int i = 0;
        for (final Direction side : this.sides()) {
            levels[i] = this.levelOf(this.inputOn(side), this.signals[i]);
            i++;
        }
        return levels;
    }

    public HoldStatus getHoldStatus() {
        return this.holdStatus;
    }

    /**
     * Sets the cyclic pitch that brings the craft to the angle the signals ask for and keeps it there. Called once per
     * physics sub-step, before the rotors read it. Only the blades move: whatever turns the craft is the air on them.
     * <p>
     * A craft has one pilot: with several rings in this mode one of them works out the pitch and all of them give it.
     * Each with a pilot of its own would hold against what the others do.
     *
     * @param rings    the rings of the level in this mode that have a rotor
     * @param bearings the rotors of the level
     */
    public void holdAngle(final Collection<SwashplateBlockEntity> rings, final List<RotorBlockEntity> bearings, final double timeStep) {
        final Level level = this.getLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        this.lastHoldStep = level.getGameTime();
        final RigidBodyHandle handle;
        if (!(Sable.HELPER.getContaining(this) instanceof final ServerSubLevel craft) || craft.isRemoved()
                || (handle = RigidBodyHandle.of(craft)) == null) {
            this.letGo(HoldStatus.NO_CRAFT, timeStep);
            return;
        }
        if (this.getAxis() != Direction.Axis.Y) {
            this.letGo(HoldStatus.SHAFT, timeStep);
            return;
        }
        final List<SwashplateBlockEntity> crew = new ArrayList<>(1);
        for (final SwashplateBlockEntity ring : rings) {
            if (ring.getAxis() == Direction.Axis.Y && Sable.HELPER.getContaining(ring) == craft) {
                if (ring.worldPosition.compareTo(this.worldPosition) < 0) {
                    // that one flies
                    return;
                }
                crew.add(ring);
            }
        }
        final Pose3d pose = craft.logicalPose();

        // The turn that brings the craft to its angle: from where the point of the craft that should be on top is now
        final Vector3d target = new Vector3d();
        for (final SwashplateBlockEntity ring : crew) {
            // (the signal may reach only one of them)
            final Vector3d asked = ring.targetTilt();
            if (asked.lengthSquared() > target.lengthSquared()) {
                target.set(asked);
            }
        }
        final double angle = target.length();
        final Vector3d top = new Vector3d(0.0, Math.cos(angle), 0.0);
        if (angle > 1.0e-6) {
            top.fma(-Math.sin(angle) / angle, target);
        }
        pose.transformNormal(top).normalize();
        final Vector3d gravity = DimensionPhysicsData.getGravity(level, pose.position());
        final double pull = gravity.length();
        final Vector3d up = pull > 1.0e-6 ? new Vector3d(gravity).div(-pull) : new Vector3d(0.0, 1.0, 0.0);
        final Vector3d turn = top.cross(up, new Vector3d());
        final double sin = turn.length();
        final double cos = top.dot(up);
        if (sin > 1.0e-6) {
            turn.mul(Math.atan2(sin, cos) / sin);
        } else if (cos < 0.0) {
            // upside down: any way round will do
            pose.transformNormal(turn.set(Math.PI, 0.0, 0.0));
        }
        pose.transformNormalInverse(turn);
        final Vector3d mast = pose.transformNormal(new Vector3d(0.0, 1.0, 0.0));
        final double tilt = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, mast.dot(up)))));

        final Vector3d turning = pose.transformNormalInverse(handle.getAngularVelocity(new Vector3d()));

        if (!this.sampleRotors(bearings, craft, timeStep)) {
            for (final SwashplateBlockEntity ring : crew) {
                ring.tiltDegrees = tilt;
                ring.letGo(HoldStatus.NO_ROTOR, timeStep);
            }
            return;
        }
        final MassData mass = craft.getMassTracker();
        final Matrix3dc inertia = mass.getInertiaTensor();
        this.holdCraft.inertiaX = inertia.m00();
        this.holdCraft.inertiaY = inertia.m22();
        this.holdCraft.inertiaXY = inertia.m20();

        // on the ground the craft does not turn as its rotors want, which says nothing about the craft
        final boolean grounded = this.rotors.lift() * mast.dot(up) < 0.9 * mass.getMass() * pull
                && handle.getLinearVelocity(new Vector3d()).length() < 0.2 && turning.length() < 0.05;
        final Vector2dc pitch = this.hold.step(this.holdCraft, new Vector2d(turn.x, turn.z), new Vector2d(turning.x, turning.z),
                this.rotors.diskPitch(), this.rotors.diskTilt(), grounded, timeStep);
        for (final SwashplateBlockEntity ring : crew) {
            ring.lastHoldStep = this.lastHoldStep;
            ring.tiltDegrees = tilt;
            ring.holdStatus = this.hold.isActive() ? HoldStatus.HOLDING : HoldStatus.NO_THRUST;
            if (ring != this) {
                // ready to take over
                ring.hold.restore(pitch.x(), pitch.y());
            }
            ring.giveHeldPitch(pitch);
        }
    }

    /**
     * Adds up what the rotors do that hold this craft: those of this ring, and of other rings that hold its angle too.
     */
    private boolean sampleRotors(final List<RotorBlockEntity> bearings, final ServerSubLevel craft, final double timeStep) {
        final Pose3d pose = craft.logicalPose();
        boolean flipped = false;
        this.rotors.begin();
        for (final RotorBlockEntity bearing : bearings) {
            if (Sable.HELPER.getContaining(bearing) != craft) {
                continue;
            }
            final SwashplateBlockEntity ring = bearing.getHoldingRing();
            if (ring == null || ring.getAxis() != this.getAxis() || !bearing.sampleControl(this.sample)) {
                continue;
            }
            // the pitch the ring gave in the last step, as the turn it should have made
            final Vector3d mast = ring.mast();
            final Vector3d given = pose.transformNormal(new Vector3d(ring.heldCyclic).mul(Math.PI / 180.0).cross(mast));
            final double facing = this.sample.axis.dot(pose.transformNormal(mast));
            final int sense = bearing.followsCyclic(given.mul(facing), this.sample.diskPitch, timeStep) * (facing < 0.0 ? -1 : 1);
            if (sense != ring.holdSense && bearing.getRepeaterRing() == null) {
                // its blades work the other way round (the rotor of a repeater ring follows that of its source)
                ring.holdSense = sense;
                flipped = true;
            }
            this.rotors.add(this.sample, pose, facing, true);
        }
        if (!this.rotors.end(this.holdCraft, pose, timeStep)) {
            return false;
        }
        if (flipped) {
            // what the craft did until now says nothing
            this.hold.restore(this.hold.pitch().x(), this.hold.pitch().y());
        }
        return true;
    }

    /**
     * @return the direction the rotor of this ring pushes in, in the frame of the block
     */
    private Vector3d mast() {
        final Direction towards = this.towardsRotor();
        return new Vector3d(towards.getStepX(), towards.getStepY(), towards.getStepZ());
    }

    private void giveHeldPitch(final Vector2dc pitch) {
        // the disk turns about (cyclic x mast): the cyclic pitch that makes a turn is (mast x turn)
        this.mast().cross(pitch.x(), 0.0, pitch.y(), this.heldCyclic).mul(this.holdSense * 180.0 / Math.PI);
        this.state = new SwashplateState(this.height, new Vector3d(this.heldCyclic));
    }

    private void letGo(final HoldStatus status, final double timeStep) {
        this.holdStatus = status;
        this.rotors.forget();
        this.giveHeldPitch(this.hold.idle(timeStep));
    }

    private void tickHold(final Level level) {
        // the first setting means something else in this mode
        final boolean holds = this.isHoldingAngle();
        if (this.labelledToHold == null || this.labelledToHold != holds) {
            this.labelledToHold = holds;
            this.pitchRange.setLabel(Component.translatable(AeroSwashplate.MOD_ID + (holds ? ".swashplate.hold_range" : ".swashplate.pitch_range")));
        }
        if (level.isClientSide) {
            return;
        }
        if (!this.isHoldingAngle() || this.isLed()) {
            if (this.heldCyclic.lengthSquared() > 0.0 || this.hold.isActive()) {
                this.hold.reset();
                this.heldCyclic.zero();
                this.rotors.forget();
            }
            return;
        }
        // no rotor asked for the pitch lately (the rotor may still be loading: keep the pitch for that long)
        if (level.getGameTime() - this.lastHoldStep > 2 && !this.isSettling()) {
            this.tiltDegrees = 0.0;
            this.letGo(Sable.HELPER.getContaining(this) == null ? HoldStatus.NO_CRAFT : HoldStatus.NO_ROTOR, 0.05);
        }
        final boolean moved = Math.max(this.heldCyclic.distance(this.sentCyclic), Math.abs(this.height - this.sentHeight)) > 0.1;
        final boolean news = this.holdStatus != this.sentStatus || Math.abs(this.tiltDegrees - this.sentTilt) > 0.2;
        if (moved && level.getGameTime() % 2 == 0 || news && level.getGameTime() % 10 == 0) {
            this.sentCyclic.set(this.heldCyclic);
            this.sentHeight = this.height;
            this.sentStatus = this.holdStatus;
            this.sentTilt = this.tiltDegrees;
            this.setChanged();
            this.sendData();
        }
    }

    private void updateState() {
        final Level level = this.getLevel();
        if (level == null) {
            this.state = SwashplateState.NEUTRAL;
            return;
        }
        // (just loaded: the signals it was saved with, until the redstone links are back)
        final boolean listens = this.isVirtual() || !level.isClientSide && !this.isSettling();
        if (listens) {
            int i = 0;
            for (final Direction side : this.sides()) {
                final int signal = this.getSignal(side);
                this.signalsChanged |= this.signals[i] != signal;
                this.signals[i++] = signal;
            }
        }
        this.tickHold(level);
        if (this.isHoldingAngle() && !this.isLed() && !this.isVirtual()) {
            if (level.isClientSide) {
                // between two updates from the server
                this.heldCyclic.lerp(this.sentCyclic, 0.5);
            }
            if (!this.isSteered()) {
                // only a computer raises it in this mode
                this.height = RingTravel.evenly(this.height, 0.0, LOWERS, AeroConfig.thrustStrokeTicks(), Double.POSITIVE_INFINITY);
            }
            this.tilt.set(this.heldCyclic);
            this.state = new SwashplateState(this.height, new Vector3d(this.heldCyclic));
            return;
        }
        if (this.isSteered()) {
            this.followComputer(level);
            return;
        }
        final MixingMode mode = this.mixing.get();
        final double range = this.pitchRange.getValue();
        this.moveTo(!this.hasSignal() ? SwashplateState.NEUTRAL : SwashplateState.fromLevels(this.levels(), this.directions(), range,
                mode == MixingMode.SERVOS && this.getUpperRing() != null ? SwashplateState.Mixing.SERVOS_UNDER_THRUST_RING : mode.mixing), range);
    }

    /**
     * The signals do not say where the ring stands while a computer steers it: the clients are told.
     */
    private void followComputer(final Level level) {
        if (level.isClientSide) {
            // between two updates from the server
            this.height += 0.5 * (this.sentHeight - this.height);
            this.tilt.lerp(this.sentStand, 0.5);
            this.state = new SwashplateState(this.height, new Vector3d(this.tilt));
            return;
        }
        final double moved = Math.max(Math.abs(this.height - this.sentHeight), this.tilt.distance(this.sentStand));
        if (moved > 0.1 && level.getGameTime() % 2 == 0 || moved > 1.0e-3 && level.getGameTime() % 20 == 0) {
            this.sentHeight = this.height;
            this.sentStand.set(this.tilt);
            this.setChanged();
            this.sendData();
        }
    }

    /**
     * One tick on the way to where the signals want the ring: the height is the thrust and changes evenly, the tilt gets
     * there softly.
     */
    private void moveTo(final SwashplateState wanted, final double range) {
        if (this.stands) {
            this.height = RingTravel.evenly(this.height, wanted.collectiveDeg(), range, AeroConfig.thrustStrokeTicks(), Double.POSITIVE_INFINITY);
            RingTravel.softly(this.tilt, wanted.cyclicDeg());
        } else {
            this.stands = true;
            this.height = wanted.collectiveDeg();
            this.tilt.set(wanted.cyclicDeg());
        }
        final SwashplateState before = this.state;
        if (before == null || before.collectiveDeg() != this.height || !before.cyclicDeg().equals(this.tilt)) {
            this.state = new SwashplateState(this.height, new Vector3d(this.tilt));
            this.moved();
        }
    }

    /**
     * @return the redstone signal a side face gets: direct or through its frequency, whichever is stronger, 0..15
     */
    public int getSignal(final Direction side) {
        final Level level = this.getLevel();
        if (level != null && level.isClientSide && !this.isVirtual()) {
            final int index = this.sides().indexOf(side);
            return index >= 0 ? this.signals[index] : 0;
        }
        final int direct = level == null ? 0 : level.getSignal(this.worldPosition.relative(side), side);
        return Math.max(direct, this.wireless[side.ordinal()]);
    }

    @Override
    public ControllerLevels controllerLevels() {
        return this.controllers;
    }

    @Override
    public void onControllerLevels() {
        this.setChanged();
    }

    @Override
    public int inputOn(final Direction side) {
        return side.getAxis() != this.getAxis() ? side.get3DDataValue() : -1;
    }

    @Override
    public int opposite(final int input) {
        return Direction.from3DDataValue(input).getOpposite().get3DDataValue();
    }

    @Override
    public int redstoneOf(final int input) {
        return this.getSignal(Direction.from3DDataValue(input));
    }

    public RingLinkBehaviour getLink(final Direction side) {
        return this.links.get(side);
    }

    /**
     * @return the current swashplate state, with the cyclic vector in the block frame of this swashplate
     */
    public SwashplateState getState() {
        return this.state == null ? SwashplateState.NEUTRAL : this.state;
    }

    @Override
    public SwashplateBlockEntity tiltRing() {
        return this;
    }

    /**
     * The tilt this ring gives: a side with more pitch moves towards the rotor. The powered side has less pitch (see
     * {@link SwashplateState.Mixing}): the ring leans towards it.
     */
    RingPlane tiltPlane(final float partialTicks) {
        final RingPlane now = RingPlane.of(this.getState());
        return partialTicks < 1.0f && this.lastState != null ? now.since(RingPlane.of(this.lastState), partialTicks) : now;
    }

    /**
     * With a thrust ring on it the two rings work as one swashplate (the turning ring rides on this one): both are at
     * the height of the thrust ring and tilted by this one. Alone, this ring only tilts.
     */
    @Override
    public RingPlane basePlane(final float partialTicks) {
        final UpperRingBlockEntity upper = this.getUpperRing();
        return upper != null ? upper.plane(partialTicks).raised(-this.getFollowerOffset(partialTicks)) : this.tiltPlane(partialTicks);
    }

    /**
     * The ring sits at the end facing the rotor, where it meets the ring of a thrust ring
     */
    @Override
    public double restOffset() {
        return 6.25 / 16.0;
    }

    @Override
    public SwashplateState basePitchState() {
        return this.getState();
    }

    @Override
    protected Direction defaultTowardsRotor() {
        // an upper ring sits on the rotor side
        final Level level = this.getLevel();
        if (level != null) {
            for (final Direction.AxisDirection sign : Direction.AxisDirection.values()) {
                final Direction towards = Direction.fromAxisAndDirection(this.getAxis(), sign);
                if (level.getBlockEntity(this.worldPosition.relative(towards)) instanceof final UpperRingBlockEntity upper
                        && upper.getAxis() == this.getAxis()) {
                    return towards;
                }
            }
        }
        return super.defaultTowardsRotor();
    }

    /**
     * @return the upper ring sitting on this ring, if any: it carries the links then
     */
    public UpperRingBlockEntity getUpperRing() {
        final Level level = this.getLevel();
        if (level == null) {
            return null;
        }
        final UpperRingBlockEntity known = this.upperRing.get(level);
        if (known != null) {
            return known;
        }
        final BlockEntity blockEntity = level.getBlockEntity(this.worldPosition.relative(this.towardsRotor()));
        return blockEntity instanceof final UpperRingBlockEntity upper && upper.getAxis() == this.getAxis()
                ? this.remember(this.upperRing, upper) : null;
    }

    @Override
    public boolean addToGoggleTooltip(final List<Component> tooltip, final boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        final SwashplateState current = this.getState();

        tooltip.add(Component.literal("    ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.title")
                .withStyle(ChatFormatting.WHITE)));
        if (this.isHoldingAngle()) {
            // (a computer that leans the craft itself says so below)
            if (!this.isLed()) {
                this.addHoldTooltip(tooltip);
            }
        } else {
            // (a thrust ring on this one lifts both: that is how high this ring stands, and what the blades have)
            final UpperRingBlockEntity upper = this.getUpperRing();
            final double raised = (upper != null ? upper.basePitchState() : current).collectiveDeg();
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.collective",
                    Figures.degrees(raised)).withStyle(ChatFormatting.GRAY)));
        }

        for (final Direction side : this.sides()) {
            final int input = this.inputOn(side);
            if (this.levelOf(input) > 0.0) {
                tooltip.add(Component.literal("     ").append(this.describe(side, input).withStyle(ChatFormatting.RED)));
            }
        }

        final Vector3dc cyclic = current.cyclicDeg();
        final double amount = cyclic.length();
        // (anything less is shown as 0.0°)
        if (amount >= 0.05) {
            // the plate (and the thrust, and the craft) tilts towards the side with less pitch
            final Direction towards = Direction.getNearest(-cyclic.x(), -cyclic.y(), -cyclic.z());
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.cyclic",
                    Figures.degrees(amount), Component.translatable(AeroSwashplate.MOD_ID + ".direction." + towards.getName()))
                    .withStyle(ChatFormatting.GRAY)));
        } else {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.no_cyclic")
                    .withStyle(ChatFormatting.DARK_GRAY)));
        }
        this.addComputerToTooltip(tooltip);
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".ring.links", this.countLinks())
                .withStyle(ChatFormatting.GRAY)));
        return true;
    }

    private void addHoldTooltip(final List<Component> tooltip) {
        final Vector3d target = this.targetTilt();
        final double angle = Math.toDegrees(target.length());
        final MutableComponent wanted = angle < 0.05
                ? Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.hold.level")
                : Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.hold.target", Figures.degrees(angle),
                Component.translatable(AeroSwashplate.MOD_ID + ".direction."
                        + Direction.getNearest(target.x, target.y, target.z).getName()));
        tooltip.add(Component.literal("     ").append(wanted.withStyle(ChatFormatting.GRAY)));
        if (this.holdStatus == HoldStatus.HOLDING) {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.hold.angle",
                    Figures.degrees(this.tiltDegrees)).withStyle(ChatFormatting.GRAY)));
        } else {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.hold."
                    + this.holdStatus.name().toLowerCase(Locale.ROOT)).withStyle(ChatFormatting.GOLD)));
        }
    }

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putIntArray("Signals", this.signals);
        PercentInputs.write(this.controllers, tag, clientPacket);
        if (this.stands) {
            final ListTag stand = new ListTag();
            stand.add(DoubleTag.valueOf(this.height));
            stand.add(DoubleTag.valueOf(this.tilt.x));
            stand.add(DoubleTag.valueOf(this.tilt.y));
            stand.add(DoubleTag.valueOf(this.tilt.z));
            tag.put("Stand", stand);
        }
        if (this.isHoldingAngle()) {
            final ListTag held = new ListTag();
            held.add(DoubleTag.valueOf(this.heldCyclic.x));
            held.add(DoubleTag.valueOf(this.heldCyclic.y));
            held.add(DoubleTag.valueOf(this.heldCyclic.z));
            tag.put("HeldCyclic", held);
            tag.putInt("HoldSense", this.holdSense);
            if (clientPacket) {
                tag.putInt("HoldStatus", this.holdStatus.ordinal());
                tag.putFloat("Tilt", (float) this.tiltDegrees);
            }
        }
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        final boolean wasSteered = clientPacket && this.isSteered();
        super.read(tag, registries, clientPacket);
        if (tag.contains("Signals")) {
            final int[] read = tag.getIntArray("Signals");
            System.arraycopy(read, 0, this.signals, 0, Math.min(read.length, this.signals.length));
        }
        PercentInputs.read(this.controllers, tag, clientPacket);
        // The clients move the ring themselves, by the same signals: they need to know only once where it stands. Not so while a
        // computer steers it.
        final ListTag stand = tag.getList("Stand", Tag.TAG_DOUBLE);
        if (clientPacket && stand.size() == 4) {
            this.sentHeight = Saved.number(stand, 0, MOST_DEGREES);
            this.sentStand.set(vector(stand, 1));
        }
        if (!clientPacket || !this.synced || wasSteered && !this.isSteered()) {
            this.stands = stand.size() == 4;
            if (this.stands) {
                this.height = Saved.number(stand, 0, MOST_DEGREES);
                this.tilt.set(vector(stand, 1));
                // for a rotor that asks before the first tick of the ring
                this.state = new SwashplateState(this.height, new Vector3d(this.tilt));
            }
            this.synced = clientPacket;
        }
        final ListTag held = tag.getList("HeldCyclic", Tag.TAG_DOUBLE);
        final Vector3d cyclic = held.size() == 3 ? vector(held, 0) : new Vector3d();
        if (clientPacket) {
            this.sentCyclic.set(cyclic);
            this.holdStatus = HoldStatus.values()[Math.floorMod(tag.getInt("HoldStatus"), HoldStatus.values().length)];
            this.tiltDegrees = tag.getFloat("Tilt");
        } else if (held.size() == 3) {
            // the pitch the craft was saved with
            this.holdSense = tag.getInt("HoldSense") < 0 ? -1 : 1;
            this.heldCyclic.set(cyclic);
            this.takeUpHold();
        }
    }

    private static Vector3d vector(final ListTag list, final int first) {
        return new Vector3d(Saved.number(list, first, MOST_DEGREES), Saved.number(list, first + 1, MOST_DEGREES),
                Saved.number(list, first + 2, MOST_DEGREES));
    }

    /**
     * The angle hold goes on from the cyclic pitch the ring gives.
     */
    private void takeUpHold() {
        final Vector3d turn = new Vector3d(this.heldCyclic).mul(this.holdSense * Math.PI / 180.0)
                .cross(new Vector3d(0.0, AbstractRingBlock.rotorSide(this.getBlockState()).getStepY(), 0.0));
        this.hold.restore(turn.x, turn.z);
    }

    @Override
    public void transform(final BlockEntity blockEntity, final StructureTransform transform) {
        this.turn(side -> transform.rotateFacing(transform.mirrorFacing(side)));
    }

    /**
     * The structure this ring is part of was turned or mirrored: a schematic, or a craft that landed facing another way and is put back
     * into the world. The front of the craft stays its front: the frequencies, the signals and the tilt go along with the side faces.
     *
     * @param to where every direction went. The state of the block has been turned already.
     */
    public void turn(final UnaryOperator<Direction> to) {
        if (this.level == null || Arrays.stream(Direction.values()).allMatch(side -> to.apply(side) == side)) {
            return;
        }
        final CompoundTag frequencies = new CompoundTag();
        this.links.values().forEach(link -> link.write(frequencies, this.level.registryAccess(), false));
        this.links.forEach((side, link) -> this.links.get(to.apply(side)).takeOver(link, frequencies, this.level.registryAccess()));

        // (as long as the redstone links are not back)
        final int[] before = this.signals.clone();
        final List<Direction> sides = this.sides();
        int i = 0;
        for (final Direction side : Direction.values()) {
            final int index = sides.indexOf(to.apply(side));
            if (index >= 0) {
                this.signals[index] = before[i++];
            }
        }
        final Map<String, ControllerLevels.Given> given = new LinkedHashMap<>();
        this.controllers.sources().forEach((source, value) -> given.put(source, new ControllerLevels.Given(
                to.apply(Direction.from3DDataValue(value.input())).get3DDataValue(), value.level(), value.redstone())));
        this.controllers.remember(given);

        turned(this.tilt, to);
        turned(this.heldCyclic, to);
        if (this.state != null) {
            this.state = new SwashplateState(this.height, new Vector3d(this.tilt));
        }
        if (this.isHoldingAngle()) {
            this.takeUpHold();
        }
        this.notifyUpdate();
    }

    private static void turned(final Vector3d vector, final UnaryOperator<Direction> to) {
        final Direction x = to.apply(Direction.EAST);
        final Direction y = to.apply(Direction.UP);
        final Direction z = to.apply(Direction.SOUTH);
        vector.set(
                vector.x * x.getStepX() + vector.y * y.getStepX() + vector.z * z.getStepX(),
                vector.x * x.getStepY() + vector.y * y.getStepY() + vector.z * z.getStepY(),
                vector.x * x.getStepZ() + vector.y * y.getStepZ() + vector.z * z.getStepZ());
    }

    public enum MixingMode implements INamedIconOptions {
        SERVOS(AllIcons.I_TOOL_MOVE_XZ, "servos", SwashplateState.Mixing.SERVOS),
        CYCLIC_ONLY(AllIcons.I_TOOL_ROTATE, "cyclic_only", SwashplateState.Mixing.CYCLIC_ONLY),
        COLLECTIVE_ONLY(AllIcons.I_TOOL_MOVE_Y, "collective_only", SwashplateState.Mixing.COLLECTIVE_ONLY),
        /**
         * The signals set the angle of the craft, the ring finds the cyclic pitch for it (see {@link AngleHold})
         */
        HOLD_ANGLE(AllIcons.I_TARGET, "hold_angle", SwashplateState.Mixing.CYCLIC_ONLY);

        private final AllIcons icon;
        private final String translationKey;
        final SwashplateState.Mixing mixing;

        MixingMode(final AllIcons icon, final String name, final SwashplateState.Mixing mixing) {
            this.icon = icon;
            this.translationKey = AeroSwashplate.MOD_ID + ".swashplate.mixing." + name;
            this.mixing = mixing;
        }

        @Override
        public AllIcons getIcon() {
            return this.icon;
        }

        @Override
        public String getTranslationKey() {
            return this.translationKey;
        }
    }

    /**
     * What keeps the angle hold from its work
     */
    public enum HoldStatus {
        HOLDING,
        /**
         * no assembled rotor turns on this ring
         */
        NO_ROTOR,
        /**
         * the ring stands in the world: there is no craft to tilt
         */
        NO_CRAFT,
        /**
         * the shaft lies on its side: its rotor does not carry the craft
         */
        SHAFT,
        /**
         * the rotors push too little (or sit at the height of the center of mass) to turn the craft
         */
        NO_THRUST
    }
}
