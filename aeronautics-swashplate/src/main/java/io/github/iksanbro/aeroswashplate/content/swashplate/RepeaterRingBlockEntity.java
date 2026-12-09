package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.rotor.SwivelPropellerBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollOptionBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollValueBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.RingFaceSlot;
import io.github.iksanbro.aeroswashplate.foundation.RingLinkBehaviour;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.List;
import java.util.Locale;

/**
 * Repeater ring: the swashplate of the second rotor of a coaxial pair. It sits under the upper rotor and repeats the
 * rings of the lower rotor (the first ring further down the same shaft, through the lower rotor mount, and through a
 * gearbox if one turns the upper rotor the other way instead of this ring's reverse). As in a real coaxial head
 * (Kamov), three rods parallel to the shaft tie its inner ring to the turning ring of the lower rotor: they turn with
 * the lower rotor and keep this ring parallel to the source, at the same height and tilt. Its outer ring turns with
 * its own rotor.
 * <p>
 * Differential pitch (yaw): its signals move this ring up and the source ring down by the same amount, so one rotor
 * gets more pitch and the other less; the thrust stays about the same and the torques of the two rotors no longer
 * cancel. The "plus" signal comes from any side face directly or from the frequency on the lower cap, the "minus"
 * signal from the frequency on the upper cap. Like the upper ring, it is moved by its shaft.
 * <p>
 * Reverse: the shaft beyond this ring turns the other way (no gearbox needed), and the rotor there gets mirrored
 * blades: it pushes the same way although it turns the other way. Its connectors go on its own leading edge, the
 * mirror image of the other rotor, like the pitch horns of a real coaxial head. A rotor built exactly like the other
 * one has its connectors on its trailing edge: then this ring moves opposite to its source instead, so that raising
 * the collective still raises the pitch of both rotors.
 * <p>
 * Heading hold: two rotors are never exactly alike (links, blades, the air they get), and the craft also feels
 * torques no rotor model sees (the drag of the air on the rotors as a whole, rotors of unequal weight, the bearings).
 * While the rotors turn opposite ways and no differential is asked for, the ring trims the differential itself, like
 * the heading hold gyro of a coaxial drone: it keeps the craft from turning about the shaft and brings it back to the
 * heading it had. How much torque a degree of trim makes is taken from the blade element model of both rotors, the
 * stiffness of the hold from the moment of inertia of the craft. While a differential is asked for, the trim is held
 * and the heading is taken anew when the signal ends.
 */
public class RepeaterRingBlockEntity extends RingBlockEntity {
    private static final BehaviourType<?> RANGE_TYPE = new BehaviourType<>("aeroswashplate_repeater_range");
    private static final BehaviourType<?> PLUS_TYPE = new BehaviourType<>("aeroswashplate_repeater_plus");
    private static final BehaviourType<?> MINUS_TYPE = new BehaviourType<>("aeroswashplate_repeater_minus");
    private static final BehaviourType<?> REVERSE_TYPE = new BehaviourType<>("aeroswashplate_repeater_reverse");
    /**
     * How far down the shaft the source ring may be [blocks]
     */
    public static final int SEARCH = 8;
    private static final double RATE_PER_RPM = 1.0 / 16.0;
    private static final double MAX_TRIM = 15.0;
    private static final double TICK = 0.05;
    /**
     * Heading hold, per unit of the moment of inertia of the craft about the shaft: torque asked for per rad/s of turn
     * [1/s], per rad off the heading [1/s^2], and how fast it learns a torque it can not see [1/s^3]. Together they
     * bring the craft back without overshoot within a few seconds.
     */
    private static final double HOLD_RATE = 4.0;
    private static final double HOLD_ANGLE = 4.0;
    private static final double HOLD_LEARN = 2.0;
    /**
     * Part of the torque error the trim corrects per tick, and the most it moves per tick [deg]
     */
    private static final double TRIM_GAIN = 0.25;
    private static final double MAX_TRIM_STEP = 1.0;
    /**
     * Farthest off the heading the hold still counts [rad]
     */
    private static final double MAX_HEADING = 0.6;
    /**
     * The heading is held once the craft turns slower than this [rad/s]
     */
    private static final double HOLD_FROM_RATE = 0.25;

    // assigned from addBehaviours (called by the super constructor): no field initializers!
    private KeyedScrollValueBehaviour range;
    private RingLinkBehaviour plus;
    private RingLinkBehaviour minus;
    private KeyedScrollOptionBehaviour<ReverseMode> reverse;
    private int[] wireless;
    private boolean reattachKinetics;

    private double differential;
    private double target;
    private double trim;
    private boolean balancing;
    // heading hold: how far the craft turned since the hold started [rad], and the torque learnt for what is not seen
    private double heading;
    private double learnt;
    // orientation of the craft a tick ago, to measure how fast it turns (the velocity the physics reports for a body
    // held by a bearing is too low)
    private final Quaterniond lastOrientation = new Quaterniond();
    private boolean hasLastOrientation;
    private double sentDifferential = Double.NaN;
    private boolean sentBalancing;
    private double sentHeading;

    public RepeaterRingBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        this.wireless = new int[2];

        this.range = new KeyedScrollValueBehaviour(
                Component.translatable(AeroSwashplate.MOD_ID + ".repeater.range"), this,
                new RingFaceSlot(14.5, 8, 0.24f, null), RANGE_TYPE, "DifferentialRange");
        this.range.between(-45, 45);
        this.range.value = 5;
        this.range.withFormatter(v -> v + "°");
        behaviours.add(this.range);

        this.plus = new RingLinkBehaviour(this, PLUS_TYPE, "LinkPlus",
                new RingFaceSlot(1.5, 3.5, 0.24f, null), new RingFaceSlot(1.5, 12.5, 0.24f, null), s -> this.setWireless(0, s))
                .titled(Component.translatable(AeroSwashplate.MOD_ID + ".frequency.plus"));
        behaviours.add(this.plus);
        this.minus = new RingLinkBehaviour(this, MINUS_TYPE, "LinkMinus",
                new RingFaceSlot(14.5, 3.5, 0.24f, null), new RingFaceSlot(14.5, 12.5, 0.24f, null), s -> this.setWireless(1, s))
                .titled(Component.translatable(AeroSwashplate.MOD_ID + ".frequency.minus"));
        behaviours.add(this.minus);

        this.reverse = new KeyedScrollOptionBehaviour<>(ReverseMode.class,
                Component.translatable(AeroSwashplate.MOD_ID + ".repeater.reverse"), this,
                new RingFaceSlot(1.5, 8, 0.24f, null), REVERSE_TYPE, "Reverse");
        this.reverse.withCallback(v -> this.onReverseChanged());
        behaviours.add(this.reverse);
    }

    /**
     * @return whether the shaft beyond this ring turns the other way and its rotor is mirrored
     */
    public boolean isReversing() {
        return this.reverse.get() == ReverseMode.ON;
    }

    public void setReversing(final boolean reversing) {
        this.reverse.setValue((reversing ? ReverseMode.ON : ReverseMode.OFF).ordinal());
    }

    private void onReverseChanged() {
        // like a gearshift: the network is taken apart and put together again with the new direction
        if (this.level != null && !this.level.isClientSide && !this.isVirtual()) {
            this.detachKinetics();
            this.reattachKinetics = true;
        }
        this.setChanged();
        this.sendData();
    }

    @Override
    public float getRotationSpeedModifier(final Direction face) {
        if (this.isReversing() && this.hasSource() && face != this.getSourceFacing()) {
            return -1.0f;
        }
        return 1.0f;
    }

    private void setWireless(final int which, final int strength) {
        if (this.wireless[which] != strength) {
            this.wireless[which] = strength;
            this.sendData();
        }
    }

    @Override
    public List<RingLinkBehaviour> frequencyInputs() {
        return List.of(this.plus, this.minus);
    }

    public RingLinkBehaviour getPlus() {
        return this.plus;
    }

    public RingLinkBehaviour getMinus() {
        return this.minus;
    }

    @Override
    public void tick() {
        super.tick();
        final Level level = this.getLevel();
        if (level == null) {
            return;
        }
        if (this.reattachKinetics && !level.isClientSide) {
            this.reattachKinetics = false;
            this.attachKinetics();
        }
        if (!level.isClientSide || this.isVirtual()) {
            final double command = (this.getPlusSignal() - this.getMinusSignal()) / 15.0 * this.range.getValue();
            if (!level.isClientSide) {
                this.updateTrim(command);
            }
            this.target = command + this.trim;
            final double rate = Math.abs(this.getSpeed()) * RATE_PER_RPM;
            if (rate > 0.0) {
                this.differential += Math.max(-rate, Math.min(rate, this.target - this.differential));
            }
            if (!level.isClientSide && (Double.isNaN(this.sentDifferential) || Math.abs(this.differential - this.sentDifferential) > 1.0e-3
                    || this.balancing != this.sentBalancing || Math.abs(this.heading - this.sentHeading) > 0.005)) {
                this.sentDifferential = this.differential;
                this.sentBalancing = this.balancing;
                this.sentHeading = this.heading;
                this.setChanged();
                this.sendData();
            }
        }
        // the other rotor gets the other half of the differential
        final RingBlockEntity source = this.findSource();
        if (source != null) {
            source.setFollowerOffset(-this.differential / 2.0);
        }
    }

    /**
     * Trims the differential so that the craft keeps its heading, see the class description.
     */
    private void updateTrim(final double command) {
        final SwivelPropellerBearingBlockEntity own = this.findBearing();
        final RingBlockEntity source = this.findSource();
        final SwivelPropellerBearingBlockEntity other = source != null ? source.findBearing() : null;
        // measured every tick, so that it always covers one tick
        final Vector3d axis = this.positiveAxisInWorld();
        final double rate = this.measureYawRate(axis);
        this.balancing = false;
        if (own == null || other == null || own == other || !own.isAssembled() || !other.isAssembled()) {
            this.heading = 0.0;
            this.learnt = 0.0;
            return;
        }
        // which way each rotor turns about the positive axis of this ring
        final double ownRpm = own.getRotorRpm() * this.axisSign(own);
        final double otherRpm = other.getRotorRpm() * this.axisSign(other);
        if (Math.abs(ownRpm) < 1.0 || Math.abs(otherRpm) < 1.0 || Math.signum(ownRpm) == Math.signum(otherRpm)) {
            // turning the same way, the torques can not cancel
            this.trim *= 0.95;
            this.heading = 0.0;
            this.learnt = 0.0;
            return;
        }
        // drag torques about the positive axis of this ring
        final double ownTorque = own.getAxialTorque() * this.axisSign(own);
        final double otherTorque = other.getAxialTorque() * this.axisSign(other);
        final double total = Math.abs(ownTorque) + Math.abs(otherTorque);
        if (total < 1.0) {
            return;
        }
        this.balancing = true;
        if (command != 0.0) {
            // the pilot turns the craft: the trim is held, the heading is the one the craft has when the signal ends
            this.heading = 0.0;
            return;
        }
        // torque per degree of trim: half a degree more pitch on this rotor, half a degree less on the other one
        final double slope = 0.5 * Math.toRadians(1.0)
                * (own.getAxialTorqueSlope() * this.axisSign(own) - other.getAxialTorqueSlope() * this.axisSign(other));
        if (Math.abs(slope) < 1.0e-4 * total) {
            return;
        }
        final Vector3d center = this.centerInWorld();
        final SubLevel body = Sable.HELPER.getContaining(this);
        final double inertia = SwivelPropellerBearingBlockEntity.inertiaAbout(body, center, axis)
                + own.rotorInertiaAbout(center, axis) + other.rotorInertiaAbout(center, axis);
        // a craft that turns fast is first slowed down; the heading it holds is the one it has when it is slow
        final boolean holding = Math.abs(rate) < HOLD_FROM_RATE;
        this.heading = holding ? Math.max(-MAX_HEADING, Math.min(MAX_HEADING, this.heading + rate * TICK)) : 0.0;

        // the torque that brings the craft back to its heading, plus what it learnt about torques it does not see
        double wanted = -inertia * (HOLD_RATE * rate + HOLD_ANGLE * this.heading) + this.learnt;
        wanted = Math.max(-0.6 * total, Math.min(0.6 * total, wanted));
        final double step = Math.max(-MAX_TRIM_STEP, Math.min(MAX_TRIM_STEP,
                TRIM_GAIN * (wanted - (ownTorque + otherTorque)) / slope));
        final double next = Math.max(-MAX_TRIM, Math.min(MAX_TRIM, this.trim + step));
        if (holding && Math.abs(next) < MAX_TRIM) {
            this.learnt -= inertia * HOLD_LEARN * this.heading * TICK;
            this.learnt = Math.max(-0.5 * total, Math.min(0.5 * total, this.learnt));
        }
        this.trim = next;
    }

    private Vector3d positiveAxisInWorld() {
        final Direction positive = Direction.fromAxisAndDirection(this.getAxis(), Direction.AxisDirection.POSITIVE);
        final Vector3d axis = new Vector3d(positive.getStepX(), positive.getStepY(), positive.getStepZ());
        final SubLevel body = Sable.HELPER.getContaining(this);
        if (body != null) {
            body.logicalPose().transformNormal(axis);
            axis.normalize();
        }
        return axis;
    }

    private Vector3d centerInWorld() {
        final Vector3d center = new Vector3d(this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.5, this.worldPosition.getZ() + 0.5);
        final SubLevel body = Sable.HELPER.getContaining(this);
        if (body != null) {
            body.logicalPose().transformPosition(center);
        }
        return center;
    }

    /**
     * @return +1 if the bearing faces the positive axis of this ring, -1 if the negative one
     */
    private int axisSign(final SwivelPropellerBearingBlockEntity bearing) {
        final BlockState state = bearing.getBlockState();
        if (!state.hasProperty(SwivelBearingBlock.FACING)) {
            return 1;
        }
        return state.getValue(SwivelBearingBlock.FACING).getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : -1;
    }

    /**
     * @return how fast the block this ring is on turned about a world axis during the last tick [rad/s], from its pose
     */
    private double measureYawRate(final Vector3d axis) {
        final SubLevel body = Sable.HELPER.getContaining(this);
        if (body == null) {
            this.hasLastOrientation = false;
            return 0.0;
        }
        final Quaterniondc now = body.logicalPose().orientation();
        double rate = 0.0;
        if (this.hasLastOrientation) {
            // the turn of the last tick, then its part about the axis (swing-twist)
            final Quaterniond turn = new Quaterniond(now).mul(new Quaterniond(this.lastOrientation).conjugate());
            if (turn.w < 0.0) {
                turn.set(-turn.x, -turn.y, -turn.z, -turn.w);
            }
            final double along = turn.x * axis.x + turn.y * axis.y + turn.z * axis.z;
            rate = 2.0 * Math.atan2(along, turn.w) / TICK;
        }
        this.lastOrientation.set(now);
        this.hasLastOrientation = true;
        return rate;
    }

    /**
     * @return how far the craft is off the heading it holds [deg]
     */
    public double getHeadingErrorDegrees() {
        return Math.toDegrees(this.heading);
    }

    /**
     * @return the differential the ring added itself to balance the torques [deg]
     */
    public double getTrimDegrees() {
        return this.trim;
    }

    /**
     * @return whether the rotors turn opposite ways and the ring balances their torques
     */
    public boolean isBalancing() {
        return this.balancing;
    }

    public int getPlusSignal() {
        final Level level = this.getLevel();
        int signal = this.wireless[0];
        if (level != null) {
            for (final Direction side : this.sides()) {
                signal = Math.max(signal, level.getSignal(this.worldPosition.relative(side), side));
            }
        }
        return signal;
    }

    public int getMinusSignal() {
        return this.wireless[1];
    }

    /**
     * @return pitch difference between the two rotors [deg]: this rotor gets half of it more, the other half less
     */
    public double getDifferentialDegrees() {
        return this.differential;
    }

    public double getTargetDegrees() {
        return this.target;
    }

    /**
     * @return the ring this one repeats: the first ring further along the shaft, away from this ring's rotor
     */
    public @Nullable RingBlockEntity findSource() {
        final Level level = this.getLevel();
        if (level == null) {
            return null;
        }
        final Direction away = this.towardsRotor().getOpposite();
        for (int distance = 1; distance <= SEARCH; distance++) {
            final BlockEntity blockEntity = level.getBlockEntity(this.worldPosition.relative(away, distance));
            if (blockEntity instanceof final RingBlockEntity ring && ring.getAxis() == this.getAxis()) {
                return ring;
            }
        }
        return null;
    }

    @Override
    public double baseLift(final Vector3dc directionInBlockFrame) {
        final RingBlockEntity source = this.findSource();
        final double copied = source != null ? source.baseLift(directionInBlockFrame) : 0.0;
        // the tie rods keep this ring parallel to its source; the differential moves the two apart
        final double lift = copied + RING_ARM * Math.toRadians(this.differential / 2.0);
        return this.isMirrored() ? -lift : lift;
    }

    /**
     * @return whether the blades of this ring's rotor are linked on their trailing edge (built like those of the other
     * rotor although this one turns the other way): this ring then moves opposite to its source
     */
    public boolean isMirrored() {
        if (!(this.findBearing() instanceof final RotorMountBlockEntity mount) || mount.getHub() == null) {
            return false;
        }
        int edges = 0;
        for (final BladeHinge hinge : mount.getHub().getHinges()) {
            if (hinge.isDriven()) {
                edges += hinge.edge();
            }
        }
        return edges < 0;
    }

    /**
     * Two rings one on the other: the links end on the upper one (it turns with this ring's rotor)
     */
    @Override
    public double restOffset() {
        return 1.75 / 16.0;
    }

    @Override
    public SwashplateState basePitchState() {
        final RingBlockEntity source = this.findSource();
        return (source != null ? source.basePitchState() : SwashplateState.NEUTRAL).plusCollective(this.differential / 2.0);
    }

    @Override
    public double phaseDegrees() {
        final RingBlockEntity source = this.findSource();
        return source != null ? source.phaseDegrees() : 0.0;
    }

    @Override
    public boolean addToGoggleTooltip(final List<Component> tooltip, final boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        tooltip.add(Component.literal("    ").append(Component.translatable(AeroSwashplate.MOD_ID + ".repeater.title")
                .withStyle(ChatFormatting.WHITE)));
        final RingBlockEntity source = this.findSource();
        tooltip.add(Component.literal("     ").append(source != null
                ? Component.translatable(AeroSwashplate.MOD_ID + ".repeater.source", source.getBlockState().getBlock().getName())
                .withStyle(ChatFormatting.GRAY)
                : Component.translatable(AeroSwashplate.MOD_ID + ".repeater.no_source", SEARCH).withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID
                + (this.isReversing() ? ".repeater.reversing" : ".repeater.not_reversing")).withStyle(ChatFormatting.GRAY)));
        if (this.isMirrored()) {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".repeater.mirrored")
                    .withStyle(ChatFormatting.GRAY)));
        }
        // which way each rotor turns, to see the reverse at work
        final SwivelPropellerBearingBlockEntity own = this.findBearing();
        final SwivelPropellerBearingBlockEntity other = source != null ? source.findBearing() : null;
        if (own != null && other != null && own.isAssembled() && other.isAssembled()) {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".repeater.rotors",
                    String.format(Locale.ROOT, "%+.0f", other.getRotorRpm()), String.format(Locale.ROOT, "%+.0f", own.getRotorRpm()))
                    .withStyle(ChatFormatting.GRAY)));
        }
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".repeater.differential",
                format(this.differential), format(this.target)).withStyle(ChatFormatting.GRAY)));
        tooltip.add(Component.literal("     ").append(this.balancing
                ? Component.translatable(AeroSwashplate.MOD_ID + ".repeater.balancing", format(this.trim),
                format(Math.toDegrees(this.heading))).withStyle(ChatFormatting.GRAY)
                : Component.translatable(AeroSwashplate.MOD_ID + ".repeater.not_balancing").withStyle(ChatFormatting.DARK_GRAY)));
        if (this.getSpeed() == 0.0f) {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".upper_ring.needs_rotation")
                    .withStyle(ChatFormatting.GOLD)));
        }
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".ring.links", this.countLinks())
                .withStyle(ChatFormatting.GRAY)));
        return true;
    }

    private static String format(final double degrees) {
        return String.format(Locale.ROOT, "%.1f°", degrees);
    }

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putDouble("Differential", this.differential);
        tag.putDouble("Trim", this.trim);
        if (clientPacket) {
            tag.putBoolean("Balancing", this.balancing);
            tag.putDouble("Heading", this.heading);
            tag.putDouble("Target", this.target);
            tag.putIntArray("Wireless", this.wireless);
        }
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        this.differential = tag.getDouble("Differential");
        this.trim = tag.getDouble("Trim");
        if (clientPacket) {
            this.balancing = tag.getBoolean("Balancing");
            this.heading = tag.getDouble("Heading");
            this.target = tag.getDouble("Target");
            final int[] read = tag.getIntArray("Wireless");
            System.arraycopy(read, 0, this.wireless, 0, Math.min(read.length, this.wireless.length));
        }
    }
}
