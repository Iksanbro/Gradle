package io.github.iksanbro.aeroswashplate.content.mount;

import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.content.compact.CompactRotorHubBlock;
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
 * The turning hub of an assembled rotor mount (only exists inside rotors, no item). Its sides are free bearings that
 * hold the blades, see {@link RotorMountHubBlockEntity}.
 */
public class RotorMountHubBlock extends CompactRotorHubBlock {
    /**
     * The hub is all the rotor body has, so it needs a body of its own (Sable removes bodies without mass). Four
     * corner posts: as they turn they stay clear of the shaft that stays in the mount.
     */
    private static final VoxelShape BODY = Shapes.or(box(0, 3, 0, 3, 13, 3), box(13, 3, 0, 16, 13, 3),
            box(0, 3, 13, 3, 13, 16), box(13, 3, 13, 16, 13, 16));
    private static final VoxelShape[] BODIES = new VoxelShape[3];

    static {
        BODIES[Direction.Axis.Y.ordinal()] = BODY;
        BODIES[Direction.Axis.X.ordinal()] = Shapes.or(box(3, 0, 0, 13, 3, 3), box(3, 13, 0, 13, 16, 3),
                box(3, 0, 13, 13, 3, 16), box(3, 13, 13, 13, 16, 16));
        BODIES[Direction.Axis.Z.ordinal()] = Shapes.or(box(0, 0, 3, 3, 3, 13), box(13, 0, 3, 16, 3, 13),
                box(0, 13, 3, 3, 16, 13), box(13, 13, 3, 16, 16, 13));
    }

    public RotorMountHubBlock(final Properties properties) {
        super(properties);
    }

    @Override
    public boolean hasShaftTowards(final LevelReader level, final BlockPos pos, final BlockState state, final Direction face) {
        // the sides hold blades on free bearings: no shafts
        return false;
    }

    @Override
    protected VoxelShape getCollisionShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        return BODIES[state.getValue(FACING).getAxis().ordinal()];
    }

    @Override
    public VoxelShape getSubLevelCollisionShape(final BlockGetter level, final BlockState state) {
        return BODIES[state.getValue(FACING).getAxis().ordinal()];
    }

    @Override
    public BlockEntityType<? extends SwivelBearingPlateBlockEntity> getBlockEntityType() {
        return AeroRegistry.ROTOR_MOUNT_HUB_BE.get();
    }

    @Override
    public ItemStack getCloneItemStack(final LevelReader level, final BlockPos pos, final BlockState state) {
        return new ItemStack(AeroRegistry.ROTOR_MOUNT_ITEM.get());
    }
}
