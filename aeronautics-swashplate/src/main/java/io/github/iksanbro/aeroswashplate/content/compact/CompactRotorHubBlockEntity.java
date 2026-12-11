package io.github.iksanbro.aeroswashplate.content.compact;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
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

    @Override
    public void tick() {
        super.tick();
        if (this.level != null && !this.level.isClientSide && this.level.getGameTime() % 10 == 0) {
            this.registerAsActor();
        }
    }

    /**
     * The hub drives the rotor: in every physics step it has the bearing set the servo that holds the rotor at the angle
     * of the shaft. Sable gives those steps only to block entities it knows of, and it learns of them when their block
     * is set; a plot loaded again (chunk unloaded and loaded, the world loaded) sets its blocks before their block
     * entities exist, so the hub was forgotten and the rotor never turned again.
     */
    private void registerAsActor() {
        if (!(Sable.HELPER.getContaining(this) instanceof final ServerSubLevel subLevel) || subLevel.isRemoved()) {
            return;
        }
        for (final BlockEntitySubLevelActor actor : subLevel.getPlot().getBlockEntityActors()) {
            if (actor == this) {
                return;
            }
        }
        subLevel.getPlot().onBlockChange(this.getBlockPos(), this.getBlockState());
    }
}
