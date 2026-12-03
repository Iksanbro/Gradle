package io.github.iksanbro.aeroswashplate.content.rotor;

import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.foundation.AeroBearing;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * A Simulated swivel bearing whose assembled structure is a rotor: it is turned by the cogwheel, the shaft passes
 * through into the rotor, and the sails of the rotor (and of blades hinged on it) produce thrust.
 */
public class SwivelPropellerBearingBlock extends SwivelBearingBlock implements AeroBearing {

    public SwivelPropellerBearingBlock(final Properties properties) {
        super(properties);
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Class<SwivelBearingBlockEntity> getBlockEntityClass() {
        return (Class) SwivelPropellerBearingBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends SwivelBearingBlockEntity> getBlockEntityType() {
        return AeroRegistry.SWIVEL_PROPELLER_BEARING_BE.get();
    }
}
