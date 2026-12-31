package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.content.kinetics.transmission.SplitShaftBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkClientHelper;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkEnd;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkPoint;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkRegistry;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.Blueprints;
import io.github.iksanbro.aeroswashplate.foundation.CopyMap;
import io.github.iksanbro.aeroswashplate.foundation.EarlyTicks;
import io.github.iksanbro.aeroswashplate.foundation.Found;
import io.github.iksanbro.aeroswashplate.foundation.FrequencyInputs;
import io.github.iksanbro.aeroswashplate.foundation.MastTurn;
import io.github.iksanbro.aeroswashplate.foundation.Saved;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * A ring of the swashplate on the rotor shaft (the lower ring tilts, the upper ring moves up and down and turns with
 * the rotor). Pitch links from connectors attach to it: the joint at an azimuth on the ring is where a link ends.
 */
public abstract class RingBlockEntity extends SplitShaftBlockEntity implements LinkPoint, FrequencyInputs, BlockEntitySubLevelActor {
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

    /**
     * No ring ever stands further than this from where it was built [deg of pitch]
     */
    protected static final double MOST_DEGREES = 90.0;

    /**
     * Pitch a ring moved by its shaft can move at most per game tick and per RPM of the shaft [deg]
     */
    private static final double TRAVEL_PER_RPM = 1.0 / 16.0;
    /**
     * How long an offset from a repeater ring stays without being renewed [ticks]
     */
    private static final long FOLLOWER_TIMEOUT = 4;
    /**
     * Ticks a ring loaded from disk holds where it was saved: right after a chunk is loaded (or the world is joined
     * again) the shaft, the redstone links and the rotor are not all back yet, and a ring that followed them at once
     * would move the blades away from where they were left
     */
    private static final int SETTLE_TICKS = 20;
    /**
     * How fast a flight computer moves a ring [deg/s]
     */
    private static final double STEERED_SPEED = 50.0;
    /**
     * The side faces of a ring, for each axis
     */
    private static final Map<Direction.Axis, List<Direction>> SIDES = new EnumMap<>(Map.of(
            Direction.Axis.X, List.of(Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH),
            Direction.Axis.Y, List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST),
            Direction.Axis.Z, List.of(Direction.DOWN, Direction.UP, Direction.WEST, Direction.EAST)));

    private int settleTicks;
    private final EarlyTicks earlyTicks = new EarlyTicks();
    private final Found<RotorBlockEntity> bearing = new Found<>();

    private UUID ringId = UUID.randomUUID();
    private double followerOffset;
    private final Drawn drawnFollowerOffset = new Drawn();
    private long followerOffsetTime = Long.MIN_VALUE;
    /**
     * the id this ring had before it found out it was a copy (a schematic) and took a new one
     */
    private @Nullable UUID formerRingId;
    private boolean registered;

    private final ComputerLink computerLink = new ComputerLink();
    /**
     * When a flight computer last set this ring (see {@link #isSteered}), and whether the clients know of it
     */
    private long steeredTime = Long.MIN_VALUE / 2;
    private boolean steered;
    private boolean computerActive;

    protected RingBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        EarlyTicks.registerActor(this);
        if (!this.isRemoved()) {
            // links find it from the first tick on
            this.register();
        }
    }

    /**
     * Once per tick on a craft, before Sable moves it: the rings of a craft that was just loaded give their pitch from the
     * first moment (see {@link EarlyTicks}).
     */
    @Override
    public void sable$tick(final ServerSubLevel craft) {
        if (this.level != null && !this.isRemoved()) {
            this.earlyTicks.tickEarly(this.level.getGameTime(), this::tick);
        }
    }

    /**
     * A physics step begins: what flies the craft for a flight computer looks how fast it is.
     */
    @Override
    public void sable$physicsTick(final ServerSubLevel craft, final RigidBodyHandle handle, final double timeStep) {
        if (this.isComputerLinked()) {
            this.computerLink.pilot().begin(handle);
        }
    }

    @Override
    public void tick() {
        this.earlyTicks.ticked();
        super.tick();
        if (this.settleTicks > 0 && this.level != null && !this.level.isClientSide) {
            this.settleTicks--;
        }
        if (!this.registered || this.level != null && this.level.getGameTime() % 20 == 0) {
            this.register();
        }
        if (this.level != null && !this.level.isClientSide && this.level.getGameTime() % 10 == 0 && !this.isSettling()) {
            this.faceTheRotor();
        }
        if (this.level instanceof final ServerLevel serverLevel) {
            this.tickComputer(serverLevel);
        }
    }

    /**
     * @return whether the ring was just loaded from disk and holds where it was saved, see {@link #SETTLE_TICKS}
     */
    protected boolean isSettling() {
        return this.settleTicks > 0;
    }

    /**
     * Turns the casing to the rotor once the ring knows where its rotor is (placed the other way round, or from an older
     * version of the mod).
     */
    private void faceTheRotor() {
        final BlockState state = this.getBlockState();
        if (!(state.getBlock() instanceof AbstractRingBlock<?>)) {
            return;
        }
        final Direction towards = this.towardsRotor();
        if (towards.getAxis() == this.getAxis() && towards != AbstractRingBlock.rotorSide(state)) {
            KineticBlockEntity.switchToBlockState(this.level, this.worldPosition, AbstractRingBlock.withRotorSide(state, towards));
        }
    }

    /**
     * The shaft runs straight through the ring. A repeater ring can reverse it, like a gearshift.
     *
     * @param face a face along the axis
     * @return the speed of that half of the shaft relative to the half the rotation comes from
     */
    @Override
    public float getRotationSpeedModifier(final Direction face) {
        return 1.0f;
    }

    /**
     * @return how far the shaft can move this ring in a tick, as pitch [deg]: not at all while it stands
     */
    protected double shaftTravel() {
        return Math.abs(Saved.sound(this.getSpeed(), Float.MAX_VALUE)) * TRAVEL_PER_RPM;
    }

    public Direction.Axis getAxis() {
        return this.getBlockState().hasProperty(RotatedPillarKineticBlock.AXIS)
                ? this.getBlockState().getValue(RotatedPillarKineticBlock.AXIS) : Direction.Axis.Y;
    }

    /**
     * The side faces, in a fixed order (the ones around the axis)
     */
    public List<Direction> sides() {
        return sidesOf(this.getAxis());
    }

    static List<Direction> sidesOf(final Direction.Axis axis) {
        return SIDES.get(axis);
    }

    // ------------------------------------------------------------------------------------------------------------
    // link point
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
                && level.getBlockEntity(known) instanceof final RingBlockEntity other && other != this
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
    public void onBroken() {
        if (this.level != null && !this.level.isClientSide) {
            LinkManager.ringRemoved(this);
            final BlockPos computer = this.computerLink.computer(this.worldPosition);
            final FlightComputers computers = FlightComputers.get();
            if (computer != null && computers != null) {
                this.computerLink.link(this.worldPosition, null);
                computers.forget(this.level, computer, this.worldPosition);
            }
        }
    }

    /**
     * The ring is not where it was: its chunk has to be saved. (No block next to it has to know, unlike with {@link #setChanged}.)
     */
    protected final void moved() {
        if (this.level != null) {
            this.level.blockEntityChanged(this.worldPosition);
        }
    }

    /**
     * @return how many links end on this ring (loaded connectors only)
     */
    public int countLinks() {
        if (this.level == null) {
            return 0;
        }
        int links = 0;
        for (final LinkConnectorBlockEntity connector : LinkRegistry.connectors(this.level)) {
            for (final Link link : connector.getLinks()) {
                if (LinkManager.endsOn(connector, link, this)) {
                    links++;
                }
            }
        }
        return links;
    }

    // ------------------------------------------------------------------------------------------------------------
    // flight computers of other mods
    // ------------------------------------------------------------------------------------------------------------

    private void tickComputer(final ServerLevel level) {
        final long time = level.getGameTime();
        if (time - this.steeredTime == 1) {
            final SubLevelPhysicsSystem system = SubLevelPhysicsSystem.get(level);
            if (system != null && system.getPaused()) {
                // nothing moves, no computer computes: the ring stays where it is
                this.steeredTime = time;
            }
        }
        final BlockPos computer = this.computerLink.computer(this.worldPosition);
        if (computer != null && (time + this.worldPosition.asLong()) % 20 == 0) {
            final FlightComputers computers = FlightComputers.get();
            if (computers != null && !computers.knows(level, computer, this.worldPosition)) {
                this.linkToComputer(null);
            }
        }
        final boolean nowSteered = this.isSteered();
        final boolean nowActive = this.computerLink.isActive(time);
        if (nowSteered != this.steered || nowActive != this.computerActive) {
            this.steered = nowSteered;
            this.computerActive = nowActive;
            this.setChanged();
            this.sendData();
        }
    }

    /**
     * The link of the rotor head, if it is on this ring (see {@link #linkedRing}).
     */
    public ComputerLink computerLink() {
        return this.computerLink;
    }

    /**
     * @param computer position of the computer, null to take the link away
     */
    public void linkToComputer(@Nullable final BlockPos computer) {
        this.computerLink.link(this.worldPosition, computer);
        this.setChanged();
        if (this.level != null && !this.level.isClientSide) {
            this.sendData();
        }
    }

    /**
     * @return the ring that stands for the rotor head this one belongs to: the lowest of the rings of its (lower) rotor; null for a
     * repeater ring with nothing to repeat
     */
    public @Nullable RingBlockEntity headRing() {
        return this;
    }

    /**
     * @return the thrust ring of the rotor head this ring belongs to
     */
    public abstract @Nullable UpperRingBlockEntity thrustRing();

    /**
     * @return the ring of this rotor head that is linked to a computer. That is the {@link #headRing}, or the thrust ring if it was
     * alone when it was linked.
     */
    public final @Nullable RingBlockEntity linkedRing() {
        final RingBlockEntity head = this.headRing();
        if (head == null || head.computerLink.isLinked()) {
            return head;
        }
        final UpperRingBlockEntity upper = head.thrustRing();
        return upper != null && upper.computerLink().isLinked() ? upper : null;
    }

    /**
     * @return whether the rotor head of this ring is linked to a computer
     */
    public final boolean isComputerLinked() {
        return FlightComputers.get() != null && this.linkedRing() != null;
    }

    /**
     * @return whether an input of this ring gets a signal. That goes before what a computer wants of the ring.
     */
    public abstract boolean hasSignal();

    /**
     * @return whether a flight computer sets this ring now
     */
    public boolean isSteered() {
        if (this.level == null || this.level.isClientSide) {
            return this.steered;
        }
        return this.level.getGameTime() - this.steeredTime <= 2;
    }

    /**
     * Called whenever a computer sets the ring.
     */
    protected void markSteered() {
        if (this.level != null) {
            this.steeredTime = this.level.getGameTime();
        }
    }

    /**
     * How far a computer moves the ring in a physics step: at once for the small corrections it makes all the time. The pitch that is set for
     * a full signal has no say in it.
     *
     * @param now     where the ring stands [deg]
     * @param wanted  where the computer wants it [deg]
     * @param fastest what can move it by at most in a tick (its shaft) [deg]
     */
    protected static double steered(final double now, final double wanted, final double fastest, final double timeStep) {
        final double most = Math.min(STEERED_SPEED, fastest * 20.0) * timeStep;
        return now + Math.max(-most, Math.min(most, wanted - now));
    }

    /**
     * What is missing before the computer moves anything. A computer that has just been placed is switched off, and once it is on it only
     * shows what it would do: nobody sees that on the rings.
     *
     * @return the end of the key of a text, null if the computer flies the craft, or nobody knows why it does not
     */
    public @Nullable String computerWaitsFor() {
        final BlockPos computer = this.computerLink.computer(this.worldPosition);
        final FlightComputers computers = FlightComputers.get();
        if (computer == null || computers == null || this.level == null || this.computerActive) {
            return null;
        }
        final FlightComputers.Idle idle = computers.idle(this.level, computer);
        if (idle != null) {
            return idle.name().toLowerCase(Locale.ROOT);
        }
        if (Sable.HELPER.getContaining(this) == null) {
            return "no_craft";
        }
        return this.getSpeed() == 0.0F ? "no_spin" : null;
    }

    protected void addComputerToTooltip(final List<Component> tooltip) {
        final BlockPos computer = this.computerLink.computer(this.worldPosition);
        final FlightComputers computers = FlightComputers.get();
        if (computers == null || this.level == null) {
            return;
        }
        if (computer != null) {
            final int number = computers.numberOf(this.level, computer, this.worldPosition);
            tooltip.add(Component.literal("     ").append((number > 0
                    ? Component.translatable(AeroSwashplate.MOD_ID + ".computer.linked_as", number)
                    : Component.translatable(AeroSwashplate.MOD_ID + ".computer.linked")).withStyle(ChatFormatting.GREEN)));
            final String missing = this.computerWaitsFor();
            if (missing != null) {
                tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".computer." + missing)
                        .withStyle(ChatFormatting.GOLD)));
            }
        }
        final RingBlockEntity linked = this.linkedRing();
        if (this.isSteered()) {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".computer.steers")
                    .withStyle(ChatFormatting.AQUA)));
        } else if (linked != null && linked.computerActive && this.hasSignal()) {
            tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".computer.signal_first")
                    .withStyle(ChatFormatting.GOLD)));
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // the rotor and the stack of rings
    // ------------------------------------------------------------------------------------------------------------

    /**
     * @return the rotor bearing on this shaft that reads this ring (directly next to it, or behind the upper ring)
     */
    public @Nullable RotorBlockEntity findBearing() {
        final Level level = this.getLevel();
        if (level == null) {
            return null;
        }
        final RotorBlockEntity known = this.bearing.get(level);
        if (known != null) {
            return known;
        }
        for (int distance = 1; distance <= 2; distance++) {
            for (final Direction.AxisDirection sign : Direction.AxisDirection.values()) {
                final Direction towards = Direction.fromAxisAndDirection(this.getAxis(), sign);
                final BlockEntity blockEntity = level.getBlockEntity(this.worldPosition.relative(towards, distance));
                if (blockEntity instanceof final RotorBlockEntity found) {
                    final RingStack rings = found.getRings();
                    if (rings != null && rings.contains(this)) {
                        return this.remember(this.bearing, found);
                    }
                }
            }
        }
        return null;
    }

    /**
     * Keeps for the rest of the tick what was found around this ring. (In a Ponder scene the blocks change while the time stands still.)
     *
     * @return the same
     */
    protected final <T extends BlockEntity> T remember(final Found<T> where, final T found) {
        return this.level == null || this.isVirtual() ? found : where.keep(this.level, found);
    }

    /**
     * @return the side of the block the rotor is on
     */
    public Direction towardsRotor() {
        final RotorBlockEntity bearing = this.findBearing();
        if (bearing != null) {
            final BlockPos diff = bearing.getBlockPos().subtract(this.worldPosition);
            final Direction direction = Direction.getNearest(diff.getX(), diff.getY(), diff.getZ());
            if (direction.getAxis() == this.getAxis()) {
                return direction;
            }
        }
        return this.defaultTowardsRotor();
    }

    /**
     * @return where the rotor is assumed to be without a bearing: the way the block was placed
     */
    protected Direction defaultTowardsRotor() {
        return AbstractRingBlock.rotorSide(this.getBlockState());
    }

    /**
     * @return where the turning ring (the one the links end on) sits at rest, from the middle of the block towards the
     * rotor [blocks]
     */
    public double restOffset() {
        return 0.0;
    }

    /**
     * How far the rotor turned about the positive axis of this block since it was assembled [rad]
     *
     * @param render on the client, from the smooth render poses
     */
    public double rotorTwist(final boolean render) {
        final RotorBlockEntity bearing = this.findBearing();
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
        return MastTurn.angle(relative, bearing.mastTurn(), new Vector3d(positive.getStepX(), positive.getStepY(), positive.getStepZ()));
    }

    /**
     * Where a link ends on the turning ring is noted as the rotor has it, about the positive axis among the blocks of the rotor. If the
     * craft was turned as blocks since the rotor was assembled (see {@link MastTurn}), that can be the negative axis among those of the
     * craft.
     *
     * @return 1 if the angles run the same way round on both, -1 if they do not
     */
    private int azimuthSense() {
        final RotorBlockEntity bearing = this.findBearing();
        return bearing == null || bearing.getHubFacing().getAxisDirection()
                == bearing.getBlockState().getValue(SwivelBearingBlock.FACING).getAxisDirection() ? 1 : -1;
    }

    /**
     * @param azimuth where on the turning ring a link ends [rad], as noted in the link (see {@link LinkEnd#azimuth()})
     * @param twist   rotor twist [rad], see {@link #rotorTwist(boolean)}
     * @return where that is now, about the positive axis of this block (see {@link #ringDirection}) [rad]
     */
    public double angleOf(final double azimuth, final double twist) {
        return this.azimuthSense() * azimuth + twist;
    }

    // ------------------------------------------------------------------------------------------------------------
    // ring geometry
    // ------------------------------------------------------------------------------------------------------------

    /**
     * Unit direction in the ring plane at an angle about the positive axis, in the block frame.
     */
    public Vector3d ringDirection(final double angle) {
        final double cos = Math.cos(angle);
        final double sin = Math.sin(angle);
        // (from the x axis for an upright shaft and from the y axis for the others, right-handed)
        return switch (this.getAxis()) {
            case X -> new Vector3d(0.0, cos, sin);
            case Y -> new Vector3d(cos, 0.0, -sin);
            case Z -> new Vector3d(-sin, cos, 0.0);
        };
    }

    /**
     * @return the tilt ring this ring is tilted by: itself, the one it rides on or the one it repeats
     */
    public abstract @Nullable SwashplateBlockEntity tiltRing();

    /**
     * How the ring stands, without the offset a repeater ring puts on it.
     *
     * @param partialTicks 1 for where the ring is, less for a frame between the last tick and this one
     */
    public abstract RingPlane basePlane(float partialTicks);

    /**
     * How the ring stands.
     *
     * @param partialTicks 1 for where the ring is, less for a frame between the last tick and this one
     */
    public final RingPlane plane(final float partialTicks) {
        return this.basePlane(partialTicks).raised(this.getFollowerOffset(partialTicks));
    }

    /**
     * How far the ring is moved towards the rotor at a direction (negative: away from the rotor) [blocks]
     */
    public final double ringLift(final Vector3dc directionInBlockFrame) {
        return this.plane(1.0f).at(directionInBlockFrame);
    }

    /**
     * @return the pitch this ring asks of the blades of its rotor, without the offset of a repeater ring
     */
    public abstract SwashplateState basePitchState();

    /**
     * @return the pitch this ring asks of the blades of its rotor. The blades get it through their links, from how the ring
     * stands ({@link #plane}): a link gives its blade {@code lift / RING_ARM} radians of pitch.
     */
    public final SwashplateState pitchState() {
        return basePitchState().plusCollective(this.getFollowerOffset());
    }

    /**
     * A repeater ring of the other rotor of a coaxial pair shifts this ring (its source) by the opposite of its own
     * differential. It renews this every tick.
     *
     * @param degrees collective pitch, positive moves the ring towards its rotor
     */
    public void setFollowerOffset(final double degrees) {
        this.followerOffset = degrees;
        this.drawnFollowerOffset.tick(degrees);
        this.followerOffsetTime = this.level != null ? this.level.getGameTime() : 0;
    }

    /**
     * @return the offset from a repeater ring [deg], 0 when no repeater follows this ring
     */
    public double getFollowerOffset() {
        return this.getFollowerOffset(1.0f);
    }

    protected double getFollowerOffset(final float partialTicks) {
        if (this.level == null || this.level.getGameTime() - this.followerOffsetTime > FOLLOWER_TIMEOUT) {
            return 0.0;
        }
        return this.drawnFollowerOffset.at(this.followerOffset, partialTicks);
    }

    /**
     * A value of the ring that changes from tick to tick, and what the client draws between two ticks
     */
    protected static final class Drawn {
        private double before = Double.NaN;
        private double now = Double.NaN;

        /** once per tick */
        void tick(final double value) {
            this.before = Double.isNaN(this.now) ? value : this.now;
            this.now = value;
        }

        double at(final double value, final float partialTicks) {
            return partialTicks >= 1.0f || Double.isNaN(this.now) ? value : this.before + (this.now - this.before) * partialTicks;
        }
    }

    /**
     * @param azimuth where on the turning ring the link ends [rad], see {@link #angleOf}
     * @param twist   rotor twist [rad], see {@link #rotorTwist(boolean)}
     * @return the joint on the ring, in the coordinates of the level or plot this block is in
     */
    public Vector3d ringPointLocal(final double azimuth, final double twist) {
        return this.ringPointLocal(azimuth, twist, this.restOffset(), 1.0f);
    }

    private Vector3d ringPointLocal(final double azimuth, final double twist, final double offset, final float partialTicks) {
        final Vector3d direction = this.ringDirection(this.angleOf(azimuth, twist));
        final double lift = this.plane(partialTicks).at(direction) + offset;
        final Direction towards = this.towardsRotor();
        return new Vector3d(this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.5, this.worldPosition.getZ() + 0.5)
                .fma(RING_RADIUS, direction)
                .add(towards.getStepX() * lift, towards.getStepY() * lift, towards.getStepZ() * lift);
    }

    /**
     * @return where the joint was before the rings got their casing on one end (version 0.1.0 and older): in the middle
     * of the block. Links made then are fitted to the new joint once, see
     * {@link LinkConnectorBlockEntity}.
     */
    public Vector3d legacyRingPointWorld(final double azimuth) {
        final Level level = this.getLevel();
        final Vector3d local = this.ringPointLocal(azimuth, this.rotorTwist(false), 0.0, 1.0f);
        return level == null ? local : LinkManager.toWorld(level, this.worldPosition, local, false);
    }

    /**
     * @return world position of the joint at {@code azimuth} on the turning ring
     */
    public Vector3d ringPointWorld(final double azimuth, final boolean render) {
        final Level level = this.getLevel();
        final float partialTicks = render && level != null && level.isClientSide ? LinkClientHelper.partialTicks() : 1.0f;
        final Vector3d local = this.ringPointLocal(azimuth, this.rotorTwist(render), this.restOffset(), partialTicks);
        return level == null ? local : LinkManager.toWorld(level, this.worldPosition, local, render);
    }

    /**
     * The joint at {@code azimuth} on the turning ring, in the plot of the rotor of this ring's bearing, as it is
     * with the rotor sitting exactly on its bearing. The rotor of a loaded bearing is pushed a little off its bearing
     * and lags behind it while it turns; the blades follow the ring as if it were not.
     *
     * @param hubPos the block of the rotor plot that sits on the bearing (the hub)
     * @return {@code null} without an assembled bearing
     */
    public @Nullable Vector3d ringPointInRotor(final double azimuth, final BlockPos hubPos) {
        final RotorBlockEntity bearing = this.findBearing();
        if (bearing == null || !bearing.isAssembled()) {
            return null;
        }
        final double twist = this.rotorTwist(false);
        final Vector3d point = this.ringPointLocal(azimuth, twist);
        final BlockPos center = bearing.getBlockPos();
        point.sub(center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5);
        final Direction positive = Direction.fromAxisAndDirection(this.getAxis(), Direction.AxisDirection.POSITIVE);
        new Quaterniond().rotateAxis(-twist, positive.getStepX(), positive.getStepY(), positive.getStepZ()).transform(point);
        bearing.mastTurn().transformInverse(point);
        return point.add(hubPos.getX() + 0.5, hubPos.getY() + 0.5, hubPos.getZ() + 0.5);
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
        return this.azimuthSense() * (Math.atan2(local.dot(v), local.dot(u)) - this.rotorTwist(false));
    }

    // ------------------------------------------------------------------------------------------------------------

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putUUID("RingId", this.ringId);
        if (this.formerRingId != null) {
            tag.putUUID("FormerRingId", this.formerRingId);
        }
        this.computerLink.write(tag);
        if (clientPacket) {
            tag.putBoolean("Steered", this.steered);
            tag.putBoolean("ComputerActive", this.computerActive);
        }
    }

    /**
     * Gives the data of a ring that is copied its own id, the one the links of the copy get, too.
     *
     * @return the same data
     */
    public static CompoundTag copied(final CompoundTag tag, final CopyMap copy) {
        copy.rename(tag, "RingId");
        tag.remove("FormerRingId");
        return tag;
    }

    @Override
    protected void read(final CompoundTag saved, final HolderLookup.Provider registries, final boolean clientPacket) {
        final CopyMap copy = clientPacket ? null : Blueprints.placing();
        final CompoundTag tag = copy != null ? copied(saved.copy(), copy) : saved;
        super.read(tag, registries, clientPacket);
        if (!clientPacket) {
            this.settleTicks = SETTLE_TICKS;
        }
        if (tag.hasUUID("RingId")) {
            final UUID read = tag.getUUID("RingId");
            if (!read.equals(this.ringId) && this.level != null && this.registered) {
                LinkRegistry.remove(this.level, this.ringId, this.worldPosition);
                this.registered = false;
            }
            this.ringId = read;
        }
        this.formerRingId = tag.hasUUID("FormerRingId") ? tag.getUUID("FormerRingId") : null;
        this.computerLink.read(tag);
        if (clientPacket) {
            this.steered = tag.getBoolean("Steered");
            this.computerActive = tag.getBoolean("ComputerActive");
        }
    }
}
