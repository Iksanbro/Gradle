package io.github.iksanbro.aeroswashplate.content.swashplate;

import io.github.iksanbro.aeroswashplate.AeroRegistry;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Repeater ring: the swashplate of the upper rotor of a coaxial pair, see {@link RepeaterRingBlockEntity}.
 */
public class RepeaterRingBlock extends AbstractRingBlock<RepeaterRingBlockEntity> {

    /**
     * a casing at both ends, the two rings between them
     */
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 3, 16), Block.box(0, 13, 0, 16, 16, 16),
            Block.box(5.5, 3, 5.5, 10.5, 13, 10.5));

    public RepeaterRingBlock(final Properties properties) {
        super(properties, SHAPE);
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
