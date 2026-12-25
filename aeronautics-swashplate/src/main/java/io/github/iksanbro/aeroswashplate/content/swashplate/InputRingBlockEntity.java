package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.foundation.ControllerLevels;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import io.github.iksanbro.aeroswashplate.foundation.RingInputSlot;
import io.github.iksanbro.aeroswashplate.foundation.RingLinkBehaviour;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * A ring with two inputs on opposite side faces, "+" and "−", each of which moves it its own way. With signals on both, the
 * difference counts. Each input takes redstone directly, a frequency (two items, like Create's redstone link), and any
 * percentage from a controller of another mod ({@link PercentInputs}); the strongest counts.
 */
public abstract class InputRingBlockEntity extends RingBlockEntity implements PercentInputs {
    /**
     * The inputs by number, see {@link PercentInputs}
     */
    public static final int PLUS = 0;
    public static final int MINUS = 1;

    // assigned from addBehaviours (called by the super constructor): no field initializers!
    private RingLinkBehaviour plus;
    private RingLinkBehaviour minus;
    private int[] wireless;
    /**
     * The redstone signals as the clients know them: some controllers of other mods give redstone only on the server
     */
    private final int[] signals = new int[2];
    /**
     * The ring was saved by a version in which redstone on any side face was a plus, and it does not know its "+" yet:
     * see {@link #findInputs}. Until then it goes on like that.
     */
    private boolean anySide;
    private final ControllerLevels controllers = new ControllerLevels(2);

    protected InputRingBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    /**
     * Where the slots for the frequency of an input are on its face [px], and what the frequency is called.
     *
     * @param along  from the end of the block away from the rotor
     * @param first  across the face
     * @param second across the face
     */
    protected record Slots(double along, double first, double second, float scale, String title) {
    }

    protected void addInputs(final List<BlockEntityBehaviour> behaviours, final BehaviourType<?> plusType, final String plusKey, final Slots plusSlots,
                             final BehaviourType<?> minusType, final String minusKey, final Slots minusSlots) {
        this.wireless = new int[2];
        this.plus = this.input(plusType, plusKey, plusSlots, true);
        this.minus = this.input(minusType, minusKey, minusSlots, false);
        behaviours.add(this.plus);
        behaviours.add(this.minus);
    }

    private RingLinkBehaviour input(final BehaviourType<?> type, final String key, final Slots slots, final boolean isPlus) {
        return new RingLinkBehaviour(this, type, key,
                new RingInputSlot(slots.along(), slots.first(), slots.scale(), isPlus),
                new RingInputSlot(slots.along(), slots.second(), slots.scale(), isPlus),
                strength -> this.setWireless(isPlus ? PLUS : MINUS, strength))
                .titled(Component.translatable(AeroSwashplate.MOD_ID + slots.title()));
    }

    private void setWireless(final int which, final int strength) {
        this.wireless[which] = strength;
    }

    @Override
    public List<RingLinkBehaviour> frequencyInputs() {
        return List.of(this.plus, this.minus);
    }

    /**
     * @return the frequency of the "+" input
     */
    public RingLinkBehaviour getPlus() {
        return this.plus;
    }

    /**
     * @return the frequency of the "−" input
     */
    public RingLinkBehaviour getMinus() {
        return this.minus;
    }

    // ------------------------------------------------------------------------------------------------------------
    // signals
    // ------------------------------------------------------------------------------------------------------------

    /**
     * @return whether any side face takes the "+" signal, as in older versions
     */
    public boolean takesAnySide() {
        return this.anySide;
    }

    /**
     * @return the side face with the "+" or the "−" input
     */
    public Direction inputSide(final boolean isPlus) {
        return InputRingBlock.inputSide(this.getBlockState(), isPlus);
    }

    private int direct(final Direction side) {
        final Level level = this.getLevel();
        return level != null ? level.getSignal(this.worldPosition.relative(side), side) : 0;
    }

    private int readRedstone(final int input) {
        int signal = this.wireless[input];
        if (!this.anySide) {
            return Math.max(signal, this.direct(this.inputSide(input == PLUS)));
        }
        if (input == PLUS) {
            for (final Direction side : this.sides()) {
                signal = Math.max(signal, this.direct(side));
            }
        }
        return signal;
    }

    /**
     * @return the redstone signal of the "+" input, on its face or over its frequency, 0..15
     */
    public int getPlusSignal() {
        return this.redstoneOf(PLUS);
    }

    /**
     * @return the redstone signal of the "−" input, on its face or over its frequency, 0..15
     */
    public int getMinusSignal() {
        return this.redstoneOf(MINUS);
    }

    @Override
    public boolean hasSignal() {
        return this.levelOf(PLUS, this.signals[PLUS]) > 0.0 || this.levelOf(MINUS, this.signals[MINUS]) > 0.0;
    }

    /**
     * @return how much stronger the "+" input is than the "−" input, as a part of a full signal, -1..1
     */
    public double balance() {
        return this.levelOf(PLUS) - this.levelOf(MINUS);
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
    public int redstoneOf(final int input) {
        return this.level != null && this.level.isClientSide && !this.isVirtual() ? this.signals[input] : this.readRedstone(input);
    }

    @Override
    public int opposite(final int input) {
        return input == PLUS ? MINUS : PLUS;
    }

    @Override
    public int inputOn(final Direction side) {
        if (this.anySide) {
            return side.getAxis() != this.getAxis() ? PLUS : -1;
        }
        return side == this.inputSide(true) ? PLUS : side == this.inputSide(false) ? MINUS : -1;
    }

    // ------------------------------------------------------------------------------------------------------------
    // rings from older versions
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        if (this.anySide && !this.isSettling()) {
            this.findInputs();
        }
        boolean changed = false;
        for (int input = 0; input < this.signals.length; input++) {
            final int signal = this.readRedstone(input);
            changed |= this.signals[input] != signal;
            this.signals[input] = signal;
        }
        if (this.tickControllers(this.level.getGameTime(), changed)) {
            this.sendData();
        }
    }

    /**
     * A ring from an older version, which took its signal from any side face, puts its "+" where its signal comes from: where there
     * is one now, or something that can give one. So a craft built with such a ring works on. If that is the same on opposite faces
     * (redstone all around the ring), it goes on taking its signal from any side until one is stronger, or until a player
     * uses the wrench on it.
     */
    private void findInputs() {
        Direction from = null;
        int most = 0;
        for (final Direction side : this.sides()) {
            final int more = this.direct(side) - this.direct(side.getOpposite());
            if (more > most) {
                most = more;
                from = side;
            }
        }
        if (from == null) {
            boolean anySource = false;
            for (final Direction side : this.sides()) {
                if (this.hasSource(side)) {
                    anySource = true;
                    if (!this.hasSource(side.getOpposite())) {
                        from = side;
                        break;
                    }
                }
            }
            if (from == null && anySource) {
                return;
            }
        }
        if (from != null) {
            this.setPlusSide(from);
        }
        this.inputsChosen();
    }

    /**
     * @return whether there is redstone next to a side face, or on a block next to it
     */
    private boolean hasSource(final Direction side) {
        final BlockPos next = this.worldPosition.relative(side);
        final BlockState state = this.level.getBlockState(next);
        if (state.isSignalSource()) {
            return true;
        }
        if (state.isRedstoneConductor(this.level, next)) {
            for (final Direction around : Direction.values()) {
                if (around != side.getOpposite() && this.level.getBlockState(next.relative(around)).isSignalSource()) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * @param side a side face, across the axis
     */
    public void setPlusSide(final Direction side) {
        if (this.level != null && this.getBlockState().getBlock() instanceof InputRingBlock<?>) {
            KineticBlockEntity.switchToBlockState(this.level, this.worldPosition, InputRingBlock.withPlusSide(this.getBlockState(), side));
        }
    }

    /**
     * From now on only the two marked faces take signals.
     */
    public void inputsChosen() {
        if (this.anySide) {
            this.anySide = false;
            this.setChanged();
            this.sendData();
        }
    }

    // ------------------------------------------------------------------------------------------------------------

    protected void addInputsToTooltip(final List<Component> tooltip) {
        for (final boolean isPlus : new boolean[]{true, false}) {
            final String which = isPlus ? "plus" : "minus";
            final int input = isPlus ? PLUS : MINUS;
            tooltip.add(Component.literal("     ").append((this.anySide && isPlus
                    ? Component.translatable(AeroSwashplate.MOD_ID + ".ring.input.any", this.describe(input))
                    : Component.translatable(AeroSwashplate.MOD_ID + ".ring.input." + which,
                    Component.translatable(AeroSwashplate.MOD_ID + ".direction." + this.inputSide(isPlus).getSerializedName()),
                    this.describe(input)))
                    .withStyle(this.levelOf(input) > 0.0 ? ChatFormatting.RED : ChatFormatting.GRAY)));
        }
    }

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putBoolean("AnySide", this.anySide);
        PercentInputs.write(this.controllers, tag, clientPacket);
        if (clientPacket) {
            tag.putIntArray("Signals", this.signals);
        }
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        // (older versions had no "AnySide" and took the signal from any side face)
        this.anySide = !tag.contains("AnySide") || tag.getBoolean("AnySide");
        PercentInputs.read(this.controllers, tag, clientPacket);
        if (clientPacket) {
            final int[] read = tag.getIntArray("Signals");
            System.arraycopy(read, 0, this.signals, 0, Math.min(read.length, this.signals.length));
        }
    }
}
