package io.github.iksanbro.aeroswashplate.foundation;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsFormatter;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.google.common.collect.ImmutableList;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;

import java.util.function.Function;

/**
 * A {@link ScrollValueBehaviour} with its own behaviour type and NBT key, so several of them can live on one block
 * entity (Create keys behaviours by type and every scroll value saves under the same "ScrollValue" key).
 * <p>
 * Create's settings screen only picks values from 0 up; a setting that goes below 0 gets two rows, "+" and "-". It also
 * only shows bare numbers in steps of 10: this one shows them as they are on the block.
 */
public class KeyedScrollValueBehaviour extends ScrollValueBehaviour {
    private final BehaviourType<?> type;
    private final String key;
    private int lowest;
    private Function<Integer, String> format = String::valueOf;
    private int milestones;
    private Component unit = Component.empty();

    public KeyedScrollValueBehaviour(final Component label, final SmartBlockEntity be, final ValueBoxTransform slot,
                                     final BehaviourType<?> type, final String key) {
        super(label, be, slot);
        this.type = type;
        this.key = key;
    }

    @Override
    public ScrollValueBehaviour between(final int min, final int max) {
        this.lowest = min;
        return super.between(min, max);
    }

    @Override
    public ScrollValueBehaviour withFormatter(final Function<Integer, String> formatter) {
        this.format = formatter;
        return super.withFormatter(formatter);
    }

    /**
     * How a setting that does not go below 0 looks in the settings screen.
     *
     * @param interval values between two marks: with Shift held only the marks are picked
     * @param unit     what the numbers are, in front of the row
     */
    public KeyedScrollValueBehaviour marked(final int interval, final Component unit) {
        this.milestones = interval;
        this.unit = unit;
        return this;
    }

    /**
     * @return whether the setting goes below 0
     */
    public boolean signed() {
        return this.lowest < 0;
    }

    @Override
    public ValueSettingsBoard createBoard(final Player player, final BlockHitResult hitResult) {
        if (!this.signed()) {
            return new ValueSettingsBoard(this.label, this.max, this.milestones > 0 ? this.milestones : 10, ImmutableList.of(this.unit),
                    new ValueSettingsFormatter(settings -> Component.literal(this.format.apply(Math.max(this.lowest, settings.value())))));
        }
        final int most = Math.max(this.max, -this.lowest);
        return new ValueSettingsBoard(this.label, most, most > 90 ? 30 : 5,
                ImmutableList.of(Component.literal("+").withStyle(ChatFormatting.BOLD), Component.literal("-").withStyle(ChatFormatting.BOLD)),
                new ValueSettingsFormatter(settings -> Component.literal(this.format.apply(signedValue(settings)))));
    }

    private static int signedValue(final ValueSettings settings) {
        return settings.row() == 1 ? -settings.value() : settings.value();
    }

    @Override
    public void setValueSettings(final Player player, final ValueSettings valueSetting, final boolean ctrlDown) {
        if (!this.signed()) {
            super.setValueSettings(player, valueSetting, ctrlDown);
            return;
        }
        if (!valueSetting.equals(this.getValueSettings())) {
            this.setValue(signedValue(valueSetting));
            this.playFeedbackSound(this);
        }
    }

    @Override
    public ValueSettings getValueSettings() {
        if (!this.signed()) {
            return super.getValueSettings();
        }
        return new ValueSettings(this.value < 0 ? 1 : 0, Math.abs(this.value));
    }

    @Override
    public BehaviourType<?> getType() {
        return this.type;
    }

    @Override
    public void write(final CompoundTag nbt, final HolderLookup.Provider registries, final boolean clientPacket) {
        nbt.putInt(this.key, this.value);
    }

    @Override
    public void read(final CompoundTag nbt, final HolderLookup.Provider registries, final boolean clientPacket) {
        if (nbt.contains(this.key)) {
            // (an older version may have had another range)
            this.value = Math.max(this.lowest, Math.min(this.max, nbt.getInt(this.key)));
        }
    }

    @Override
    public String getClipboardKey() {
        return this.key;
    }

    /**
     * Create sends a value picked in the settings screen with this id, and the server gives it to the first behaviour
     * of the block entity with the same id. Every behaviour has id 0 unless it says otherwise, so with several settings
     * on one block the value went to whichever came first (a mode picked on a ring changed its pitch instead).
     */
    @Override
    public int netId() {
        return netIdOf(this.key);
    }

    /**
     * @return a network id of its own for the setting saved under this key, never 0 (Create's own settings)
     */
    public static int netIdOf(final String key) {
        return 0x100 + (key.hashCode() & 0xFFFFF);
    }
}
