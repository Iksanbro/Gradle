package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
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
 * Yaw balance: two rotors are never exactly alike (links, blades, how they were spun up), and what is left of their
 * torques slowly turns the craft. While the rotors turn opposite ways and no differential is asked for, the ring
 * trims the differential itself, like the gyro of a coaxial drone: the torques of the two rotors cancel and a body
 * that still turns about the shaft is slowed down. While a differential is asked for, the trim is held.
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
    /**
     * How fast the trim follows the torque left over, as a part of the torque of both rotors [deg per tick]
     */
    private static final double TRIM_GAIN = 4.0;
    /**
     * How hard the trim slows a body that turns about the shaft: the torque it asks for, as a part of the torque of
     * both rotors, per rad/s
     */
    private static final double YAW_DAMPING = 0.8;
    private static final double MAX_TRIM = 10.0;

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
    private double sentDifferential = Double.NaN;
    private boolean sentBalancing;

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
                    || this.balancing != this.sentBalancing)) {
                this.sentDifferential = this.differential;
                this.sentBalancing = this.balancing;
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
     * Trims the differential so that the torques of the two rotors cancel and the body does not turn, see the class
     * description.
     */
    private void updateTrim(final double command) {
        final SwivelPropellerBearingBlockEntity own = this.findBearing();
        final RingBlockEntity source = this.findSource();
        final SwivelPropellerBearingBlockEntity other = source != null ? source.findBearing() : null;
        this.balancing = false;
        if (own == null || other == null || own == other || !own.isAssembled() || !other.isAssembled()) {
            return;
        }
        // drag torques about the positive axis of this ring
        final double ownTorque = own.getAxialTorque() * this.axisSign(own);
        final double otherTorque = other.getAxialTorque() * this.axisSign(other);
        final double total = Math.abs(ownTorque) + Math.abs(otherTorque);
        if (total < 1.0 || Math.signum(ownTorque) == Math.signum(otherTorque)) {
            // turning the same way, the torques can not cancel
            this.trim *= 0.95;
            return;
        }
        this.balancing = true;
        if (command != 0.0) {
            return;
        }
        // what is left over, plus what it takes to slow a turning body down; more pitch on this rotor adds its torque
        final double error = (ownTorque + otherTorque) / total + YAW_DAMPING * this.bodyYawRate();
        this.trim -= TRIM_GAIN * error * Math.signum(ownTorque);
        this.trim = Math.max(-MAX_TRIM, Math.min(MAX_TRIM, this.trim));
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
     * @return how fast the block this ring is on turns about the positive axis of the ring [rad/s]
     */
    private double bodyYawRate() {
        if (!(Sable.HELPER.getContaining(this) instanceof final ServerSubLevel body)) {
            return 0.0;
        }
        final RigidBodyHandle handle = RigidBodyHandle.of(body);
        if (handle == null) {
            return 0.0;
        }
        final Direction positive = Direction.fromAxisAndDirection(this.getAxis(), Direction.AxisDirection.POSITIVE);
        final Vector3d axis = body.logicalPose().transformNormal(new Vector3d(positive.getStepX(), positive.getStepY(), positive.getStepZ()));
        return handle.getAngularVelocity(new Vector3d()).dot(axis);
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
                ? Component.translatable(AeroSwashplate.MOD_ID + ".repeater.balancing", format(this.trim)).withStyle(ChatFormatting.GRAY)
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
            this.target = tag.getDouble("Target");
            final int[] read = tag.getIntArray("Wireless");
            System.arraycopy(read, 0, this.wireless, 0, Math.min(read.length, this.wireless.length));
        }
    }
}
