package io.github.iksanbro.aeroswashplate.content.linkage;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import net.createmod.catnip.math.VoxelShaper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * A small ball joint mount on the face of a block (on the edge of a sail, for example) that pitch links attach to.
 * {@link #FACING} points away from the block it sits on.
 */
public class LinkConnectorBlock extends Block implements IBE<LinkConnectorBlockEntity>, IWrenchable, BlockSubLevelAssemblyListener {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    private static final VoxelShaper SHAPE = VoxelShaper.forDirectional(
            Shapes.or(box(5, 0, 5, 11, 1, 11), box(6.5, 1, 6.5, 9.5, 3, 9.5), box(6, 3, 6, 10, 6, 10)), Direction.UP);

    public LinkConnectorBlock(final Properties properties) {
        super(properties);
        this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.UP));
    }

    @Override
    protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(final BlockPlaceContext context) {
        final BlockState state = this.defaultBlockState().setValue(FACING, context.getClickedFace());
        return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
    }

    @Override
    protected boolean canSurvive(final BlockState state, final LevelReader level, final BlockPos pos) {
        return !level.getBlockState(pos.relative(state.getValue(FACING).getOpposite())).isAir();
    }

    @Override
    protected BlockState updateShape(final BlockState state, final Direction direction, final BlockState neighbour,
                                     final LevelAccessor level, final BlockPos pos, final BlockPos neighbourPos) {
        // a connector being moved into or out of a sub-level stays until the move clears its old place: breaking it
        // now would drop it while its copy (with the links) lives on
        if (direction == state.getValue(FACING).getOpposite() && !state.canSurvive(level, pos) && !MovingBlocks.isMoving(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    @Override
    protected VoxelShape getShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        return SHAPE.get(state.getValue(FACING));
    }

    @Override
    protected VoxelShape getCollisionShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected void onRemove(final BlockState state, final Level level, final BlockPos pos, final BlockState newState, final boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide && !MovingBlocks.consume(level, pos)) {
            this.withBlockEntityDo(level, pos, LinkConnectorBlockEntity::onBroken);
        }
        IBE.onRemove(state, level, pos, newState);
    }

    /**
     * A connector that has just been copied into or out of a sub-level drops nothing at its old place. Sable clears the
     * old places one by one; once the last block with mass of a sub-level is gone, it destroys what is left (this
     * connector, which has no mass) with drops, while the copy with the links lives on.
     */
    @Override
    protected List<ItemStack> getDrops(final BlockState state, final LootParams.Builder params) {
        final Vec3 origin = params.getOptionalParameter(LootContextParams.ORIGIN);
        if (origin != null && MovingBlocks.isLeaving(params.getLevel(), BlockPos.containing(origin))) {
            return List.of();
        }
        return super.getDrops(state, params);
    }

    @Override
    protected BlockState rotate(final BlockState state, final Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(final BlockState state, final Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public Class<LinkConnectorBlockEntity> getBlockEntityClass() {
        return LinkConnectorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends LinkConnectorBlockEntity> getBlockEntityType() {
        return AeroRegistry.LINK_CONNECTOR_BE.get();
    }

    // ------------------------------------------------------------------------------------------------------------
    // assembly into sub-levels moves the connector: keep its links

    @Override
    public void beforeMove(final ServerLevel oldLevel, final ServerLevel newLevel, final BlockState state,
                           final BlockPos oldPos, final BlockPos newPos) {
        MovingBlocks.leaving(oldLevel, oldPos);
        // the copy may arrive before the block it hangs on
        MovingBlocks.arriving(newLevel, newPos);
    }

    @Override
    public void afterMove(final ServerLevel oldLevel, final ServerLevel newLevel, final BlockState state,
                          final BlockPos oldPos, final BlockPos newPos) {
        // the old place is cleared after every block has moved, see MovingBlocks
    }
}
