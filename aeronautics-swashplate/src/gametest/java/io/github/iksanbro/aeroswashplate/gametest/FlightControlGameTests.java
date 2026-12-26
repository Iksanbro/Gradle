package io.github.iksanbro.aeroswashplate.gametest;

import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.swashplate.ComputerLink;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static io.github.iksanbro.aeroswashplate.gametest.FlightGameTests.leg;

/**
 * The test helicopter flown by the computer of the mod Create: Flight Control. Each test needs that mod in the mods folder of the
 * test server; without it it does nothing.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FlightControlGameTests {
    private static final String FIELD = "field";

    private FlightControlGameTests() {
    }

    /**
     * A flight with the computer: which height it holds on which stretch.
     */
    private static final class Mission {
        final FlightGameTests.Plan plan;
        FlightControlRig rig;
        private final Map<FlightGameTests.Leg, Double> heights = new HashMap<>();
        private double height = Double.NaN;

        Mission(final String name, final int id) {
            this.plan = new FlightGameTests.Plan(name, id);
            // the pilot has the tilt ring by hand, and the rings the range they are placed with
            this.plan.hold = 0;
            this.plan.cyclic = 10;
            this.plan.cargo = FlightControlRig::load;
        }

        /**
         * On the ground: the rotor head is linked by one of its blocks, both stabilizers too, and the computer takes off.
         */
        Mission takeOff(final int rpm, final double to) {
            this.plan.add(leg("spin up", 40 + rpm / 4).thrust(0).rpm(rpm).touching().first(flight -> {
                this.rig = new FlightControlRig(flight.heli);
                this.rig.link(flight.heli.mounts.getLast().getBlockPos());
                this.rig.start();
                this.rig.hold(Double.NaN);
                this.rig.level(true, false);
            }));
            return this.to("take off", 120, to, FlightGameTests.Leg::touching).stay("hover", 60);
        }

        /**
         * Goes to a height and holds it.
         */
        Mission to(final String name, final int ticks, final double to, final Consumer<FlightGameTests.Leg> more) {
            final FlightGameTests.Leg leg = leg(name, ticks).thrust(0);
            more.accept(leg);
            final Consumer<FlightGameTests.Flight> first = leg.first;
            leg.first(flight -> {
                if (first != null) {
                    first.accept(flight);
                }
                this.rig.hold(to);
            });
            this.height = to;
            this.heights.put(leg, to);
            this.plan.add(leg);
            return this;
        }

        Mission stay(final String name, final int ticks) {
            return this.stay(name, ticks, leg -> {
            });
        }

        /**
         * Something happens, and in the end the craft is at its height again.
         */
        Mission stay(final String name, final int ticks, final Consumer<FlightGameTests.Leg> more) {
            return this.to(name, ticks, this.height, more);
        }

        /**
         * A stretch on which the computer does not get what it wants.
         */
        Mission free(final FlightGameTests.Leg leg) {
            this.plan.add(leg);
            return this;
        }

        void fly(final GameTestHelper helper, final Consumer<FlightGameTests.Flight> check) {
            FlightGameTests.fly(helper, this.plan, flight -> {
                flight.flown.forEach(stretch -> AeroSwashplate.LOGGER.info("[gametest] computer {}: {}", this.plan.name, stretch));
                FlightGameTests.whole(flight);
                check.accept(flight);
            });
        }

        /**
         * At the end of its stretches the craft is where the computer should hold it, level and at rest.
         */
        void held(final FlightGameTests.Flight flight, final double off) {
            for (final FlightGameTests.Flown stretch : flight.flown) {
                final Double to = this.heights.get(stretch.leg);
                flight.heli.helper.assertTrue(to == null || Math.abs(stretch.height - to) < 0.3 && Math.abs(stretch.climb) < 0.4 && stretch.wander < off && stretch.rate < 0.05,
                        String.format(Locale.ROOT, "the computer should hold the craft level at a height of %.1f, %s. All: %s", to, stretch, flight));
            }
        }
    }

    private static FlightGameTests.Flown stretch(final FlightGameTests.Flight flight, final String name) {
        return flight.flown.stream().filter(stretch -> stretch.leg.name.equals(name)).findFirst().orElseThrow();
    }

    private static boolean absent(final GameTestHelper helper) {
        return !CompatGameTests.needs(helper, "create_flight_control");
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * Takes off by itself, holds its height and stands level, whatever hits it: a player only has to link the rotor head.
     */
    @GameTest(template = FIELD, batch = "flight_computer", timeoutTicks = 3000)
    public static void flightComputerHoldsTheHelicopter(final GameTestHelper helper) {
        if (absent(helper)) {
            return;
        }
        final Mission mission = new Mission("top speed", 30);
        mission.takeOff(256, 14.0)
                .stay("after a blow", 120, leg -> leg.first(flight -> flight.blow(0.8, 0.0, 0.5)))
                .to("higher", 100, 24.0, leg -> {
                })
                .to("lower", 100, 16.0, leg -> {
                })
                .stay("with a heading", 60, leg -> leg.first(flight -> {
                    flight.heli.repeater.setRange(15);
                    mission.rig.level(true, true);
                }))
                .stay("after a turn", 240, leg -> leg.first(flight -> flight.blow(0.0, 0.4, 0.0)));
        mission.fly(helper, flight -> {
            mission.held(flight, 0.5);
            final double yaw = stretch(flight, "after a turn").yaw;
            helper.assertTrue(Math.abs(yaw) < 3.0, "the computer should turn the craft back to its heading, is off by " + yaw + ". All: " + flight);
        });
    }

    /**
     * With slow rotors, whose disks follow the ring much later.
     */
    @GameTest(template = FIELD, batch = "flight_computer_slow", timeoutTicks = 3000)
    public static void flightComputerWithSlowRotors(final GameTestHelper helper) {
        if (absent(helper)) {
            return;
        }
        final Mission mission = new Mission("slow rotors", 31);
        mission.plan.collective = 10;
        mission.takeOff(64, 12.0)
                .stay("after a blow", 160, leg -> leg.first(flight -> flight.blow(0.4, 0.0, 0.25)))
                .to("higher", 120, 18.0, leg -> {
                })
                .stay("faster", 120, leg -> leg.rpm(128))
                .stay("after another blow", 140, leg -> leg.first(flight -> flight.blow(-0.5, 0.0, 0.5)))
                .fly(helper, flight -> mission.held(flight, 1.0));
    }

    /**
     * A deck of iron around the cabin.
     */
    @GameTest(template = FIELD, batch = "flight_computer_heavy", timeoutTicks = 3000)
    public static void flightComputerCarriesAHeavyCraft(final GameTestHelper helper) {
        if (absent(helper)) {
            return;
        }
        final Mission mission = new Mission("heavy craft", 32);
        mission.plan.blades = 8;
        mission.plan.deck = true;
        mission.plan.collective = 13;
        mission.takeOff(256, 12.0)
                .stay("after a blow", 160, leg -> leg.first(flight -> flight.blow(0.3, 0.0, 0.2)))
                .to("higher", 120, 18.0, leg -> {
                })
                .to("lower", 120, 13.0, leg -> {
                })
                .fly(helper, flight -> mission.held(flight, 1.0));
    }

    /**
     * The pilot goes before the computer, ring by ring, and the computer has the craft back as soon as the signal is gone.
     */
    @GameTest(template = FIELD, batch = "flight_computer_pilot", timeoutTicks = 3000)
    public static void flightComputerLeavesTheRingsToThePilot(final GameTestHelper helper) {
        if (absent(helper)) {
            return;
        }
        final Mission mission = new Mission("with a pilot", 33);
        final double[] collective = new double[2];
        mission.takeOff(256, 14.0)
                .free(leg("climbs by hand", 50).thrust(8))
                .stay("back", 120)
                .free(leg("leans by hand", 20).thrust(0).tilt(0, 0, 8, 0))
                .stay("level", 180)
                .free(leg("turns by hand", 40).thrust(0).differential(15))
                .stay("straight on", 100)
                .free(leg("the other autopilot", 100).thrust(0).tilt(15, 0, 0, 0).first(flight -> flight.hold(20)))
                .stay("level on that one", 100)
                .stay("by hand again", 100, leg -> leg.first(flight -> flight.hold(0)))
                .free(leg("switched off", 16).thrust(0).first(flight -> mission.rig.on(false)))
                .stay("switched on", 160, leg -> leg.first(flight -> {
                    collective[0] = flight.heli.thrustRing.getCollectiveDegrees();
                    collective[1] = flight.heli.thrustRing.isSteered() ? 1.0 : 0.0;
                    mission.rig.on(true);
                }));
        mission.fly(helper, flight -> {
            mission.held(flight, 1.0);
            final FlightGameTests.Flown up = stretch(flight, "climbs by hand");
            helper.assertTrue(up.climb > 1.0 && up.most < 1.0, "the pilot should climb, level: " + up);
            final FlightGameTests.Flown lean = stretch(flight, "leans by hand");
            helper.assertTrue(lean.most > 4.0 && Math.abs(lean.height - 14.0) < 1.0, "the pilot should lean the craft at its height: " + lean);
            helper.assertTrue(Math.abs(stretch(flight, "turns by hand").yaw) > 5.0, "the pilot should turn the craft: " + stretch(flight, "turns by hand"));
            final FlightGameTests.Flown other = stretch(flight, "the other autopilot");
            helper.assertTrue(Math.abs(other.lean - 20.0) < 1.0 && Math.abs(other.height - 14.0) < 1.0, "the tilt ring should hold its angle, and the computer the height: " + other);
            final FlightGameTests.Flown off = stretch(flight, "switched off");
            helper.assertTrue(collective[0] == 0.0 && collective[1] == 0.0 && off.climb < -4.0,
                    "without the computer the rings should do what their signals say, the thrust ring is at " + collective[0] + ", " + off);
        });
    }

    /**
     * Nobody is near, the craft is unloaded in flight, somebody comes back: the computer still has its rotor head, and flies on.
     */
    @GameTest(template = FIELD, batch = "flight_computer_away", timeoutTicks = 3000)
    public static void flightComputerFliesOnAfterUnloading(final GameTestHelper helper) {
        if (absent(helper)) {
            return;
        }
        final Mission mission = new Mission("unloaded", 34);
        mission.takeOff(256, 14.0)
                // (the chunks of the test itself always stay loaded)
                .stay("far away", 60, leg -> leg.first(flight -> flight.shift(0.0, 0.0, -600.0)))
                .free(leg("nobody there", 20).thrust(0).first(FlightGameTests.Flight::leave))
                .stay("back again", 120, leg -> leg.first(flight -> mission.rig.find(flight.heli.craft)));
        mission.fly(helper, flight -> {
            mission.held(flight, 0.5);
            helper.assertTrue(mission.rig.numberOf(flight.heli.tiltRing.getBlockPos()) == 1 && flight.heli.tiltRing.computerLink().isLinked(),
                    "the computer should still have the rotor head");
        });
    }

    /**
     * The world is left in flight and entered again: nobody has to touch the computer or its links. Two runs of the server on one world, see
     * {@link FlightGameTests#relogInFlight}.
     */
    @GameTest(template = FIELD, batch = "flight_computer_relog", timeoutTicks = 3000)
    public static void relogWithAFlightComputer(final GameTestHelper helper) {
        final String phase = System.getProperty("aeroswashplate.gametest.phase", "");
        final Path file = helper.getLevel().getServer().getServerDirectory().resolve("relog-computer.txt");
        if (absent(helper)) {
            return;
        }
        if (phase.equals("save")) {
            final Mission mission = new Mission("before the server stops", 36);
            mission.takeOff(256, 14.0).stay("far away", 80, leg -> leg.first(flight -> flight.shift(0.0, 0.0, -1900.0)));
            mission.plan.stays = true;
            mission.fly(helper, flight -> {
                mission.held(flight, 0.5);
                flight.leaveTo(file);
            });
        } else if (phase.equals("load")) {
            final FlightGameTests.Plan plan = new FlightGameTests.Plan("after the server has started", 36).add(leg("flies on", 60).thrust(0),
                    leg("after a blow", 140).thrust(0).first(flight -> flight.blow(0.6, 0.0, -0.4)));
            plan.hold = 0;
            FlightGameTests.flyOn(helper, file, plan, flight -> {
                final FlightControlRig rig = new FlightControlRig(flight.heli);
                helper.assertTrue(flight.heli.tiltRing.computerLink().isLinked() && rig.numberOf(flight.heli.tiltRing.getBlockPos()) == 1, "the link should be there again");
            }, flight -> {
                flight.flown.forEach(stretch -> AeroSwashplate.LOGGER.info("[gametest] computer {}: {}", plan.name, stretch));
                FlightGameTests.whole(flight);
                for (final FlightGameTests.Flown stretch : flight.flown) {
                    helper.assertTrue(Math.abs(stretch.height - 14.0) < 0.3 && stretch.wander < 0.5 && stretch.rate < 0.05,
                            "the computer should hold the craft as before, " + stretch + ". All: " + flight);
                }
            });
        } else {
            helper.succeed();
        }
    }

    /**
     * A gearshift turns the upper rotor the other way, and it is built like the lower one.
     */
    @GameTest(template = FIELD, batch = "flight_computer_gearshift", timeoutTicks = 3000)
    public static void flightComputerWithAGearshift(final GameTestHelper helper) {
        if (absent(helper)) {
            return;
        }
        final Mission mission = new Mission("gearshift", 35);
        mission.plan.gearshift = true;
        mission.takeOff(192, 14.0)
                .stay("after a blow", 120, leg -> leg.first(flight -> flight.blow(0.6, 0.0, -0.5)))
                .fly(helper, flight -> mission.held(flight, 0.5));
    }

    /**
     * One side of the cabin is of iron. Up to its height the computer wants more thrust than there is, and gets lost in its
     * sums: what it does not get out of them the rotor head makes up for.
     */
    @GameTest(template = FIELD, batch = "flight_computer_load", timeoutTicks = 3000)
    public static void flightComputerTakesOffWithALoad(final GameTestHelper helper) {
        if (absent(helper)) {
            return;
        }
        final Mission mission = new Mission("with a load", 37);
        mission.plan.cargo = heli -> {
            FlightControlRig.load(heli);
            for (int z = -2; z <= 2; z++) {
                heli.level.setBlock(heli.at(2, 2, z), Blocks.IRON_BLOCK.defaultBlockState(), 3);
            }
        };
        mission.takeOff(256, 24.0).fly(helper, flight -> {
            mission.held(flight, 0.5);
            helper.assertTrue(stretch(flight, "take off").most < 2.0, "the load should not lean the craft: " + stretch(flight, "take off"));
        });
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * Whichever block of the rotor head is clicked, the computer gets the same thruster; a second time takes it away. A link made on the
     * ground is there on the assembled craft, and what is broken is forgotten on both sides.
     */
    @GameTest(template = FIELD, batch = "flight_computer_links", timeoutTicks = 600)
    public static void flightComputerLinksByAnyBlock(final GameTestHelper helper) {
        if (absent(helper)) {
            return;
        }
        FlightGameTests.open(helper);
        final Helicopter heli = new Helicopter(helper, FlightGameTests.PAD, 4, true).build();
        FlightControlRig.load(heli);
        final FlightControlRig[] rig = new FlightControlRig[1];
        helper.startSequence().thenExecuteAfter(3, () -> {
            rig[0] = FlightControlRig.onTheGround(heli);
            final BlockPos head = heli.at(0, heli.headHeights()[0], 0);
            for (final int height : heli.headHeights()) {
                final BlockPos at = heli.at(0, height, 0);
                rig[0].link(at);
                helper.assertTrue(rig[0].numberOf(head) == 1 && ring(heli, head).computerLink().isLinked(), "a click on the block at height " + height + " should link the tilt ring");
                helper.assertTrue(rig[0].computer.getThrusterIndex(at) == (at.equals(head) ? 1 : 0), "only the tilt ring should be linked");
                rig[0].link(at);
                helper.assertTrue(rig[0].numberOf(head) == 0 && !ring(heli, head).computerLink().isLinked(), "a second click should take the link away");
            }
            rig[0].link(head);
            heli.assemble();
        }).thenExecuteAfter(6, () -> {
            heli.find();
            rig[0].find(heli.craft);
            helper.assertTrue(rig[0].numberOf(heli.tiltRing.getBlockPos()) == 1 && heli.tiltRing.computerLink().isLinked(), "the link should be there on the craft, "
                    + rig[0].numberOf(heli.tiltRing.getBlockPos()) + ", " + heli.tiltRing.computerLink().isLinked());
            // without the tilt ring the thrust ring stands for the head
            heli.level.destroyBlock(heli.tiltRing.getBlockPos(), false);
            helper.assertTrue(rig[0].numberOf(heli.tiltRing.getBlockPos()) == 0, "the computer should forget the broken ring");
            rig[0].link(heli.thrustRing.getBlockPos());
            helper.assertTrue(rig[0].numberOf(heli.thrustRing.getBlockPos()) == 1 && heli.thrustRing.computerLink().isLinked(), "the thrust ring should be linked");
            heli.level.destroyBlock(rig[0].computer.getBlockPos(), false);
        }).thenExecuteAfter(25, () -> {
            helper.assertTrue(!heli.thrustRing.computerLink().isLinked(), "the ring should forget the broken computer");
            heli.remove();
        }).thenSucceed();
    }

    /**
     * Whoever looks at a ring with goggles reads what is missing before the computer moves it: one thing after the other.
     */
    @GameTest(template = FIELD, batch = "flight_computer_waits", timeoutTicks = 600)
    public static void ringsTellWhatTheComputerWaitsFor(final GameTestHelper helper) {
        if (absent(helper)) {
            return;
        }
        FlightGameTests.open(helper);
        final Helicopter heli = new Helicopter(helper, FlightGameTests.PAD, 4, true).build();
        FlightControlRig.load(heli);
        final FlightControlRig[] rig = new FlightControlRig[1];
        helper.startSequence().thenExecuteAfter(3, () -> {
            rig[0] = FlightControlRig.onTheGround(heli);
            final BlockPos head = heli.at(0, heli.headHeights()[0], 0);
            waitsFor(helper, ring(heli, head), null);
            rig[0].link(head);
            // (as somebody places it)
            waitsFor(helper, ring(heli, head), "off");
            rig[0].computer.setWorking(true);
            waitsFor(helper, ring(heli, head), "preview");
            rig[0].computer.workDryRun = false;
            waitsFor(helper, ring(heli, head), "no_craft");
            heli.assemble();
        }).thenExecuteAfter(6, () -> {
            heli.find();
            rig[0].find(heli.craft);
            waitsFor(helper, heli.tiltRing, "no_spin");
            // (only the ring with the link says so)
            waitsFor(helper, heli.thrustRing, null);
            heli.motor(64);
            rig[0].start();
        }).thenExecuteAfter(20, () -> {
            waitsFor(helper, heli.tiltRing, null);
            helper.assertTrue(heli.tiltRing.isSteered(), "the computer should move the ring");
            rig[0].computer.setWorking(false);
        }).thenExecuteAfter(5, () -> {
            waitsFor(helper, heli.tiltRing, "off");
            heli.remove();
        }).thenSucceed();
    }

    private static void waitsFor(final GameTestHelper helper, final RingBlockEntity ring, @Nullable final String what) {
        helper.assertTrue(Objects.equals(ring.computerWaitsFor(), what), "the ring should say that the computer waits for " + what + ", not for " + ring.computerWaitsFor());
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * Four rotors, each with a thrust ring and nothing else: the computer levels the craft by their thrust alone.
     */
    @GameTest(template = FIELD, batch = "flight_computer_drone", timeoutTicks = 3000)
    public static void flightComputerFliesADrone(final GameTestHelper helper) {
        fly(helper, 9.1, 128, () -> Drone.quadcopter(helper, FlightGameTests.PAD, false), (drone, rig, all, sequence) -> sequence.thenExecuteAfter(100, () -> {
            drone.held("after a blow", 9.1, 0.5, all);
            helper.assertTrue(Math.abs(drone.heading()) < 2.0, "nothing should turn it:" + all);
            drone.cargo();
        }).thenExecuteAfter(180, () -> {
            drone.held("with cargo on one arm", 9.1, 0.5, all);
            helper.assertTrue(Math.abs(drone.heading()) < 2.0 && Math.abs(drone.rate().y) < 0.01, "the cargo should not turn it:" + all);
        }));
    }

    /**
     * The same with its cargo on one arm from the start.
     */
    @GameTest(template = FIELD, batch = "flight_computer_loaded_drone", timeoutTicks = 3000)
    public static void flightComputerTakesOffWithALoadedDrone(final GameTestHelper helper) {
        fly(helper, 9.1, 128, () -> Drone.quadcopter(helper, FlightGameTests.PAD, false).cargo(), (drone, rig, all, sequence) -> sequence.thenExecuteAfter(100, () -> {
            drone.held("after a blow", 9.1, 0.5, all);
        }));
    }

    /**
     * With a tilt ring under each of them it also holds its heading.
     */
    @GameTest(template = FIELD, batch = "flight_computer_tilting_drone", timeoutTicks = 3000)
    public static void flightComputerTurnsADrone(final GameTestHelper helper) {
        fly(helper, 8.6, 128, () -> Drone.quadcopter(helper, FlightGameTests.PAD, true), (drone, rig, all, sequence) -> sequence.thenExecuteAfter(100, () -> {
            drone.held("after a blow", 8.6, 0.5, all);
            rig[0].level(true, true);
        }).thenExecuteAfter(20, () -> {
            drone.note("with a heading", all);
            drone.blow(0.0, 0.4, 0.0);
        }).thenExecuteAfter(160, () -> {
            drone.held("after a turn", 8.6, 0.5, all);
            helper.assertTrue(Math.abs(drone.heading()) < 5.0 && Math.abs(drone.rate().y) < 0.05, "it should turn back:" + all);
        }));
    }

    /**
     * One rotor and a tail rotor: the computer does not know that the air drags the big one round, the tail rotor has to push against that.
     */
    @GameTest(template = FIELD, batch = "flight_computer_tail", timeoutTicks = 3000)
    public static void flightComputerWithATailRotor(final GameTestHelper helper) {
        withATailRotor(helper, false);
    }

    /**
     * A tail rotor that pushes both ways: the computer does not ask it for anything until it wants a 25th of all it has.
     */
    @GameTest(template = FIELD, batch = "flight_computer_reversible_tail", timeoutTicks = 3000)
    public static void flightComputerWithAReversibleTailRotor(final GameTestHelper helper) {
        withATailRotor(helper, true);
    }

    private static void withATailRotor(final GameTestHelper helper, final boolean reversible) {
        fly(helper, 9.1, 128, () -> Drone.helicopter(helper, FlightGameTests.PAD, reversible), (drone, rig, all, sequence) -> {
            // (the tail rotor pushes it to the side as well, with nobody to lean the craft against that)
            helper.onEachTick(() -> {
                if (drone.craft != null && !drone.craft.isRemoved()) {
                    drone.stop();
                }
            });
            final double[] heading = new double[1];
            sequence.thenExecuteAfter(140, () -> {
                drone.held("after a blow", 9.1, 0.5, all);
                helper.assertTrue(Math.abs(drone.rate().y) < 0.05, "nothing should turn it:" + all);
                // (from now on the computer holds the heading it has)
                rig[0].level(true, true);
                heading[0] = drone.heading();
            }).thenExecuteAfter(100, () -> {
                drone.held("with a heading", 9.1, 0.5, all);
                helper.assertTrue(Math.abs(drone.heading() - heading[0]) < 1.0, "it should hold its heading:" + all);
                drone.blow(0.0, 0.4, 0.0);
            }).thenExecuteAfter(160, () -> {
                drone.held("after a turn", 9.1, 0.5, all);
                helper.assertTrue(Math.abs(drone.heading() - heading[0]) < 3.0 && Math.abs(drone.rate().y) < 0.05, "it should turn back:" + all);
            });
        });
    }

    /**
     * A rotor head that is not on the craft itself but on a bearing of it, turned 30 degrees: linked by the bearing. The computer asks for a
     * force in the frame of the head, along its mast.
     */
    @GameTest(template = FIELD, batch = "flight_computer_nacelle", timeoutTicks = 600)
    public static void flightComputerWithAHeadOnABearing(final GameTestHelper helper) {
        if (absent(helper)) {
            return;
        }
        FlightGameTests.open(helper);
        final Drone drone = Drone.nacelle(helper, FlightGameTests.PAD);
        FlightControlRig.load(drone.level, drone.at(0, 2, 0));
        final FlightControlRig[] rig = new FlightControlRig[1];
        helper.startSequence().thenExecuteAfter(3, drone::assemble).thenExecuteAfter(6, () -> {
            drone.find();
            rig[0] = new FlightControlRig(helper, drone.ground.getY(), drone.craft);
            drone.bearing().give(PercentGameTests.REMOTE, 0, 1.0 / 3.0);
        }).thenExecuteAfter(60, () -> {
            final UpperRingBlockEntity ring = drone.ringOnBearing();
            rig[0].link(ring.getBlockPos(), drone.on(Drone.BEARING));
            helper.assertTrue(ring.computerLink().isLinked(), "the rotor head should be linked");
            rig[0].start();
            // a little higher than it stands: it is too heavy to get there
            rig[0].hold(drone.craft.logicalPose().position().y() - drone.ground.getY() + 0.2);
            rig[0].level(true, false);
        }).thenExecuteAfter(60, () -> {
            final UpperRingBlockEntity ring = drone.ringOnBearing();
            final ComputerLink link = ring.computerLink();
            final long now = helper.getLevel().getGameTime();
            final String info = String.format(Locale.ROOT, "linked %s, active %s, asked for %s of %.0f, pushes %.0f with %.2f°, the bearing at %.2f°", link.isLinked(), link.isActive(now),
                    link.force(), link.capacity(now), link.thrust(now), ring.getCollectiveDegrees(), drone.bearing().standingAngle());
            AeroSwashplate.LOGGER.info("[gametest] nacelle: {}", info);
            helper.assertTrue(link.isLinked() && link.isActive(now) && Math.abs(drone.bearing().standingAngle() - 30.0) < 1.0, "the computer should have the rotor on the turned bearing, " + info);
            helper.assertTrue(link.force().y() > 50.0 && link.force().y() < 0.9 * link.capacity(now) && link.force().y() > 0.999 * link.force().length()
                            && Math.abs(link.thrust(now) / link.force().y() - 1.0) < 0.02,
                    "the rotor should push along its mast as hard as the computer asks, " + info);
            drone.remove();
        }).thenSucceed();
    }

    @FunctionalInterface
    private interface DroneFlight {
        void then(Drone drone, FlightControlRig[] rig, StringBuilder all, GameTestSequence sequence);
    }

    /**
     * Takes off, hovers and gets a blow.
     *
     * @param height where it hovers when the computer has its center of mass 10 blocks above the ground
     */
    private static void fly(final GameTestHelper helper, final double height, final int rpm, final Supplier<Drone> build, final DroneFlight flight) {
        if (absent(helper)) {
            return;
        }
        FlightGameTests.open(helper);
        final Drone drone = build.get();
        FlightControlRig.load(drone.level, drone.at(0, 2, 0));
        final FlightControlRig[] rig = new FlightControlRig[1];
        final StringBuilder all = new StringBuilder();
        final double[] most = new double[1];
        helper.onEachTick(() -> {
            if (drone.craft != null && !drone.craft.isRemoved()) {
                most[0] = Math.max(most[0], drone.lean());
            }
        });
        final GameTestSequence sequence = helper.startSequence().thenExecuteAfter(3, drone::assemble).thenExecuteAfter(6, () -> {
            drone.find();
            rig[0] = new FlightControlRig(helper, drone.ground.getY(), drone.craft);
            for (final Drone.Head head : drone.heads) {
                rig[0].link(drone.on(head.mount()));
                helper.assertTrue(rig[0].numberOf(drone.on(head.link())) > 0, "every head should be linked");
                drone.motor(head, rpm);
            }
            rig[0].start();
            rig[0].hold(Double.NaN);
            rig[0].level(true, false);
        }).thenExecuteAfter(40 + rpm / 4, () -> {
            drone.note("spin up", all);
            rig[0].hold(10.0);
        }).thenExecuteAfter(140, () -> {
            all.append(String.format(Locale.ROOT, "%nleaned %.2f° at most on its way up", most[0]));
            helper.assertTrue(most[0] < 2.0, "it should take off level:" + all);
            drone.held("hover", height, 0.5, all);
            drone.blow(0.5, 0.0, 0.3);
        });
        flight.then(drone, rig, all, sequence);
        sequence.thenExecuteAfter(1, () -> {
            AeroSwashplate.LOGGER.info("[gametest] drone {}", all);
            drone.remove();
        }).thenSucceed();
    }

    private static RingBlockEntity ring(final Helicopter heli, final BlockPos pos) {
        return (RingBlockEntity) heli.level.getBlockEntity(pos);
    }
}
