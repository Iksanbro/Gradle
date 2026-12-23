package io.github.iksanbro.aeroswashplate.content.compact;

import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.EarlyTicks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Link plate of a compact rotor bearing: everything of Simulated's link plate, under its own block entity type.
 */
public class CompactRotorHubBlockEntity extends SwivelBearingPlateBlockEntity {
    private final EarlyTicks earlyTicks = new EarlyTicks();

    public CompactRotorHubBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void tick() {
        this.earlyTicks.ticked();
        super.tick();
        if (this.level != null && !this.level.isClientSide && this.level.getGameTime() % 10 == 0) {
            this.registerAsActor();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        this.registerAsActor();
    }

    /**
     * Called by the bearing in every tick of its own: does the tick of a hub that the level does not tick yet, because it
     * was just loaded (see {@link EarlyTicks}).
     */
    public void tickEarly() {
        if (this.level != null && !this.isRemoved()) {
            this.earlyTicks.tickEarly(this.level.getGameTime(), () -> {
                this.registerAsActor();
                this.tick();
            });
        }
    }

    /**
     * The hub drives the rotor: in every physics step it has the bearing set the servo that holds the rotor at the angle
     * of the shaft. Sable gives those steps only to block entities it knows of, and it learns of them when their block
     * is set; a plot loaded again (chunk unloaded and loaded, the world loaded) sets its blocks before their block
     * entities exist, so the hub was forgotten and the rotor never turned again.
     */
    void registerAsActor() {
        EarlyTicks.registerActor(this);
    }
}
