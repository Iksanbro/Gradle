package io.github.iksanbro.aeroswashplate.foundation;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/**
 * What the bearings of this mod need to know about link plates, the blocks of Simulated's swivel bearing on the sub-level
 * it turns.
 */
public final class PlateLinks {
    private PlateLinks() {
    }

    /**
     * A Simulated swivel bearing passes its rotation to any link plate next to it, not only to its own. On a compact rotor
     * bearing the bearings on the rotor sit right next to the hub plate, so the bearings of this mod only link to their
     * own plate.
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
