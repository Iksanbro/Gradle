package io.github.iksanbro.aeroswashplate.gametest;

import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * The controllers and computers of other mods on the blocks of this one. Each test needs the mod it is about in the mods folder
 * of the test server; without it it does nothing (and the mod has to work without them).
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompatGameTests {
    private static final String EMPTY = "empty";
    /**
     * The keys of a controller of Gadgets &amp; Gizmos
     */
    private static final String[] KEYS = {"throttle_up", "throttle_down", "yaw_left", "yaw_right", "pitch_up", "pitch_down", "roll_left", "roll_right"};

    private CompatGameTests() {
    }

    /**
     * @return whether the mod is there; without it the test is over
     */
    static boolean needs(final GameTestHelper helper, final String modId) {
        if (ModList.get().isLoaded(modId)) {
            return true;
        }
        helper.succeed();
        return false;
    }

    // ------------------------------------------------------------------------------------------------------------
    // Create Aeronautics: Gadgets & Gizmos
    // ------------------------------------------------------------------------------------------------------------

    /**
     * Keys of its controllers, linked with its linker to the faces of all blocks with inputs: a key that is at 43 percent moves
     * the block by 43 percent, one press is one percent, and without the controller nothing is left.
     */
    @GameTest(template = EMPTY, timeoutTicks = 900)
    public static void gadgetsControllerGivesPercentages(final GameTestHelper helper) {
        if (!needs(helper, "createthrusters")) {
            return;
        }
        final List<PercentGameTests.Mechanism> all = PercentGameTests.build(helper);
        // (a key of this controller moves the same side of all blocks its linker knows: every block gets a controller of its own)
        final BlockPos[] places = {new BlockPos(3, 1, 1), new BlockPos(5, 1, 1), new BlockPos(3, 1, 7), new BlockPos(2, 1, 4), new BlockPos(6, 1, 4)};
        final String more = "throttle_up";
        final String less = "throttle_down";
        final double[][] steps = {{0.43, 0.0}, {0.0, 0.37}, {0.9, 0.25}, {0.01, 0.0}, {1.0, 0.0}, {0.0, 0.0}};
        final GadgetsRig[] rigs = new GadgetsRig[all.size()];
        final var sequence = helper.startSequence().thenIdle(3).thenExecute(() -> {
            for (int i = 0; i < rigs.length; i++) {
                final PercentGameTests.Mechanism one = all.get(i);
                // (one of them still has a linker from an older version)
                rigs[i] = new GadgetsRig(helper, places[i], i != 1);
                rigs[i].link(more, one.pos(), one.face(one.plus()));
                rigs[i].link(less, one.pos(), one.face(one.minus()));
                rigs[i].insertLinker();
            }
        }).thenIdle(3);
        for (final double[] step : steps) {
            sequence.thenExecute(() -> {
                for (final GadgetsRig rig : rigs) {
                    rig.press(more, step[0]);
                    rig.press(less, step[1]);
                }
            }).thenExecuteAfter(60, () -> {
                final String when = String.format(Locale.ROOT, "with its keys at %.2f and %.2f", step[0], step[1]);
                AeroSwashplate.LOGGER.info("[gametest] compat gadgets controller {}: {}", when,
                        all.stream().map(PercentGameTests.Mechanism::toString).collect(Collectors.joining(" | ")));
                for (final PercentGameTests.Mechanism one : all) {
                    helper.assertTrue(Math.abs(one.balance() - (step[0] - step[1])) < 1.0e-6, when + " the inputs should get that, " + one);
                    PercentGameTests.near(helper, one, step[0] - step[1], 0.0015, when);
                }
            });
        }
        // one press is one percent
        for (int press = 1; press <= 3; press++) {
            final double wanted = press / 100.0;
            sequence.thenExecute(() -> {
                for (final GadgetsRig rig : rigs) {
                    rig.key(more, true);
                }
            }).thenExecuteAfter(3, () -> {
                for (final GadgetsRig rig : rigs) {
                    rig.key(more, false);
                }
            }).thenExecuteAfter(30, () -> {
                for (final PercentGameTests.Mechanism one : all) {
                    PercentGameTests.near(helper, one, wanted, 0.0015, "after pressing its key to " + wanted);
                }
            });
        }
        sequence.thenExecute(() -> {
            for (final GadgetsRig rig : rigs) {
                rig.press(less, 0.77);
            }
        }).thenExecuteAfter(40, () -> {
            for (int i = 0; i < rigs.length; i++) {
                PercentGameTests.near(helper, all.get(i), 0.03 - 0.77, 0.0015, "before its controller goes");
                // (broken, or its linker taken out)
                if (i % 2 == 0) {
                    rigs[i].breakController();
                } else {
                    rigs[i].takeLinker();
                }
            }
        }).thenExecuteAfter(60, () -> {
            for (final PercentGameTests.Mechanism one : all) {
                helper.assertTrue(one.block().controllerLevels().isEmpty(), "without the controller nothing should be left, " + one);
                PercentGameTests.near(helper, one, 0.0, 0.0015, "without its controller");
            }
        }).thenSucceed();
    }

    /**
     * A portable controller ties a key to a whole block: the name of the key says where the block goes.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void gadgetsKeysMoveWholeBlocks(final GameTestHelper helper) {
        if (!needs(helper, "createthrusters")) {
            return;
        }
        final List<PercentGameTests.Mechanism> all = PercentGameTests.build(helper);
        final GadgetsRig[] rig = new GadgetsRig[1];
        final PercentGameTests.Mechanism thrust = all.get(0);
        final PercentGameTests.Mechanism repeater = all.get(1);
        final PercentGameTests.Mechanism bearing = all.get(4);
        // key, block, where the block goes
        final List<Map.Entry<String, PercentGameTests.Mechanism>> more = List.of(Map.entry("throttle_up", thrust), Map.entry("yaw_right", repeater),
                Map.entry("roll_right", bearing));
        final List<Map.Entry<String, PercentGameTests.Mechanism>> less = List.of(Map.entry("throttle_down", thrust), Map.entry("yaw_left", repeater),
                Map.entry("roll_left", bearing));
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            rig[0] = new GadgetsRig(helper, new BlockPos(4, 1, 1), true);
            for (final String key : KEYS) {
                rig[0].onePercentPerPress(key);
            }
            more.forEach(entry -> rig[0].linkBlock(entry.getKey(), entry.getValue().pos()));
            less.forEach(entry -> rig[0].linkBlock(entry.getKey(), entry.getValue().pos()));
            more.forEach(entry -> rig[0].press(entry.getKey(), 0.64));
        }).thenExecuteAfter(60, () -> {
            final String now = more.stream().map(entry -> entry.getValue().toString()).collect(Collectors.joining(" | "));
            AeroSwashplate.LOGGER.info("[gametest] compat gadgets whole blocks, up and right at 0.64: {}", now);
            more.forEach(entry -> helper.assertTrue(Math.abs(Math.abs(entry.getValue().balance()) - 0.64) < 1.0e-6, "its key is at 0.64, " + entry.getValue()));
            helper.assertTrue(thrust.balance() > 0.0, "up is up, " + thrust);
            more.forEach(entry -> rig[0].press(entry.getKey(), 0.0));
            less.forEach(entry -> rig[0].press(entry.getKey(), 0.29));
        }).thenExecuteAfter(60, () -> {
            final String now = less.stream().map(entry -> entry.getValue().toString()).collect(Collectors.joining(" | "));
            AeroSwashplate.LOGGER.info("[gametest] compat gadgets whole blocks, down and left at 0.29: {}", now);
            less.forEach(entry -> helper.assertTrue(Math.abs(Math.abs(entry.getValue().balance()) - 0.29) < 1.0e-6, "its key is at 0.29, " + entry.getValue()));
            helper.assertTrue(thrust.balance() < 0.0, "down is down, " + thrust);
        }).thenExecute(() -> less.forEach(entry -> rig[0].unlink(entry.getKey()))).thenExecuteAfter(5, () ->
                less.forEach(entry -> helper.assertTrue(entry.getValue().block().controllerLevels().isEmpty(), "a key that is tied to nothing gives nothing, " + entry.getValue()))
        ).thenSucceed();
    }

    /**
     * What the nodes and scripts of its computers read and set on our blocks.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void gadgetsComputersReadAndSetValues(final GameTestHelper helper) {
        if (!needs(helper, "gadgetsngizmos")) {
            return;
        }
        final List<PercentGameTests.Mechanism> all = PercentGameTests.build(helper);
        final String[] names = {"thrust_percent", "turn_percent", "tilt_east_percent", "tilt_south_percent", "turn_percent"};
        helper.startSequence().thenExecuteAfter(3, () -> {
            for (int i = 0; i < names.length; i++) {
                final PercentGameTests.Mechanism one = all.get(i);
                final TreeSet<String> writable = GadgetsRig.writable(one.entity());
                AeroSwashplate.LOGGER.info("[gametest] compat gadgets data of the {}: reads {}, sets {}", one.name(), GadgetsRig.readable(one.entity()), writable);
                helper.assertTrue(writable.contains(names[i]), one.name() + " should have " + names[i] + ", has " + writable);
                helper.assertTrue(GadgetsRig.write(one.entity(), names[i], 62.5), "it should take the value, " + one);
            }
        }).thenExecuteAfter(60, () -> {
            for (int i = 0; i < names.length; i++) {
                PercentGameTests.near(helper, all.get(i), 0.625, 0.0015, "set to 62.5");
                helper.assertTrue(Math.abs(GadgetsRig.read(all.get(i).entity(), names[i]) - 62.5) < 1.0e-6, "62.5 should be read back, is " + GadgetsRig.read(all.get(i).entity(), names[i]));
                GadgetsRig.write(all.get(i).entity(), names[i], -12.5);
            }
        }).thenExecuteAfter(60, () -> {
            for (int i = 0; i < names.length; i++) {
                PercentGameTests.near(helper, all.get(i), -0.125, 0.0015, "set to -12.5");
                GadgetsRig.write(all.get(i).entity(), names[i], 0.0);
                helper.assertTrue(all.get(i).block().controllerLevels().isEmpty(), "nothing should be left, " + all.get(i));
            }
            helper.assertTrue(Math.abs(GadgetsRig.read(all.get(0).entity(), "pitch_degrees") + 1.25) < 0.01, "the pitch of the thrust ring is "
                    + GadgetsRig.read(all.get(0).entity(), "pitch_degrees"));
        }).thenSucceed();
    }

    // ------------------------------------------------------------------------------------------------------------
    // CC: Tweaked
    // ------------------------------------------------------------------------------------------------------------

    private static final String PROGRAM = """
            local function report(line)
              local file = fs.open("report.txt", "a")
              file.writeLine(line)
              file.close()
            end
            local ok, problem = pcall(function()
              local ring = peripheral.wrap("top")
              report("type " .. peripheral.getType("top"))
              ring.setThrust(43)
              sleep(2)
              report(string.format("thrust %.3f %.3f %.3f", ring.getThrust(), ring.getPitch(), ring.getWantedPitch()))
              ring.setThrust(-7.5)
              sleep(2)
              report(string.format("thrust %.3f %.3f %.3f", ring.getThrust(), ring.getPitch(), ring.getWantedPitch()))
              ring.setThrust(0)
              local sides = {}
              for side in pairs(ring.getInputs()) do sides[#sides + 1] = side end
              table.sort(sides)
              report("sides " .. table.concat(sides, " "))
              ring.setInput(sides[1], 20)
              ring.setInput(sides[2], 90)
              sleep(0.2)
              report(string.format("inputs %.1f %.1f", ring.getInput(sides[1]), ring.getInput(sides[2])))
              report("up " .. tostring(pcall(ring.setInput, "up", 5)) .. ", nan " .. tostring(pcall(ring.setThrust, 0/0)))
              ring.release()
              sleep(0.2)
              report(string.format("released %.1f", ring.getThrust()))
              ring.setThrust(55)
            end)
            report(ok and "done" or ("failed " .. tostring(problem)))
            """;

    /**
     * A computer next to a thrust ring runs a program that sets and reads percentages; what it gave ends when it is taken away.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200)
    public static void computersSetPercentages(final GameTestHelper helper) {
        if (!needs(helper, "computercraft")) {
            return;
        }
        final int id = 4242;
        final Path folder = helper.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("computercraft/computer/" + id);
        final Path report = folder.resolve("report.txt");
        try {
            Files.createDirectories(folder);
            Files.deleteIfExists(report);
            Files.writeString(folder.resolve("startup.lua"), PROGRAM);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        final PercentGameTests.Mechanism thrust = PercentGameTests.build(helper).get(0);
        // (under the ring is its motor: the shaft of this one comes from above)
        final BlockPos ring = thrust.pos();
        final BlockPos computer = ring.below();
        helper.setBlock(computer, Blocks.AIR);
        helper.setBlock(ring.above(), com.simibubi.create.AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(com.simibubi.create.content.kinetics.base.DirectionalKineticBlock.FACING, Direction.DOWN));
        ((com.simibubi.create.foundation.blockEntity.SmartBlockEntity) helper.getBlockEntity(ring.above()))
                .getBehaviour(com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour.TYPE).setValue(64);
        helper.setBlock(computer, BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("computercraft", "computer_advanced")).defaultBlockState());
        final BlockEntity block = helper.getBlockEntity(computer);
        final CompoundTag tag = new CompoundTag();
        tag.putInt("ComputerId", id);
        tag.putBoolean("On", true);
        block.loadWithComponents(tag, helper.getLevel().registryAccess());
        final int[] end = new int[1];
        helper.onEachTick(() -> {
            // (a computer has its own clock)
            java.util.concurrent.locks.LockSupport.parkNanos(20_000_000L);
            if (end[0] == 0) {
                final String text = read(report);
                if (!text.contains("done") && !text.contains("failed")) {
                    return;
                }
                AeroSwashplate.LOGGER.info("[gametest] compat computer: {}", text.replace("\n", " | "));
                final Map<Integer, String> wanted = new TreeMap<>(Map.of(0, "type aeroswashplate_thrust_ring", 1, "thrust 43.000 4.300 4.300",
                        2, "thrust -7.500 -0.750 -0.750", 5, "up false", 6, "released 0.0", 7, "done"));
                final String[] lines = text.split("\n");
                helper.assertTrue(lines.length == 8, "8 lines, got " + text);
                wanted.forEach((line, start) -> helper.assertTrue(lines[line].startsWith(start), "line " + line + " should be '" + start + "', is '" + lines[line] + "'"));
                helper.assertTrue(lines[3].split(" ").length == 3, "a thrust ring has two inputs, " + lines[3]);
                // (one value for both: the second one takes the place of the first)
                helper.assertTrue(lines[4].equals("inputs 0.0 90.0"), "the last one counts, " + lines[4]);
                end[0] = 1;
            } else if (end[0]++ == 20) {
                helper.assertTrue(Math.abs(thrust.balance() - 0.55) < 1.0e-6, "the program left it at 55 percent, " + thrust);
                helper.setBlock(computer, Blocks.AIR);
            } else if (end[0] == 30) {
                helper.assertTrue(thrust.block().controllerLevels().isEmpty(), "without the computer nothing should be left, " + thrust);
                final UpperRingBlockEntity upper = helper.getBlockEntity(ring);
                helper.assertTrue(upper.getTargetDegrees() == 0.0, "the ring should go back, " + upper.getTargetDegrees());
                helper.succeed();
            }
        });
    }

    private static String read(final Path file) {
        try {
            return Files.exists(file) ? Files.readString(file) : "";
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
