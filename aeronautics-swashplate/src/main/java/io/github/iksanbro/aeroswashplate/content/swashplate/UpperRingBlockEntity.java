package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.gui.AllIcons;
import io.github.iksanbro.aeroswashplate.AeroConfig;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.foundation.Figures;
import io.github.iksanbro.aeroswashplate.foundation.Found;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollOptionBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollValueBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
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
 * The upper ring of the swashplate: it turns with the rotor and the pitch links attach to it. Its signals move the whole
 * ring up (towards the rotor) and down, which changes the pitch of every blade at once (collective pitch: more or less
 * thrust). It sits on the lower ring and follows its tilt.
 * <p>
 * A signal on its "+" face raises the ring, one on the "−" face opposite lowers it (reverse thrust); with both, the
 * difference counts (see {@link InputRingBlockEntity}). The ring is moved by its shaft: it only moves while the shaft turns
 * and holds where it is when the shaft stops. It moves evenly, about a second for its full stroke ({@link RingTravel}), and
 * with it the thrust.
 */
public class UpperRingBlockEntity extends InputRingBlockEntity {
    private static final BehaviourType<?> RANGE_TYPE = new BehaviourType<>("aeroswashplate_upper_range");
    private static final BehaviourType<?> MODE_TYPE = new BehaviourType<>("aeroswashplate_upper_mode");
    private static final BehaviourType<?> PLUS_TYPE = new BehaviourType<>("aeroswashplate_upper_link");
    private static final BehaviourType<?> MINUS_TYPE = new BehaviourType<>("aeroswashplate_upper_link_minus");
    // assigned from addBehaviours (called by the super constructor): no field initializers!
    private KeyedScrollValueBehaviour pitchRange;
    private KeyedScrollOptionBehaviour<RangeMode> mode;

    private final RingStroke collective = new RingStroke();
    private final Drawn drawnCollective = new Drawn();
    private final Found<SwashplateBlockEntity> lowerRing = new Found<>();

    public UpperRingBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);

        this.pitchRange = new KeyedScrollValueBehaviour(
                Component.translatable(AeroSwashplate.MOD_ID + ".upper_ring.pitch_range"), this,
                new RingFaceSlot(14.4, 4, 0.26f, null), RANGE_TYPE, "PitchRange");
        this.pitchRange.between(-45, 45);
        this.pitchRange.value = 10;
        this.pitchRange.withFormatter(v -> v + "°");
        behaviours.add(this.pitchRange);

        this.mode = new KeyedScrollOptionBehaviour<>(RangeMode.class,
                Component.translatable(AeroSwashplate.MOD_ID + ".upper_ring.mode"), this,
                new RingFaceSlot(14.4, 12, 0.26f, null), MODE_TYPE, "RangeMode");
        behaviours.add(this.mode);

        // ("Link" is what older versions called the frequency of the only input)
        this.addInputs(behaviours,
                PLUS_TYPE, "Link", new Slots(11.6, 4, 12, 0.28f, ".frequency.thrust_plus"),
                MINUS_TYPE, "LinkMinus", new Slots(11.6, 4, 12, 0.28f, ".frequency.thrust_minus"));
    }

    public void setPitchRange(final int degrees) {
        this.pitchRange.setValue(degrees);
    }

    public void setRangeMode(final RangeMode value) {
        this.mode.setValue(value.ordinal());
    }

    /**
     * @return pitch at a full signal [deg], negative for a ring that works the other way round
     */
    public int getPitchRange() {
        return this.pitchRange.getValue();
    }

    /**
     * @return whether one input goes both ways ({@link RangeMode#BOTH}): then a flight computer may push both ways as well
     */
    public boolean goesBothWays() {
        return this.mode.get() == RangeMode.BOTH;
    }

    @Override
    public RingBlockEntity headRing() {
        final SwashplateBlockEntity lower = this.getLowerRing();
        return lower != null ? lower : this;
    }

    @Override
    public UpperRingBlockEntity thrustRing() {
        return this;
    }

    /**
     * A flight computer sets the height of the ring, in every physics step.
     *
     * @param degrees collective pitch, positive towards the rotor
     */
    public void steer(final double degrees, final double timeStep) {
        this.collective.aim(degrees);
        this.collective.set(steered(this.collective.now(), degrees, this.shaftTravel(), timeStep));
        this.markSteered();
    }

    @Override
    public void tick() {
        super.tick();
        final Level level = this.getLevel();
        // (in a Ponder scene the client level is all there is)
        if (level == null) {
            return;
        }
        final double range = this.pitchRange.getValue();
        final double stroke = AeroConfig.thrustStrokeTicks();
        final double fastest = this.shaftTravel();
        final RingStroke.Rule rule = (now, target) -> RingTravel.evenly(now, target, range, stroke, fastest);
        if (level.isClientSide && !this.isVirtual()) {
            this.collective.follow(rule);
        } else {
            final boolean isSteered = this.isSteered();
            if (!isSteered) {
                this.collective.aim(this.getSignalTarget());
            }
            final double before = this.collective.now();
            if (this.collective.tick(!isSteered && !this.isSettling(), level.getGameTime(), rule)) {
                this.sendData();
            }
            if (this.collective.now() != before || isSteered) {
                this.moved();
            }
        }
        this.drawnCollective.tick(this.collective.now());
    }

    /**
     * @return where the signals want the ring [deg]
     */
    private double getSignalTarget() {
        if (this.goesBothWays() && !this.hasSignal() && this.isComputerLinked()) {
            // No signal stands for full reverse thrust here. A computer that is switched off would leave the craft with that.
            return 0.0;
        }
        return this.mode.get().map(this.balance()) * this.pitchRange.getValue();
    }

    /**
     * @return how far the ring is raised, as pitch for every blade [deg]
     */
    public double getCollectiveDegrees() {
        return this.collective.now();
    }

    /**
     * @return where the signal wants the ring [deg]
     */
    public double getTargetDegrees() {
        return this.collective.target();
    }

    /**
     * @return the lower ring under this one (on the side away from the rotor), if any
     */
    public @Nullable SwashplateBlockEntity getLowerRing() {
        final Level level = this.getLevel();
        if (level == null) {
            return null;
        }
        final SwashplateBlockEntity known = this.lowerRing.get(level);
        if (known != null) {
            return known;
        }
        final BlockEntity blockEntity = level.getBlockEntity(this.worldPosition.relative(this.towardsRotor().getOpposite()));
        return blockEntity instanceof final SwashplateBlockEntity lower && lower.getAxis() == this.getAxis()
                ? this.remember(this.lowerRing, lower) : null;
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
    public RingPlane basePlane(final float partialTicks) {
        final SwashplateBlockEntity lower = this.getLowerRing();
        final RingPlane tilted = lower != null ? lower.tiltPlane(partialTicks).raised(lower.getFollowerOffset(partialTicks)) : RingPlane.LEVEL;
        return tilted.raised(this.drawnCollective.at(this.collective.now(), partialTicks));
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
        return (lower != null ? lower.pitchState() : SwashplateState.NEUTRAL).plusCollective(this.collective.now());
    }

    @Override
    public boolean addToGoggleTooltip(final List<Component> tooltip, final boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        tooltip.add(Component.literal("    ").append(Component.translatable(AeroSwashplate.MOD_ID + ".upper_ring.title")
                .withStyle(ChatFormatting.WHITE)));
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".upper_ring.collective",
                Figures.degrees(this.collective.now()), Figures.degrees(this.collective.target())).withStyle(ChatFormatting.GRAY)));
        this.addInputsToTooltip(tooltip);
        this.addComputerToTooltip(tooltip);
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

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putDouble("Collective", this.collective.now());
        if (clientPacket) {
            tag.putDouble("Target", this.collective.target());
            tag.putBoolean("Free", this.collective.free());
        }
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        final double read = Saved.number(tag, "Collective", MOST_DEGREES);
        if (clientPacket) {
            this.collective.told(read, Saved.number(tag, "Target", MOST_DEGREES), tag.getBoolean("Free"));
        } else {
            this.collective.set(read);
        }
    }

    /**
     * How the signal ("+" less "−") maps onto the ring. A full signal is redstone 15 or 100 percent.
     */
    public enum RangeMode implements INamedIconOptions {
        /**
         * Two inputs: without a signal the ring is where it was built, a full "+" raises it by the full pitch, a full "−"
         * lowers it by as much (reverse thrust)
         */
        UP(AllIcons.I_PRIORITY_HIGH, "up"),
        /**
         * One input for both ways: no signal lowers it by the full pitch (reverse thrust), half a signal (50 percent, or
         * redstone 7) is where it was built (no thrust), a full one raises it by the full pitch
         */
        BOTH(AllIcons.I_TOOL_MOVE_Y, "both");

        /**
         * Redstone signal at which {@link #BOTH} leaves the ring where it was built, as with 50 percent: 15 steps have no
         * middle
         */
        public static final int MIDDLE = 7;

        private final AllIcons icon;
        private final String translationKey;

        RangeMode(final AllIcons icon, final String name) {
            this.icon = icon;
            this.translationKey = AeroSwashplate.MOD_ID + ".upper_ring.mode." + name;
        }

        /**
         * @param balance part of a full signal ("+" less "−"), -1..1
         * @return the part of the pitch range for it, -1..1
         */
        public double map(final double balance) {
            if (this == UP) {
                return Math.max(-1.0, Math.min(1.0, balance));
            }
            final double signal = Math.max(0.0, Math.min(1.0, balance)) * PercentInputs.FULL_SIGNAL;
            final double middle = PercentInputs.FULL_SIGNAL / 2.0;
            if (signal <= MIDDLE) {
                return (signal - MIDDLE) / MIDDLE;
            }
            final int next = MIDDLE + 1;
            final double first = (next - MIDDLE) / (double) (PercentInputs.FULL_SIGNAL - MIDDLE);
            // redstone goes on evenly from 7; in between, up to 50 percent, nothing happens, and at 8 the two meet
            return signal <= middle ? 0.0 : signal < next ? first * (signal - middle) / (next - middle)
                    : (signal - MIDDLE) / (PercentInputs.FULL_SIGNAL - MIDDLE);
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
