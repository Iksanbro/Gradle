package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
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
import org.joml.Vector3dc;

import java.util.List;
import java.util.Locale;

/**
 * Repeater ring: the swashplate of the second rotor of a coaxial pair. It sits under the upper rotor and repeats the
 * rings of the lower rotor (the first ring further down the same shaft, through the lower rotor mount and the gearbox
 * that turns the upper rotor the other way), like the rods that carry the tilt and height of the lower swashplate up
 * to the upper one in a real coaxial head.
 * <p>
 * Differential pitch (yaw): its signals move this ring up and the source ring down by the same amount, so one rotor
 * gets more pitch and the other less; the thrust stays about the same and the torques of the two rotors no longer
 * cancel. The "plus" signal comes from any side face directly or from the frequency on the lower cap, the "minus"
 * signal from the frequency on the upper cap. Like the upper ring, it is moved by its shaft.
 */
public class RepeaterRingBlockEntity extends RingBlockEntity {
    private static final BehaviourType<?> RANGE_TYPE = new BehaviourType<>("aeroswashplate_repeater_range");
    private static final BehaviourType<?> PLUS_TYPE = new BehaviourType<>("aeroswashplate_repeater_plus");
    private static final BehaviourType<?> MINUS_TYPE = new BehaviourType<>("aeroswashplate_repeater_minus");
    /**
     * How far down the shaft the source ring may be [blocks]
     */
    public static final int SEARCH = 8;
    private static final double RATE_PER_RPM = 1.0 / 16.0;

    // assigned from addBehaviours (called by the super constructor): no field initializers!
    private KeyedScrollValueBehaviour range;
    private RingLinkBehaviour plus;
    private RingLinkBehaviour minus;
    private int[] wireless;

    private double differential;
    private double target;
    private double sentDifferential = Double.NaN;

    public RepeaterRingBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        this.wireless = new int[2];

        this.range = new KeyedScrollValueBehaviour(
                Component.translatable(AeroSwashplate.MOD_ID + ".repeater.range"), this,
                new RingFaceSlot(14, 8, 0.3f, null), RANGE_TYPE, "DifferentialRange");
        this.range.between(-45, 45);
        this.range.value = 5;
        this.range.withFormatter(v -> v + "°");
        behaviours.add(this.range);

        this.plus = new RingLinkBehaviour(this, PLUS_TYPE, "LinkPlus",
                new RingFaceSlot(2, 3.5, 0.3f, null), new RingFaceSlot(2, 12.5, 0.3f, null), s -> this.setWireless(0, s))
                .titled(Component.translatable(AeroSwashplate.MOD_ID + ".frequency.plus"));
        behaviours.add(this.plus);
        this.minus = new RingLinkBehaviour(this, MINUS_TYPE, "LinkMinus",
                new RingFaceSlot(14, 3.5, 0.3f, null), new RingFaceSlot(14, 12.5, 0.3f, null), s -> this.setWireless(1, s))
                .titled(Component.translatable(AeroSwashplate.MOD_ID + ".frequency.minus"));
        behaviours.add(this.minus);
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
        if (!level.isClientSide || this.isVirtual()) {
            this.target = (this.getPlusSignal() - this.getMinusSignal()) / 15.0 * this.range.getValue();
            final double rate = Math.abs(this.getSpeed()) * RATE_PER_RPM;
            if (rate > 0.0) {
                this.differential += Math.max(-rate, Math.min(rate, this.target - this.differential));
            }
            if (!level.isClientSide && (Double.isNaN(this.sentDifferential) || Math.abs(this.differential - this.sentDifferential) > 1.0e-3)) {
                this.sentDifferential = this.differential;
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
        return copied + RING_ARM * Math.toRadians(this.differential / 2.0);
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
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".repeater.differential",
                format(this.differential), format(this.target)).withStyle(ChatFormatting.GRAY)));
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
        if (clientPacket) {
            tag.putDouble("Target", this.target);
            tag.putIntArray("Wireless", this.wireless);
        }
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        this.differential = tag.getDouble("Differential");
        if (clientPacket) {
            this.target = tag.getDouble("Target");
            final int[] read = tag.getIntArray("Wireless");
            System.arraycopy(read, 0, this.wireless, 0, Math.min(read.length, this.wireless.length));
        }
    }
}
