package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkClientHelper;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkEnd;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkPoint;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkRegistry;
import io.github.iksanbro.aeroswashplate.content.rotor.SwivelPropellerBearingBlockEntity;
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
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * Reads redstone on the four faces around its axis and turns it into a {@link SwashplateState}
 * (collective + cyclic blade pitch). The rotor bearing in front of it reads that state.
 * <p>
 * It is also the ring of a real swashplate: a ring around the middle of the block tilts with the signals (a powered
 * side moves away from the rotor, so the ring leans towards that side; equal signals move the whole ring) and its
 * upper half turns with the rotor. Pitch links from connectors on the blades attach to the turning half.
 */
public class SwashplateBlockEntity extends KineticBlockEntity implements LinkPoint {
    /**
     * Radius of the turning ring where pitch links attach [blocks]
     */
    public static final double RING_RADIUS = 10.5 / 16.0;
    /**
     * How far the ring moves at a link per radian of commanded pitch [blocks]. About the arm of a connector on the
     * edge of a sail (half a block from the blade axis), so such a blade gets roughly the commanded pitch, and the
     * ring stays inside its gap for the usual pitch ranges.
     */
    public static final double RING_ARM = 0.5;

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
    private UUID ringId = UUID.randomUUID();
    /**
     * the id this ring had before it found out it was a copy (a schematic) and took a new one
     */
    private @Nullable UUID formerRingId;
    private boolean registered;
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
                new FaceSlot(SIDES, 4, 12.5, 0.3f), RANGE_TYPE, "PitchRange");
        // negative: the ring and the pitch go the other way
        this.pitchRange.between(-45, 45);
        this.pitchRange.value = 10;
        this.pitchRange.withFormatter(v -> v + "°");
        behaviours.add(this.pitchRange);

        this.mixing = new KeyedScrollOptionBehaviour<>(MixingMode.class,
                Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.mixing"), this,
                new FaceSlot(SIDES, 12, 12.5, 0.3f), MIXING_TYPE, "Mixing");
        behaviours.add(this.mixing);

        this.phase = new KeyedScrollValueBehaviour(
                Component.translatable(AeroSwashplate.MOD_ID + ".swashplate.phase"), this,
                new FaceSlot(SIDES, 8, 3.5, 0.3f), PHASE_TYPE, "Phase");
        this.phase.between(-180, 180);
        this.phase.value = 0;
        this.phase.withFormatter(v -> v + "°");
        behaviours.add(this.phase);
    }

    @Override
    public void tick() {
        super.tick();
        this.updateState();
        if (!this.registered || this.level != null && this.level.getGameTime() % 20 == 0) {
            this.register();
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // ring
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public UUID linkPointId() {
        return this.ringId;
    }

    /**
     * @return the id this ring had before it was copied, if it was
     */
    public @Nullable UUID formerLinkPointId() {
        return this.formerRingId;
    }

    private void register() {
        final Level level = this.getLevel();
        if (level == null) {
            return;
        }
        // a copy of a structure (a schematic) brings the same id along: the copy takes a new one
        final BlockPos known = LinkRegistry.get(level, this.ringId);
        if (!level.isClientSide && known != null && !known.equals(this.worldPosition) && level.isLoaded(known)
                && level.getBlockEntity(known) instanceof final SwashplateBlockEntity other && other != this
                && other.ringId.equals(this.ringId)) {
            this.formerRingId = this.ringId;
            this.ringId = UUID.randomUUID();
            this.notifyUpdate();
        }
        LinkRegistry.put(level, this.ringId, this.worldPosition);
        this.registered = true;
    }

    @Override
    public void invalidate() {
        if (this.level != null) {
            LinkRegistry.remove(this.level, this.ringId, this.worldPosition);
        }
        this.registered = false;
        super.invalidate();
    }

    /**
     * The block is gone for good: links to the ring go with it.
     */
    void onBroken() {
        if (this.level != null && !this.level.isClientSide) {
            LinkManager.ringRemoved(this.level, this.ringId);
        }
    }

    /**
     * @return the rotor bearing next to this swashplate that reads it, if any
     */
    public @Nullable SwivelPropellerBearingBlockEntity findBearing() {
        final Level level = this.getLevel();
        if (level == null || !this.getBlockState().hasProperty(RotatedPillarKineticBlock.AXIS)) {
            return null;
        }
        for (final Direction.AxisDirection sign : Direction.AxisDirection.values()) {
            final Direction towards = Direction.fromAxisAndDirection(this.getAxis(), sign);
            if (level.getBlockEntity(this.worldPosition.relative(towards)) instanceof final SwivelPropellerBearingBlockEntity bearing
                    && bearing.getSwashplate() == this) {
                return bearing;
            }
        }
        return null;
    }

    /**
     * @return the side of the block the rotor is on (the positive end of the axis without a rotor)
     */
    public Direction towardsRotor() {
        final SwivelPropellerBearingBlockEntity bearing = this.findBearing();
        if (bearing != null) {
            final BlockPos diff = bearing.getBlockPos().subtract(this.worldPosition);
            final Direction direction = Direction.fromDelta(diff.getX(), diff.getY(), diff.getZ());
            if (direction != null) {
                return direction;
            }
        }
        return Direction.fromAxisAndDirection(this.getAxis(), Direction.AxisDirection.POSITIVE);
    }

    /**
     * How far the rotor turned about the positive axis of this block since it was assembled [rad]
     *
     * @param render on the client, from the smooth render poses
     */
    public double rotorTwist(final boolean render) {
        final SwivelPropellerBearingBlockEntity bearing = this.findBearing();
        final Level level = this.getLevel();
        if (bearing == null || level == null || !bearing.isAssembled() || bearing.getSubLevelID() == null) {
            return 0.0;
        }
        final Quaterniondc body;
        final Quaterniondc rotor;
        if (render && level.isClientSide) {
            final Quaterniondc[] poses = LinkClientHelper.orientations(this.worldPosition, bearing.getSubLevelID());
            if (poses == null) {
                return 0.0;
            }
            body = poses[0];
            rotor = poses[1];
        } else {
            final SubLevelContainer container = SubLevelContainer.getContainer(level);
            final SubLevel rotorSubLevel = container != null ? container.getSubLevel(bearing.getSubLevelID()) : null;
            if (rotorSubLevel == null) {
                return 0.0;
            }
            final SubLevel bodySubLevel = Sable.HELPER.getContaining(level, this.worldPosition);
            body = bodySubLevel != null ? bodySubLevel.logicalPose().orientation() : new Quaterniond();
            rotor = rotorSubLevel.logicalPose().orientation();
        }
        final Quaterniond relative = new Quaterniond(body).conjugate().mul(rotor);
        final Direction positive = Direction.fromAxisAndDirection(this.getAxis(), Direction.AxisDirection.POSITIVE);
        final double along = relative.x * positive.getStepX() + relative.y * positive.getStepY() + relative.z * positive.getStepZ();
        return 2.0 * Math.atan2(along, relative.w);
    }

    /**
     * Unit direction in the ring plane at an angle about the positive axis, in the block frame.
     */
    public Vector3d ringDirection(final double angle) {
        final Direction.Axis axis = this.getAxis();
        final Vector3d u = axis == Direction.Axis.Y ? new Vector3d(1, 0, 0) : new Vector3d(0, 1, 0);
        final Direction positive = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
        final Vector3d v = new Vector3d(positive.getStepX(), positive.getStepY(), positive.getStepZ()).cross(u);
        return u.mul(Math.cos(angle)).fma(Math.sin(angle), v);
    }

    /**
     * How far the ring is moved towards the rotor at a direction (negative: away from the rotor) [blocks]
     */
    public double ringLift(final Vector3dc directionInBlockFrame) {
        return -RING_ARM * Math.toRadians(this.getState().pitchAt(directionInBlockFrame));
    }

    /**
     * @param azimuth where on the turning ring [rad], measured about the positive axis at rotor twist 0
     * @param twist   rotor twist [rad], see {@link #rotorTwist(boolean)}
     * @return the joint on the ring, in the coordinates of the level or plot this block is in
     */
    public Vector3d ringPointLocal(final double azimuth, final double twist) {
        final Vector3d direction = this.ringDirection(azimuth + twist);
        final double lift = this.ringLift(direction);
        final Direction towards = this.towardsRotor();
        return new Vector3d(this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.5, this.worldPosition.getZ() + 0.5)
                .fma(RING_RADIUS, direction)
                .add(towards.getStepX() * lift, towards.getStepY() * lift, towards.getStepZ() * lift);
    }

    /**
     * @return world position of the joint at {@code azimuth} on the turning ring
     */
    public Vector3d ringPointWorld(final double azimuth, final boolean render) {
        final Level level = this.getLevel();
        final Vector3d local = this.ringPointLocal(azimuth, this.rotorTwist(render));
        return level == null ? local : LinkManager.toWorld(level, this.worldPosition, local, render);
    }

    /**
     * @return the azimuth on the turning ring closest to a world position, see {@link #ringPointLocal}
     */
    public double azimuthTowards(final Vector3dc world) {
        final Level level = this.getLevel();
        final Vector3d local = new Vector3d(world);
        if (level != null) {
            final SubLevel body = Sable.HELPER.getContaining(level, this.worldPosition);
            if (body != null) {
                body.logicalPose().transformPositionInverse(local);
            }
        }
        local.sub(this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.5, this.worldPosition.getZ() + 0.5);
        final Vector3d u = this.ringDirection(0.0);
        final Vector3d v = this.ringDirection(Math.PI / 2.0);
        return Math.atan2(local.dot(v), local.dot(u)) - this.rotorTwist(false);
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
        if (this.level != null) {
            int links = 0;
            for (final LinkConnectorBlockEntity connector : LinkRegistry.connectors(this.level)) {
                for (final Link link : connector.getLinks()) {
                    if (link.other().kind() == LinkEnd.Kind.RING && link.other().id().equals(this.ringId)) {
                        links++;
                    }
                }
            }
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".ring.links", links)
                    .withStyle(ChatFormatting.GRAY)));
        }
        return true;
    }

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putUUID("RingId", this.ringId);
        if (this.formerRingId != null) {
            tag.putUUID("FormerRingId", this.formerRingId);
        }
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.hasUUID("RingId")) {
            final UUID read = tag.getUUID("RingId");
            if (!read.equals(this.ringId) && this.level != null && this.registered) {
                LinkRegistry.remove(this.level, this.ringId, this.worldPosition);
                this.registered = false;
            }
            this.ringId = read;
        }
        this.formerRingId = tag.hasUUID("FormerRingId") ? tag.getUUID("FormerRingId") : null;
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
