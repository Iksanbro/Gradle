package io.github.iksanbro.aeroswashplate.content.swashplate;

import io.github.iksanbro.aeroswashplate.AeroRegistry;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * Repeater ring: the swashplate of the upper rotor of a coaxial pair, see {@link RepeaterRingBlockEntity}.
 */
public class RepeaterRingBlock extends AbstractRingBlock<RepeaterRingBlockEntity> {

    public RepeaterRingBlock(final Properties properties) {
        super(properties);
    }

    @Override
    public Class<RepeaterRingBlockEntity> getBlockEntityClass() {
        return RepeaterRingBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends RepeaterRingBlockEntity> getBlockEntityType() {
        return AeroRegistry.REPEATER_RING_BE.get();
    }
}
