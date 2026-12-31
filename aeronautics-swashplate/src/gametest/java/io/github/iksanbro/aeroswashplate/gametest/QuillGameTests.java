package io.github.iksanbro.aeroswashplate.gametest;

import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What the players are told of the blocks. What the server saves of a block and what a player saves of it with the schematic and quill of
 * Create is the same: nothing that a copy needs is left out.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class QuillGameTests {
    /**
     * How fast a rotor turns, and how far it is behind its shaft at the moment: that of a copy starts anew. (The last one is a mark of
     * Create on every block that was just made.)
     */
    private static final Set<String> OWN = Set.of("RotorSpeed", "ServoLag", "NeedsSpeedUpdate");

    private QuillGameTests() {
    }

    @GameTest(template = "field", batch = "quill", timeoutTicks = 400)
    public static void playersKnowAllThatACopyNeeds(final GameTestHelper helper) {
        final Helicopter heli = new Helicopter(helper, new BlockPos(12, 2, 12), 4, true).build();
        helper.startSequence()
                .thenExecuteAfter(3, heli::assemble)
                .thenExecuteAfter(6, () -> {
                    heli.find().tune(43);
                    heli.motor(64);
                    heli.control(7, 0, 5, 0, 0, 3);
                })
                .thenExecuteAfter(80, () -> {
                    final Set<String> kinds = new TreeSet<>();
                    final Set<String> different = new TreeSet<>();
                    for (final BlockEntity blockEntity : blocks(heli)) {
                        kinds.add(kind(blockEntity));
                        final CompoundTag server = blockEntity.saveWithId(heli.level.registryAccess());
                        final CompoundTag player = Quill.save(() -> Quill.data(blockEntity, heli.level.registryAccess()));
                        compare(kind(blockEntity) + ": ", server, player, different);
                    }
                    AeroSwashplate.LOGGER.info("[gametest] what players know of {}: different {}", kinds, different);
                    helper.assertTrue(kinds.size() >= 5, "all blocks of a rotor head should be there, found " + kinds);
                    helper.assertTrue(different.isEmpty(), "a player would copy something else: " + different);
                    heli.remove();
                })
                .thenSucceed();
    }

    /**
     * A craft that climbs without a change of its signals has nothing to tell: the players know the atmosphere themselves. What their
     * goggles show is right all the same.
     */
    @GameTest(template = "field", batch = "told", timeoutTicks = 2000)
    public static void playersAreOnlyToldNews(final GameTestHelper helper) {
        final FlightGameTests.Plan plan = new FlightGameTests.Plan("told", 1).takeOff(256);
        final Map<BlockEntity, Packets.Told> told = new LinkedHashMap<>();
        final Helicopter[] heli = new Helicopter[1];
        final double[] air = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0};
        final double[] thrust = new double[1];
        plan.add(FlightGameTests.leg("take off", 100).thrust(6), FlightGameTests.leg("climb", 300).thrust(6).first(flight -> {
            heli[0] = flight.heli;
            blocks(flight.heli).forEach(blockEntity -> told.put(blockEntity, Packets.follow(blockEntity)));
        }).every(leg -> {
            for (final RotorMountBlockEntity mount : heli[0].mounts) {
                final BlockPos pos = mount.getBlockPos();
                final Vector3d at = heli[0].craft.logicalPose().transformPosition(new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
                final CompoundTag known = told.get(mount).data;
                final double density = known.getFloat("AirShare") * DimensionPhysicsData.getAirPressure(heli[0].level, at);
                air[0] = Math.min(air[0], mount.getAirDensity());
                air[1] = Math.max(air[1], mount.getAirDensity());
                air[2] = Math.max(air[2], Math.abs(density - mount.getAirDensity()));
                thrust[0] = Math.max(thrust[0], Math.abs(known.getFloat("RotorThrust") / mount.getRotorThrust() - 1.0));
            }
        }));
        FlightGameTests.fly(helper, plan, flight -> {
            final Map<String, Integer> times = new TreeMap<>();
            told.forEach((blockEntity, heard) -> {
                times.merge(kind(blockEntity), heard.times, Integer::sum);
                Packets.leave(blockEntity);
            });
            AeroSwashplate.LOGGER.info("[gametest] players are told of a craft that climbs for 15 s: {} times; air from {} to {}, off by {}; thrust off by {}",
                    times, air[1], air[0], air[2], thrust[0]);
            helper.assertTrue(times.size() >= 5, "all blocks of the rotor heads should be followed, " + times);
            helper.assertTrue(air[1] - air[0] > 0.05, "the air should get thinner, from " + air[1] + " to " + air[0]);
            helper.assertTrue(air[2] < 0.012 && thrust[0] < 0.04, "goggles should be right, the air is off by " + air[2] + ", the thrust by " + thrust[0]);
            helper.assertTrue(times.values().stream().mapToInt(Integer::intValue).sum() <= 12, "a steady climb should be no news, told " + times);
        });
    }

    /**
     * @return the blocks of the mod in a craft
     */
    private static List<BlockEntity> blocks(final Helicopter heli) {
        final List<BlockEntity> blocks = new ArrayList<>();
        for (final ServerSubLevel part : heli.parts()) {
            for (final BlockPos pos : DupeGameTests.blocksOf(heli.level, part)) {
                final BlockEntity blockEntity = heli.level.getBlockEntity(pos);
                if (blockEntity != null && AeroSwashplate.MOD_ID.equals(BuiltInRegistries.BLOCK.getKey(blockEntity.getBlockState().getBlock()).getNamespace())) {
                    blocks.add(blockEntity);
                }
            }
        }
        return blocks;
    }

    private static String kind(final BlockEntity blockEntity) {
        return BuiltInRegistries.BLOCK.getKey(blockEntity.getBlockState().getBlock()).getPath();
    }

    /**
     * @param different gets where the two are not alike
     */
    private static void compare(final String path, final @Nullable Tag server, final @Nullable Tag player, final Set<String> different) {
        if (server instanceof final CompoundTag one && player instanceof final CompoundTag other) {
            final Set<String> keys = new TreeSet<>(one.getAllKeys());
            keys.addAll(other.getAllKeys());
            for (final String key : keys) {
                if (!OWN.contains(key)) {
                    compare(path + key + ".", one.get(key), other.get(key), different);
                }
            }
        } else if (server instanceof final ListTag one && player instanceof final ListTag other && one.size() == other.size()) {
            for (int i = 0; i < one.size(); i++) {
                compare(path + i + ".", one.get(i), other.get(i), different);
            }
        } else if (!(server instanceof final NumericTag one && player instanceof final NumericTag other && Math.abs(one.getAsDouble() - other.getAsDouble()) < 1.0e-5)
                && (server == null || !server.equals(player))) {
            different.add(path + " " + server + " / " + player);
        }
    }
}
