package io.github.iksanbro.aeroswashplate.content.mount;

import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.content.compact.CompactRotorBearingBlock;
import net.createmod.catnip.math.VoxelShaper;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Rotor mount: a shaft runs straight through it and turns its hub; the four other sides are free bearings for blades.
 * Once assembled, the casing core with the shaft stays in the body; only the hub around it (the corner posts and the
 * four bearing plates) turns with the rotor.
 */
public class RotorMountBlock extends CompactRotorBearingBlock {
    /**
     * The core: narrow enough that the turning corner posts and plates never reach it
     */
    private static final VoxelShaper CORE = VoxelShaper.forDirectional(box(3, 0, 3, 13, 16, 13), Direction.UP);

    public RotorMountBlock(final Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape assembledShape(final BlockState state) {
        return CORE.get(state.getValue(FACING));
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Class<SwivelBearingBlockEntity> getBlockEntityClass() {
        return (Class) RotorMountBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends SwivelBearingBlockEntity> getBlockEntityType() {
        return AeroRegistry.ROTOR_MOUNT_BE.get();
    }
}
