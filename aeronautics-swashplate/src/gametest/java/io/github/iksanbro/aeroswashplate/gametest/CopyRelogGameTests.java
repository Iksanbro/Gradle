package io.github.iksanbro.aeroswashplate.gametest;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Copies of crafts and leaving the world: two runs on the same world, see {@link LinkageGameTests#craftKeepsItsPitchAcrossRelog}. The first
 * run can be made with an older version of this mod, that is how worlds and blueprints get here. Without a phase the tests do nothing.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CopyRelogGameTests {
    private static final String EMPTY = "empty";
    private static final int RPM = 64;
    /** from one craft to the next [blocks] */
    private static final int APART = 16;

    private CopyRelogGameTests() {
    }

    /**
     * A craft, and a copy whose rotors were assembled after it had been copied: an older version hung the blades of the copy on the rings
     * of the original.
     */
    @GameTest(template = EMPTY, timeoutTicks = 900)
    public static void relogWithACopy(final GameTestHelper helper) {
        final String phase = System.getProperty("aeroswashplate.gametest.phase", "");
        if (!phase.equals("save") && !phase.equals("load")) {
            helper.succeed();
            return;
        }
        final ServerLevel level = helper.getLevel();
        final BlockPos ground = floor(helper, 130);
        final Copies.Craft original = craft("original", level, ground);
        final Copies.Craft copy = craft("copy", level, ground.offset(APART, 0, 0));
        final List<Copies.Craft> crafts = List.of(original, copy);
        final int[] timer = new int[1];
        if (phase.equals("save")) {
            helper.onEachTick(() -> {
                switch (isLoaded(level, ground) ? timer[0]++ : 0) {
                    case 4 -> original.heli.build();
                    case 6 -> original.heli.assemble();
                    case 10 -> original.heli.find().tune(107);
                    case 20 -> Copies.copy(way(), level, original.heli.craft, original.heli.parts()).place(new Vec3(APART, 0, 0), 0);
                    case 30 -> crafts.forEach(craft -> craft.heli.find().motor(RPM));
                    case 100 -> {
                        for (final Copies.Craft craft : crafts) {
                            craft.count();
                            log("save", craft.toString());
                            helper.assertTrue(craft.census.hubs == 2 && craft.census.blades == 8, "the rotors should be assembled, " + craft);
                        }
                        helper.succeed();
                    }
                    default -> {
                    }
                }
            });
            return;
        }
        final int[] there = new int[1];
        helper.onEachTick(() -> {
            timer[0]++;
            if (there[0] == 0) {
                if (crafts.stream().allMatch(CopyRelogGameTests::isThere)) {
                    there[0] = timer[0];
                    log("load", "there after " + timer[0] + " ticks");
                }
                helper.assertTrue(timer[0] < 200, "the crafts should come back");
                return;
            }
            switch (timer[0] - there[0]) {
                case 60 -> {
                    for (final Copies.Craft craft : crafts) {
                        craft.count();
                        log("load", craft.toString());
                    }
                    whole(helper, crafts);
                    copy.heli.control(3, 0, 0, 0, 0, 0);
                }
                case 90 -> {
                    follows(helper, copy, original);
                    copy.heli.control(0, 0, 0, 0, 0, 0);
                    original.heli.control(3, 0, 0, 0, 0, 0);
                }
                case 120 -> {
                    follows(helper, original, copy);
                    original.heli.remove();
                }
                case 140 -> {
                    log("load, the original gone", copy.count().toString());
                    whole(helper, List.of(copy));
                    copy.heli.remove();
                    helper.succeed();
                }
                default -> {
                }
            }
        });
    }

    /**
     * Blueprints of a craft that was never started, one with its rotors turning and one with its rotors stopped: placed in the second
     * run.
     */
    @GameTest(template = EMPTY, timeoutTicks = 900)
    public static void relogWithBlueprints(final GameTestHelper helper) {
        final String phase = System.getProperty("aeroswashplate.gametest.phase", "");
        if (!phase.equals("save") && !phase.equals("load")) {
            helper.succeed();
            return;
        }
        final ServerLevel level = helper.getLevel();
        final Path file = level.getServer().getServerDirectory().resolve("copy-blueprints.nbt");
        final BlockPos ground = floor(helper, 140);
        final Copies.Craft original = craft("original", level, ground);
        final int[] timer = new int[1];
        final ListTag blueprints = new ListTag();
        if (phase.equals("save")) {
            helper.onEachTick(() -> {
                switch (isLoaded(level, ground) ? timer[0]++ : 0) {
                    case 4 -> original.heli.build();
                    case 6 -> original.heli.assemble();
                    case 10 -> original.heli.find().tune(108);
                    case 20 -> {
                        blueprints.add(Copies.save(way(), level, original.heli.craft, original.heli.parts()));
                        original.heli.motor(RPM);
                    }
                    case 90 -> {
                        blueprints.add(Copies.save(way(), level, original.heli.craft, original.heli.parts()));
                        original.heli.motor(0);
                    }
                    case 150 -> {
                        blueprints.add(Copies.save(way(), level, original.heli.craft, original.heli.parts()));
                        final CompoundTag all = new CompoundTag();
                        all.put("blueprints", blueprints);
                        try {
                            NbtIo.write(all, file);
                        } catch (final IOException e) {
                            throw new IllegalStateException(e);
                        }
                        helper.succeed();
                    }
                    default -> {
                    }
                }
            });
            return;
        }
        final List<Copies.Craft> crafts = new ArrayList<>();
        final String[] names = {"never started", "turning", "stopped"};
        final BlockPos[] shifts = {new BlockPos(APART, 0, 0), new BlockPos(0, 0, APART), new BlockPos(APART, 0, APART)};
        helper.onEachTick(() -> {
            switch (isLoaded(level, ground) ? timer[0]++ : 0) {
                case 60 -> {
                    try {
                        blueprints.addAll(NbtIo.read(file).getList("blueprints", Tag.TAG_COMPOUND));
                    } catch (final IOException e) {
                        throw new IllegalStateException(e);
                    }
                    for (int i = 0; i < names.length; i++) {
                        Copies.blueprint(way(), level, blueprints.getCompound(i)).place(Vec3.atLowerCornerOf(shifts[i]), 0);
                        crafts.add(craft(names[i], level, ground.offset(shifts[i])));
                    }
                }
                case 70 -> {
                    original.heli.find();
                    crafts.add(original);
                    crafts.forEach(craft -> craft.heli.find().motor(RPM));
                }
                case 150 -> {
                    for (final Copies.Craft craft : crafts) {
                        craft.count();
                        log("blueprints", craft.toString());
                    }
                    whole(helper, crafts);
                    crafts.get(1).heli.control(3, 0, 0, 0, 0, 0);
                }
                case 180 -> {
                    for (final Copies.Craft craft : crafts) {
                        if (craft != crafts.get(1)) {
                            follows(helper, crafts.get(1), craft);
                        }
                    }
                    crafts.forEach(craft -> craft.heli.remove());
                    helper.succeed();
                }
                default -> {
                }
            }
        });
    }

    /**
     * @return the tool that is there: one of the two mods, or the schematics of Create
     */
    private static Copies.Way way() {
        return Copies.Way.TOOLGUN.isThere() ? Copies.Way.TOOLGUN : Copies.Way.PHOTOMANCY.isThere() ? Copies.Way.PHOTOMANCY : Copies.Way.SCHEMATIC;
    }

    private static void log(final String when, final String what) {
        AeroSwashplate.LOGGER.info("[gametest] relog of copies, {}, {}: {}", way().name().toLowerCase(Locale.ROOT), when, what);
    }

    private static Copies.Craft craft(final String name, final ServerLevel level, final BlockPos ground) {
        final Helicopter heli = new Helicopter(level, ground, 4, false);
        heli.raft = true;
        return new Copies.Craft(name, heli);
    }

    /**
     * A floor of 3 x 3 chunks far from every test, that stay loaded.
     *
     * @return where the first craft stands on it
     */
    private static BlockPos floor(final GameTestHelper helper, final int chunksAway) {
        final ServerLevel level = helper.getLevel();
        final BlockPos near = helper.absolutePos(new BlockPos(4, 1, 4));
        final BlockPos corner = new BlockPos(((near.getX() >> 4) + 9) * 16, near.getY(), ((near.getZ() >> 4) + chunksAway) * 16);
        for (int x = 0; x < 48; x += 16) {
            for (int z = 0; z < 48; z += 16) {
                level.setChunkForced((corner.getX() + x) >> 4, (corner.getZ() + z) >> 4, true);
                level.getChunk(corner.offset(x, 0, z));
            }
        }
        for (final BlockPos pos : BlockPos.betweenClosed(corner.offset(0, -1, 0), corner.offset(47, -1, 47))) {
            level.setBlock(pos, Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        }
        return corner.offset(16, 0, 16);
    }

    /**
     * (The glue needs the entities of the chunks.)
     */
    private static boolean isLoaded(final ServerLevel level, final BlockPos ground) {
        for (int x = -16; x <= 16; x += 16) {
            for (int z = -16; z <= 16; z += 16) {
                if (!level.isPositionEntityTicking(ground.offset(x, 0, z))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isThere(final Copies.Craft craft) {
        try {
            craft.heli.find();
        } catch (final IllegalStateException e) {
            return false;
        }
        return craft.heli.mounts.stream().allMatch(mount -> mount.isAssembled() && mount.getHub() != null) && craft.heli.parts().stream().noneMatch(ServerSubLevel::isRemoved);
    }

    private static void whole(final GameTestHelper helper, final List<Copies.Craft> crafts) {
        for (final Copies.Craft craft : crafts) {
            helper.assertTrue(craft.count().whole(8), craft.toString());
            for (final RotorMountBlockEntity mount : craft.heli.mounts) {
                helper.assertTrue(Math.abs(Math.abs(mount.getRotorRpm()) - RPM) < 1.0, "the rotors of the " + craft.name + " should turn, " + mount.getRotorRpm());
            }
        }
    }

    /**
     * One craft has signal 3 (2 degrees), the other one none.
     */
    private static void follows(final GameTestHelper helper, final Copies.Craft craft, final Copies.Craft other) {
        log("signal for the " + craft.name, craft + "; " + other);
        helper.assertTrue(craft.pitch()[0] > 1.8 && craft.pitch()[1] < 2.2 && other.pitch()[1] < 0.1, "only the " + craft.name + " got a signal, " + craft + "; " + other);
    }
}
