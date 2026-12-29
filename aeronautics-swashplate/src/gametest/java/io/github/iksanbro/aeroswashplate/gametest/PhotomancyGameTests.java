package io.github.iksanbro.aeroswashplate.gametest;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The projector of the mod Sable Photomancy: it makes a craft from a film and holds all its bodies in the world until the picture is
 * developed, while the motors on board want to turn the rotors. See {@link CopyGameTests} for the blueprint tool of that mod.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PhotomancyGameTests {
    private static final String FIELD = "field";
    private static final int RPM = 64;
    private static final int FAR = 16;
    /**
     * How long the projector holds what it made
     */
    private static final int DEVELOPING = 60;

    private PhotomancyGameTests() {
    }

    @GameTest(template = FIELD, batch = "copy_photomancy_projector_standing", timeoutTicks = 400)
    public static void aProjectorMakesACraftWithStandingRotors(final GameTestHelper helper) {
        projected(helper, false, 1);
    }

    @GameTest(template = FIELD, batch = "copy_photomancy_projector_spinning", timeoutTicks = 400)
    public static void aProjectorMakesACraftWithSpinningRotors(final GameTestHelper helper) {
        projected(helper, true, 0);
    }

    private static void projected(final GameTestHelper helper, final boolean spinning, final int turns) {
        if (!Copies.Way.PHOTOMANCY.isThere()) {
            helper.succeed();
            return;
        }
        FlightGameTests.open(helper);
        final ServerLevel level = helper.getLevel();
        final String name = "projector, rotors " + (spinning ? "spinning" : "standing");
        final Set<UUID> before = new HashSet<>(Copies.all(level));
        final Copies.Craft original = new Copies.Craft("original", CopyGameTests.raft(helper, 4, 4, 4));
        final Copies.Craft copy = new Copies.Craft("copy", CopyGameTests.raft(helper, 4 + FAR, 4, 4));
        final List<Copies.Craft> crafts = List.of(original, copy);
        final Runnable[] release = new Runnable[1];
        original.heli.build();
        helper.runAtTickTime(2, original.heli::assemble);
        helper.runAtTickTime(6, () -> {
            original.heli.find().tune(105);
            original.heli.motor(spinning ? RPM : 0);
        });
        helper.runAtTickTime(60, () -> release[0] = Copies.projector(level,
                Copies.save(Copies.Way.PHOTOMANCY, level, original.heli.craft, original.heli.parts()), new Vec3(FAR, 0, 0), turns));
        helper.runAtTickTime(70, () -> crafts.forEach(craft -> craft.heli.find().motor(RPM)));
        helper.runAtTickTime(60 + DEVELOPING, () -> release[0].run());
        helper.runAtTickTime(180, () -> {
            final List<ServerSubLevel> others = Copies.since(level, before);
            for (final Copies.Craft craft : crafts) {
                craft.count();
                AeroSwashplate.LOGGER.info("[gametest] {}: {}", name, craft);
                others.removeIf(body -> craft.census.bodies.contains(body.getUniqueId()));
            }
            final List<ItemStack> items = Copies.lying(helper);
            for (final Copies.Craft craft : crafts) {
                helper.assertTrue(craft.census.whole(8), name + ", " + craft);
                craft.watch = craft.heli.new Watch();
            }
            helper.assertTrue(others.isEmpty() && items.isEmpty(), name + ": " + others.size() + " bodies belong to no craft, items lie about: " + items);
        });
        helper.onEachTick(() -> crafts.stream().filter(craft -> craft.watch != null).forEach(craft -> craft.watch.tick()));
        // every craft listens to its own rings
        for (int i = 0; i < 2; i++) {
            final int now = i;
            helper.runAtTickTime(182 + 32 * i, () -> {
                for (int j = 0; j < 2; j++) {
                    crafts.get(j).heli.control(j == now ? 3 : 0, 0, 0, 0, 0, 0);
                }
            });
            helper.runAtTickTime(182 + 32 * i + 30, () -> {
                for (int j = 0; j < 2; j++) {
                    final double[] pitch = crafts.get(j).pitch();
                    helper.assertTrue(j == now ? pitch[0] > 1.8 && pitch[1] < 2.2 : pitch[1] < 0.1,
                            name + ": only the " + crafts.get(now).name + " got a signal, " + crafts.get(j));
                }
            });
        }
        helper.runAtTickTime(260, () -> {
            for (final Copies.Craft craft : crafts) {
                craft.watch.sound(name + ", " + craft.name);
                craft.watch = null;
            }
            Copies.since(level, before).forEach(ServerSubLevel::markRemoved);
            helper.succeed();
        });
    }
}
