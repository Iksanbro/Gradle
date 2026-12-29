package io.github.iksanbro.aeroswashplate.foundation;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * What the bearings of this mod need to know about link plates, the blocks of Simulated's swivel bearing on the sub-level
 * it turns.
 */
public final class PlateLinks {
    private PlateLinks() {
    }

    /**
     * A Simulated swivel bearing passes its rotation to any link plate next to it, not only to its own. The bearings of this
     * mod are a single block and often sit right next to each other, so they only link to their own plate.
     */
    public static boolean isForeignPlate(final KineticBlockEntity target, @Nullable final BlockPos ownPlate) {
        return target.getBlockState().getBlock() instanceof SwivelBearingPlateBlock && !target.getBlockPos().equals(ownPlate);
    }

    /**
     * The plate calls its bearing in every physics step to set the servo. A sub-level that is removed while its bearing
     * stays (destroyed, a test area cleared) leaves its place in the plots of Sable to the next new one, and the plate of
     * that one could end up calling the old bearing: what was on it never turned. This makes sure that the plate of the
     * bearing calls the bearing.
     *
     * @return the plate of the bearing, or {@code null} if it is not there (not loaded yet)
     */
    public static @Nullable SwivelBearingPlateBlockEntity claimPlate(final SwivelBearingBlockEntity bearing) {
        final BlockPos platePos = bearing.getPlatePos();
        if (platePos == null || bearing.getSubLevelID() == null || bearing.getLevel() == null
                || !(bearing.getLevel().getBlockEntity(platePos) instanceof final SwivelBearingPlateBlockEntity plate)
                || !(Sable.HELPER.getContaining(plate) instanceof final ServerSubLevel load)
                || !bearing.getSubLevelID().equals(load.getUniqueId())) {
            return null;
        }
        plate.setParent(bearing);
        return plate;
    }

    /**
     * A bearing that was copied without what is on it (one body of a craft copied alone, a craft printed by a schematicannon) is
     * assembled and names a plate that is not its own: the one of the original, or none at all. Holding on to it, two bearings would
     * pull at the rotor of the original, and breaking the copy would break that rotor.
     *
     * @param loaded whether the bearing was loaded from saved data. (One that is just being built block by block by a tool of another
     *               mod is assembled and has no plate either: it gets one when the tool is done.)
     * @return whether it was such a bearing: it is not assembled any more, and has nothing on it
     */
    public static boolean letGoOfForeignPlate(final SwivelBearingBlockEntity bearing, final boolean loaded) {
        final Level level = bearing.getLevel();
        if (level == null || level.isClientSide || bearing.isRemoved() || !bearing.isAssembled()) {
            return false;
        }
        final boolean stray = isStray(bearing);
        if (!stray && !(bearing.getPlatePos() == null ? loaded : namesForeignPlate(level, bearing))) {
            return false;
        }
        final PhysicsConstraintHandle handle = ((SwivelBearingBlockEntityAccessor) bearing).aeroswashplate$getHandle();
        if (handle != null && handle.isValid()) {
            handle.remove();
        }
        bearing.setSubLevelID(null);
        bearing.setPlatePos(null);
        if (stray) {
            // (the block at its place is the one of the original)
            return true;
        }
        ((SwivelBearingBlockEntityAccessor) bearing).aeroswashplate$setTargetAngle(0.0);
        level.setBlockAndUpdate(bearing.getBlockPos(), bearing.getBlockState().setValue(SwivelBearingBlock.ASSEMBLED, false));
        bearing.setChanged();
        bearing.sendData();
        return true;
    }

    /**
     * The command of Sable that clones a body leaves what it copies from the blocks at the places of the original blocks. A bearing or a
     * plate like that is there twice: both would hold what the original holds, and breaking the clone would break the original.
     *
     * @return whether there is another one at the place of a block entity, the one that belongs there
     */
    public static boolean isStray(final BlockEntity blockEntity) {
        final Level level = blockEntity.getLevel();
        final BlockPos pos = blockEntity.getBlockPos();
        return level != null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof final BlockEntity there
                && there != blockEntity && !there.isRemoved() && there.getType() == blockEntity.getType();
    }

    private static boolean namesForeignPlate(final Level level, final SwivelBearingBlockEntity bearing) {
        final BlockPos plate = bearing.getPlatePos();
        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (plate == null || bearing.getSubLevelID() == null || container == null) {
            // (without a body: what is on the bearing stands in the world)
            return false;
        }
        if (!container.inBounds(plate)) {
            // a place in a blueprint
            return true;
        }
        if (!level.isLoaded(plate) || !(level.getBlockEntity(plate) instanceof final PlateOwnership owned)) {
            return false;
        }
        final BlockPos parent = owned.aeroswashplate$bearing();
        if (parent == null || parent.equals(bearing.getBlockPos()) || !level.isLoaded(parent)
                || !(level.getBlockEntity(parent) instanceof final SwivelBearingBlockEntity other) || !other.isAssembled()
                || !bearing.getSubLevelID().equals(other.getSubLevelID()) || !plate.equals(other.getPlatePos())) {
            return false;
        }
        // two bearings with the same plate: it is in the middle of the one that holds it
        final Vector3d at = middle(level, plate);
        return middle(level, bearing.getBlockPos()).distance(at) > middle(level, other.getBlockPos()).distance(at) - 0.25;
    }

    /**
     * @return the middle of a block, in the world
     */
    private static Vector3d middle(final Level level, final BlockPos pos) {
        final Vector3d middle = new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        final SubLevel body = Sable.HELPER.getContaining(level, pos);
        return body != null ? body.logicalPose().transformPosition(middle) : middle;
    }

    /**
     * Bodies at rest fall asleep: before a bearing moves what is on it, that and the craft it sits on have to wake up.
     */
    public static void wakeUp(final SwivelBearingBlockEntity bearing) {
        if (!(bearing.getLevel() instanceof final ServerLevel level) || bearing.getSubLevelID() == null) {
            return;
        }
        final ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !(container.getSubLevel(bearing.getSubLevelID()) instanceof final ServerSubLevel load)) {
            return;
        }
        final PhysicsPipeline pipeline = container.physicsSystem().getPipeline();
        pipeline.wakeUp(load);
        if (Sable.HELPER.getContaining(bearing) instanceof final ServerSubLevel body) {
            pipeline.wakeUp(body);
        }
    }
}
