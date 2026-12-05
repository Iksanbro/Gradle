package io.github.iksanbro.aeroswashplate.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.compact.CompactRotorHubBlock;
import net.minecraft.core.Holder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A swivel bearing checks that its link plate is Simulated's link block before it uses it. The hub of a compact rotor
 * bearing is a link plate too.
 */
@Mixin(value = SwivelBearingBlockEntity.class, remap = false)
public abstract class SwivelBearingLinkBlockMixin {

    @WrapOperation(
            method = {"tick", "checkPersistence", "reattachConstraint", "associatePlateWithParent", "attachConstraints", "destroyPlate"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;is(Lnet/minecraft/core/Holder;)Z"))
    private boolean aeroswashplate$acceptCompactHub(final BlockState state, final Holder<Block> block, final Operation<Boolean> original) {
        return original.call(state, block) || state.getBlock() instanceof CompactRotorHubBlock;
    }
}
