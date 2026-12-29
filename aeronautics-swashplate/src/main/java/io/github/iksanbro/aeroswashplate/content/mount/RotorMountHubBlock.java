package io.github.iksanbro.aeroswashplate.content.mount;

import com.simibubi.create.api.schematic.requirement.SpecialBlockItemRequirement;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The turning hub of an assembled rotor mount (only exists inside rotors, no item). It is the link plate of the swivel bearing
 * the mount is, and sits in the rotor at the place of the mount itself. Its sides are free bearings that hold the blades, see
 * {@link RotorMountHubBlockEntity}.
 */
public class RotorMountHubBlock extends SwivelBearingPlateBlock implements BlockSubLevelCollisionShape, SpecialBlockItemRequirement {
    /**
     * The hub is all the rotor body has, so it needs a body of its own (Sable removes bodies without mass): the four
     * corner posts. Turning, they stay clear of the casing core that stays in the mount.
     */
    private static final VoxelShaper POSTS = VoxelShaper.forDirectional(Shapes.or(box(0, 2, 0, 2.5, 14, 2.5),
            box(13.5, 2, 0, 16, 14, 2.5), box(0, 2, 13.5, 2.5, 14, 16), box(13.5, 2, 13.5, 16, 14, 16)), Direction.UP);
    /**
     * The posts and the bearing plates on the four sides
     */
    private static final VoxelShaper OUTLINE = VoxelShaper.forDirectional(Shapes.or(POSTS.get(Direction.UP),
            box(2, 2, -1, 14, 14, 0), box(2, 2, 16, 14, 14, 17), box(-1, 2, 2, 0, 14, 14), box(16, 2, 2, 17, 14, 14)), Direction.UP);

    public RotorMountHubBlock(final Properties properties) {
        super(properties);
    }

    @Override
    public boolean hasShaftTowards(final LevelReader level, final BlockPos pos, final BlockState state, final Direction face) {
        // the sides hold blades on free bearings: no shafts
        return false;
    }

    @Override
    protected VoxelShape getShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        return OUTLINE.get(state.getValue(FACING));
    }

    @Override
    protected VoxelShape getCollisionShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        return POSTS.get(state.getValue(FACING));
    }

    @Override
    public VoxelShape getSubLevelCollisionShape(final BlockGetter level, final BlockState state) {
        return POSTS.get(state.getValue(FACING));
    }

    @Override
    public BlockEntityType<? extends SwivelBearingPlateBlockEntity> getBlockEntityType() {
        return AeroRegistry.ROTOR_MOUNT_HUB_BE.get();
    }

    /**
     * Whoever prints a craft with its rotors pays for the mount, the hub is a part of it. (A block without an item can not be printed at
     * all, unless it says so.)
     */
    @Override
    public ItemRequirement getRequiredItems(final BlockState state, @Nullable final BlockEntity blockEntity) {
        return ItemRequirement.NONE;
    }

    @Override
    public ItemStack getCloneItemStack(final LevelReader level, final BlockPos pos, final BlockState state) {
        return new ItemStack(AeroRegistry.ROTOR_MOUNT_ITEM.get());
    }
}
