package io.github.iksanbro.aeroswashplate.content.swashplate;

import io.github.iksanbro.aeroswashplate.AeroRegistry;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * Swashplate (lower ring): a shaft-through block placed directly behind a rotor bearing, on the rotor mast.
 * Redstone on its four side faces moves the plate like the servos of a real swashplate.
 */
public class SwashplateBlock extends AbstractRingBlock<SwashplateBlockEntity> {

    public SwashplateBlock(final Properties properties) {
        super(properties);
    }

    @Override
    public Class<SwashplateBlockEntity> getBlockEntityClass() {
        return SwashplateBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends SwashplateBlockEntity> getBlockEntityType() {
        return AeroRegistry.SWASHPLATE_BE.get();
    }
}
