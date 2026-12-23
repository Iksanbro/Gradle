package io.github.iksanbro.aeroswashplate.content.pitch;

import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorRegistry;
import io.github.iksanbro.aeroswashplate.content.rotor.SwivelPropellerBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.EarlyTicks;
import io.github.iksanbro.aeroswashplate.foundation.PlateLinks;
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.util.List;

/**
 * Swivel bearing whose target angle follows the swashplate of the rotor it sits on.
 * <p>
 * The cogwheel still works: it adds a manual trim on top of the swashplate command. Without a rotor or swashplate
 * the block behaves exactly like a swivel bearing.
 */
public class BladePitchBearingBlockEntity extends SwivelBearingBlockEntity {
    /**
     * The servo interpolates towards the target over the next game tick, so the command is evaluated one tick ahead
     */
    private static final double LEAD_SECONDS = 0.05;
    /**
     * Limit of the manual trim, so that a cogwheel that keeps turning cannot wind the blade around.
     */
    private static final double MAX_TRIM_DEGREES = 45.0;

    private static final byte LINK_NONE = 0;
    private static final byte LINK_ACTIVE = 1;
    private static final byte LINK_MISALIGNED = 2;

    private final EarlyTicks earlyTicks = new EarlyTicks();
    private double trimDegrees;
    private byte link;

    public BladePitchBearingBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        // a pitch servo should hold its angle without needing redstone
        ((SwivelBearingBlockEntityAccessor) this).aeroswashplate$getLockedDefaultOption().value =
                LockingSetting.LOCKED_ALWAYS.ordinal();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        EarlyTicks.registerActor(this);
    }

    /**
     * Once per tick on a rotor, before Sable moves it: the blade of a rotor that was just loaded is held from the first
     * moment (see {@link EarlyTicks}).
     */
    @Override
    public void sable$tick(final ServerSubLevel rotor) {
        if (this.level != null && !this.isRemoved() && this.isAssembled() && !this.assembleNextTick) {
            this.earlyTicks.tickEarly(this.level.getGameTime(), this::tick);
        }
    }

    @Override
    public void tick() {
        this.earlyTicks.ticked();
        final SwivelBearingBlockEntityAccessor self = (SwivelBearingBlockEntityAccessor) this;
        final double before = self.aeroswashplate$getTargetAngle();

        super.tick();

        final Level level = this.getLevel();
        if (level == null || level.isClientSide) {
            return;
        }

        if (!this.isAssembled()) {
            this.trimDegrees = 0.0;
            this.setLink(LINK_NONE);
            return;
        }
        if (this.earlyTicks.isEarly()) {
            // just loaded: the pitch it was saved with, until its rotor and the rings are back
            return;
        }

        // whatever the swivel logic added this tick (cogwheel rotation) becomes manual trim
        final double after = self.aeroswashplate$getTargetAngle();
        this.trimDegrees = Mth.clamp(this.trimDegrees + Mth.wrapDegrees(after - before), -MAX_TRIM_DEGREES, MAX_TRIM_DEGREES);

        double command = 0.0;
        byte newLink = LINK_NONE;

        final SubLevel rotorSubLevel = Sable.HELPER.getContaining(this);
        if (rotorSubLevel != null) {
            final SwivelPropellerBearingBlockEntity rotor = RotorRegistry.findByRotor(level, rotorSubLevel.getUniqueId());
            if (rotor != null) {
                final Pose3d pose = rotorSubLevel.logicalPose();
                final Vector3d root = pose.transformPosition(new Vector3d(
                        this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.5, this.worldPosition.getZ() + 0.5));
                final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
                final Vector3d worldFacing = pose.transformNormal(new Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ()));

                final double pitch = rotor.commandedPitchDegrees(root, LEAD_SECONDS);
                if (!Double.isNaN(pitch)) {
                    final int sign = rotor.pitchBearingSign(root, worldFacing);
                    if (sign != 0) {
                        command = pitch * sign;
                        newLink = LINK_ACTIVE;
                    } else {
                        newLink = LINK_MISALIGNED;
                    }
                }
            }
        }

        self.aeroswashplate$setTargetAngle(this.trimDegrees + command);
        this.setLink(newLink);
    }

    /**
     * @return {@code true} if the target angle currently follows a swashplate
     */
    public boolean isDrivenBySwashplate() {
        return this.link == LINK_ACTIVE;
    }

    /**
     * @return the manual trim angle added by the cogwheel [deg]
     */
    public double getTrimDegrees() {
        return this.trimDegrees;
    }

    private void setLink(final byte link) {
        if (this.link != link) {
            this.link = link;
            this.sendData();
        }
    }

    @Override
    public boolean addToGoggleTooltip(final List<Component> tooltip, final boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);

        final String key = switch (this.link) {
            case LINK_ACTIVE -> "pitch_bearing.linked";
            case LINK_MISALIGNED -> "pitch_bearing.misaligned";
            default -> "pitch_bearing.not_linked";
        };
        tooltip.add(Component.literal("    ").append(Component.translatable(AeroSwashplate.MOD_ID + ".pitch_bearing.title")
                .withStyle(ChatFormatting.WHITE)));
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + "." + key)
                .withStyle(this.link == LINK_ACTIVE ? ChatFormatting.GRAY : ChatFormatting.GOLD)));
        return true;
    }

    @Override
    protected void write(final CompoundTag compound, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(compound, registries, clientPacket);
        compound.putDouble("PitchTrim", this.trimDegrees);
        if (clientPacket) {
            compound.putByte("PitchLink", this.link);
        }
    }

    @Override
    protected void read(final CompoundTag compound, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(compound, registries, clientPacket);
        this.trimDegrees = compound.getDouble("PitchTrim");
        if (clientPacket) {
            this.link = compound.getByte("PitchLink");
        }
    }

    @Override
    public float propagateRotationTo(final com.simibubi.create.content.kinetics.base.KineticBlockEntity target,
                                     final BlockState stateFrom, final BlockState stateTo, final BlockPos diff,
                                     final boolean connectedViaAxes, final boolean connectedViaCogs) {
        if (PlateLinks.isForeignPlate(target, this.getPlatePos())) {
            return 0.0f;
        }
        return super.propagateRotationTo(target, stateFrom, stateTo, diff, connectedViaAxes, connectedViaCogs);
    }

    @Override
    public boolean isCustomConnection(final com.simibubi.create.content.kinetics.base.KineticBlockEntity other,
                                      final BlockState state, final BlockState otherState) {
        return !PlateLinks.isForeignPlate(other, this.getPlatePos()) && super.isCustomConnection(other, state, otherState);
    }
}
