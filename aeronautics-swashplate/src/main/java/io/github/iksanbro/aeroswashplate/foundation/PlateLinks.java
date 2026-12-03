package io.github.iksanbro.aeroswashplate.foundation;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlock;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * A Simulated swivel bearing passes its rotation to any link plate next to it, not only to its own. On a compact rotor
 * bearing the bearings on the rotor sit right next to the hub plate, so the bearings of this mod only link to their
 * own plate.
 */
public final class PlateLinks {
    private PlateLinks() {
    }

    public static boolean isForeignPlate(final KineticBlockEntity target, @Nullable final BlockPos ownPlate) {
        return target.getBlockState().getBlock() instanceof SwivelBearingPlateBlock && !target.getBlockPos().equals(ownPlate);
    }
}
