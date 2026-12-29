package io.github.iksanbro.aeroswashplate.gametest;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * A copy of a craft is a craft of its own: its pitch links end on its own rings and its hubs hold its own blades, whichever way it was
 * copied, with its rotors standing or spinning, turned or not, and as often as one likes.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CopyGameTests {
    private static final String FIELD = "field";
    private static final int RPM = 64;
    private static final int FAR = 16;
    private static final int NEAR = 7;

    private CopyGameTests() {
    }

    @GameTest(template = FIELD, batch = "copy_schematic_standing", timeoutTicks = 700)
    public static void aSchematicOfACraftWithStandingRotors(final GameTestHelper helper) {
        copied(helper, Copies.Way.SCHEMATIC, false, 0, FAR, 4);
    }

    @GameTest(template = FIELD, batch = "copy_schematic_spinning", timeoutTicks = 700)
    public static void aSchematicOfACraftWithSpinningRotors(final GameTestHelper helper) {
        copied(helper, Copies.Way.SCHEMATIC, true, 1, FAR, 4);
    }

    @GameTest(template = FIELD, batch = "copy_toolgun_standing", timeoutTicks = 700)
    public static void aToolgunCopyOfACraftWithStandingRotors(final GameTestHelper helper) {
        copied(helper, Copies.Way.TOOLGUN, false, 0, FAR, 4);
    }

    @GameTest(template = FIELD, batch = "copy_toolgun_spinning", timeoutTicks = 700)
    public static void aToolgunCopyOfACraftWithSpinningRotors(final GameTestHelper helper) {
        copied(helper, Copies.Way.TOOLGUN, true, 1, FAR, 4);
    }

    @GameTest(template = FIELD, batch = "copy_photomancy_standing", timeoutTicks = 700)
    public static void aPhotomancyCopyOfACraftWithStandingRotors(final GameTestHelper helper) {
        copied(helper, Copies.Way.PHOTOMANCY, false, 0, FAR, 4);
    }

    @GameTest(template = FIELD, batch = "copy_photomancy_spinning", timeoutTicks = 700)
    public static void aPhotomancyCopyOfACraftWithSpinningRotors(final GameTestHelper helper) {
        copied(helper, Copies.Way.PHOTOMANCY, true, 1, FAR, 4);
    }

    // right next to each other: the blades of one craft come closer to the rings of the other than a link is long at most

    @GameTest(template = FIELD, batch = "copy_schematic_near", timeoutTicks = 700)
    public static void aSchematicRightNextToTheOriginal(final GameTestHelper helper) {
        copied(helper, Copies.Way.SCHEMATIC, true, 0, NEAR, 2);
    }

    @GameTest(template = FIELD, batch = "copy_toolgun_near", timeoutTicks = 700)
    public static void aToolgunCopyRightNextToTheOriginal(final GameTestHelper helper) {
        copied(helper, Copies.Way.TOOLGUN, true, 0, NEAR, 2);
    }

    @GameTest(template = FIELD, batch = "copy_photomancy_near", timeoutTicks = 700)
    public static void aPhotomancyCopyRightNextToTheOriginal(final GameTestHelper helper) {
        copied(helper, Copies.Way.PHOTOMANCY, true, 0, NEAR, 2);
    }

    // facing the other way

    @GameTest(template = FIELD, batch = "copy_schematic_turned", timeoutTicks = 700)
    public static void aSchematicTurnedTheOtherWay(final GameTestHelper helper) {
        copied(helper, Copies.Way.SCHEMATIC, true, 2, FAR, 4);
    }

    @GameTest(template = FIELD, batch = "copy_toolgun_turned", timeoutTicks = 700)
    public static void aToolgunCopyTurnedTheOtherWay(final GameTestHelper helper) {
        copied(helper, Copies.Way.TOOLGUN, true, 2, FAR, 4);
    }

    @GameTest(template = FIELD, batch = "copy_photomancy_turned", timeoutTicks = 700)
    public static void aPhotomancyCopyTurnedTheOtherWay(final GameTestHelper helper) {
        copied(helper, Copies.Way.PHOTOMANCY, true, 2, FAR, 4);
    }

    /**
     * @param turns    quarter turns of the first copy
     * @param distance from one craft to the next
     * @param blades   sails per blade
     */
    private static void copied(final GameTestHelper helper, final Copies.Way way, final boolean spinning, final int turns, final int distance, final int blades) {
        if (!way.isThere()) {
            helper.succeed();
            return;
        }
        FlightGameTests.open(helper);
        final ServerLevel level = helper.getLevel();
        final String name = way.name().toLowerCase(Locale.ROOT) + (spinning ? " spinning" : " standing") + ", " + distance + " blocks apart";
        final List<Copies.Craft> crafts = new ArrayList<>();
        final Copies.Craft original = new Copies.Craft("original", raft(helper, 4, 4, blades));
        original.heli.build();
        crafts.add(original);
        final Set<UUID> before = new HashSet<>();

        helper.runAtTickTime(2, original.heli::assemble);
        helper.runAtTickTime(6, () -> {
            original.heli.find().tune(105);
            original.heli.motor(spinning ? RPM : 0);
        });
        helper.runAtTickTime(60, () -> {
            before.addAll(Copies.all(level));
            before.removeAll(original.heli.parts().stream().map(ServerSubLevel::getUniqueId).toList());
            final Copies.Blueprint blueprint = Copies.copy(way, level, original.heli.craft, original.heli.parts());
            blueprint.place(new Vec3(distance, 0, 0), turns);
            blueprint.place(new Vec3(0, 0, distance), 0);
            crafts.add(new Copies.Craft("copy", raft(helper, 4 + distance, 4, blades)));
            crafts.add(new Copies.Craft("second copy", raft(helper, 4, 4 + distance, blades)));
        });
        helper.runAtTickTime(66, () -> {
            for (final Copies.Craft craft : crafts) {
                craft.heli.find().motor(RPM);
            }
        });
        // a copy of the copy, with its rotors turning
        helper.runAtTickTime(120, () -> {
            Copies.copy(way, level, crafts.get(1).heli.craft, crafts.get(1).heli.parts()).place(new Vec3(0, 0, distance), 0);
            crafts.add(new Copies.Craft("copy of the copy", raft(helper, 4 + distance, 4 + distance, blades)));
        });
        helper.runAtTickTime(126, () -> crafts.getLast().heli.find().motor(RPM));
        helper.runAtTickTime(190, () -> {
            final Set<UUID> bodies = new HashSet<>();
            for (final Copies.Craft craft : crafts) {
                craft.count();
                AeroSwashplate.LOGGER.info("[gametest] copy {}: {}", name, craft);
            }
            final List<ServerSubLevel> all = Copies.since(level, before);
            int shared = 0;
            for (final Copies.Craft craft : crafts) {
                for (final UUID body : craft.census.bodies) {
                    shared += bodies.add(body) ? 0 : 1;
                }
            }
            all.removeIf(body -> bodies.contains(body.getUniqueId()));
            final List<ItemStack> items = Copies.lying(helper);
            AeroSwashplate.LOGGER.info("[gametest] copy {}: {} bodies belong to two crafts, {} to none, {} items lie about", name, shared, all.size(), items.size());
            for (final Copies.Craft craft : crafts) {
                helper.assertTrue(craft.census.whole(8), name + ", " + craft);
                craft.watch = craft.heli.new Watch();
            }
            helper.assertTrue(shared == 0, shared + " bodies belong to two crafts");
            helper.assertTrue(all.isEmpty(), all.size() + " bodies belong to no craft");
            helper.assertTrue(items.isEmpty(), "nothing should lie about, " + items);
        });

        // every craft listens to its own rings
        for (int i = 0; i < 4; i++) {
            final int now = i;
            helper.runAtTickTime(192 + 30 * i, () -> {
                for (int j = 0; j < crafts.size(); j++) {
                    crafts.get(j).heli.control(j == now ? 3 : 0, 0, 0, 0, 0, 0);
                }
            });
            helper.runAtTickTime(192 + 30 * i + 28, () -> {
                for (int j = 0; j < crafts.size(); j++) {
                    final double[] pitch = crafts.get(j).pitch();
                    helper.assertTrue(j == now ? pitch[0] > 1.8 && pitch[1] < 2.2 : pitch[1] < 0.1,
                            name + ": only the " + crafts.get(now).name + " got a signal, " + crafts.get(j));
                }
            });
        }
        helper.onEachTick(() -> {
            for (final Copies.Craft craft : crafts) {
                if (craft.watch != null) {
                    craft.watch.tick();
                }
            }
        });

        // one of them loses a ring (and falls apart, for the mast went through it), and one is gone: the others do not care
        final int end = 320;
        helper.runAtTickTime(end, () -> {
            for (final Copies.Craft craft : crafts) {
                craft.heli.control(0, 0, 0, 0, 0, 0);
                craft.watch.sound(name + ", " + craft.name);
                craft.watch = null;
            }
            level.destroyBlock(crafts.get(1).heli.thrustRing.getBlockPos(), true);
            original.heli.remove();
        });
        helper.runAtTickTime(end + 10, () -> {
            final int left = crafts.get(1).census.connectors.stream().mapToInt(connector -> connector.getLinks().size()).sum();
            for (final Copies.Craft craft : crafts.subList(2, crafts.size())) {
                craft.count();
                AeroSwashplate.LOGGER.info("[gametest] copy {}, a ring of the first broken, the original gone: {}", name, craft);
            }
            final int links = Copies.lying(helper, AeroRegistry.LINK_ITEM.get());
            helper.assertTrue(links == 4 && left == 4, name + ": the ring that broke had 4 links of 8, " + links + " lie about, " + left + " are left");
            helper.assertTrue(crafts.get(2).census.whole(8) && crafts.get(3).census.whole(8), name + ", " + crafts.get(2) + "; " + crafts.get(3));
            crafts.get(3).heli.control(3, 0, 0, 0, 0, 0);
        });
        helper.runAtTickTime(end + 40, () -> {
            final double[] pitch = crafts.get(3).pitch();
            helper.assertTrue(pitch[0] > 1.8 && pitch[1] < 2.2 && crafts.get(2).pitch()[1] < 0.1, name + ", the copy of the copy got a signal: " + crafts.get(3) + "; " + crafts.get(2));
            crafts.subList(1, crafts.size()).forEach(craft -> craft.heli.remove());
            Copies.since(level, before).forEach(ServerSubLevel::markRemoved);
            helper.succeed();
        });
    }

    static Helicopter raft(final GameTestHelper helper, final int x, final int z, final int blades) {
        final Helicopter heli = new Helicopter(helper, new BlockPos(x, 0, z), blades, false);
        heli.raft = true;
        return heli;
    }
}
