package io.github.iksanbro.aeroswashplate.content.compact;

import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Link plate of a compact rotor bearing: everything of Simulated's link plate, under its own block entity type.
 */
public class CompactRotorHubBlockEntity extends SwivelBearingPlateBlockEntity {
    public CompactRotorHubBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }
}
