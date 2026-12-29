package io.github.iksanbro.aeroswashplate.content.swashplate;

import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.content.linkage.MovingBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Swashplate (lower ring): a shaft-through block placed directly behind a rotor bearing, on the rotor mast.
 * Redstone on its four side faces moves the plate like the servos of a real swashplate.
 */
public class SwashplateBlock extends AbstractRingBlock<SwashplateBlockEntity> {

    /**
     * the casing at the end away from the rotor, the sleeve round the shaft up to the end facing the rotor, where the ring is
     */
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 6, 16), Block.box(5.5, 6, 5.5, 10.5, 16, 10.5));

    public SwashplateBlock(final Properties properties) {
        super(properties, SHAPE);
    }

    /**
     * The state of this block does not tell on which side a frequency is (on an upright mast it is the same all around): what is kept
     * per side turns with the craft here.
     */
    @Override
    public void afterMove(final ServerLevel oldLevel, final ServerLevel newLevel, final BlockState state,
                          final BlockPos oldPos, final BlockPos newPos) {
        super.afterMove(oldLevel, newLevel, state, oldPos, newPos);
        final Rotation turn = MovingBlocks.turn();
        this.withBlockEntityDo(newLevel, newPos, ring -> ring.turn(turn::rotate));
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
