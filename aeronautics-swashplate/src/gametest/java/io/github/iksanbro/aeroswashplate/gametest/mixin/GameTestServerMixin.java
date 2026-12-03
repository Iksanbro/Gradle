package io.github.iksanbro.aeroswashplate.gametest.mixin;

import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The GameTest server places the tests at random coordinates up to 15 million blocks out, where the physics of
 * Sable lose too much precision for rotors to run smoothly. Tests of this mod run next to the world origin instead.
 * Only loaded by the gameTestServer run (see build.gradle), not part of the mod.
 */
@Mixin(GameTestServer.class)
public abstract class GameTestServerMixin {
    @Redirect(method = "startTests", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/RandomSource;nextIntBetweenInclusive(II)I"))
    private int aeroswashplate$nearOrigin(final RandomSource random, final int min, final int max) {
        return 0;
    }
}
