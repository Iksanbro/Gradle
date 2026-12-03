package io.github.iksanbro.aeroswashplate.mixin;

import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Collection;
import java.util.List;

@Mixin(value = SimAssemblyHelper.class, remap = false)
public interface SimAssemblyHelperInvoker {

    /**
     * Turns moving Create contraptions inside the assembled region back into blocks, so they are assembled too.
     * Their glue is returned in {@code glue}.
     */
    @Invoker("disassembleAndAddCreateContraptions")
    static void aeroswashplate$disassembleCreateContraptions(final Level level, final BoundingBox3ic bounds,
                                                             final Collection<BlockPos> blocks, final boolean flag,
                                                             final List<AABB> glue) {
        throw new AssertionError();
    }
}
