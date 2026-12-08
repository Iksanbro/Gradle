package io.github.iksanbro.aeroswashplate.content.mount;

import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.content.compact.CompactRotorBearingBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * Rotor mount: a shaft runs straight through it and turns its hub; the four other sides are free bearings for blades.
 */
public class RotorMountBlock extends CompactRotorBearingBlock {

    public RotorMountBlock(final Properties properties) {
        super(properties);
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
