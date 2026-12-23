package io.github.iksanbro.aeroswashplate.content.compact;

import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import dev.simulated_team.simulated.content.entities.honey_glue.HoneyGlueEntity;
import dev.simulated_team.simulated.index.SimSoundEvents;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.rotor.SwivelPropellerBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.mixin.SimAssemblyHelperInvoker;
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Compact rotor bearing.
 * <ul>
 *     <li>A shaft runs straight through the bearing along its axis (both ends) and keeps turning whatever is behind.</li>
 *     <li>The same shaft turns the rotor: the rotor follows the angle of the shaft, like a swivel bearing follows its
 *     cogwheel. The bearing assembles when the shaft starts turning (or with an empty hand).</li>
 *     <li>The rotor is everything attached to the four other sides. Its hub has shaft connections on those sides that
 *     pass the rotation on into the rotor, to shafts or bearings (e.g. blade pitch bearings) pointing at it.</li>
 *     <li>Aerodynamics, swashplate (on either end of the shaft) and blade pitch bearings work like on the
 *     {@link SwivelPropellerBearingBlockEntity swivel propeller bearing}.</li>
 * </ul>
 * Internally it is a swivel bearing whose link plate, the {@link CompactRotorHubBlock hub}, sits in the rotor at the
 * place of the bearing itself, exactly like Simulated does it.
 */
public class CompactRotorBearingBlockEntity extends SwivelPropellerBearingBlockEntity {
    /**
     * How fast the rotor follows a change of the shaft speed: from standstill to the speed of the shaft, or from that speed
     * to a stop, in this many ticks. A rotor that jumped to full speed in one tick would be yanked by its stiff servo, and
     * the physics would not do that alike for the two rotors of a coaxial pair: the craft would get a kick. Real rotors spin
     * up gently.
     */
    private static final double SPIN_UP_TICKS = 20.0;
    /**
     * Speed the rotor is driven at now [RPM], following the shaft
     */
    private double rotorSpeed;
    /**
     * The shaft speed it follows, and by how much it changes its own in a tick to get there [RPM]
     */
    private float followed = Float.NaN;
    private double change;
    /**
     * How far the rotor hangs behind the angle its servo turns it to [deg]
     */
    private double servoLag;
    /**
     * Just loaded: the servo goes on from where the rotor stands, see {@link #resumeServo}
     */
    private boolean resume;
    /**
     * While the tooltip is put together, see {@link #getExtraKinetics}
     */
    private boolean describing;

    public CompactRotorBearingBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        // the rotor always holds the angle of the shaft: no locking setting
        final ScrollOptionBehaviour<SwivelBearingBlockEntity.LockingSetting> locking =
                ((SwivelBearingBlockEntityAccessor) this).aeroswashplate$getLockedDefaultOption();
        if (locking != null) {
            locking.setValue(SwivelBearingBlockEntity.LockingSetting.LOCKED_ALWAYS.ordinal());
            behaviours.remove(locking);
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // driven by the shaft
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        if (this.level != null && !this.level.isClientSide && this.isAssembled()) {
            this.resumeServo();
        }
        super.tick();

        final Level level = this.getLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        if (!this.isAssembled()) {
            this.resume = false;
            this.rotorSpeed = 0.0;
            this.followed = Float.NaN;
            return;
        }
        this.claimHub(level);
        final SubLevelPhysicsSystem system = SubLevelPhysicsSystem.get(level);
        if (system != null && system.getPaused()) {
            return;
        }

        // Not limited like the cogwheel of a swivel bearing: the rotor keeps up with any shaft speed of Create
        final SwivelBearingBlockEntityAccessor self = (SwivelBearingBlockEntityAccessor) this;
        final float shaft = this.getSpeed();
        if (shaft != this.followed) {
            // (by the faster of the two: a shaft that stops takes its rotor along, which else would carry the craft on)
            this.change = Math.max(1.0, Math.max(Math.abs(shaft), Math.abs(this.rotorSpeed)) / SPIN_UP_TICKS);
            this.followed = shaft;
        }
        this.rotorSpeed += Math.max(-this.change, Math.min(this.change, shaft - this.rotorSpeed));
        final double speed = this.rotorSpeed;
        if (speed == 0.0) {
            return;
        }

        // the rotor turns with the shaft: right-handed about the positive axis for positive speed, like Create renders it
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final double step = convertToAngular((float) speed) * facing.getAxisDirection().getStep();
        self.aeroswashplate$setTargetAngle((self.aeroswashplate$getTargetAngle() + step) % 360.0);
        this.wakeUp(level);
    }

    /**
     * A craft can be saved between the tick of its blocks and the step that moves it: the angle the servo turns the rotor to
     * was then a tick ahead of the rotor (77 degrees at 256 RPM), and after loading the rotor raced after it, with three
     * times the thrust for a moment. A rotor that was just loaded goes on from the angle it stands at.
     */
    private void resumeServo() {
        final double angle = this.rotorAngleDegrees();
        if (Double.isNaN(angle)) {
            return;
        }
        final SwivelBearingBlockEntityAccessor self = (SwivelBearingBlockEntityAccessor) this;
        if (this.resume) {
            this.resume = false;
            self.aeroswashplate$setTargetAngle((angle + this.servoLag) % 360.0);
        } else {
            this.servoLag = Mth.wrapDegrees(self.aeroswashplate$getTargetAngle() - angle);
        }
    }

    /**
     * @return the spin the drive gives the rotor, about the bearing facing [rad/s]
     */
    @Override
    protected double drivenSpinRate() {
        if (!this.isAssembled()) {
            return Double.NaN;
        }
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        return Math.toRadians(convertToAngular((float) this.rotorSpeed) * facing.getAxisDirection().getStep() * 20.0);
    }

    /**
     * The hub of the rotor calls this bearing in every physics step to set its servo. A rotor that is removed while its
     * bearing stays (the sub-level destroyed, a test area cleared) leaves its place in the plots of Sable to the next
     * new rotor, and the hub of that rotor could end up calling the old bearing: the new rotor never turned. The bearing
     * makes sure that the hub of its own rotor calls it.
     */
    private void claimHub(final Level level) {
        final BlockPos platePos = this.getPlatePos();
        if (platePos == null || this.getSubLevelID() == null
                || !(level.getBlockEntity(platePos) instanceof final SwivelBearingPlateBlockEntity plate)
                || !(Sable.HELPER.getContaining(plate) instanceof final ServerSubLevel rotor)
                || !this.getSubLevelID().equals(rotor.getUniqueId())) {
            return;
        }
        plate.setParent(this);
        // a hub whose plot came back from disk does not tick at once
        if (plate instanceof final CompactRotorHubBlockEntity hub) {
            hub.tickEarly();
        }
    }

    private void wakeUp(final Level level) {
        if (!(level instanceof final ServerLevel serverLevel) || this.getSubLevelID() == null) {
            return;
        }
        final ServerSubLevelContainer container = SubLevelContainer.getContainer(serverLevel);
        if (container == null || !(container.getSubLevel(this.getSubLevelID()) instanceof final ServerSubLevel rotor)) {
            return;
        }
        final PhysicsPipeline pipeline = container.physicsSystem().getPipeline();
        pipeline.wakeUp(rotor);
        if (Sable.HELPER.getContaining(this) instanceof final ServerSubLevel body) {
            pipeline.wakeUp(body);
        }
    }

    @Override
    public void onSpeedChanged(final float previousSpeed) {
        super.onSpeedChanged(previousSpeed);
        // like the cogwheel of a swivel bearing: a shaft that starts turning assembles the rotor
        if (this.level != null && !this.level.isClientSide && this.getSpeed() != 0.0f && !this.isAssembled()) {
            this.assembleNextTick = true;
        }
    }

    @Override
    public float calculateStressApplied() {
        // the load is on the shaft (a swivel bearing has it on its cogwheel)
        final float impact = (float) BlockStressValues.getImpact(this.getBlockState().getBlock());
        this.lastStressApplied = impact;
        return impact;
    }

    // ------------------------------------------------------------------------------------------------------------
    // assembly
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public void assemble() {
        if (!(this.getLevel() instanceof final ServerLevel level)) {
            return;
        }
        final BlockPos pos = this.getBlockPos();
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);

        final ServerSubLevel subLevel;
        final BlockPos offset;
        try {
            final CompactAssemblyContraption contraption = new CompactAssemblyContraption(pos, facing.getAxis());
            for (final Direction side : sides(facing)) {
                final BlockPos start = pos.relative(side);
                if (!level.getBlockState(start).isAir() && !contraption.getBlocks().contains(start)) {
                    contraption.searchMovedStructure(level, start);
                }
            }
            final Collection<BlockPos> blocks = contraption.getBlocks();
            if (blocks.isEmpty()) {
                throw new AssemblyException(Component.translatable(AeroSwashplate.MOD_ID + ".compact_rotor_bearing.nothing_attached"));
            }

            // the same steps as Simulated's assembly of a single structure
            final BoundingBox3i bounds = BoundingBox3i.from(blocks);
            final List<SuperGlueEntity> glues = new ArrayList<>(contraption.getGlues());
            final List<HoneyGlueEntity> honeyGlues = new ArrayList<>(contraption.getHoneyGlues());
            final List<AABB> contraptionGlue = new ObjectArrayList<>();
            SimAssemblyHelperInvoker.aeroswashplate$disassembleCreateContraptions(level, bounds, blocks, true, contraptionGlue);

            final BlockPos first = blocks.iterator().next();
            subLevel = SubLevelAssemblyHelper.assembleBlocks(level, first, blocks, bounds);
            if (subLevel == null) {
                throw new AssemblyException(Component.translatable(AeroSwashplate.MOD_ID + ".compact_rotor_bearing.nothing_attached"));
            }
            offset = subLevel.getPlot().getCenterBlock().subtract(first);

            final Vec3 move = Vec3.atLowerCornerOf(offset);
            for (final AABB box : contraptionGlue) {
                level.addFreshEntity(new SuperGlueEntity(level, box.move(move)));
            }
            for (final SuperGlueEntity glue : glues) {
                glue.remove(Entity.RemovalReason.KILLED);
                level.addFreshEntity(new SuperGlueEntity(level, glue.getBoundingBox().move(move)));
            }
            for (final HoneyGlueEntity glue : honeyGlues) {
                glue.remove(Entity.RemovalReason.KILLED);
                final AABB box = glue.getBoundingBox().move(move);
                final HoneyGlueEntity copy = new HoneyGlueEntity(level, box);
                level.addFreshEntity(copy);
                copy.setBoundsAndSync(box);
            }
            level.playSound(null, pos, SimSoundEvents.SIMULATED_CONTRAPTION_MOVES.event(), SoundSource.BLOCKS, 1.0f, 1.0f);
            this.lastException = null;
        } catch (final AssemblyException exception) {
            this.lastException = exception;
            this.sendData();
            return;
        }
        this.sendData();

        // from here on like a swivel bearing: the link plate (here the hub) goes into the rotor at the place of the
        // bearing, so the rotation axis runs through the middle of the bearing
        level.setBlockAndUpdate(pos, this.getBlockState().setValue(SwivelBearingBlock.ASSEMBLED, true));
        final BlockPos front = pos.relative(facing).offset(offset);
        ((SwivelBearingBlockEntityAccessor) this).aeroswashplate$attachConstraints(subLevel,
                new Vector3d(front.getX() + 0.5, front.getY() + 0.5, front.getZ() + 0.5));
        this.setSubLevelID(subLevel.getUniqueId());

        final BlockPos platePos = pos.offset(offset);
        level.setBlockAndUpdate(platePos, AeroRegistry.COMPACT_ROTOR_HUB.get().defaultBlockState()
                .setValue(SwivelBearingPlateBlock.FACING, facing));
        if (level.getBlockEntity(platePos) instanceof final SwivelBearingPlateBlockEntity plate) {
            plate.setParent(this);
            this.setPlatePos(platePos);
        }

        // the hub passes the rotation on to whatever is attached to its sides
        this.attachKinetics();
    }

    private static List<Direction> sides(final Direction facing) {
        final List<Direction> sides = new ArrayList<>(4);
        for (final Direction direction : Direction.values()) {
            if (direction.getAxis() != facing.getAxis()) {
                sides.add(direction);
            }
        }
        return sides;
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * The shaft runs through, so the swashplate can sit on either end.
     */
    @Override
    protected Direction[] ringDirections() {
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        return new Direction[]{facing.getOpposite(), facing};
    }

    @Override
    public boolean addToGoggleTooltip(final List<Component> tooltip, final boolean isPlayerSneaking) {
        this.describing = true;
        try {
            return super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        } finally {
            this.describing = false;
        }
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
        if (!clientPacket) {
            tag.putDouble("RotorSpeed", this.rotorSpeed);
            tag.putDouble("ServoLag", this.servoLag);
        }
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (!clientPacket) {
            // a rotor loaded at speed keeps that speed
            this.rotorSpeed = tag.getDouble("RotorSpeed");
            if (tag.contains("ServoLag")) {
                this.servoLag = tag.getDouble("ServoLag");
                this.resume = true;
            }
        }
    }
}
