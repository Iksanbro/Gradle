package io.github.iksanbro.aeroswashplate.content.compact;

import dev.ryanhcode.sable.api.block.BlockSubLevelCollisionShape;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import net.createmod.catnip.math.VoxelShaper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The turning hub of an assembled compact rotor bearing. It is the swivel bearing link plate of the rotor (it sits in
 * the rotor at the place of the bearing), with shaft connections on its four sides: everything attached there is
 * turned by the shaft of the bearing.
 */
public class CompactRotorHubBlock extends SwivelBearingPlateBlock implements BlockSubLevelCollisionShape {
    private static final VoxelShaper SHAPE = VoxelShaper.forDirectional(box(0, 3, 0, 16, 13, 16), Direction.UP);

    public CompactRotorHubBlock(final Properties properties) {
        super(properties);
    }

    @Override
    public boolean hasShaftTowards(final LevelReader level, final BlockPos pos, final BlockState state, final Direction face) {
        // the connections on the sides
        return face.getAxis() != state.getValue(FACING).getAxis();
    }

    @Override
    protected VoxelShape getShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        return SHAPE.get(state.getValue(FACING));
    }

    @Override
    protected VoxelShape getCollisionShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        // turns around the bearing: it must never touch it
        return Shapes.empty();
    }

    @Override
    public VoxelShape getSubLevelCollisionShape(final BlockGetter level, final BlockState state) {
        return Shapes.empty();
    }

    @Override
    public BlockEntityType<? extends SwivelBearingPlateBlockEntity> getBlockEntityType() {
        return AeroRegistry.COMPACT_ROTOR_HUB_BE.get();
    }

    @Override
    public ItemStack getCloneItemStack(final LevelReader level, final BlockPos pos, final BlockState state) {
        return new ItemStack(AeroRegistry.COMPACT_ROTOR_BEARING_ITEM.get());
    }
}
