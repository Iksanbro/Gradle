package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.gui.AllIcons;
import io.github.iksanbro.aeroswashplate.AeroConfig;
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
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;

import java.util.List;
import java.util.Locale;

/**
 * The upper ring of the swashplate: it turns with the rotor and the pitch links attach to it. Redstone moves the whole
 * ring up (towards the rotor) and down, which changes the pitch of every blade at once (collective pitch: more or less
 * thrust). It sits on the lower ring and follows its tilt.
 * <p>
 * The signal comes from any side face, directly or through a frequency (two items, like Create's redstone link);
 * the stronger one counts. The ring is moved by its shaft: it only moves while the shaft turns and holds where it is when
 * the shaft stops. It moves evenly, about a second for its full stroke ({@link RingTravel}), and with it the thrust.
 */
public class UpperRingBlockEntity extends RingBlockEntity {
    private static final BehaviourType<?> RANGE_TYPE = new BehaviourType<>("aeroswashplate_upper_range");
    private static final BehaviourType<?> MODE_TYPE = new BehaviourType<>("aeroswashplate_upper_mode");
    private static final BehaviourType<?> LINK_TYPE = new BehaviourType<>("aeroswashplate_upper_link");
    // assigned from addBehaviours (called by the super constructor): no field initializers!
    private KeyedScrollValueBehaviour pitchRange;
    private KeyedScrollOptionBehaviour<RangeMode> mode;
    private RingLinkBehaviour link;
    private int wireless;

    private double collective;
    private final Drawn drawnCollective = new Drawn();
    private double target;
    private double sentCollective = Double.NaN;

    public UpperRingBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);

        this.pitchRange = new KeyedScrollValueBehaviour(
                Component.translatable(AeroSwashplate.MOD_ID + ".upper_ring.pitch_range"), this,
                new RingFaceSlot(14.4, 5, 0.26f, null), RANGE_TYPE, "PitchRange");
        this.pitchRange.between(-45, 45);
        this.pitchRange.value = 10;
        this.pitchRange.withFormatter(v -> v + "°");
        behaviours.add(this.pitchRange);

        this.mode = new KeyedScrollOptionBehaviour<>(RangeMode.class,
                Component.translatable(AeroSwashplate.MOD_ID + ".upper_ring.mode"), this,
                new RingFaceSlot(14.4, 11, 0.26f, null), MODE_TYPE, "RangeMode");
        behaviours.add(this.mode);

        this.link = new RingLinkBehaviour(this, LINK_TYPE, "Link",
                new RingFaceSlot(11.6, 5, 0.28f, null), new RingFaceSlot(11.6, 11, 0.28f, null), this::setWireless)
                .titled(Component.translatable(AeroSwashplate.MOD_ID + ".frequency.collective"));
        behaviours.add(this.link);
    }

    private void setWireless(final int strength) {
        if (this.wireless != strength) {
            this.wireless = strength;
            this.sendData();
        }
    }

    @Override
    public List<RingLinkBehaviour> frequencyInputs() {
        return List.of(this.link);
    }

    public void setPitchRange(final int degrees) {
        this.pitchRange.setValue(degrees);
    }

    public void setRangeMode(final RangeMode value) {
        this.mode.setValue(value.ordinal());
    }

    public RingLinkBehaviour getLink() {
        return this.link;
    }

    @Override
    public void tick() {
        super.tick();
        final Level level = this.getLevel();
        // (in a Ponder scene the client level is all there is)
        if (level == null || level.isClientSide && !this.isVirtual()) {
            this.drawnCollective.tick(this.collective);
            return;
        }
        this.target = this.mode.get().map(this.getSignal()) * this.pitchRange.getValue();
        if (!this.isSettling()) {
            this.collective = RingTravel.evenly(this.collective, this.target, this.pitchRange.getValue(),
                    AeroConfig.thrustStrokeTicks(), this.shaftTravel());
        }
        this.drawnCollective.tick(this.collective);
        if (Double.isNaN(this.sentCollective) || Math.abs(this.collective - this.sentCollective) > 1.0e-3) {
            this.sentCollective = this.collective;
            this.setChanged();
            this.sendData();
        }
    }

    /**
     * @return the signal, direct on a side face or through the frequency, whichever is stronger
     */
    public int getSignal() {
        final Level level = this.getLevel();
        int signal = this.wireless;
        if (level != null) {
            for (final Direction side : this.sides()) {
                signal = Math.max(signal, level.getSignal(this.worldPosition.relative(side), side));
            }
        }
        return signal;
    }

    /**
     * @return how far the ring is raised, as pitch for every blade [deg]
     */
    public double getCollectiveDegrees() {
        return this.collective;
    }

    /**
     * @return where the signal wants the ring [deg]
     */
    public double getTargetDegrees() {
        return this.target;
    }

    /**
     * @return the lower ring under this one (on the side away from the rotor), if any
     */
    public @Nullable SwashplateBlockEntity getLowerRing() {
        final Level level = this.getLevel();
        if (level == null) {
            return null;
        }
        final BlockEntity blockEntity = level.getBlockEntity(this.worldPosition.relative(this.towardsRotor().getOpposite()));
        return blockEntity instanceof final SwashplateBlockEntity lower && lower.getAxis() == this.getAxis() ? lower : null;
    }

    @Override
    public @Nullable SwashplateBlockEntity tiltRing() {
        return this.getLowerRing();
    }

    @Override
    protected Direction defaultTowardsRotor() {
        // away from a lower ring
        final Level level = this.getLevel();
        if (level != null) {
            for (final Direction.AxisDirection sign : Direction.AxisDirection.values()) {
                final Direction towards = Direction.fromAxisAndDirection(this.getAxis(), sign);
                if (level.getBlockEntity(this.worldPosition.relative(towards)) instanceof final SwashplateBlockEntity lower
                        && lower.getAxis() == this.getAxis()) {
                    return towards.getOpposite();
                }
            }
        }
        return super.defaultTowardsRotor();
    }

    /**
     * Raised towards the rotor by the collective, and tilted by the tilt ring under it: the two rings move as one.
     */
    @Override
    public double baseLift(final Vector3dc directionInBlockFrame, final float partialTicks) {
        final SwashplateBlockEntity lower = this.getLowerRing();
        final double tilt = lower != null
                ? lower.tiltLift(directionInBlockFrame, partialTicks) + RING_ARM * Math.toRadians(lower.getFollowerOffset(partialTicks)) : 0.0;
        return RING_ARM * Math.toRadians(this.drawnCollective.at(this.collective, partialTicks)) + tilt;
    }

    /**
     * The ring sits at the end away from the rotor, on the ring of the tilt ring under it
     */
    @Override
    public double restOffset() {
        return -6.25 / 16.0;
    }

    @Override
    public SwashplateState basePitchState() {
        final SwashplateBlockEntity lower = this.getLowerRing();
        return (lower != null ? lower.pitchState() : SwashplateState.NEUTRAL).plusCollective(this.collective);
    }

    @Override
    public double phaseDegrees() {
        final SwashplateBlockEntity lower = this.getLowerRing();
        return lower != null ? lower.getPhaseDegrees() : 0.0;
    }

    @Override
    public boolean addToGoggleTooltip(final List<Component> tooltip, final boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        tooltip.add(Component.literal("    ").append(Component.translatable(AeroSwashplate.MOD_ID + ".upper_ring.title")
                .withStyle(ChatFormatting.WHITE)));
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".upper_ring.collective",
                format(this.collective), format(this.target)).withStyle(ChatFormatting.GRAY)));
        if (this.getSpeed() == 0.0f) {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".upper_ring.needs_rotation")
                    .withStyle(ChatFormatting.GOLD)));
        }
        if (this.getLowerRing() != null) {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".upper_ring.on_lower")
                    .withStyle(ChatFormatting.GRAY)));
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
        tag.putDouble("Collective", this.collective);
        if (clientPacket) {
            tag.putDouble("Target", this.target);
            tag.putInt("Wireless", this.wireless);
        }
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        this.collective = tag.getDouble("Collective");
        if (clientPacket) {
            this.target = tag.getDouble("Target");
            this.wireless = tag.getInt("Wireless");
        }
    }

    /**
     * How the signal strength maps onto the ring.
     */
    public enum RangeMode implements INamedIconOptions {
        /**
         * 0 leaves the ring where it was built, 15 raises it by the full pitch
         */
        UP(AllIcons.I_PRIORITY_HIGH, "up"),
        /**
         * 0 lowers it by the full pitch (reverse thrust), 7 is where it was built (no thrust), 15 raises it by the full
         * pitch
         */
        BOTH(AllIcons.I_TOOL_MOVE_Y, "both");

        /**
         * Signal at which {@link #BOTH} leaves the ring where it was built
         */
        public static final int MIDDLE = 7;

        private final AllIcons icon;
        private final String translationKey;

        RangeMode(final AllIcons icon, final String name) {
            this.icon = icon;
            this.translationKey = AeroSwashplate.MOD_ID + ".upper_ring.mode." + name;
        }

        /**
         * @return the part of the pitch range for a signal, -1..1
         */
        public double map(final int signal) {
            final int clamped = Math.max(0, Math.min(15, signal));
            if (this == UP) {
                return clamped / 15.0;
            }
            // a redstone signal has no middle between 7 and 8: 7 is exactly where the ring was built
            return clamped <= MIDDLE ? (clamped - MIDDLE) / (double) MIDDLE : (clamped - MIDDLE) / (double) (15 - MIDDLE);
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
