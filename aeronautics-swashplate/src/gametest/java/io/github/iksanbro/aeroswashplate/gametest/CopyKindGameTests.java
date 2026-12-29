package io.github.iksanbro.aeroswashplate.gametest;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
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
 * Copies of other kinds of crafts: a drone with four rotors, a helicopter with a tail rotor (whose mast lies on its side), and a rotor that
 * an analog bearing turns. See {@link CopyGameTests} for the coaxial craft.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CopyKindGameTests {
    private static final String FIELD = "field";
    private static final int RPM = 64;
    private static final BlockPos PAD = new BlockPos(6, 0, 12);

    private CopyKindGameTests() {
    }

    private enum Kind {
        DRONE(4), TAIL(2), NACELLE(1);

        final int rotors;

        Kind(final int rotors) {
            this.rotors = rotors;
        }

        Drone build(final GameTestHelper helper) {
            return switch (this) {
                case DRONE -> Drone.quadcopter(helper, PAD, true);
                case TAIL -> Drone.helicopter(helper, PAD, false);
                case NACELLE -> Drone.nacelle(helper, PAD);
            };
        }
    }

    @GameTest(template = FIELD, batch = "copy_drone_schematic", timeoutTicks = 500)
    public static void aSchematicOfADrone(final GameTestHelper helper) {
        copied(helper, Copies.Way.SCHEMATIC, Kind.DRONE);
    }

    @GameTest(template = FIELD, batch = "copy_drone_toolgun", timeoutTicks = 500)
    public static void aToolgunCopyOfADrone(final GameTestHelper helper) {
        copied(helper, Copies.Way.TOOLGUN, Kind.DRONE);
    }

    @GameTest(template = FIELD, batch = "copy_drone_photomancy", timeoutTicks = 500)
    public static void aPhotomancyCopyOfADrone(final GameTestHelper helper) {
        copied(helper, Copies.Way.PHOTOMANCY, Kind.DRONE);
    }

    @GameTest(template = FIELD, batch = "copy_tail_schematic", timeoutTicks = 500)
    public static void aSchematicOfAHelicopterWithATailRotor(final GameTestHelper helper) {
        copied(helper, Copies.Way.SCHEMATIC, Kind.TAIL);
    }

    @GameTest(template = FIELD, batch = "copy_tail_toolgun", timeoutTicks = 500)
    public static void aToolgunCopyOfAHelicopterWithATailRotor(final GameTestHelper helper) {
        copied(helper, Copies.Way.TOOLGUN, Kind.TAIL);
    }

    @GameTest(template = FIELD, batch = "copy_tail_photomancy", timeoutTicks = 500)
    public static void aPhotomancyCopyOfAHelicopterWithATailRotor(final GameTestHelper helper) {
        copied(helper, Copies.Way.PHOTOMANCY, Kind.TAIL);
    }

    @GameTest(template = FIELD, batch = "copy_nacelle_schematic", timeoutTicks = 500)
    public static void aSchematicOfARotorOnAnAnalogBearing(final GameTestHelper helper) {
        copied(helper, Copies.Way.SCHEMATIC, Kind.NACELLE);
    }

    @GameTest(template = FIELD, batch = "copy_nacelle_toolgun", timeoutTicks = 500)
    public static void aToolgunCopyOfARotorOnAnAnalogBearing(final GameTestHelper helper) {
        copied(helper, Copies.Way.TOOLGUN, Kind.NACELLE);
    }

    @GameTest(template = FIELD, batch = "copy_nacelle_photomancy", timeoutTicks = 500)
    public static void aPhotomancyCopyOfARotorOnAnAnalogBearing(final GameTestHelper helper) {
        copied(helper, Copies.Way.PHOTOMANCY, Kind.NACELLE);
    }

    /**
     * Copied with its rotors turning, turned by 90 degrees. Then the copy gets a signal, and the original goes.
     */
    private static void copied(final GameTestHelper helper, final Copies.Way way, final Kind kind) {
        if (!way.isThere()) {
            helper.succeed();
            return;
        }
        FlightGameTests.open(helper);
        final ServerLevel level = helper.getLevel();
        final String name = way.name().toLowerCase(Locale.ROOT) + ", " + kind.name().toLowerCase(Locale.ROOT);
        final Set<UUID> others = Copies.all(level);
        final Set<UUID> before = new HashSet<>();
        final Drone drone = kind.build(helper);
        final ServerSubLevel[] copy = new ServerSubLevel[1];
        helper.runAtTickTime(3, drone::assemble);
        helper.runAtTickTime(9, () -> {
            drone.find();
            if (kind == Kind.NACELLE) {
                drone.bearing().give(PercentGameTests.REMOTE, 0, 1.0 / 3.0);
            } else {
                drone.heads.forEach(head -> drone.motor(head, RPM));
            }
        });
        helper.runAtTickTime(40, () -> {
            if (kind == Kind.NACELLE) {
                drone.ringOnBearing();
            }
        });
        helper.runAtTickTime(90, () -> {
            whole(helper, name + ", the original", drone.craft, kind);
            // (a ring without a frequency does not listen)
            rings(drone.craft).forEach(ring -> ring.getPlus().setFrequency(true, new ItemStack(Items.AMETHYST_SHARD)));
            before.addAll(Copies.all(level));
            Copies.copy(way, level, drone.craft, Copies.parts(drone.craft)).place(new Vec3(24, 0, 0), 1);
        });
        helper.runAtTickTime(150, () -> {
            final List<ServerSubLevel> made = Copies.since(level, before);
            for (final ServerSubLevel body : made) {
                if (Copies.on(body).stream().anyMatch(PhysicsAssemblerBlockEntity.class::isInstance)) {
                    helper.assertTrue(copy[0] == null, "there should be one copy");
                    copy[0] = body;
                }
            }
            helper.assertTrue(copy[0] != null, "there should be a copy");
            final Copies.Census original = whole(helper, name + ", the original after that", drone.craft, kind);
            final Copies.Census census = whole(helper, name + ", the copy", copy[0], kind);
            helper.assertTrue(original.bodies.stream().noneMatch(census.bodies::contains), "the two should have nothing in common");
            made.removeIf(body -> census.bodies.contains(body.getUniqueId()));
            helper.assertTrue(made.isEmpty(), made.size() + " bodies belong to no craft");
            helper.assertTrue(Copies.lying(helper).isEmpty(), "nothing should lie about, " + Copies.lying(helper));
            for (final UpperRingBlockEntity ring : rings(copy[0])) {
                HardStressGameTests.receive(ring.getPlus(), 3);
            }
        });
        helper.runAtTickTime(180, () -> {
            final List<Double> with = pitch(copy[0]);
            final List<Double> without = pitch(drone.craft);
            AeroSwashplate.LOGGER.info("[gametest] copy {}, a signal for the copy: its blades at {}, those of the original at {}", name, with, without);
            helper.assertTrue(with.stream().allMatch(angle -> angle > 0.9 && angle < 2.2) && without.stream().allMatch(angle -> angle < 0.1),
                    "only the copy got a signal, " + with + ", " + without);
            Copies.parts(drone.craft).forEach(ServerSubLevel::markRemoved);
        });
        helper.runAtTickTime(200, () -> {
            whole(helper, name + ", the original gone", copy[0], kind);
            Copies.since(level, others).forEach(ServerSubLevel::markRemoved);
            helper.succeed();
        });
    }

    private static Copies.Census whole(final GameTestHelper helper, final String what, final ServerSubLevel craft, final Kind kind) {
        final Copies.Census census = Copies.census(craft);
        AeroSwashplate.LOGGER.info("[gametest] copy {}: {}", what, census);
        final int blades = 4 * kind.rotors;
        helper.assertTrue(census.hubs == kind.rotors && census.blades == blades && census.lost == 0 && census.links == blades && census.own == blades && census.stretch < 0.1, what + ": " + census);
        return census;
    }

    private static List<UpperRingBlockEntity> rings(final ServerSubLevel craft) {
        final List<UpperRingBlockEntity> rings = new ArrayList<>();
        for (final ServerSubLevel part : Copies.parts(craft)) {
            Copies.on(part).stream().filter(UpperRingBlockEntity.class::isInstance).map(UpperRingBlockEntity.class::cast).forEach(rings::add);
        }
        return rings;
    }

    /**
     * @return pitch of all blades [deg]
     */
    private static List<Double> pitch(final ServerSubLevel craft) {
        final List<Double> pitch = new ArrayList<>();
        for (final ServerSubLevel part : Copies.parts(craft)) {
            for (final BlockEntity blockEntity : Copies.on(part)) {
                if (blockEntity instanceof final RotorMountHubBlockEntity hub) {
                    for (final BladeHinge hinge : hub.getHinges()) {
                        pitch.add(Math.round(Math.abs(Math.toDegrees(hinge.angle())) * 100.0) / 100.0);
                    }
                }
            }
        }
        return pitch;
    }
}
