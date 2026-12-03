package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.gui.AllIcons;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.foundation.FaceSlot;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollOptionBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollValueBehaviour;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.List;
import java.util.Locale;
import java.util.function.BiPredicate;

/**
 * Reads redstone on the four faces around its axis and turns it into a {@link SwashplateState}
 * (collective + cyclic blade pitch). The rotor bearing in front of it reads that state.
 */
public class SwashplateBlockEntity extends KineticBlockEntity {
    private static final BehaviourType<?> MIXING_TYPE = new BehaviourType<>("aeroswashplate_mixing");
    private static final BehaviourType<?> RANGE_TYPE = new BehaviourType<>("aeroswashplate_pitch_range");
    private static final BehaviourType<?> PHASE_TYPE = new BehaviourType<>("aeroswashplate_phase");

    private static final BiPredicate<BlockState, Direction> SIDES =
            (state, direction) -> state.hasProperty(RotatedPillarKineticBlock.AXIS)
                    && direction.getAxis() != state.getValue(RotatedPillarKineticBlock.AXIS);

    // assigned from addBehaviours (called by the super constructor): no field initializers!
    private KeyedScrollOptionBehaviour<MixingMode> mixing;
    private KeyedScrollValueBehaviour pitchRange;
    private KeyedScrollValueBehaviour phase;

    private SwashplateState state;
    private final int[] signals = new int[4];
    private final Vector3dc[] directions = new Vector3dc[4];

    public SwashplateBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);

        this.pitchRange = new KeyedScrollValueBehaviour(
                Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.pitch_range"), this,
                new FaceSlot(SIDES, 8, 13, 0.3f), RANGE_TYPE, "PitchRange");
        this.pitchRange.between(0, 45);
        this.pitchRange.value = 10;
        this.pitchRange.withFormatter(v -> v + "°");
        behaviours.add(this.pitchRange);

        this.mixing = new KeyedScrollOptionBehaviour<>(MixingMode.class,
                Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.mixing"), this,
                new FaceSlot(SIDES, 8, 8, 0.3f), MIXING_TYPE, "Mixing");
        behaviours.add(this.mixing);

        this.phase = new KeyedScrollValueBehaviour(
                Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.phase"), this,
                new FaceSlot(SIDES, 8, 3, 0.3f), PHASE_TYPE, "Phase");
        this.phase.between(-180, 180);
        this.phase.value = 0;
        this.phase.withFormatter(v -> v + "°");
        behaviours.add(this.phase);
    }

    @Override
    public void tick() {
        super.tick();
        this.updateState();
    }

    private void updateState() {
        final Level level = this.getLevel();
        final BlockState blockState = this.getBlockState();
        if (level == null || !blockState.hasProperty(RotatedPillarKineticBlock.AXIS)) {
            this.state = SwashplateState.NEUTRAL;
            return;
        }

        final Direction.Axis axis = blockState.getValue(RotatedPillarKineticBlock.AXIS);
        int i = 0;
        for (final Direction direction : Direction.values()) {
            if (direction.getAxis() == axis) {
                continue;
            }
            this.signals[i] = level.getSignal(this.worldPosition.relative(direction), direction);
            this.directions[i] = new Vector3d(direction.getStepX(), direction.getStepY(), direction.getStepZ());
            i++;
        }

        this.state = SwashplateState.fromSignals(this.signals, this.directions, this.pitchRange.getValue(),
                this.mixing.get().mixing);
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

    public Direction.Axis getAxis() {
        return this.getBlockState().getValue(RotatedPillarKineticBlock.AXIS);
    }

    @Override
    public boolean addToGoggleTooltip(final List<Component> tooltip, final boolean isPlayerSneaking) {
        final boolean added = super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        final SwashplateState current = this.getState();

        tooltip.add(Component.literal("    ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.title")
                .withStyle(ChatFormatting.WHITE)));
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.collective",
                format(current.collectiveDeg())).withStyle(ChatFormatting.GRAY)));

        final Vector3dc cyclic = current.cyclicDeg();
        final double amount = cyclic.length();
        if (amount > 1.0e-3) {
            final Direction towards = Direction.getNearest(cyclic.x(), cyclic.y(), cyclic.z());
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.cyclic",
                    format(amount), Component.translatable(AeroSwashplate.MOD_ID + ".direction." + towards.getName()))
                    .withStyle(ChatFormatting.GRAY)));
        } else {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.no_cyclic")
                    .withStyle(ChatFormatting.DARK_GRAY)));
        }
        return true;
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
