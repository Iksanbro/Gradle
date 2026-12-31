package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.Figures;
import io.github.iksanbro.aeroswashplate.foundation.Found;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollOptionBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollValueBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.RingFaceSlot;
import io.github.iksanbro.aeroswashplate.foundation.Saved;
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

import java.util.List;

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
 * cancel. The signal on its "+" face turns the craft one way, the one on the "−" face opposite the other way; with both,
 * the difference counts (see {@link InputRingBlockEntity}). With reverse thrust the blades have negative pitch, and the ring
 * goes the other way for the same signal: so each input always turns the craft the same way, whichever way the
 * rotors push. Like the upper ring, it is moved by its shaft.
 * <p>
 * Reverse: the shaft beyond this ring turns the other way (no gearbox needed), and the rotor there gets mirrored
 * blades: it pushes the same way although it turns the other way. Its connectors go on its own leading edge, the
 * mirror image of the other rotor, like the pitch horns of a real coaxial head. A rotor built exactly like the other
 * one has its connectors on its trailing edge: then this ring moves opposite to its source instead, so that raising
 * the collective still raises the pitch of both rotors.
 * <p>
 * Torque: the two rotors turn opposite ways, and the drag of the air on each of them is passed on to the craft by its
 * bearing, through Sable's physics. Two rotors with the same pitch at the same speed push back on the craft with
 * equal and opposite torques, which cancel, as in a real coaxial helicopter; nothing evens them out but the physics.
 * The pilot turns the craft with the differential.
 */
public class RepeaterRingBlockEntity extends InputRingBlockEntity {
    private static final BehaviourType<?> RANGE_TYPE = new BehaviourType<>("aeroswashplate_repeater_range");
    private static final BehaviourType<?> PLUS_TYPE = new BehaviourType<>("aeroswashplate_repeater_plus");
    private static final BehaviourType<?> MINUS_TYPE = new BehaviourType<>("aeroswashplate_repeater_minus");
    private static final BehaviourType<?> REVERSE_TYPE = new BehaviourType<>("aeroswashplate_repeater_reverse");
    /**
     * How far down the shaft the source ring may be [blocks]
     */
    public static final int SEARCH = 8;
    /**
     * Negative pitch from which on the differential works the other way round [deg]; in between it changes over evenly
     */
    private static final double REVERSED_PITCH = 1.0;
    // assigned from addBehaviours (called by the super constructor): no field initializers!
    private KeyedScrollValueBehaviour range;
    private KeyedScrollOptionBehaviour<ReverseMode> reverse;
    private boolean reattachKinetics;

    private final RingStroke differential = new RingStroke();
    private final Drawn drawnDifferential = new Drawn();
    private final Found<RingBlockEntity> source = new Found<>();

    public RepeaterRingBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);

        this.range = new KeyedScrollValueBehaviour(
                Component.translatable(AeroSwashplate.MOD_ID + ".repeater.range"), this,
                new RingFaceSlot(14.5, 8, 0.24f, null), RANGE_TYPE, "DifferentialRange");
        this.range.between(-45, 45);
        this.range.value = 5;
        this.range.withFormatter(v -> v + "°");
        behaviours.add(this.range);

        // on the "+" face the frequency is on the lower cap and the marks on the upper one, on the "−" face the other way round
        this.addInputs(behaviours,
                PLUS_TYPE, "LinkPlus", new Slots(1.5, 3.5, 12.5, 0.24f, ".frequency.plus"),
                MINUS_TYPE, "LinkMinus", new Slots(14.5, 3.5, 12.5, 0.24f, ".frequency.minus"));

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

    /**
     * @return pitch difference at a full signal [deg]
     */
    public int getRange() {
        return this.range.getValue();
    }

    public void setRange(final int degrees) {
        this.range.setValue(degrees);
    }

    @Override
    public @Nullable RingBlockEntity headRing() {
        final RingBlockEntity source = this.findSource();
        return source != null ? source.headRing() : null;
    }

    @Override
    public @Nullable UpperRingBlockEntity thrustRing() {
        final RingBlockEntity source = this.findSource();
        return source != null ? source.thrustRing() : null;
    }

    /**
     * A flight computer sets the pitch difference of the two rotors, in every physics step.
     *
     * @param degrees how much more pitch this rotor gets than the other
     */
    public void steer(final double degrees, final double timeStep) {
        this.differential.aim(degrees);
        this.differential.set(steered(this.differential.now(), degrees, this.shaftTravel(), timeStep));
        this.markSteered();
        final RingBlockEntity source = this.findSource();
        if (source != null) {
            source.setFollowerOffset(-this.differential.now() / 2.0);
        }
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
        final RingBlockEntity source = this.findSource();
        final double fastest = this.shaftTravel();
        final RingStroke.Rule rule = (now, target) -> RingTravel.softly(now, target, fastest);
        if (level.isClientSide && !this.isVirtual()) {
            this.differential.follow(rule);
        } else {
            final boolean isSteered = this.isSteered();
            if (!isSteered) {
                this.differential.aim(this.balance() * this.range.getValue() * sense(source));
            }
            final double before = this.differential.now();
            if (this.differential.tick(!isSteered && !this.isSettling(), level.getGameTime(), rule)) {
                this.sendData();
            }
            if (this.differential.now() != before || isSteered) {
                this.moved();
            }
        }
        this.drawnDifferential.tick(this.differential.now());
        // the other rotor gets the other half of the differential
        if (source != null) {
            source.setFollowerOffset(-this.differential.now() / 2.0);
        }
    }

    /**
     * What turns the craft is that one rotor works harder than the other: its blades have more pitch, up or down.
     *
     * @return 1 if this ring has to go up to give its rotor more pitch, -1 with reverse thrust, where it has to go down
     */
    private static double sense(@Nullable final RingBlockEntity source) {
        final double pitch = source != null ? source.basePitchState().collectiveDeg() : 0.0;
        return 1.0 - 2.0 * Math.max(0.0, Math.min(1.0, -pitch / REVERSED_PITCH));
    }

    /**
     * The rotor of this ring gets more pitch from a "+" signal: the air on it turns the craft against its own direction.
     *
     * @return which way a "+" turns the craft, seen from above: 1 to the left, -1 to the right, 0 if it does not (the rotors
     * stand, both turn the same way, or their shaft is not upright)
     */
    public int getPlusTurn() {
        final RingBlockEntity source = this.findSource();
        final RotorBlockEntity own = this.findBearing();
        final RotorBlockEntity other = source != null ? source.findBearing() : null;
        if (own == null || other == null || this.getAxis() != Direction.Axis.Y || this.range.getValue() == 0) {
            return 0;
        }
        final int ownSpin = spin(own);
        return ownSpin != 0 && spin(other) == -ownSpin ? -ownSpin * Integer.signum(this.range.getValue()) : 0;
    }

    /**
     * @return 1 if the rotor turns counter-clockwise seen from above (or from the positive end of its shaft), -1 if clockwise
     */
    private static int spin(final RotorBlockEntity bearing) {
        if (!bearing.isAssembled() || Math.abs(bearing.getRotorRpm()) < 1.0f) {
            return 0;
        }
        return (int) Math.signum(bearing.getRotorRpm()) * bearing.getBlockState().getValue(SwivelBearingBlock.FACING).getAxisDirection().getStep();
    }

    /**
     * @return pitch difference between the two rotors [deg]: this rotor gets half of it more, the other half less
     */
    public double getDifferentialDegrees() {
        return this.differential.now();
    }

    public double getTargetDegrees() {
        return this.differential.target();
    }

    /**
     * @return the ring this one repeats: the first ring further along the shaft, away from this ring's rotor
     */
    public @Nullable RingBlockEntity findSource() {
        final Level level = this.getLevel();
        if (level == null) {
            return null;
        }
        final RingBlockEntity known = this.source.get(level);
        if (known != null) {
            return known;
        }
        final Direction away = this.towardsRotor().getOpposite();
        for (int distance = 1; distance <= SEARCH; distance++) {
            final BlockEntity blockEntity = level.getBlockEntity(this.worldPosition.relative(away, distance));
            if (blockEntity instanceof final RingBlockEntity ring && ring.getAxis() == this.getAxis()) {
                // two repeater rings between two rotors, back to back: each would repeat the other
                return ring instanceof RepeaterRingBlockEntity && ring.towardsRotor() == away ? null : this.remember(this.source, ring);
            }
        }
        return null;
    }

    @Override
    public @Nullable SwashplateBlockEntity tiltRing() {
        final RingBlockEntity source = this.findSource();
        return source != null ? source.tiltRing() : null;
    }

    @Override
    public RingPlane basePlane(final float partialTicks) {
        final RingBlockEntity source = this.findSource();
        final RingPlane copied = source != null ? source.basePlane(partialTicks) : RingPlane.LEVEL;
        // the tie rods keep this ring parallel to its source; the differential moves the two apart
        final RingPlane plane = copied.raised(this.drawnDifferential.at(this.differential.now(), partialTicks) / 2.0);
        return this.isMirrored() ? plane.mirrored() : plane;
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
        return (source != null ? source.basePitchState() : SwashplateState.NEUTRAL).plusCollective(this.differential.now() / 2.0);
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
        final RotorBlockEntity own = this.findBearing();
        final RotorBlockEntity other = source != null ? source.findBearing() : null;
        if (own != null && other != null && own.isAssembled() && other.isAssembled()) {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".repeater.rotors",
                    Figures.signed(other.getRotorRpm()), Figures.signed(own.getRotorRpm()))
                    .withStyle(ChatFormatting.GRAY)));
        }
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".repeater.differential",
                Figures.degrees(this.differential.now()), Figures.degrees(this.differential.target())).withStyle(ChatFormatting.GRAY)));
        this.addInputsToTooltip(tooltip);
        this.addComputerToTooltip(tooltip);
        final int plusTurn = this.getPlusTurn();
        if (plusTurn != 0) {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".repeater.turns."
                    + (plusTurn > 0 ? "left" : "right")).withStyle(ChatFormatting.GRAY)));
        }
        if (this.getSpeed() == 0.0f) {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".upper_ring.needs_rotation")
                    .withStyle(ChatFormatting.GOLD)));
        }
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".ring.links", this.countLinks())
                .withStyle(ChatFormatting.GRAY)));
        return true;
    }

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putDouble("Differential", this.differential.now());
        if (clientPacket) {
            tag.putDouble("Target", this.differential.target());
            tag.putBoolean("Free", this.differential.free());
        }
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        // (a differential saved by older versions included the trim of their yaw balance: it goes back to what the
        // signals ask for as soon as the shaft turns)
        final double read = Saved.number(tag, "Differential", MOST_DEGREES);
        if (clientPacket) {
            this.differential.told(read, Saved.number(tag, "Target", MOST_DEGREES), tag.getBoolean("Free"));
        } else {
            this.differential.set(read);
        }
    }
}
