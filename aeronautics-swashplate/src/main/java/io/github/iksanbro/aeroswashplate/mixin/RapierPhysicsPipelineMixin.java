package io.github.iksanbro.aeroswashplate.mixin;

import io.github.iksanbro.aeroswashplate.content.rotor.RotorColliders;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Where Sable tells the physics engine about blocks: those of a rotor with blades are air to it, see {@link RotorColliders}.
 * <p>
 * (The class is in a jar inside Sable's, not among what the mod is compiled against. Without these two the mod still
 * works, only the blades collide.)
 */
@Mixin(targets = "dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline", remap = false)
public abstract class RapierPhysicsPipelineMixin {

    @Shadow
    @Final
    private ServerLevel level;

    @ModifyArg(method = "handleChunkSectionAddition", index = 4, require = 0, at = @At(value = "INVOKE",
            target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;addChunk(JIII[IZI)V"))
    private int[] aeroswashplate$hideRotorSection(final long scene, final int x, final int y, final int z, final int[] blocks,
                                                  final boolean global, final int body) {
        return !global && RotorColliders.isHidden(this.level, x, z) ? new int[blocks.length] : blocks;
    }

    @ModifyArg(method = "handleBlockChange", index = 4, require = 0, at = @At(value = "INVOKE",
            target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;changeBlock(JIIII)V"))
    private int aeroswashplate$hideRotorBlock(final long scene, final int x, final int y, final int z, final int block) {
        return block != 0 && RotorColliders.isHidden(this.level, x >> 4, z >> 4) ? 0 : block;
    }
}
