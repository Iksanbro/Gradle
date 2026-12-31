package io.github.iksanbro.aeroswashplate.content.analog;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlock;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.foundation.ControllerLevels;
import io.github.iksanbro.aeroswashplate.foundation.EarlyTicks;
import io.github.iksanbro.aeroswashplate.foundation.Figures;
import io.github.iksanbro.aeroswashplate.foundation.FrequencyInputs;
import io.github.iksanbro.aeroswashplate.foundation.HullTurning;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollValueBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import io.github.iksanbro.aeroswashplate.foundation.PlateLinks;
import io.github.iksanbro.aeroswashplate.foundation.QuarterTurns;
import io.github.iksanbro.aeroswashplate.foundation.RingLinkBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.Saved;
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Compact analog swivel bearing: a swivel bearing of Simulated whose angle is set by redstone instead of a cogwheel.
 * <p>
 * Two opposite faces take a signal each, directly, through a frequency of their own (two items, like Create's redstone
 * link), or any percentage from a controller of another mod ({@link PercentInputs}), whichever is stronger. The difference of
 * the two signals sets the angle, in proportion, towards the face with the stronger one ({@link AnalogBearingBlock} tells
 * which faces and which way that is); equal signals bring it back.
 * <p>
 * It assembles when a signal starts to turn it (like a swivel bearing does when its cogwheel starts turning), or with an
 * empty hand. The angle changes smoothly ({@link AnalogTravel}), and the joint of the physics engine turns what is on the
 * bearing: on a craft the craft gets the counter-torque.
 */
public class AnalogBearingBlockEntity extends SwivelBearingBlockEntity implements FrequencyInputs, PercentInputs {
    private static final BehaviourType<?> RANGE_TYPE = new BehaviourType<>("aeroswashplate_analog_range");
    private static final BehaviourType<?> SPEED_TYPE = new BehaviourType<>("aeroswashplate_analog_speed");
    private static final BehaviourType<?>[] LINK_TYPES = {
            new BehaviourType<>("aeroswashplate_analog_link_positive"), new BehaviourType<>("aeroswashplate_analog_link_negative")};

    /**
     * The speed setting counts in steps of this many degrees per second
     */
    private static final int SPEED_STEP = 10;
    /**
     * Ticks a bearing loaded from disk holds the signals it was saved with: right after a chunk is loaded (or the world is
     * joined again) the redstone links are not all back yet, and what is on the bearing would swing back and forth
     */
    private static final int SETTLE_TICKS = 20;

    // assigned from addBehaviours (called by the super constructor): no field initializers!
    private KeyedScrollValueBehaviour range;
    private KeyedScrollValueBehaviour speed;
    private RingLinkBehaviour[] links;
    private int[] wireless;

    private final EarlyTicks earlyTicks = new EarlyTicks();
    private int settleTicks;
    /**
     * Whether this block entity was loaded from saved data
     */
    private boolean loaded;
    /**
     * The redstone signals: of the face that turns the plate by a positive angle, of the opposite one
     */
    private final int[] signals = new int[2];
    /**
     * What controllers of other mods give to the two, and whether they gave something else since the last tick
     */
    private final ControllerLevels controllers = new ControllerLevels(2);
    private boolean controllersChanged;
    /**
     * Where the mark of the plate is taken to, from the rest mark, right-handed about the facing: now, a tick ago [deg],
     * and how far it moved in the last tick
     */
    private double angle;
    private double lastAngle;
    private double rate;
    /**
     * Where the mark is on the plate, in the blocks of the plate, and which plate that was. The bearing and what is on it
     * are assembled into sub-levels (or put back into the world) one without the other, and their blocks can get turned.
     */
    private @Nullable Direction plateMark;
    private @Nullable UUID markedLoad;
    private @Nullable BlockPos markedPlate;
    /**
     * How what is on the bearing is turned when it goes back to its place, see {@link #turnOfLoad}
     */
    private Rotation turnOfLoad = Rotation.NONE;
    /**
     * While the tooltip is put together, see {@link #getExtraKinetics}
     */
    private boolean describing;

    public AnalogBearingBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        // the signals always hold the angle: no locking setting
        final ScrollOptionBehaviour<LockingSetting> locking = ((SwivelBearingBlockEntityAccessor) this).aeroswashplate$getLockedDefaultOption();
        locking.value = LockingSetting.LOCKED_ALWAYS.ordinal();
        behaviours.remove(locking);

        this.range = new KeyedScrollValueBehaviour(Component.translatable(AeroSwashplate.MOD_ID + ".analog_bearing.range"), this,
                AnalogBearingSlot.panel(6, 4.5, 0.35f), RANGE_TYPE, "AnalogRange");
        this.range.between(1, 180);
        this.range.value = 90;
        this.range.withFormatter(v -> v + "°");
        this.range.marked(15, Component.literal("°"));
        behaviours.add(this.range);

        this.speed = new KeyedScrollValueBehaviour(Component.translatable(AeroSwashplate.MOD_ID + ".analog_bearing.speed"), this,
                AnalogBearingSlot.panel(6, 11.5, 0.35f), SPEED_TYPE, "AnalogSpeed");
        this.speed.between(1, 36);
        this.speed.value = 18;
        this.speed.withFormatter(v -> String.valueOf(v * SPEED_STEP));
        this.speed.marked(9, Component.translatable(AeroSwashplate.MOD_ID + ".analog_bearing.per_second"));
        behaviours.add(this.speed);

        // on the faces with the signals, left and right of the gauge
        this.wireless = new int[2];
        this.links = new RingLinkBehaviour[2];
        for (int port = 0; port < 2; port++) {
            final int input = port;
            this.links[port] = new RingLinkBehaviour(this, LINK_TYPES[port], port == 0 ? "LinkPositive" : "LinkNegative",
                    AnalogBearingSlot.input(6, 3, 0.28f, port == 0), AnalogBearingSlot.input(6, 13, 0.28f, port == 0),
                    strength -> this.wireless[input] = strength);
            behaviours.add(this.links[port]);
        }
    }

    @Override
    public List<RingLinkBehaviour> frequencyInputs() {
        for (int port = 0; port < 2; port++) {
            this.links[port].titled(Component.translatable(AeroSwashplate.MOD_ID + ".frequency.side", sideName(this.inputSide(port))));
        }
        return List.of(this.links);
    }

    // ------------------------------------------------------------------------------------------------------------
    // signals
    // ------------------------------------------------------------------------------------------------------------

    /**
     * @param port 0: the face whose signal turns the plate by a positive angle, 1: the opposite one
     */
    public Direction inputSide(final int port) {
        final Direction positive = AnalogBearingBlock.positiveSide(this.getBlockState());
        return port == 0 ? positive : positive.getOpposite();
    }

    /**
     * @return the redstone signal a face gets, directly or through its frequency (see {@link #inputSide})
     */
    public int getSignal(final int port) {
        return this.signals[port];
    }

    @Override
    public ControllerLevels controllerLevels() {
        return this.controllers;
    }

    @Override
    public void onControllerLevels() {
        this.controllersChanged = true;
        this.setChanged();
    }

    @Override
    public int inputOn(final Direction side) {
        return side == this.inputSide(0) ? 0 : side == this.inputSide(1) ? 1 : -1;
    }

    @Override
    public int opposite(final int input) {
        return 1 - input;
    }

    @Override
    public int redstoneOf(final int input) {
        return this.signals[input];
    }

    public RingLinkBehaviour getLink(final int port) {
        return this.links[port];
    }

    /**
     * @return the angle the signals ask for, from the rest mark, right-handed about the facing [deg]
     */
    public double wantedAngle() {
        return AnalogTravel.wanted(this.levelOf(0), this.levelOf(1), this.range.getValue());
    }

    /**
     * @return whether the signals changed
     */
    private boolean readSignals(final Level level) {
        if (this.settleTicks > 0) {
            this.settleTicks--;
            return false;
        }
        boolean changed = false;
        for (int port = 0; port < 2; port++) {
            final Direction side = this.inputSide(port);
            final int signal = Math.max(level.getSignal(this.worldPosition.relative(side), side), this.wireless[port]);
            if (this.signals[port] != signal) {
                this.signals[port] = signal;
                changed = true;
            }
        }
        return changed;
    }

    // ------------------------------------------------------------------------------------------------------------
    // turning
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public void onLoad() {
        super.onLoad();
        EarlyTicks.registerActor(this);
    }

    /**
     * Once per tick on a craft, before Sable moves it: what is on a bearing that was just loaded is held from the first
     * moment (see {@link EarlyTicks}).
     */
    @Override
    public void sable$tick(final ServerSubLevel craft) {
        this.tickEarly();
    }

    private void tickEarly() {
        if (this.level != null && !this.level.isClientSide && !this.isRemoved() && this.isAssembled() && !this.assembleNextTick) {
            this.earlyTicks.tickEarly(this.level.getGameTime(), this::tick);
        }
    }

    @Override
    public void tick() {
        this.earlyTicks.ticked();
        final Level level = this.getLevel();
        if (level == null || level.isClientSide) {
            super.tick();
            if (level != null && this.isVirtual()) {
                // in a Ponder scene: there is no server and no physics
                this.readSignals(level);
                this.travel();
            }
            return;
        }

        PlateLinks.letGoOfForeignPlate(this, this.loaded);
        final boolean redstoneChanged = this.readSignals(level);
        if (this.tickControllers(level.getGameTime(), redstoneChanged)) {
            this.setChanged();
            this.sendData();
        }
        if (redstoneChanged || this.controllersChanged) {
            this.controllersChanged = false;
            if (!this.isAssembled() && this.levelOf(0) != this.levelOf(1)
                    && !level.getBlockState(this.worldPosition.relative(this.facing())).canBeReplaced()) {
                this.assembleNextTick = true;
            }
        }

        super.tick();

        if (!this.isAssembled()) {
            this.angle = 0.0;
            this.lastAngle = 0.0;
            this.rate = 0.0;
            this.plateMark = null;
            this.markedLoad = null;
            this.markedPlate = null;
            return;
        }
        PlateLinks.claimPlate(this);
        this.lastAngle = this.angle;
        final SubLevelPhysicsSystem system = SubLevelPhysicsSystem.get(level);
        if (system != null && !system.getPaused()) {
            this.travel();
            if (this.angle != this.lastAngle) {
                PlateLinks.wakeUp(this);
                this.setChanged();
            }
        }
        this.aim();
    }

    /**
     * One tick on the way to the angle the signals ask for
     */
    private void travel() {
        final double wanted = this.wantedAngle();
        this.rate = AnalogTravel.step(this.angle, this.rate, wanted, this.speed.getValue() * SPEED_STEP / 20.0);
        this.angle += this.rate;
        if (AnalogTravel.isThere(this.angle, wanted)) {
            this.angle = wanted;
        }
    }

    private Direction facing() {
        return this.getBlockState().getValue(SwivelBearingBlock.FACING);
    }

    /**
     * Tells the joint where to turn the plate.
     */
    private void aim() {
        final double offset = this.jointOffset();
        final SwivelBearingBlockEntityAccessor self = (SwivelBearingBlockEntityAccessor) this;
        self.aeroswashplate$setLastTargetAngle(Mth.wrapDegrees(this.lastAngle + offset));
        self.aeroswashplate$setTargetAngle(Mth.wrapDegrees(this.angle + offset));
    }

    /**
     * Called in every physics step by the plate.
     */
    @Override
    public void updateServoCoefficients() {
        if (this.level != null && !this.level.isClientSide && this.isAssembled() && this.getPlatePos() != null) {
            // on the ground nothing else tells a bearing that was just loaded that the physics is running
            this.tickEarly();
            // (the blocks may have been turned since the last tick)
            this.aim();
        }
        super.updateServoCoefficients();
    }

    /**
     * In every physics step while the bearing is on a craft. What is on it can be put back into the world: the joint then
     * turns the craft, and as a plate in the world is not called by the physics, the bearing is.
     */
    @Override
    public void sable$physicsTick(final ServerSubLevel craft, final RigidBodyHandle handle, final double timeStep) {
        if (!this.isAssembled() || this.level == null) {
            return;
        }
        if (this.getSubLevelID() == null) {
            this.updateServoCoefficients();
            return;
        }
        final SubLevelContainer container = SubLevelContainer.getContainer(this.level);
        if (container != null && container.getSubLevel(this.getSubLevelID()) instanceof final ServerSubLevel load && !load.isRemoved()) {
            HullTurning.join(craft);
            HullTurning.join(load);
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // the marks
    // ------------------------------------------------------------------------------------------------------------

    /**
     * The joint measures its angle between a direction on the bearing and one on the plate that only depend on where the
     * two face. The angle of this bearing is that between the marks, which turn with the blocks: a craft that lands turned
     * by 90 degrees and is put back into the world there leaves what is on the bearing where it was.
     *
     * @return angle of the joint with the two marks on each other [deg]
     */
    private double jointOffset() {
        final BlockState plate = this.plateState();
        if (plate == null) {
            return 0.0;
        }
        this.followPlate(plate);
        final Direction facing = this.facing();
        final Direction plateFacing = plate.getValue(SwivelBearingPlateBlock.FACING);
        return 90.0 * (QuarterTurns.between(facing, QuarterTurns.jointZero(facing), AnalogBearingBlock.mark(this.getBlockState()))
                - QuarterTurns.between(plateFacing, QuarterTurns.jointZero(plateFacing), this.plateMark));
    }

    private @Nullable BlockState plateState() {
        if (this.level == null || this.getPlatePos() == null) {
            return null;
        }
        final BlockState state = this.level.getBlockState(this.getPlatePos());
        return state.getBlock() instanceof SwivelBearingPlateBlock ? state : null;
    }

    /**
     * Finds the mark on the plate: where the rest mark is when the bearing assembles. If the blocks of the plate were moved
     * (into another craft, back into the world), it is where the plate stands at the angle it is held at.
     */
    private void followPlate(final BlockState plate) {
        if (this.plateMark != null && Objects.equals(this.markedLoad, this.getSubLevelID())
                && Objects.equals(this.markedPlate, this.getPlatePos())) {
            return;
        }
        if (this.plateMark == null) {
            this.plateMark = AnalogBearingBlock.mark(this.getBlockState());
        } else {
            final Direction facing = this.facing();
            final Vector3d mark = vector(AnalogBearingBlock.mark(this.getBlockState()))
                    .rotateAxis(Math.toRadians(this.angle), facing.getStepX(), facing.getStepY(), facing.getStepZ());
            this.loadOrientation().transformInverse(this.craftOrientation().transform(mark));
            final Direction.Axis axis = plate.getValue(SwivelBearingPlateBlock.FACING).getAxis();
            double best = Double.NEGATIVE_INFINITY;
            for (final Direction direction : Direction.values()) {
                final double fit = mark.dot(vector(direction));
                if (direction.getAxis() != axis && fit > best) {
                    best = fit;
                    this.plateMark = direction;
                }
            }
        }
        this.markedLoad = this.getSubLevelID();
        this.markedPlate = this.getPlatePos();
        this.setChanged();
        this.sendData();
    }

    @Override
    public void disassemble() {
        this.turnOfLoad = this.findTurnOfLoad();
        super.disassemble();
    }

    /**
     * @return the turn that brings the mark of the plate back to the rest mark, in quarter turns of the blocks: what is on the bearing was
     * not turned when the blocks of the craft were
     */
    private Rotation findTurnOfLoad() {
        final BlockState plate = this.plateState();
        if (plate != null) {
            this.followPlate(plate);
            for (final Rotation rotation : Rotation.values()) {
                if (rotation.rotate(plate.getValue(SwivelBearingPlateBlock.FACING)) == this.facing()
                        && rotation.rotate(this.plateMark) == AnalogBearingBlock.mark(this.getBlockState())) {
                    return rotation;
                }
            }
        }
        return Rotation.NONE;
    }

    /**
     * Asked for when the plate is already gone.
     */
    public Rotation turnOfLoad() {
        return this.turnOfLoad;
    }

    private static Vector3d vector(final Direction direction) {
        return new Vector3d(direction.getStepX(), direction.getStepY(), direction.getStepZ());
    }

    private Quaterniondc craftOrientation() {
        final SubLevel craft = Sable.HELPER.getContaining(this);
        return craft != null ? craft.logicalPose().orientation() : new Quaterniond();
    }

    private Quaterniondc loadOrientation() {
        final SubLevelContainer container = SubLevelContainer.getContainer(this.level);
        final SubLevel load = container != null && this.getSubLevelID() != null ? container.getSubLevel(this.getSubLevelID()) : null;
        return load != null ? load.logicalPose().orientation() : new Quaterniond();
    }

    /**
     * @return the angle between the marks as the bodies stand [deg], {@code NaN} if it is not assembled
     */
    public double standingAngle() {
        return this.angleBetween(this.craftOrientation(), this.loadOrientation());
    }

    /**
     * @param craft orientation of what the bearing sits on
     * @param load  orientation of what is on the bearing
     * @return the angle from the rest mark to the mark of the plate, right-handed about the facing [deg]
     */
    public double angleBetween(final Quaterniondc craft, final Quaterniondc load) {
        if (!this.isAssembled() || this.plateMark == null) {
            return Double.NaN;
        }
        final Vector3d rest = craft.transform(vector(AnalogBearingBlock.mark(this.getBlockState())));
        final Vector3d axis = craft.transform(vector(this.facing()));
        final Vector3d mark = load.transform(vector(this.plateMark));
        return Math.toDegrees(Math.atan2(rest.cross(mark, new Vector3d()).dot(axis), rest.dot(mark)));
    }

    /**
     * @return where the signals took the plate until now, from the rest mark, right-handed about the facing [deg]
     */
    public double getAngle() {
        return this.angle;
    }

    // ------------------------------------------------------------------------------------------------------------

    @Override
    public float propagateRotationTo(final KineticBlockEntity target, final BlockState stateFrom, final BlockState stateTo,
                                     final BlockPos diff, final boolean connectedViaAxes, final boolean connectedViaCogs) {
        if (PlateLinks.isForeignPlate(target, this.getPlatePos())) {
            return 0.0f;
        }
        return super.propagateRotationTo(target, stateFrom, stateTo, diff, connectedViaAxes, connectedViaCogs);
    }

    @Override
    public boolean isCustomConnection(final KineticBlockEntity other, final BlockState state, final BlockState otherState) {
        return !PlateLinks.isForeignPlate(other, this.getPlatePos()) && super.isCustomConnection(other, state, otherState);
    }

    @Override
    public boolean addToGoggleTooltip(final List<Component> tooltip, final boolean isPlayerSneaking) {
        this.describing = true;
        try {
            super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        } finally {
            this.describing = false;
        }
        tooltip.add(Component.literal("    ").append(text("title").withStyle(ChatFormatting.WHITE)));
        for (int port = 0; port < 2; port++) {
            line(tooltip, this.describe(this.inputSide(port), port), ChatFormatting.GRAY);
        }
        final double wanted = this.wantedAngle();
        if (wanted == 0.0) {
            line(tooltip, text("level"), ChatFormatting.GRAY);
        } else {
            line(tooltip, text("wanted", Figures.degrees(Math.abs(wanted)), sideName(this.inputSide(wanted > 0.0 ? 0 : 1))), ChatFormatting.GRAY);
        }
        final double stands = this.standingAngle();
        if (this.isAssembled() && !Double.isNaN(stands)) {
            line(tooltip, text("stands", Figures.degrees(Math.abs(stands))), ChatFormatting.GRAY);
        } else if (!this.isAssembled()) {
            line(tooltip, text("not_assembled"), ChatFormatting.GOLD);
        }
        return true;
    }

    private static MutableComponent text(final String key, final Object... values) {
        return Component.translatable(AeroSwashplate.MOD_ID + ".analog_bearing." + key, values);
    }

    private static void line(final List<Component> tooltip, final MutableComponent text, final ChatFormatting color) {
        tooltip.add(Component.literal("     ").append(text.withStyle(color)));
    }

    private static Component sideName(final Direction side) {
        return Component.translatable(AeroSwashplate.MOD_ID + ".direction." + side.getName());
    }

    /**
     * @return the cogwheel of a swivel bearing. This block has none to be seen, so the goggles do not tell about it.
     */
    @Override
    public @Nullable KineticBlockEntity getExtraKinetics() {
        return this.describing ? null : super.getExtraKinetics();
    }

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putIntArray("AnalogSignals", this.signals);
        PercentInputs.write(this.controllers, tag, clientPacket);
        tag.putDouble("AnalogAngle", this.angle);
        tag.putDouble("AnalogRate", this.rate);
        if (this.plateMark != null) {
            tag.putInt("PlateMark", this.plateMark.get3DDataValue());
            if (this.markedLoad != null) {
                tag.putUUID("MarkedLoad", this.markedLoad);
            }
            if (this.markedPlate != null) {
                tag.put("MarkedPlate", NbtUtils.writeBlockPos(this.markedPlate));
            }
        }
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        final SwivelBearingBlockEntityAccessor self = (SwivelBearingBlockEntityAccessor) this;
        self.aeroswashplate$setTargetAngle(Saved.sound(self.aeroswashplate$getTargetAngle(), 360.0));
        final int[] read = tag.getIntArray("AnalogSignals");
        System.arraycopy(read, 0, this.signals, 0, Math.min(read.length, this.signals.length));
        PercentInputs.read(this.controllers, tag, clientPacket);
        this.angle = Saved.number(tag, "AnalogAngle", 360.0);
        this.lastAngle = this.angle;
        this.rate = Saved.number(tag, "AnalogRate", 360.0);
        this.plateMark = tag.contains("PlateMark") ? Direction.from3DDataValue(tag.getInt("PlateMark")) : null;
        this.markedLoad = tag.hasUUID("MarkedLoad") ? tag.getUUID("MarkedLoad") : null;
        this.markedPlate = NbtUtils.readBlockPos(tag, "MarkedPlate").orElse(null);
        if (!clientPacket) {
            this.settleTicks = SETTLE_TICKS;
            this.loaded = true;
        }
    }
}
