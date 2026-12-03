package io.github.iksanbro.aeroswashplate.content.pitch;

import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.foundation.AeroBearing;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * A swivel bearing for the blade root: placed on a rotor and facing outwards along the blade, it turns the blade
 * to the pitch requested by the swashplate of the rotor (collective + cyclic), like the pitch links of a helicopter.
 */
public class BladePitchBearingBlock extends SwivelBearingBlock implements AeroBearing {

    public BladePitchBearingBlock(final Properties properties) {
        super(properties);
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Class<SwivelBearingBlockEntity> getBlockEntityClass() {
        return (Class) BladePitchBearingBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends SwivelBearingBlockEntity> getBlockEntityType() {
        return AeroRegistry.BLADE_PITCH_BEARING_BE.get();
    }
}
