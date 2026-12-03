package io.github.iksanbro.aeroswashplate.content.swashplate;

import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Swashplate: a shaft-through block placed directly behind a Swivel Propeller Bearing, on the rotor mast.
 * Redstone on its four side faces moves the plate like the servos of a real swashplate.
 */
public class SwashplateBlock extends RotatedPillarKineticBlock implements IBE<SwashplateBlockEntity> {

    public SwashplateBlock(final Properties properties) {
        super(properties);
    }

    @Override
    public Direction.Axis getRotationAxis(final BlockState state) {
        return state.getValue(AXIS);
    }

    @Override
    public boolean hasShaftTowards(final LevelReader world, final BlockPos pos, final BlockState state, final Direction face) {
        return face.getAxis() == state.getValue(AXIS);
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
