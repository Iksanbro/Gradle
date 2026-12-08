package io.github.iksanbro.aeroswashplate.content.swashplate;

import io.github.iksanbro.aeroswashplate.AeroRegistry;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * Upper ring of the swashplate: between the lower ring and the rotor bearing, on the same shaft.
 */
public class UpperRingBlock extends AbstractRingBlock<UpperRingBlockEntity> {

    public UpperRingBlock(final Properties properties) {
        super(properties);
    }

    @Override
    public Class<UpperRingBlockEntity> getBlockEntityClass() {
        return UpperRingBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends UpperRingBlockEntity> getBlockEntityType() {
        return AeroRegistry.UPPER_RING_BE.get();
    }
}
