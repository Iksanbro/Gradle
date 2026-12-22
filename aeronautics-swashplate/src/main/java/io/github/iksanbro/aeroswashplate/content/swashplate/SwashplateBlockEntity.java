package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.gui.AllIcons;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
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
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The lower ring of the swashplate. Reads redstone on the four faces around its axis and turns it into a
 * {@link SwashplateState} (collective + cyclic blade pitch). The rotor bearing in front of it reads that state.
 * <p>
 * Every side face takes its signal directly, and also through a frequency of its own (two items, like Create's
 * redstone link): the stronger of the two counts.
 * <p>
 * The ring around the middle of the block tilts with the signals (a powered side moves away from the rotor, so the
 * ring leans towards that side, and the thrust and the craft with it; equal signals move the whole ring towards the
 * rotor: collective pitch). Without an {@link UpperRingBlockEntity upper ring}
 * on it, its own upper half turns with the rotor and pitch links attach to it.
 */
public class SwashplateBlockEntity extends RingBlockEntity {
    private static final BehaviourType<?> MIXING_TYPE = new BehaviourType<>("aeroswashplate_mixing");
    private static final BehaviourType<?> RANGE_TYPE = new BehaviourType<>("aeroswashplate_pitch_range");
    private static final BehaviourType<?> PHASE_TYPE = new BehaviourType<>("aeroswashplate_phase");
    private static final Map<Direction, BehaviourType<?>> LINK_TYPES = new EnumMap<>(Direction.class);

    static {
        for (final Direction direction : Direction.values()) {
            LINK_TYPES.put(direction, new BehaviourType<>("aeroswashplate_side_link_" + direction.getName()));
        }
    }

    // assigned from addBehaviours (called by the super constructor): no field initializers!
    private KeyedScrollOptionBehaviour<MixingMode> mixing;
    private KeyedScrollValueBehaviour pitchRange;
    private KeyedScrollValueBehaviour phase;
    private Map<Direction, RingLinkBehaviour> links;
    private int[] wireless;

    private SwashplateState state;
    private final int[] signals = new int[4];
    private final Vector3dc[] directions = new Vector3dc[4];

    public SwashplateBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);

        // on the casing (the end away from the rotor): frequencies in the row at the end, settings in the row above them
        this.pitchRange = new KeyedScrollValueBehaviour(
                Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.pitch_range"), this,
                new RingFaceSlot(4.4, 3.5, 0.26f, null), RANGE_TYPE, "PitchRange");
        // negative: the ring and the pitch go the other way
        this.pitchRange.between(-45, 45);
        this.pitchRange.value = 10;
        this.pitchRange.withFormatter(v -> v + "°");
        behaviours.add(this.pitchRange);

        this.mixing = new KeyedScrollOptionBehaviour<>(MixingMode.class,
                Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.mixing"), this,
                new RingFaceSlot(4.4, 8, 0.26f, null), MIXING_TYPE, "Mixing");
        behaviours.add(this.mixing);

        this.phase = new KeyedScrollValueBehaviour(
                Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.phase"), this,
                new RingFaceSlot(4.4, 12.5, 0.26f, null), PHASE_TYPE, "Phase");
        this.phase.between(-180, 180);
        this.phase.value = 0;
        this.phase.withFormatter(v -> v + "°");
        behaviours.add(this.phase);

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
        if (this.wireless[side.ordinal()] != strength) {
            this.wireless[side.ordinal()] = strength;
            this.sendData();
        }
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
        this.updateState();
    }

    private void updateState() {
        final Level level = this.getLevel();
        if (level == null) {
            this.state = SwashplateState.NEUTRAL;
            return;
        }
        // just loaded: the signals it was saved with, until the redstone links are back
        final boolean hold = !level.isClientSide && this.isSettling();
        int i = 0;
        for (final Direction direction : this.sides()) {
            if (!hold) {
                final int direct = level.getSignal(this.worldPosition.relative(direction), direction);
                this.signals[i] = Math.max(direct, this.wireless[direction.ordinal()]);
            }
            this.directions[i] = new Vector3d(direction.getStepX(), direction.getStepY(), direction.getStepZ());
            i++;
        }
        this.state = SwashplateState.fromSignals(this.signals, this.directions, this.pitchRange.getValue(),
                this.mixing.get().mixing);
    }

    /**
     * @return the signal a side face gets: direct or through its frequency, whichever is stronger
     */
    public int getSignal(final Direction side) {
        final Level level = this.getLevel();
        final int direct = level == null ? 0 : level.getSignal(this.worldPosition.relative(side), side);
        return Math.max(direct, this.wireless[side.ordinal()]);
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

    /**
     * @return angle [deg] by which the cyclic input is shifted along the direction of rotation
     */
    public double getPhaseDegrees() {
        return this.phase.getValue();
    }

    /**
     * The tilt this ring gives: a side with more pitch moves towards the rotor. The powered side has less pitch (see
     * {@link SwashplateState.Mixing}): the ring leans towards it.
     */
    public double tiltLift(final Vector3dc directionInBlockFrame) {
        return RING_ARM * Math.toRadians(this.getState().pitchAt(directionInBlockFrame));
    }

    /**
     * With a thrust ring on it the two rings work as one swashplate (the turning ring rides on this one): both are at
     * the height of the thrust ring and tilted by this one. Alone, this ring only tilts.
     */
    @Override
    public double baseLift(final Vector3dc directionInBlockFrame) {
        final UpperRingBlockEntity upper = this.getUpperRing();
        if (upper != null) {
            return upper.ringLift(directionInBlockFrame) - RING_ARM * Math.toRadians(this.getFollowerOffset());
        }
        return this.tiltLift(directionInBlockFrame);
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
    public double phaseDegrees() {
        return this.getPhaseDegrees();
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
        final BlockEntity blockEntity = level.getBlockEntity(this.worldPosition.relative(this.towardsRotor()));
        return blockEntity instanceof final UpperRingBlockEntity upper && upper.getAxis() == this.getAxis() ? upper : null;
    }

    @Override
    public boolean addToGoggleTooltip(final List<Component> tooltip, final boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        final SwashplateState current = this.getState();

        tooltip.add(Component.literal("    ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.title")
                .withStyle(ChatFormatting.WHITE)));
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.collective",
                format(current.collectiveDeg())).withStyle(ChatFormatting.GRAY)));

        final Vector3dc cyclic = current.cyclicDeg();
        final double amount = cyclic.length();
        if (amount > 1.0e-3) {
            // the plate (and the thrust, and the craft) tilts towards the side with less pitch
            final Direction towards = Direction.getNearest(-cyclic.x(), -cyclic.y(), -cyclic.z());
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.cyclic",
                    format(amount), Component.translatable(AeroSwashplate.MOD_ID + ".direction." + towards.getName()))
                    .withStyle(ChatFormatting.GRAY)));
        } else {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.no_cyclic")
                    .withStyle(ChatFormatting.DARK_GRAY)));
        }
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".ring.links", this.countLinks())
                .withStyle(ChatFormatting.GRAY)));
        return true;
    }

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putIntArray("Signals", this.signals);
        if (clientPacket) {
            tag.putIntArray("Wireless", this.wireless);
        }
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Signals")) {
            final int[] read = tag.getIntArray("Signals");
            System.arraycopy(read, 0, this.signals, 0, Math.min(read.length, this.signals.length));
        }
        if (clientPacket && tag.contains("Wireless")) {
            final int[] read = tag.getIntArray("Wireless");
            System.arraycopy(read, 0, this.wireless, 0, Math.min(read.length, this.wireless.length));
        }
    }

    private static String format(final double degrees) {
        return String.format(Locale.ROOT, "%.1f°", degrees);
    }

    public enum MixingMode implements INamedIconOptions {
        SERVOS(AllIcons.I_TOOL_MOVE_XZ, "servos", SwashplateState.Mixing.SERVOS),
        CYCLIC_ONLY(AllIcons.I_TOOL_ROTATE, "cyclic_only", SwashplateState.Mixing.CYCLIC_ONLY),
        COLLECTIVE_ONLY(AllIcons.I_TOOL_MOVE_Y, "collective_only", SwashplateState.Mixing.COLLECTIVE_ONLY);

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
}
