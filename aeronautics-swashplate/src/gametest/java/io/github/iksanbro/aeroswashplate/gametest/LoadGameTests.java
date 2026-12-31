package io.github.iksanbro.aeroswashplate.gametest;

import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

/**
 * How long the ticks of a server with several crafts take. The numbers depend on the computer: they are printed, to compare two versions of
 * the mod with each other. (With {@code -Daeroswashplate.load.ticks} it measures for longer, for a profiler.)
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LoadGameTests {
    private static final String FIELD = "field";
    private static final int TICKS = Integer.getInteger("aeroswashplate.load.ticks", 200);
    private static final int TIMEOUT = 100_000;
    private static final int CRAFTS = 4;
    /**
     * What is done in every tick. (The tests themselves look through all that they still have to do, in every tick.)
     */
    private static final List<Runnable> EVERY_TICK = new ArrayList<>();

    static {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Pre event) -> List.copyOf(EVERY_TICK).forEach(Runnable::run));
    }

    private LoadGameTests() {
    }

    @GameTest(template = FIELD, batch = "load_flying", timeoutTicks = TIMEOUT)
    public static void loadOfFlyingCrafts(final GameTestHelper helper) {
        flying(helper, 0);
    }

    @GameTest(template = FIELD, batch = "load_flying", timeoutTicks = TIMEOUT)
    public static void loadOfFlyingCraftsTwo(final GameTestHelper helper) {
        flying(helper, 1);
    }

    @GameTest(template = FIELD, batch = "load_flying", timeoutTicks = TIMEOUT)
    public static void loadOfFlyingCraftsThree(final GameTestHelper helper) {
        flying(helper, 2);
    }

    @GameTest(template = FIELD, batch = "load_flying", timeoutTicks = TIMEOUT)
    public static void loadOfFlyingCraftsFour(final GameTestHelper helper) {
        flying(helper, 3);
    }

    @GameTest(template = FIELD, batch = "load_computer", timeoutTicks = TIMEOUT)
    public static void loadOfComputerCrafts(final GameTestHelper helper) {
        computed(helper, 0);
    }

    @GameTest(template = FIELD, batch = "load_computer", timeoutTicks = TIMEOUT)
    public static void loadOfComputerCraftsTwo(final GameTestHelper helper) {
        computed(helper, 1);
    }

    @GameTest(template = FIELD, batch = "load_computer", timeoutTicks = TIMEOUT)
    public static void loadOfComputerCraftsThree(final GameTestHelper helper) {
        computed(helper, 2);
    }

    @GameTest(template = FIELD, batch = "load_computer", timeoutTicks = TIMEOUT)
    public static void loadOfComputerCraftsFour(final GameTestHelper helper) {
        computed(helper, 3);
    }

    private static void flying(final GameTestHelper helper, final int number) {
        measured(helper, number, "flying crafts", heli -> {
        }, heli -> clock -> {
            final int way = clock / 12 % 4;
            heli.control(5, way == 0 ? 2 : 0, way == 1 ? 2 : 0, way == 2 ? 2 : 0, way == 3 ? 2 : 0, clock / 30 % 2 == 0 ? 4 : -4);
        });
    }

    private static void computed(final GameTestHelper helper, final int number) {
        if (!ModList.get().isLoaded("create_flight_control")) {
            helper.succeed();
            return;
        }
        LoadFlights.computed(helper, number);
    }

    /**
     * One of several crafts in the air: first they hover, then they are steered all the time.
     *
     * @param cargo more blocks for the craft, before it is assembled
     * @param pilot is called once, in the air: gives what steers the craft, called with the number of the tick
     */
    static void measured(final GameTestHelper helper, final int number, final String name, final Consumer<Helicopter> cargo,
                         final Function<Helicopter, IntConsumer> pilot) {
        final Helicopter heli = new Helicopter(helper, new BlockPos(12, 2, 12), 4, false).build();
        cargo.accept(heli);
        final int[] clock = {0};
        final IntConsumer[] steer = new IntConsumer[1];
        final Runnable steers = () -> steer[0].accept(++clock[0]);
        helper.startSequence()
                .thenExecuteAfter(3, heli::assemble)
                .thenExecuteAfter(6, () -> {
                    heli.find().tune(60 + number);
                    heli.motor(256);
                })
                .thenExecuteAfter(91, () -> {
                    heli.lift(20.0);
                    heli.control(5, 0, 0, 0, 0, 0);
                    steer[0] = pilot.apply(heli);
                })
                .thenExecuteAfter(100, () -> begin(number))
                .thenExecuteAfter(TICKS, () -> {
                    end(number, name + ", hovering");
                    EVERY_TICK.add(steers);
                })
                .thenExecuteAfter(TICKS, () -> {
                    EVERY_TICK.remove(steers);
                    end(number, name + ", steered");
                    helper.assertTrue(heli.links() == 8 && heli.position().isFinite(), "the craft should be whole");
                    heli.remove();
                })
                .thenSucceed();
    }

    @GameTest(template = FIELD, batch = "load_parked", timeoutTicks = TIMEOUT)
    public static void loadOfParkedCrafts(final GameTestHelper helper) {
        parked(helper, 0, true);
    }

    @GameTest(template = FIELD, batch = "load_parked", timeoutTicks = TIMEOUT)
    public static void loadOfParkedCraftsTwo(final GameTestHelper helper) {
        parked(helper, 1, true);
    }

    @GameTest(template = FIELD, batch = "load_parked", timeoutTicks = TIMEOUT)
    public static void loadOfParkedCraftsThree(final GameTestHelper helper) {
        parked(helper, 2, true);
    }

    @GameTest(template = FIELD, batch = "load_parked", timeoutTicks = TIMEOUT)
    public static void loadOfParkedCraftsFour(final GameTestHelper helper) {
        parked(helper, 3, true);
    }

    @GameTest(template = FIELD, batch = "load_bare", timeoutTicks = TIMEOUT)
    public static void loadOfBareCrafts(final GameTestHelper helper) {
        parked(helper, 0, false);
    }

    @GameTest(template = FIELD, batch = "load_bare", timeoutTicks = TIMEOUT)
    public static void loadOfBareCraftsTwo(final GameTestHelper helper) {
        parked(helper, 1, false);
    }

    @GameTest(template = FIELD, batch = "load_bare", timeoutTicks = TIMEOUT)
    public static void loadOfBareCraftsThree(final GameTestHelper helper) {
        parked(helper, 2, false);
    }

    @GameTest(template = FIELD, batch = "load_bare", timeoutTicks = TIMEOUT)
    public static void loadOfBareCraftsFour(final GameTestHelper helper) {
        parked(helper, 3, false);
    }

    /**
     * One of several crafts that stand on the ground, switched off.
     *
     * @param rotors whether their rotors have been switched on before, and so are bodies of their own
     */
    private static void parked(final GameTestHelper helper, final int number, final boolean rotors) {
        final Helicopter heli = new Helicopter(helper, new BlockPos(12, 2, 12), 4, false).build();
        helper.startSequence()
                .thenExecuteAfter(3, heli::assemble)
                .thenExecuteAfter(6, () -> {
                    heli.find();
                    if (rotors) {
                        heli.motor(16);
                    }
                })
                .thenExecuteAfter(40, () -> heli.motor(0))
                .thenExecuteAfter(200, () -> begin(number))
                .thenExecuteAfter(TICKS, () -> {
                    end(number, rotors ? "parked crafts" : "parked crafts whose rotors have never turned");
                    if (rotors) {
                        helper.assertTrue(heli.links() == 8, "the craft should be whole");
                    }
                    heli.remove();
                })
                .thenSucceed();
    }


    private static void begin(final int number) {
        if (number == 0) {
            System.gc();
            Cost.take();
            Packets.take();
        }
    }

    private static void end(final int number, final String name) {
        if (number == 0) {
            AeroSwashplate.LOGGER.info("[gametest] load, {} {}: {}", CRAFTS, name, Cost.take());
            if (Packets.COUNTS) {
                AeroSwashplate.LOGGER.info("[gametest] load, {} {}: {}", CRAFTS, name, Packets.take());
            }
        }
    }

    /**
     * Blocks of the mod that just stand there.
     */
    @GameTest(template = FIELD, batch = "load_idle", timeoutTicks = TIMEOUT)
    public static void loadOfIdleBlocks(final GameTestHelper helper) {
        helper.startSequence()
                .thenExecuteAfter(20, () -> begin(0))
                .thenExecuteAfter(TICKS, () -> {
                    end(0, "times nothing");
                    final var axis = RotatedPillarKineticBlock.AXIS;
                    for (int x = 1; x < 24; x += 2) {
                        for (int z = 1; z < 24; z += 2) {
                            helper.setBlock(new BlockPos(x, 2, z), AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(axis, Direction.Axis.Y));
                            helper.setBlock(new BlockPos(x, 3, z), AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(axis, Direction.Axis.Y));
                            helper.setBlock(new BlockPos(x, 5, z), AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState());
                        }
                    }
                })
                .thenExecuteAfter(40, () -> begin(0))
                .thenExecuteAfter(TICKS, () -> end(0, "times 432 blocks that stand there"))
                .thenSucceed();
    }
}
