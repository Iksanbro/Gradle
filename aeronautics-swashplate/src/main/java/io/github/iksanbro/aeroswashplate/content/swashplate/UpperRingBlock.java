package io.github.iksanbro.aeroswashplate.content.swashplate;

import io.github.iksanbro.aeroswashplate.AeroRegistry;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Upper ring of the swashplate: between the lower ring and the rotor bearing, on the same shaft.
 */
public class UpperRingBlock extends AbstractRingBlock<UpperRingBlockEntity> {

    /**
     * the casing at the end facing the rotor, the sleeve round the shaft down to the other end, where the ring is
     */
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 10, 0, 16, 16, 16), Block.box(5.5, 0, 5.5, 10.5, 10, 10.5));

    public UpperRingBlock(final Properties properties) {
        super(properties, SHAPE);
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
