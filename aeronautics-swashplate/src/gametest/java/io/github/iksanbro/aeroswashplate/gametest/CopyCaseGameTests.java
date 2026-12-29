package io.github.iksanbro.aeroswashplate.gametest;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Copies of crafts, the less usual cases: links that were made late or go from connector to connector, copies an older version of this mod
 * got wrong, one body of a craft copied alone, the analog bearing, how a copy flies, and what it costs. See {@link CopyGameTests} for
 * whole crafts.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CopyCaseGameTests {
    private static final String FIELD = "field";
    private static final int RPM = 64;

    private CopyCaseGameTests() {
    }

    // ------------------------------------------------------------------------------------------------------------
    // links that were made while the rotors were assembled

    @GameTest(template = FIELD, batch = "copy_late_schematic", timeoutTicks = 500)
    public static void aSchematicOfLinksMadeLate(final GameTestHelper helper) {
        madeLate(helper, Copies.Way.SCHEMATIC, false);
    }

    @GameTest(template = FIELD, batch = "copy_late_apart_schematic", timeoutTicks = 500)
    public static void aSchematicOfLinksMadeLateAndRotorsTakenApart(final GameTestHelper helper) {
        madeLate(helper, Copies.Way.SCHEMATIC, true);
    }

    @GameTest(template = FIELD, batch = "copy_late_toolgun", timeoutTicks = 500)
    public static void aToolgunCopyOfLinksMadeLate(final GameTestHelper helper) {
        madeLate(helper, Copies.Way.TOOLGUN, false);
    }

    @GameTest(template = FIELD, batch = "copy_late_apart_toolgun", timeoutTicks = 500)
    public static void aToolgunCopyOfLinksMadeLateAndRotorsTakenApart(final GameTestHelper helper) {
        madeLate(helper, Copies.Way.TOOLGUN, true);
    }

    @GameTest(template = FIELD, batch = "copy_late_photomancy", timeoutTicks = 500)
    public static void aPhotomancyCopyOfLinksMadeLate(final GameTestHelper helper) {
        madeLate(helper, Copies.Way.PHOTOMANCY, false);
    }

    @GameTest(template = FIELD, batch = "copy_late_apart_photomancy", timeoutTicks = 500)
    public static void aPhotomancyCopyOfLinksMadeLateAndRotorsTakenApart(final GameTestHelper helper) {
        madeLate(helper, Copies.Way.PHOTOMANCY, true);
    }

    /**
     * Such links never were on one body with their rings, or not for long.
     *
     * @param apart whether the rotors are taken apart again before the copy is made
     */
    private static void madeLate(final GameTestHelper helper, final Copies.Way way, final boolean apart) {
        if (!way.isThere()) {
            helper.succeed();
            return;
        }
        final Pair pair = new Pair(helper, way, "links made late" + (apart ? ", rotors apart" : ""));
        helper.runAtTickTime(6, () -> pair.original.heli.motor(RPM));
        helper.runAtTickTime(40, () -> pair.original.heli.motor(0));
        helper.runAtTickTime(55, () -> {
            for (final LinkConnectorBlockEntity connector : pair.original.count().connectors) {
                for (final Link link : List.copyOf(connector.getLinks())) {
                    final BlockEntity ring = connector.resolve(link);
                    LinkManager.disconnect(connector, link, false);
                    final LinkManager.Result result = LinkManager.connect(connector, ring);
                    helper.assertTrue(result == LinkManager.Result.OK, "the link should hold again, " + result);
                }
            }
            if (apart) {
                pair.original.heli.mounts.forEach(RotorMountBlockEntity::disassemble);
            }
        });
        helper.runAtTickTime(60, () -> pair.copy(new Vec3(16, 0, 0), 1));
        helper.runAtTickTime(66, () -> pair.motors(RPM));
        pair.wholeAt(130, 8);
        pair.apartFrom(132);
    }

    // ------------------------------------------------------------------------------------------------------------
    // copies of another size

    @GameTest(template = FIELD, batch = "copy_small_toolgun", timeoutTicks = 500)
    public static void aToolgunCopyOfHalfTheSize(final GameTestHelper helper) {
        scaled(helper, 50);
    }

    @GameTest(template = FIELD, batch = "copy_large_toolgun", timeoutTicks = 500)
    public static void aToolgunCopyOfTwiceTheSize(final GameTestHelper helper) {
        scaled(helper, 200);
    }

    /**
     * Only what one sees gets another size: to the physics engine the bodies are what they were, so a craft of several bodies can not work
     * like that, whatever holds them together. But its links should not reach for the original either, and the server should not mind.
     */
    private static void scaled(final GameTestHelper helper, final int percent) {
        if (!Copies.Way.TOOLGUN.isThere()) {
            helper.succeed();
            return;
        }
        final ServerLevel level = helper.getLevel();
        final Pair pair = new Pair(helper, Copies.Way.TOOLGUN, percent + " % of its size");
        helper.runAtTickTime(6, () -> pair.original.heli.motor(RPM));
        helper.runAtTickTime(60, () -> {
            final CompoundTag saved = Copies.save(Copies.Way.TOOLGUN, level, pair.original.heli.craft, pair.original.heli.parts());
            pair.place(Copies.scaled(level, saved, percent), new Vec3(16, percent / 50, 0), 0);
        });
        helper.runAtTickTime(66, () -> pair.motors(RPM));
        helper.runAtTickTime(130, () -> {
            for (final Copies.Craft craft : pair.all()) {
                craft.count();
                AeroSwashplate.LOGGER.info("[gametest] copy {}: {}", pair.name, craft);
            }
            final Copies.Census copy = pair.copies.getFirst().census;
            helper.assertTrue(pair.original.census.whole(8), "the original, " + pair.original);
            helper.assertTrue(copy.links == 8 && copy.own == 8, "the links of the copy should go to its own rings, " + pair.copies.getFirst());
            pair.end();
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // links between connectors, on the hull and on two blades

    @GameTest(template = FIELD, batch = "copy_rods_schematic", timeoutTicks = 400)
    public static void aSchematicOfLinksBetweenConnectors(final GameTestHelper helper) {
        betweenConnectors(helper, Copies.Way.SCHEMATIC);
    }

    @GameTest(template = FIELD, batch = "copy_rods_toolgun", timeoutTicks = 400)
    public static void aToolgunCopyOfLinksBetweenConnectors(final GameTestHelper helper) {
        betweenConnectors(helper, Copies.Way.TOOLGUN);
    }

    @GameTest(template = FIELD, batch = "copy_rods_photomancy", timeoutTicks = 400)
    public static void aPhotomancyCopyOfLinksBetweenConnectors(final GameTestHelper helper) {
        betweenConnectors(helper, Copies.Way.PHOTOMANCY);
    }

    private static void betweenConnectors(final GameTestHelper helper, final Copies.Way way) {
        if (!way.isThere()) {
            helper.succeed();
            return;
        }
        final Pair pair = new Pair(helper, way, "links between connectors", heli -> {
            // a post on the deck under the connector of the blade to the east, and a second connector on the blade to the north
            final int height = heli.headHeights()[2];
            final LinkConnectorBlockEntity east = (LinkConnectorBlockEntity) heli.level.getBlockEntity(heli.at(2, height, -1));
            heli.put(2, 1, -1, Blocks.OAK_PLANKS.defaultBlockState());
            heli.put(2, 2, -1, LinkageGameTests.connector(Direction.UP));
            HardStressGameTests.glue(heli.level, heli.at(2, 0, -1), heli.at(2, 2, -1));
            heli.put(1, height, -2, LinkageGameTests.connector(Direction.EAST));
            HardStressGameTests.glue(heli.level, heli.at(0, height, -2), heli.at(1, height, -2));
            for (final BlockPos other : new BlockPos[]{heli.at(2, 2, -1), heli.at(1, height, -2)}) {
                final LinkManager.Result result = LinkManager.connect(east, heli.level.getBlockEntity(other));
                helper.assertTrue(result == LinkManager.Result.OK, "the link between the connectors should hold, " + result);
            }
        });
        helper.runAtTickTime(6, () -> pair.original.heli.motor(RPM));
        helper.runAtTickTime(20, () -> pair.original.heli.motor(0));
        helper.runAtTickTime(60, () -> pair.copy(new Vec3(16, 0, 0), 0));
        // (8 to the rings, and two between connectors that both ends know)
        pair.wholeAt(120, 12);
        helper.runAtTickTime(122, () -> {
            // each of the three connectors of the copy loses its links: the original keeps all of its own
            for (final LinkConnectorBlockEntity connector : pair.copies.getFirst().census.connectors) {
                for (final Link link : List.copyOf(connector.getLinks())) {
                    LinkManager.disconnect(connector, link, true);
                }
            }
        });
        helper.runAtTickTime(140, () -> {
            final int items = Copies.lying(helper, AeroRegistry.LINK_ITEM.get());
            AeroSwashplate.LOGGER.info("[gametest] copy {}: the copy without links, {} items: {}", pair.name, items, pair.original);
            helper.assertTrue(pair.original.count().whole(8, 12) && pair.copies.getFirst().count().links == 0 && items == 10,
                    "10 links should come off the copy and none off the original: " + items + ", " + pair.original + "; " + pair.copies.getFirst());
            pair.end();
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // copies that an older version of this mod got wrong

    @GameTest(template = FIELD, batch = "copy_heals", timeoutTicks = 500)
    public static void aWrongCopyIsSetRight(final GameTestHelper helper) {
        setRight(helper, 16, 4, false);
    }

    @GameTest(template = FIELD, batch = "copy_heals_near", timeoutTicks = 500)
    public static void aWrongCopyRightNextToTheOriginalIsSetRight(final GameTestHelper helper) {
        setRight(helper, 7, 2, false);
    }

    @GameTest(template = FIELD, batch = "copy_heals_late", timeoutTicks = 500)
    public static void aWrongCopyOfLinksMadeLateIsSetRight(final GameTestHelper helper) {
        setRight(helper, 16, 4, true);
    }

    @GameTest(template = FIELD, batch = "copy_heals_late_near", timeoutTicks = 500)
    public static void aWrongCopyOfLinksMadeLateRightNextToTheOriginalIsSetRight(final GameTestHelper helper) {
        setRight(helper, 7, 2, true);
    }

    /**
     * The blades of such a copy hang on their own hubs, but on the rings of the original. Once this version loads the world, they are
     * where they belong.
     *
     * @param late whether the links do not even know where their ends are
     */
    private static void setRight(final GameTestHelper helper, final int distance, final int blades, final boolean late) {
        final Pair pair = new Pair(helper, Copies.Way.SCHEMATIC, "from an older version, " + distance + " blocks apart" + (late ? ", links made late" : ""), blades, heli -> {
        });
        helper.runAtTickTime(6, () -> pair.original.heli.motor(RPM));
        helper.runAtTickTime(60, () -> pair.copy(new Vec3(distance, 0, 0), 0));
        helper.runAtTickTime(66, () -> pair.motors(RPM));
        pair.wholeAt(110, 8);
        helper.runAtTickTime(112, () -> {
            final Copies.Craft copy = pair.copies.getFirst();
            final Helicopter from = pair.original.heli;
            for (final LinkConnectorBlockEntity connector : copy.census.connectors) {
                reload(connector, tag -> {
                    for (final Tag element : tag.getList("Links", Tag.TAG_COMPOUND)) {
                        final CompoundTag other = ((CompoundTag) element).getCompound("Other");
                        other.putUUID("Id", (other.getUUID("Id").equals(copy.heli.repeater.linkPointId()) ? from.repeater : from.thrustRing).linkPointId());
                        if (late) {
                            other.put("Offset", NbtUtils.writeBlockPos(new BlockPos(2048, 0, -4096)));
                        }
                    }
                });
            }
            formerly(copy.heli.repeater, from.repeater.linkPointId());
            formerly(copy.heli.thrustRing, from.thrustRing.linkPointId());
            for (final RotorMountBlockEntity mount : copy.heli.mounts) {
                reload(mount.getHub(), tag -> tag.remove("Rotor"));
            }
            AeroSwashplate.LOGGER.info("[gametest] copy {}: {}", pair.name, new Copies.Craft("made wrong", copy.heli) {{
                this.count();
            }});
        });
        pair.wholeAt(150, 8);
        pair.apartFrom(152);
    }

    /**
     * (Not by loading the ring again: at its place, it would stand still until its shaft changes speed.)
     */
    private static void formerly(final RingBlockEntity ring, final UUID id) {
        try {
            final Field field = RingBlockEntity.class.getDeclaredField("formerRingId");
            field.setAccessible(true);
            field.set(ring, id);
        } catch (final ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void reload(final BlockEntity blockEntity, final Consumer<CompoundTag> change) {
        final HolderLookup.Provider registries = blockEntity.getLevel().registryAccess();
        final CompoundTag tag = blockEntity.saveWithFullMetadata(registries);
        change.accept(tag);
        blockEntity.loadWithComponents(tag, registries);
    }

    // ------------------------------------------------------------------------------------------------------------
    // one body copied alone, as the command of Sable does it

    /**
     * The hull without its rotors, a hub without its blades and a blade without its hub: nothing of it reaches for the original, and nothing
     * happens to the original when it breaks.
     */
    @GameTest(template = FIELD, batch = "copy_bodies", timeoutTicks = 500)
    public static void bodiesCopiedAloneLeaveTheOriginalAlone(final GameTestHelper helper) {
        singleBodies(helper, Copies.Way.BODY);
    }

    @GameTest(template = FIELD, batch = "copy_clones", timeoutTicks = 500)
    public static void clonesOfSingleBodiesLeaveTheOriginalAlone(final GameTestHelper helper) {
        singleBodies(helper, Copies.Way.CLONE);
    }

    private static void singleBodies(final GameTestHelper helper, final Copies.Way way) {
        final ServerLevel level = helper.getLevel();
        final Pair pair = new Pair(helper, way, "single bodies");
        final List<ServerSubLevel> clones = new ArrayList<>();
        final double[] mass = new double[1];
        helper.runAtTickTime(6, () -> pair.original.heli.motor(RPM));
        helper.runAtTickTime(60, () -> {
            final Set<UUID> before = Copies.all(level);
            final Helicopter heli = pair.original.heli;
            mass[0] = heli.mass();
            final ServerSubLevel hub = heli.bodies().get(1);
            final ServerSubLevel blade = heli.parts().get(3);
            Copies.copy(way, level, heli.craft, List.of()).place(new Vec3(16, 0, 0), 0);
            Copies.copy(way, level, hub, List.of()).place(new Vec3(0, 0, 16), 0);
            Copies.copy(way, level, blade, List.of()).place(new Vec3(16, 0, 16), 0);
            // and a blade right beside its original, where the rings of the original are within reach
            Copies.copy(way, level, blade, List.of()).place(new Vec3(0, 3, 0), 0);
            clones.addAll(Copies.since(level, before));
        });
        helper.runAtTickTime(110, () -> {
            helper.assertTrue(clones.size() == 4, "four clones, " + clones.size());
            int mounts = 0;
            int links = 0;
            int ends = 0;
            for (final ServerSubLevel clone : clones) {
                for (final BlockEntity blockEntity : Copies.on(clone)) {
                    if (blockEntity instanceof final RotorMountBlockEntity mount) {
                        mounts++;
                        // (its shaft turns: it can have a new hub of its own)
                        helper.assertTrue(mount.getSubLevelID() == null || pair.original.heli.bodies().stream().noneMatch(body -> body.getUniqueId().equals(mount.getSubLevelID())),
                                "a cloned mount should not hold a rotor of the original");
                    } else if (blockEntity instanceof final RotorMountHubBlockEntity hub) {
                        helper.assertTrue(hub.getHinges().isEmpty(), "a cloned hub should not hold the blades of the original");
                    } else if (blockEntity instanceof final LinkConnectorBlockEntity connector) {
                        for (final Link link : connector.getLinks()) {
                            links++;
                            ends += connector.resolve(link) != null ? 1 : 0;
                        }
                    }
                }
            }
            AeroSwashplate.LOGGER.info("[gametest] copy {}: {} mounts, {} links of cloned blades, {} of them end somewhere; {}", pair.name, mounts, links, ends, pair.original);
            // (the command of Sable makes new ones where the blocks are)
            helper.assertTrue(way == Copies.Way.BODY ? mounts == 2 && links == 2 : mounts >= 2, "two mounts and two links should be on the clones, " + mounts + ", " + links);
            helper.assertTrue(pair.original.count().whole(8), "the original, " + pair.original);
            // (its blades have their mass on the craft)
            helper.assertTrue(Math.abs(pair.original.heli.mass() - mass[0]) < 1.0e-6, "the original should weigh what it did, " + pair.original.heli.mass() + " and " + mass[0]);
            pair.original.watch = pair.original.heli.new Watch();
            pair.original.heli.control(3, 0, 0, 0, 0, 0);
        });
        helper.runAtTickTime(130, () -> {
            follows(helper, pair);
            final List<BlockPos> blocks = new ArrayList<>();
            clones.forEach(clone -> blocks.addAll(DupeGameTests.blocksOf(level, clone)));
            blocks.forEach(pos -> level.destroyBlock(pos, true));
        });
        helper.runAtTickTime(140, () -> clones.stream().filter(clone -> !clone.isRemoved()).forEach(ServerSubLevel::markRemoved));
        // (the signal is given to the receivers of the ring directly, and is gone when a receiver with the same frequency goes)
        helper.runAtTickTime(142, () -> pair.original.heli.control(3, 0, 0, 0, 0, 0));
        helper.runAtTickTime(170, () -> {
            final int links = Copies.lying(helper, AeroRegistry.LINK_ITEM.get());
            pair.original.watch.sound(pair.name);
            AeroSwashplate.LOGGER.info("[gametest] copy {}: the clones broken, {} links lie about; {}", pair.name, links, pair.original);
            // (the command of Sable leaves the links behind, too)
            helper.assertTrue(pair.original.count().whole(8) && links == (way == Copies.Way.BODY ? 2 : 0),
                    "the original should not mind, " + links + " links lie about, " + pair.original);
            follows(helper, pair);
            pair.end();
        });
    }

    /**
     * The thrust ring of the original has signal 3 (2 degrees): its rotors turn, and all blades follow.
     */
    private static void follows(final GameTestHelper helper, final Pair pair) {
        final double[] pitch = pair.original.pitch();
        for (final RotorMountBlockEntity mount : pair.original.heli.mounts) {
            helper.assertTrue(Math.abs(Math.abs(mount.getRotorRpm()) - RPM) < 1.0, "the rotors of the original should turn, " + mount.getRotorRpm());
        }
        helper.assertTrue(pitch[0] > 1.8 && pitch[1] < 2.2, "the blades of the original should follow, " + pair.original);
    }

    // ------------------------------------------------------------------------------------------------------------
    // the analog bearing

    @GameTest(template = FIELD, batch = "copy_analog_schematic", timeoutTicks = 400)
    public static void aSchematicOfAnAnalogBearing(final GameTestHelper helper) {
        analog(helper, Copies.Way.SCHEMATIC);
    }

    @GameTest(template = FIELD, batch = "copy_analog_toolgun", timeoutTicks = 400)
    public static void aToolgunCopyOfAnAnalogBearing(final GameTestHelper helper) {
        analog(helper, Copies.Way.TOOLGUN);
    }

    @GameTest(template = FIELD, batch = "copy_analog_photomancy", timeoutTicks = 400)
    public static void aPhotomancyCopyOfAnAnalogBearing(final GameTestHelper helper) {
        analog(helper, Copies.Way.PHOTOMANCY);
    }

    @GameTest(template = FIELD, batch = "copy_analog_clone", timeoutTicks = 400)
    public static void aCloneOfAnAnalogBearing(final GameTestHelper helper) {
        analog(helper, Copies.Way.CLONE);
    }

    /**
     * Copied with its plate turned by 60 degrees. The copy stands like the original, and both go on by their own levers.
     */
    private static void analog(final GameTestHelper helper, final Copies.Way way) {
        if (!way.isThere()) {
            helper.succeed();
            return;
        }
        FlightGameTests.open(helper);
        final ServerLevel level = helper.getLevel();
        final AnalogBearingGameTests.Craft original = new AnalogBearingGameTests.Craft(helper, new BlockPos(5, 5, 5), Direction.UP, Direction.NORTH, 3);
        final AnalogBearingBlockEntity[] copy = new AnalogBearingBlockEntity[1];
        final String name = way.name().toLowerCase(Locale.ROOT) + ", analog bearing";
        helper.runAtTickTime(5, () -> original.signals(10, 0));
        helper.runAtTickTime(60, () -> {
            final Set<UUID> before = Copies.all(level);
            Copies.copy(way, level, original.body, List.of(original.body, original.load())).place(new Vec3(12, 0, 0), 1);
            for (final ServerSubLevel body : Copies.since(level, before)) {
                for (final BlockEntity blockEntity : Copies.on(body)) {
                    if (blockEntity instanceof final AnalogBearingBlockEntity bearing) {
                        copy[0] = bearing;
                        FreeFall.holdWith(body, List.of());
                    }
                }
            }
            helper.assertTrue(copy[0] != null, "there should be a copy");
        });
        helper.runAtTickTime(100, () -> {
            AeroSwashplate.LOGGER.info("[gametest] copy {}: the original at {}, the copy at {}", name, original.bearing.standingAngle(), copy[0].standingAngle());
            helper.assertTrue(Math.abs(original.bearing.standingAngle() - 60.0) < 0.5, "the original should stand still, " + original.bearing.standingAngle());
            helper.assertTrue(!original.bearing.getSubLevelID().equals(copy[0].getSubLevelID()), "the copy should not hold what is on the original");
            if (way != Copies.Way.CLONE) {
                helper.assertTrue(copy[0].isAssembled() && Math.abs(copy[0].standingAngle() - 60.0) < 0.5, "the copy should stand like the original, " + copy[0].standingAngle());
            }
            for (int port = 0; port < 2; port++) {
                final Direction side = copy[0].inputSide(port);
                AnalogBearingGameTests.lever(level, copy[0].getBlockPos().relative(side), side, port == 0 ? 0 : 5);
            }
        });
        helper.runAtTickTime(150, () -> {
            AeroSwashplate.LOGGER.info("[gametest] copy {}: the original at {}, the copy with other signals at {}", name, original.bearing.standingAngle(), copy[0].standingAngle());
            helper.assertTrue(Math.abs(original.bearing.standingAngle() - 60.0) < 0.5, "the original should not follow the levers of the copy, " + original.bearing.standingAngle());
            if (way != Copies.Way.CLONE) {
                helper.assertTrue(Math.abs(copy[0].standingAngle() + 30.0) < 0.5, "the copy should follow its own levers, " + copy[0].standingAngle());
            }
            level.destroyBlock(copy[0].getBlockPos(), true);
        });
        helper.runAtTickTime(180, () -> {
            helper.assertTrue(!original.bearing.isRemoved() && original.bearing.isAssembled() && original.load() != null
                    && Math.abs(original.bearing.standingAngle() - 60.0) < 0.5, "the original should not mind that the copy is broken, " + original.bearing.standingAngle());
            AeroSwashplate.LOGGER.info("[gametest] copy {}, the copy broken: {}", name, Copies.lying(helper));
            helper.assertTrue(Copies.lying(helper, AeroRegistry.COMPACT_ANALOG_BEARING_ITEM.get()) == 1, "the copy that broke is one bearing, " + Copies.lying(helper));
            original.end();
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // a copy flies like the original

    @GameTest(template = FIELD, batch = "copy_flies_schematic", timeoutTicks = 500)
    public static void aSchematicFliesLikeTheOriginal(final GameTestHelper helper) {
        flies(helper, Copies.Way.SCHEMATIC);
    }

    @GameTest(template = FIELD, batch = "copy_flies_toolgun", timeoutTicks = 500)
    public static void aToolgunCopyFliesLikeTheOriginal(final GameTestHelper helper) {
        flies(helper, Copies.Way.TOOLGUN);
    }

    @GameTest(template = FIELD, batch = "copy_flies_photomancy", timeoutTicks = 500)
    public static void aPhotomancyCopyFliesLikeTheOriginal(final GameTestHelper helper) {
        flies(helper, Copies.Way.PHOTOMANCY);
    }

    private static void flies(final GameTestHelper helper, final Copies.Way way) {
        if (!way.isThere()) {
            helper.succeed();
            return;
        }
        final Pair pair = new Pair(helper, way, "in flight");
        helper.runAtTickTime(6, () -> pair.original.heli.motor(128));
        helper.runAtTickTime(60, () -> pair.copy(new Vec3(16, 0, 16), 0));
        helper.runAtTickTime(66, () -> pair.motors(128));
        pair.wholeAt(120, 8);
        helper.runAtTickTime(121, () -> pair.all().forEach(craft -> craft.heli.control(12, 0, 0, 0, 0, 0)));
        for (int tick = 131; tick <= 181; tick += 10) {
            final int now = tick - 121;
            helper.runAtTickTime(tick, () -> {
                final Helicopter a = pair.original.heli;
                final Helicopter b = pair.copies.getFirst().heli;
                AeroSwashplate.LOGGER.info(String.format(Locale.ROOT, "[gametest] copy %s after %d ticks: the original at %.2f, leans %.2f°, turned %.2f°; the copy at %.2f, leans %.2f°, turned %.2f°",
                        pair.name, now, a.position().y - a.ground.getY(), a.lean().length(), pair.original.watch.yaw,
                        b.position().y - b.ground.getY(), b.lean().length(), pair.copies.getFirst().watch.yaw));
                // (they lean a little: the craft is not quite balanced)
                helper.assertTrue(Math.abs(a.position().y - b.position().y) < 0.1 && a.lean().distance(b.lean()) < 0.5 && a.lean().length() < 5.0
                        && Math.abs(pair.original.watch.yaw - pair.copies.getFirst().watch.yaw) < 1.0, "the copy should fly like the original");
            });
        }
        helper.runAtTickTime(182, () -> {
            helper.assertTrue(pair.original.heli.position().y - pair.original.heli.ground.getY() > 6.0, "they should have taken off");
            pair.end();
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // the computer of the mod Create: Flight Control on a copy

    @GameTest(template = FIELD, batch = "copy_computer_schematic", timeoutTicks = 700)
    public static void aSchematicWithAFlightComputer(final GameTestHelper helper) {
        computer(helper, Copies.Way.SCHEMATIC);
    }

    @GameTest(template = FIELD, batch = "copy_computer_toolgun", timeoutTicks = 700)
    public static void aToolgunCopyWithAFlightComputer(final GameTestHelper helper) {
        computer(helper, Copies.Way.TOOLGUN);
    }

    @GameTest(template = FIELD, batch = "copy_computer_photomancy", timeoutTicks = 700)
    public static void aPhotomancyCopyWithAFlightComputer(final GameTestHelper helper) {
        computer(helper, Copies.Way.PHOTOMANCY);
    }

    /**
     * The computer of the copy knows the rotor head of the copy, and flies nothing else.
     */
    private static void computer(final GameTestHelper helper, final Copies.Way way) {
        if (!way.isThere()) {
            helper.succeed();
            return;
        }
        if (!CompatGameTests.needs(helper, "create_flight_control")) {
            return;
        }
        final Pair pair = new Pair(helper, way, "with a flight computer", FlightControlRig::loadRaft);
        final FlightControlRig[] rigs = new FlightControlRig[2];
        final double[] stood = new double[1];
        helper.runAtTickTime(6, () -> {
            final Helicopter heli = pair.original.heli;
            rigs[0] = new FlightControlRig(heli);
            linkAll(heli, rigs[0]);
            heli.motor(128);
        });
        helper.runAtTickTime(60, () -> pair.copy(new Vec3(16, 0, 0), 1));
        helper.runAtTickTime(66, () -> pair.motors(128));
        pair.wholeAt(100, 8);
        helper.runAtTickTime(101, () -> {
            final Helicopter heli = pair.copies.getFirst().heli;
            rigs[1] = new FlightControlRig(heli);
            if (way == Copies.Way.SCHEMATIC) {
                // Create leaves out what the blocks of other mods are set to, unless they agree to it: the computer comes without its links
                helper.assertTrue(!heli.tiltRing.computerLink().isLinked() && rigs[1].numberOf(heli.tiltRing.getBlockPos()) == 0, "the ring should have noticed that the computer does not know it");
                linkAll(heli, rigs[1]);
            }
            helper.assertTrue(heli.tiltRing.computerLink().isLinked() && rigs[1].numberOf(heli.tiltRing.getBlockPos()) == 1, "the computer of the copy should know its rotor head");
            helper.assertTrue(rigs[1].computer.hasLinkedControllerAt(rigs[1].attitude.getBlockPos()) && rigs[1].computer.hasLinkedControllerAt(rigs[1].altitude.getBlockPos()),
                    "the computer of the copy should know its stabilizers");
            stood[0] = pair.original.heli.position().y;
            rigs[1].hold(8.0);
        });
        helper.runAtTickTime(221, () -> {
            heights(helper, pair, "the copy to 8", stood[0] - pair.original.heli.ground.getY(), 8.0);
            rigs[0].hold(11.0);
        });
        helper.runAtTickTime(341, () -> {
            heights(helper, pair, "the original to 11", 11.0, 8.0);
            pair.original.watch = null;
            pair.original.heli.remove();
        });
        helper.runAtTickTime(381, () -> {
            heights(helper, pair, "the original gone", Double.NaN, 8.0);
            pair.end();
        });
    }

    private static void linkAll(final Helicopter heli, final FlightControlRig rig) {
        rig.link(heli.mounts.getLast().getBlockPos());
        rig.start();
        rig.hold(Double.NaN);
        rig.level(true, false);
    }

    private static void heights(final GameTestHelper helper, final Pair pair, final String when, final double original, final double copy) {
        final StringBuilder text = new StringBuilder();
        boolean right = true;
        for (final Copies.Craft craft : pair.all()) {
            final double wanted = craft == pair.original ? original : copy;
            if (Double.isNaN(wanted)) {
                continue;
            }
            final double height = craft.heli.position().y - craft.heli.ground.getY();
            text.append(String.format(Locale.ROOT, "; %s at %.2f of %.2f, leans %.2f°", craft.name, height, wanted, craft.heli.lean().length()));
            right &= Math.abs(height - wanted) < 0.3 && craft.heli.lean().length() < 0.5;
            craft.watch.sound(pair.name + ", " + craft.name);
        }
        AeroSwashplate.LOGGER.info("[gametest] copy {}, {}{}", pair.name, when, text);
        helper.assertTrue(right, pair.name + ", " + when + text);
    }

    // ------------------------------------------------------------------------------------------------------------
    // what a copy costs, and that nothing comes out of it

    @GameTest(template = FIELD, batch = "copy_items_schematic", timeoutTicks = 500)
    public static void aSchematicBringsNoItems(final GameTestHelper helper) {
        items(helper, Copies.Way.SCHEMATIC);
    }

    @GameTest(template = FIELD, batch = "copy_items_toolgun", timeoutTicks = 500)
    public static void aToolgunCopyBringsNoItems(final GameTestHelper helper) {
        items(helper, Copies.Way.TOOLGUN);
    }

    @GameTest(template = FIELD, batch = "copy_items_photomancy", timeoutTicks = 500)
    public static void aPhotomancyCopyBringsNoItems(final GameTestHelper helper) {
        items(helper, Copies.Way.PHOTOMANCY);
    }

    private static void items(final GameTestHelper helper, final Copies.Way way) {
        if (!way.isThere()) {
            helper.succeed();
            return;
        }
        final ServerLevel level = helper.getLevel();
        final Pair pair = new Pair(helper, way, "items");
        final DupeGameTests.Census census = new DupeGameTests.Census(helper);
        final List<Map<String, Integer>> counts = new ArrayList<>();
        helper.runAtTickTime(6, () -> pair.original.heli.motor(RPM));
        helper.runAtTickTime(60, () -> {
            counts.add(census.take(null));
            pair.original.count();
            // the tools ask for this many items in survival
            int asked = 0;
            for (final LinkConnectorBlockEntity connector : pair.original.census.connectors) {
                for (final var required : connector.getRequiredItems(connector.getBlockState()).getRequiredItems()) {
                    asked += required.stack.is(AeroRegistry.LINK_ITEM.get()) ? required.stack.getCount() : 0;
                }
            }
            final CompoundTag saved = Copies.save(way, level, pair.original.heli.craft, pair.original.heli.parts());
            final Map<String, Long> cost = Copies.cost(way, level, saved);
            AeroSwashplate.LOGGER.info("[gametest] copy {}: Create asks for {} links, the tool for {}", pair.name, asked, cost);
            helper.assertTrue(asked == 8, "a schematicannon should ask for the 8 links, " + asked);
            if (cost != null) {
                helper.assertTrue(cost.getOrDefault(AeroRegistry.LINK_ITEM.getId().toString(), 0L) == 8L, "the tool should ask for the 8 links, " + cost);
            }
            pair.place(Copies.blueprint(way, level, saved), new Vec3(16, 0, 0), 0);
        });
        helper.runAtTickTime(66, () -> pair.motors(RPM));
        pair.wholeAt(100, 8);
        helper.runAtTickTime(101, () -> {
            counts.add(census.take(null));
            for (final Map.Entry<String, Integer> one : counts.getFirst().entrySet()) {
                helper.assertTrue(counts.getLast().getOrDefault(one.getKey(), 0) == 2 * one.getValue(), "everything should be there twice, " + counts);
            }
            pair.copies.getFirst().heli.mounts.forEach(RotorMountBlockEntity::disassemble);
        });
        helper.runAtTickTime(110, () -> {
            DupeGameTests.check(helper, "taking the rotors of the copy apart", counts.get(1), census.take(null));
            for (final RotorMountBlockEntity mount : pair.copies.getFirst().heli.mounts) {
                helper.assertTrue(!mount.isAssembled(), "the rotors of the copy should be apart");
                mount.assemble();
            }
        });
        helper.runAtTickTime(140, () -> {
            DupeGameTests.check(helper, "putting them together again", counts.get(1), census.take(null));
            final Copies.Craft copy = pair.copies.getFirst();
            copy.watch = null;
            final List<BlockPos> blocks = new ArrayList<>();
            copy.heli.find().parts().forEach(part -> blocks.addAll(DupeGameTests.blocksOf(level, part)));
            blocks.forEach(pos -> level.destroyBlock(pos, true));
        });
        helper.runAtTickTime(180, () -> {
            final Map<String, Integer> after = census.take(null);
            AeroSwashplate.LOGGER.info("[gametest] copy {}: with two crafts {}, with one in pieces {}; {}", pair.name, counts.get(1), after, pair.original);
            DupeGameTests.check(helper, "breaking the copy", counts.get(1), after);
            helper.assertTrue(pair.original.count().whole(8), "the original should not mind, " + pair.original);
            pair.end();
        });
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * An original at one corner of the field, and its copies.
     */
    private static final class Pair {
        final GameTestHelper helper;
        final Copies.Way way;
        final String name;
        final int blades;
        final Copies.Craft original;
        final List<Copies.Craft> copies = new ArrayList<>();
        private final Set<UUID> before = new HashSet<>();

        Pair(final GameTestHelper helper, final Copies.Way way, final String what) {
            this(helper, way, what, heli -> {
            });
        }

        Pair(final GameTestHelper helper, final Copies.Way way, final String what, final Consumer<Helicopter> more) {
            this(helper, way, what, 4, more);
        }

        /**
         * @param more put on the craft before it is assembled
         */
        Pair(final GameTestHelper helper, final Copies.Way way, final String what, final int blades, final Consumer<Helicopter> more) {
            FlightGameTests.open(helper);
            this.helper = helper;
            this.way = way;
            this.name = way.name().toLowerCase(Locale.ROOT) + ", " + what;
            this.blades = blades;
            this.before.addAll(Copies.all(helper.getLevel()));
            this.original = new Copies.Craft("the original", CopyGameTests.raft(helper, 4, 4, blades));
            this.original.heli.build();
            more.accept(this.original.heli);
            helper.runAtTickTime(2, this.original.heli::assemble);
            helper.runAtTickTime(5, () -> this.original.heli.find().tune(106));
            helper.onEachTick(() -> {
                for (final Copies.Craft craft : this.all()) {
                    if (craft.watch != null) {
                        craft.watch.tick();
                    }
                }
            });
        }

        List<Copies.Craft> all() {
            final List<Copies.Craft> all = new ArrayList<>(List.of(this.original));
            all.addAll(this.copies);
            return all;
        }

        void copy(final Vec3 shift, final int turns) {
            this.place(Copies.copy(this.way, this.helper.getLevel(), this.original.heli.craft, this.original.heli.parts()), shift, turns);
        }

        void place(final Copies.Blueprint blueprint, final Vec3 shift, final int turns) {
            blueprint.place(shift, turns);
            this.copies.add(new Copies.Craft("the copy", CopyGameTests.raft(this.helper, 4 + (int) shift.x, 4 + (int) shift.z, this.blades)));
        }

        void motors(final int rpm) {
            for (final Copies.Craft craft : this.all()) {
                craft.heli.find().motor(rpm);
            }
        }

        void wholeAt(final int tick, final int links) {
            this.helper.runAtTickTime(tick, () -> {
                for (final Copies.Craft craft : this.all()) {
                    craft.heli.find();
                    craft.count();
                    AeroSwashplate.LOGGER.info("[gametest] copy {}: {}", this.name, craft);
                    craft.watch = craft.heli.new Watch();
                }
                for (final Copies.Craft craft : this.all()) {
                    this.helper.assertTrue(craft.census.whole(8, links), this.name + ", " + craft);
                }
            });
        }

        /**
         * First the original gets a signal, then the copy: each time only the one that got it does something.
         */
        void apartFrom(final int tick) {
            final List<Copies.Craft> both = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                final int now = i;
                this.helper.runAtTickTime(tick + 30 * i, () -> {
                    both.clear();
                    both.addAll(this.all());
                    for (int j = 0; j < both.size(); j++) {
                        both.get(j).heli.control(j == now ? 3 : 0, 0, 0, 0, 0, 0);
                    }
                });
                this.helper.runAtTickTime(tick + 30 * i + 28, () -> {
                    for (int j = 0; j < both.size(); j++) {
                        final double[] pitch = both.get(j).pitch();
                        this.helper.assertTrue(j == now ? pitch[0] > 1.8 && pitch[1] < 2.2 : pitch[1] < 0.1,
                                this.name + ": only " + both.get(now).name + " got a signal, " + both.get(j));
                        both.get(j).watch.sound(this.name + ", " + both.get(j).name);
                    }
                });
            }
            this.helper.runAtTickTime(tick + 60, this::end);
        }

        void end() {
            this.original.watch = null;
            this.copies.forEach(craft -> craft.watch = null);
            Copies.since(this.helper.getLevel(), this.before).forEach(ServerSubLevel::markRemoved);
            this.helper.succeed();
        }
    }
}
