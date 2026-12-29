package io.github.iksanbro.aeroswashplate.mixin;

import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import net.minecraft.world.level.block.Rotation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * A craft that landed facing another way and was put back into the world there has its blocks turned, but not those of what is on its
 * bearings. A swivel bearing puts them back as they are, next to where they belong. An analog bearing turns them along.
 */
@Mixin(value = SwivelBearingBlockEntity.class, remap = false)
public abstract class SwivelBearingBlockEntityMixin {

    @ModifyArg(method = "disassemble", index = 4, at = @At(value = "INVOKE", target = "Ldev/simulated_team/simulated/util/SimAssemblyHelper;"
            + "disassembleSubLevel(Lnet/minecraft/world/level/Level;Ldev/ryanhcode/sable/sublevel/SubLevel;Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Rotation;Z)V"))
    private Rotation aeroswashplate$turnWhatIsOnIt(final Rotation rotation) {
        return (Object) this instanceof final AnalogBearingBlockEntity bearing ? bearing.turnOfLoad() : rotation;
    }
}
