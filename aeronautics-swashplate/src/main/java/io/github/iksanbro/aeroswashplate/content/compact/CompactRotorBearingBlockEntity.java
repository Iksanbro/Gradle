package io.github.iksanbro.aeroswashplate.content.compact;

import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.RotationPropagator;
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
import dev.simulated_team.simulated.index.SimBlocks;
import dev.simulated_team.simulated.index.SimSoundEvents;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.rotor.SwivelPropellerBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.mixin.SimAssemblyHelperInvoker;
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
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
 *     <li>The rotor is everything attached to the four other sides. Those sides also pass the rotation on into the
 *     rotor, to shafts or bearings (e.g. blade pitch bearings) pointing at the bearing.</li>
 *     <li>Aerodynamics, swashplate (on either end of the shaft) and blade pitch bearings work like on the
 *     {@link SwivelPropellerBearingBlockEntity swivel propeller bearing}.</li>
 * </ul>
 * Internally it is a swivel bearing whose link plate sits in the rotor at the place of the bearing itself, exactly
 * like Simulated does it.
 */
public class CompactRotorBearingBlockEntity extends SwivelPropellerBearingBlockEntity {
    /**
     * How often the shaft outputs into the rotor are checked [ticks]
     */
    private static final int OUTPUT_CHECK_INTERVAL = 10;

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
        super.tick();

        final Level level = this.getLevel();
        if (level == null || level.isClientSide || !this.isAssembled()) {
            return;
        }
        if (level.getGameTime() % OUTPUT_CHECK_INTERVAL == 0) {
            this.refreshOutputs(level);
        }
        final SubLevelPhysicsSystem system = SubLevelPhysicsSystem.get(level);
        if (system != null && system.getPaused()) {
            return;
        }

        final SwivelBearingBlockEntityAccessor self = (SwivelBearingBlockEntityAccessor) this;
        final float speed = self.aeroswashplate$limitSpeed(this.getSpeed());
        if (speed == 0.0f) {
            return;
        }

        // the rotor turns with the shaft: right-handed about the positive axis for positive speed, like Create renders it
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        final double step = convertToAngular(speed) * facing.getAxisDirection().getStep();
        self.aeroswashplate$setTargetAngle((self.aeroswashplate$getTargetAngle() + step) % 360.0);
        this.wakeUp(level);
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

        // from here on like a swivel bearing: the link plate goes into the rotor at the place of the bearing, so the
        // rotation axis runs through the middle of the bearing
        level.setBlockAndUpdate(pos, this.getBlockState().setValue(SwivelBearingBlock.ASSEMBLED, true));
        final BlockPos front = pos.relative(facing).offset(offset);
        ((SwivelBearingBlockEntityAccessor) this).aeroswashplate$attachConstraints(subLevel,
                new Vector3d(front.getX() + 0.5, front.getY() + 0.5, front.getZ() + 0.5));
        this.setSubLevelID(subLevel.getUniqueId());

        final BlockPos platePos = pos.offset(offset);
        level.setBlockAndUpdate(platePos, SimBlocks.SWIVEL_BEARING_LINK_BLOCK.getDefaultState()
                .setValue(SwivelBearingPlateBlock.FACING, facing));
        if (level.getBlockEntity(platePos) instanceof final SwivelBearingPlateBlockEntity plate) {
            plate.setParent(this);
            this.setPlatePos(platePos);
        }

        // pass the rotation on to whatever was moved into the rotor on the sides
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
    // shaft outputs into the rotor
    // ------------------------------------------------------------------------------------------------------------

    /**
     * Blocks of the rotor only see the bearing through the bearing itself: one that was replaced or changed (a blade
     * pitch bearing assembling its blade, for example) loses the rotation. Pass it on again.
     */
    private void refreshOutputs(final Level level) {
        final BlockPos plate = this.getPlatePos();
        if (plate == null || this.getSpeed() == 0.0f) {
            return;
        }
        for (final Direction side : sides(this.getBlockState().getValue(SwivelBearingBlock.FACING))) {
            if (level.getBlockEntity(plate.relative(side)) instanceof final KineticBlockEntity target
                    && this.rotorSideOf(target) != null) {
                if (target.getSpeed() == 0.0f && !target.hasSource()) {
                    RotationPropagator.handleAdded(level, this.worldPosition, this);
                    return;
                }
            }
        }
    }

    @Override
    public List<BlockPos> addPropagationLocations(final IRotate block, final BlockState state, final List<BlockPos> neighbours) {
        final List<BlockPos> locations = super.addPropagationLocations(block, state, neighbours);
        final BlockPos plate = this.getPlatePos();
        if (plate != null && this.isAssembled()) {
            for (final Direction side : sides(state.getValue(SwivelBearingBlock.FACING))) {
                locations.add(plate.relative(side));
            }
        }
        return locations;
    }

    @Override
    public float propagateRotationTo(final KineticBlockEntity target, final BlockState stateFrom, final BlockState stateTo,
                                     final BlockPos diff, final boolean connectedViaAxes, final boolean connectedViaCogs) {
        if (this.rotorSideOf(target) != null) {
            return 1.0f;
        }
        return super.propagateRotationTo(target, stateFrom, stateTo, diff, connectedViaAxes, connectedViaCogs);
    }

    @Override
    public boolean isCustomConnection(final KineticBlockEntity other, final BlockState state, final BlockState otherState) {
        return this.rotorSideOf(other) != null || super.isCustomConnection(other, state, otherState);
    }

    /**
     * @return the side of the bearing a kinetic block of the rotor is attached to with a shaft, or {@code null}
     */
    private @Nullable Direction rotorSideOf(final KineticBlockEntity target) {
        final BlockPos plate = this.getPlatePos();
        if (plate == null || !this.isAssembled() || target.getLevel() == null) {
            return null;
        }
        // only the block itself, not the extra cogwheel of a swivel bearing living at the same position
        if (target.getLevel().getBlockEntity(target.getBlockPos()) != target) {
            return null;
        }
        final BlockState targetState = target.getBlockState();
        if (!(targetState.getBlock() instanceof final IRotate rotate)) {
            return null;
        }
        for (final Direction side : sides(this.getBlockState().getValue(SwivelBearingBlock.FACING))) {
            if (target.getBlockPos().equals(plate.relative(side))
                    && rotate.hasShaftTowards(target.getLevel(), target.getBlockPos(), targetState, side.getOpposite())) {
                return side;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * The shaft runs through, so the swashplate can sit on either end.
     */
    @Override
    public @Nullable SwashplateBlockEntity getSwashplate() {
        final Level level = this.getLevel();
        if (level == null) {
            return null;
        }
        final Direction facing = this.getBlockState().getValue(SwivelBearingBlock.FACING);
        for (final Direction end : new Direction[]{facing.getOpposite(), facing}) {
            final BlockEntity blockEntity = level.getBlockEntity(this.worldPosition.relative(end));
            if (blockEntity instanceof final SwashplateBlockEntity swashplate && swashplate.getAxis() == facing.getAxis()) {
                return swashplate;
            }
        }
        return null;
    }
}
