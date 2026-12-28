package io.github.iksanbro.aeroswashplate.gametest.mixin;

import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Arrays;
import java.util.Collection;
import java.util.Locale;

/**
 * The GameTest server places the tests at random coordinates up to 15 million blocks out, where the physics of
 * Sable lose too much precision for rotors to run smoothly. Tests of this mod run next to the world origin instead.
 * <p>
 * With the system property {@code aeroswashplate.gametest.filter} (comma separated parts of names of tests or batches) only the
 * matching tests run, for example {@code -Daeroswashplate.gametest.filter=turntable}.
 * Only loaded by the gameTestServer run (see build.gradle), not part of the mod.
 */
@Mixin(GameTestServer.class)
public abstract class GameTestServerMixin {
    @Redirect(method = "startTests", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/RandomSource;nextIntBetweenInclusive(II)I"))
    private int aeroswashplate$nearOrigin(final RandomSource random, final int min, final int max) {
        return 0;
    }

    @ModifyArg(method = "initServer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/gametest/framework/GameTestBatchFactory;fromTestFunction(Ljava/util/Collection;Lnet/minecraft/server/level/ServerLevel;)Ljava/util/Collection;"),
            index = 0)
    private Collection<TestFunction> aeroswashplate$filter(final Collection<TestFunction> functions) {
        final String filter = System.getProperty("aeroswashplate.gametest.filter", "").trim();
        if (filter.isEmpty()) {
            return functions;
        }
        final String[] parts = filter.toLowerCase(Locale.ROOT).split(",");
        return functions.stream()
                .filter(f -> Arrays.stream(parts).map(String::trim)
                        .anyMatch(p -> f.testName().toLowerCase(Locale.ROOT).contains(p) || f.batchName().toLowerCase(Locale.ROOT).contains(p)))
                .toList();
    }
}
