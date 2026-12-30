package io.github.iksanbro.aeroswashplate.gametest;

import ace.flight.api.IFCCFlapBearing;
import ace.flight.block.CreativeFlightControlComputerBlockEntity;
import ace.flight.block.CreativeSmallSmartVectorThrusterBlock;
import ace.flight.block.DistanceCouplerBlockEntity;
import ace.flight.block.FlightControlRedstoneProxyBlockEntity;
import ace.flight.block.IntegratedSailBlockEntity;
import ace.flight.control.AttitudeHoldMode;
import ace.flight.navigation.NavigationProfileDraft.EndBehavior;
import ace.flight.physics.IntegratedSailMode;
import ace.flight.redstone.FaceAssignment;
import ace.flight.redstone.ProxyFace;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import dev.simulated_team.simulated.content.blocks.lasers.optical_sensor.OpticalSensorBlock;
import dev.simulated_team.simulated.content.blocks.lasers.optical_sensor.OpticalSensorBlockEntity;
import dev.simulated_team.simulated.index.SimBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import static io.github.iksanbro.aeroswashplate.gametest.AutopilotFlights.ahead;
import static io.github.iksanbro.aeroswashplate.gametest.AutopilotFlights.to;
import static io.github.iksanbro.aeroswashplate.gametest.FlightOrders.press;
import static io.github.iksanbro.aeroswashplate.gametest.FlightOrders.signal;

/**
 * More of what {@link FlightFunctionGameTests} does: with the blocks of the mod Create: Flight Control that not every craft has. Only touched if
 * that mod is there.
 */
final class OtherFunctions {
    private OtherFunctions() {
    }

    // ------------------------------------------------------------------------------------------------------------
    // the distance regulator

    /**
     * @param looks where the sensor looks: down, or to the front of the craft
     */
    private static BlockState sensor(final Direction looks) {
        final BlockState sensor = SimBlocks.OPTICAL_SENSOR.getDefaultState();
        return looks == Direction.DOWN ? sensor.setValue(OpticalSensorBlock.TARGET, AttachFace.FLOOR).setValue(OpticalSensorBlock.FACING, Direction.NORTH)
                : sensor.setValue(OpticalSensorBlock.TARGET, AttachFace.WALL).setValue(OpticalSensorBlock.FACING, looks);
    }

    /**
     * @param damping how much it minds the speed
     * @param lower   it keeps the craft between that far away
     * @param upper   and that far [m]
     * @param outside or out of that instead
     */
    private static void keep(final FlightControlRig rig, final double damping, final double lower, final double upper, final boolean outside) {
        rig.other(DistanceCouplerBlockEntity.class).setConfig(true, 3.0, damping, lower, upper, outside, DistanceCouplerBlockEntity.DistanceMode.AVERAGE);
    }

    private static void ease(final FlightControlRig rig) {
        rig.other(DistanceCouplerBlockEntity.class).setConfig(false, 3.0, 0.0, 2.0, 8.0, false, DistanceCouplerBlockEntity.DistanceMode.AVERAGE);
    }

    private static double distance(final FlightProgram program) {
        return program.rig().other(DistanceCouplerBlockEntity.class).lastDistance;
    }

    /**
     * It keeps the craft so high over the ground, by a sensor that looks down.
     */
    static void distanceRegulator(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("distance", 80, 256).with(heli -> {
            heli.put(-2, 1, 1, FlightControlRig.block("distance_coupler"));
            heli.put(3, 0, 0, sensor(Direction.DOWN));
        });
        program.then("up", 220, rig -> {
                    rig.measure(rig.other(DistanceCouplerBlockEntity.class), rig.other(OpticalSensorBlockEntity.class).getBlockPos());
                    rig.hold(14.0);
                    rig.level(true, true);
                }).height(14.0, 0.1)
                .then("down to its range", 240, rig -> {
                    rig.hold(Double.NaN);
                    keep(rig, 0.0, 6.0, 9.0, false);
                }).is("distance", () -> distance(program), 9.0, 0.3).never("below", () -> 9.0 - distance(program), 0.5).flies(0.0, 0.0, 0.0).leans(0.5)
                .then("up to its range", 200, rig -> keep(rig, 0.0, 11.0, 13.0, false)).is("distance", () -> distance(program), 11.0, 0.3)
                .never("above", () -> distance(program) - 11.0, 0.5).flies(0.0, 0.0, 0.0).leans(0.5)
                .then("a hit", 240, rig -> program.blow(0.8, 0.5, -0.6)).is("distance", () -> distance(program), 11.0, 0.5).leans(0.6)
                .then("a route goes first", 300, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(0, 20, 0), to(8, 20, 0))).stays(8.0, 20.0, 0.0, 0.1)
                .then("and then it is back", 240, rig -> rig.terminal.setDefaultEnabled(rig.terminal.getConfigRevision(), false))
                .is("distance", () -> distance(program), 13.0, 0.3).never("below", () -> 13.0 - distance(program), 0.5).flies(0.0, 0.0, 0.0)
                .then("nobody steers", 200, rig -> {
                    rig.coast(true);
                    keep(rig, 0.0, 6.0, 8.0, false);
                }).is("distance", () -> distance(program), 7.0, 1.4)
                .then("it stays there", 400, rig -> {
                }).never("too low", () -> 6.0 - distance(program), 0.4).never("too high", () -> distance(program) - 8.0, 0.4).leans(1.0)
                .then("out of that", 200, rig -> {
                    rig.coast(false);
                    keep(rig, 0.0, 5.0, 14.0, true);
                }).is("distance", () -> distance(program), 5.0, 0.3).never("below", () -> 5.0 - distance(program), 0.5)
                .then("damped", 240, rig -> keep(rig, 4.0, 8.0, 10.0, false)).is("distance", () -> distance(program), 8.0, 0.3).leans(0.5)
                .then("far up", 400, rig -> {
                    ease(rig);
                    rig.hold(70.0);
                }).height(70.0, 0.1)
                .then("and all the way down", 400, rig -> {
                    rig.hold(Double.NaN);
                    keep(rig, 0.0, 6.0, 9.0, false);
                }).is("distance", () -> distance(program), 9.0, 0.3).never("below", () -> 9.0 - distance(program), 0.8).flies(0.0, 0.0, 0.0).leans(0.5);
        program.fly(helper);
    }

    /**
     * So far away from what is in front of it.
     */
    static void distanceAhead(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("distance ahead", 81, 256).with(heli -> {
            heli.put(-2, 1, 1, FlightControlRig.block("distance_coupler"));
            heli.put(1, 0, -4, sensor(Direction.NORTH));
        });
        program.then("up", 200, rig -> {
                    rig.measure(rig.other(DistanceCouplerBlockEntity.class), rig.other(OpticalSensorBlockEntity.class).getBlockPos());
                    rig.hold(8.0);
                    rig.level(true, true);
                    wall(program, true);
                }).height(8.0, 0.1)
                .then("to the wall", 240, rig -> keep(rig, 0.0, 3.0, 5.0, false)).is("distance", () -> distance(program), 5.0, 0.3)
                .never("closer", () -> 5.0 - distance(program), 0.5).height(8.0, 0.2).flies(0.0, 0.0, 0.0).leans(1.0)
                .then("away from it", 200, rig -> keep(rig, 0.0, 8.0, 9.0, false)).is("distance", () -> distance(program), 8.0, 0.3)
                .never("further", () -> distance(program) - 8.0, 0.5).height(8.0, 0.2).flies(0.0, 0.0, 0.0).leans(1.0)
                .then("a hit", 240, rig -> program.blow(0.8, 0.5, -0.6)).is("distance", () -> distance(program), 8.5, 0.7).height(8.0, 0.2).leans(1.0).points(0.0)
                .then("sideways", 120, rig -> rig.go(0, 0, 5)).flies(0.0, 0.0, 1.667).is("distance", () -> distance(program), 8.5, 0.7).height(8.0, 0.2)
                .then("stop", 120, rig -> rig.go(0, 0, 0)).flies(0.0, 0.0, 0.0)
                .then("nobody steers", 240, rig -> {
                    rig.coast(true);
                    keep(rig, 0.0, 4.0, 6.0, false);
                }).is("distance", () -> distance(program), 5.0, 1.4).height(8.0, 0.2)
                .then("damped", 240, rig -> {
                    rig.coast(false);
                    keep(rig, 2.0, 3.0, 4.0, false);
                }).is("distance", () -> distance(program), 4.0, 0.3).never("closer", () -> 4.0 - distance(program), 0.5).height(8.0, 0.2).leans(1.0)
                // its sensor sees nothing any more, and that is far away
                .then("the wall is gone", 100, rig -> wall(program, false)).never("speed", () -> Math.abs(program.goes().z), 16.0).height(8.0, 1.0)
                .then("switched off", 200, OtherFunctions::ease).flies(0.0, 0.0, 0.0).height(8.0, 0.2).leans(1.0);
        program.fly(helper);
    }

    /**
     * A wall of stone, 16 blocks to the north of where the craft stood.
     */
    private static void wall(final FlightProgram program, final boolean there) {
        for (final BlockPos pos : BlockPos.betweenClosed(program.ground().offset(-16, 0, -16), program.ground().offset(16, 16, -16))) {
            program.heli().level.setBlock(pos, there ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // the computer that needs no thrusters

    /**
     * It pushes the craft by itself. Rotors that turn and do nothing should not disturb it, and one more pilot on the rings neither.
     */
    static void creativeComputer(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("creative computer", 82, 256).with(heli -> heli.put(-2, 1, 1, FlightControlRig.block("creative_flight_control_computer"))).pushed();
        final Supplier<CreativeFlightControlComputerBlockEntity> creative = () -> program.rig().other(CreativeFlightControlComputerBlockEntity.class);
        // (it does not know the weight of the hubs, and only gives way to what the air does with the rotors: they stand flat
        // in the wind while it climbs, and it takes it a while to be all level after that)
        program.then("up", 200, rig -> {
                    rig.on(false);
                    creative.get().altitudeMode = 1;
                    creative.get().hasSetAltitude = true;
                    creative.get().presetAltitude = program.ground().getY() + 15.0;
                    creative.get().altitudeDefaultEnabled = true;
                    creative.get().attitudeMode = AttitudeHoldMode.LEVEL;
                    creative.get().attitudeDefaultEnabled = true;
                    creative.get().setComputerDefaultEnabled(true);
                }).height(15.0, 0.1).leans(1.0).points(0.0).flies(0.0, 0.0, 0.0)
                .then("a hit", 200, rig -> program.blow(0.8, 0.5, -0.6)).height(15.0, 0.1).leans(1.0).points(0.0)
                .then("forwards", 160, rig -> signal(creative.get(), "velocity.body_vz_neg", 15)).is("forwards", () -> program.goes().z, 4.7, 0.4).height(15.0, 0.1).leans(4.0).points(0.0)
                .then("stop", 160, rig -> signal(creative.get(), "velocity.body_vz_neg", 0)).flies(0.0, 0.0, 0.0).height(15.0, 0.1).leans(1.5)
                .then("the rotors lift, too", 200, rig -> program.heli().thrustRing.setPitchRange(2)).height(16.3, 0.5).points(0.0).leans(4.0);
        program.pilot(3).then("and no more", 160, rig -> {
                }).height(15.0, 0.1).flies(0.0, 0.0, 0.0).leans(1.5)
                .then("round", 160, rig -> {
                    creative.get().attitudeDefaultEnabled = false;
                    signal(creative.get(), "angular.body_wy_pos", 15);
                }).is("turns", () -> program.rate().y, 0.17, 0.04).height(15.0, 0.1)
                .then("no more round", 100, rig -> signal(creative.get(), "angular.body_wy_pos", 0)).turns(0.0).height(15.0, 0.1);
        program.fly(helper);
    }

    // ------------------------------------------------------------------------------------------------------------
    // wings

    /**
     * Wings of the mod on the hull: the faster it flies the more they push it, down when it leans forwards and up when it slows down. They work by
     * themselves until they are linked to the computer, then as much as it lets them.
     */
    static void wings(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("wings", 100, 256).with(heli -> {
            for (final int x : new int[]{-2, 2}) {
                heli.put(x, 1, 1, FlightControlRig.block("copycat_integrated_sail_ii"));
                heli.put(x, 1, -2, FlightControlRig.block("copycat_integrated_sail_ii"));
            }
        }).pushed();
        final DoubleSupplier low = () -> 15.0 - program.high();
        final DoubleSupplier high = () -> program.high() - 15.0;
        program.then("up", 240, rig -> {
                    rig.others(IntegratedSailBlockEntity.class).forEach(sail -> sail.setSettings(true, IntegratedSailMode.SAIL));
                    rig.limit(10.0);
                    rig.hold(15.0);
                    rig.level(true, true);
                }).height(15.0, 0.1).leans(0.5).points(0.0)
                .then("forwards", 240, rig -> rig.go(15, 0, 0)).is("forwards", () -> program.goes().z, 10.0, 0.6).never("low", low, 0.6).never("high", high, 0.6).points(0.0)
                // (nobody knows of them yet, and as it leans back they lift more than it weighs)
                .then("stop", 240, rig -> rig.go(0, 0, 0)).flies(0.0, 0.0, 0.0).never("low", low, 0.6).never("high", high, 2.5).leans(0.5)
                .then("a hit", 240, rig -> program.blow(0.8, 0.5, -0.6)).height(15.0, 0.1).leans(1.0).points(0.0)
                .then("linked, sideways", 240, rig -> {
                    rig.others(IntegratedSailBlockEntity.class).forEach(sail -> rig.link(sail.getBlockPos()));
                    rig.go(0, 0, 15);
                }).is("right", () -> program.goes().x, 10.0, 0.6).never("low", low, 0.1).never("high", high, 0.1).points(0.0)
                .then("stop again", 240, rig -> rig.go(0, 0, 0)).flies(0.0, 0.0, 0.0).never("low", low, 0.1).never("high", high, 0.1).leans(0.5)
                .then("a route", 900, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(0, 20, 0), to(40, 25, 0), to(40, 15, 40))).stays(40.0, 15.0, 40.0, 0.1).leans(0.5).points(0.0)
                .then("symmetric ones", 600, rig -> {
                    rig.others(IntegratedSailBlockEntity.class).forEach(sail -> sail.setSettings(true, IntegratedSailMode.SYMMETRIC));
                    program.route(EndBehavior.HOLD_LAST_TARGET, to(0, 15, 0));
                }).stays(0.0, 15.0, 0.0, 0.1).leans(0.5).points(0.0);
        program.fly(helper);
    }

    /**
     * Bearings at the bow hold sails across the craft, like the elevators of an airplane, and the computer turns those as well.
     */
    static void flaps(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("flaps", 103, 256).with(heli -> {
            final BlockState motor = AllBlocks.CREATIVE_MOTOR.getDefaultState();
            final BlockState bearing = AllBlocks.MECHANICAL_BEARING.getDefaultState();
            heli.put(-1, 1, -3, motor.setValue(CreativeMotorBlock.FACING, Direction.WEST));
            heli.put(-2, 1, -3, bearing.setValue(BearingBlock.FACING, Direction.WEST));
            heli.put(2, 1, -3, motor.setValue(CreativeMotorBlock.FACING, Direction.EAST));
            heli.put(3, 1, -3, bearing.setValue(BearingBlock.FACING, Direction.EAST));
        }).pushed();
        final DoubleSupplier off = () -> Math.abs(program.high() - 15.0);
        final DoubleSupplier turned = () -> program.rig().others(MechanicalBearingBlockEntity.class).stream()
                .mapToDouble(bearing -> Math.abs(((IFCCFlapBearing) bearing).getFCCFlapCurrentAngleDeg())).max().orElse(0.0);
        program.then("up", 240, rig -> {
                    for (final MechanicalBearingBlockEntity bearing : rig.others(MechanicalBearingBlockEntity.class)) {
                        final Direction facing = bearing.getBlockState().getValue(BearingBlock.FACING);
                        for (int i = 1; i <= 2; i++) {
                            helper.getLevel().setBlock(bearing.getBlockPos().relative(facing, i), LinkageGameTests.sail(), 3);
                        }
                        bearing.assemble();
                        rig.link(bearing.getBlockPos());
                        final int sails = ((IFCCFlapBearing) bearing).getFCCFlapSurfaceCount();
                        helper.assertTrue(sails == 2, "the bearing should hold two sails, not " + sails);
                    }
                    rig.limit(10.0);
                    rig.hold(15.0);
                    rig.level(true, true);
                }).height(15.0, 0.1).leans(4.0).points(0.0).flies(0.0, 0.0, 0.0)
                .then("forwards", 240, rig -> rig.go(15, 0, 0)).is("forwards", () -> program.goes().z, 10.0, 0.6).never("off its height", off, 0.5)
                .never("turns them", turned, 90.0).points(0.0)
                .then("stop", 240, rig -> rig.go(0, 0, 0)).flies(0.0, 0.0, 0.0).never("off its height", off, 0.5).never("turns them", turned, 90.0).leans(4.0)
                .then("to the right", 240, rig -> rig.go(0, 0, 15)).is("right", () -> program.goes().x, 10.0, 0.6).never("off its height", off, 0.5)
                .never("turns them", turned, 90.0).points(0.0)
                .then("stop again", 240, rig -> rig.go(0, 0, 0)).flies(0.0, 0.0, 0.0).never("off its height", off, 0.5).leans(4.0)
                .then("a hit", 240, rig -> program.blow(0.8, 0.5, -0.6)).height(15.0, 0.1).leans(4.0).points(0.0)
                .then("a route", 900, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(0, 20, 0), to(40, 25, 0), to(40, 15, 40))).stays(40.0, 15.0, 40.0, 0.1).leans(4.0)
                .never("turns them", turned, 90.0).points(0.0);
        program.fly(helper);
    }

    // ------------------------------------------------------------------------------------------------------------
    // other thrusters

    /**
     * A thruster at the stern that pushes forwards, and to the sides, is linked with the rotor head.
     */
    static void vectorThruster(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("vector thruster", 83, 256).with(heli -> heli.put(0, 1, 2,
                FlightControlRig.block("creative_smart_vector_thruster_small").setValue(CreativeSmallSmartVectorThrusterBlock.MOUNT_FACE, Direction.SOUTH))).pushed();
        program.then("up", 220, rig -> {
                    rig.link(rig.where("creative_smart_vector_thruster_small"));
                    rig.hold(12.0);
                    rig.level(true, true);
                }).height(12.0, 0.2).leans(2.0).points(0.0).flies(0.0, 0.0, 0.0)
                .then("forwards", 160, rig -> rig.go(15, 0, 0)).flies(5.0, 0.0, 0.0).height(12.0, 0.3).points(0.0).leans(6.0)
                .then("stop", 160, rig -> rig.go(0, 0, 0)).flies(0.0, 0.0, 0.0).height(12.0, 0.3).leans(2.0)
                .then("to the right", 160, rig -> rig.go(0, 0, 15)).flies(0.0, 0.0, 5.0).height(12.0, 0.3).points(0.0).leans(6.0)
                .then("stop again", 160, rig -> rig.go(0, 0, 0)).flies(0.0, 0.0, 0.0).height(12.0, 0.3).leans(2.0)
                .then("a hit", 200, rig -> program.blow(0.8, 0.5, -0.6)).height(12.0, 0.3).leans(2.0).points(0.0)
                .then("a route", 700, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, ahead(20, 16, 0), ahead(20, 16, -20))).stays(20.0, 16.0, -20.0, 0.4)
                .flies(0.0, 0.0, 0.0).leans(2.0)
                .then("stays there", 600, rig -> { }).never("leans", program::lean, 1.5).never("moves", () -> program.goes().length(), 0.3).stays(20.0, 16.0, -20.0, 0.4);
        program.fly(helper);
    }

    // ------------------------------------------------------------------------------------------------------------
    // signals by redstone

    /**
     * Real redstone at a proxy on the craft, that gives it to the regulators, the stabilizers and the computer.
     */
    static void redstoneProxy(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("proxy", 84, 256).with(heli -> heli.put(-2, 1, 1, FlightControlRig.block("flight_control_redstone_proxy"))).pushed();
        program.then("up", 200, rig -> {
                    final FlightControlRedstoneProxyBlockEntity proxy = rig.other(FlightControlRedstoneProxyBlockEntity.class);
                    assign(proxy, ProxyFace.TOP, rig.speed, "body_vz_neg");
                    assign(proxy, ProxyFace.LEFT, rig.turning, "body_wy_pos");
                    assign(proxy, ProxyFace.BACK, rig.computer, "master_switch");
                    rig.hold(35.0);
                    rig.level(true, false);
                }).height(35.0, 0.3).leans(0.5).turns(0.0)
                .then("forwards", 160, rig -> redstone(program, ProxyFace.TOP, true)).flies(5.0, 0.0, 0.0).height(35.0, 0.3).turns(0.0)
                .then("round as well", 160, rig -> redstone(program, ProxyFace.LEFT, true)).is("forwards", () -> program.goes().z, 5.0, 0.6).turns(0.2).height(35.0, 0.3)
                .then("no more", 200, rig -> {
                    redstone(program, ProxyFace.TOP, false);
                    redstone(program, ProxyFace.LEFT, false);
                }).flies(0.0, 0.0, 0.0).turns(0.0).height(35.0, 0.3).leans(0.5)
                .then("the computer goes off", 20, rig -> redstone(program, ProxyFace.BACK, true)).is("up", () -> program.goes().y, -6.0, 1.0)
                .then("and on again", 240, rig -> redstone(program, ProxyFace.BACK, false)).height(35.0, 0.3).flies(0.0, 0.0, 0.0).leans(0.5);
        program.fly(helper);
    }

    private static void assign(final FlightControlRedstoneProxyBlockEntity proxy, final ProxyFace face, final BlockEntity target, final String action) {
        proxy.linkBlock(target.getBlockPos(), target.getBlockState().getBlock().getDescriptionId());
        proxy.setFaceAssignment(face, new FaceAssignment(target.getBlockPos().subtract(proxy.getBlockPos()), action));
    }

    private static void redstone(final FlightProgram program, final ProxyFace face, final boolean there) {
        final FlightControlRedstoneProxyBlockEntity proxy = program.rig().other(FlightControlRedstoneProxyBlockEntity.class);
        final BlockPos at = proxy.getBlockPos().relative(face.toWorldDirection(proxy.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING)));
        program.heli().level.setBlock(at, there ? Blocks.REDSTONE_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
    }

    // ------------------------------------------------------------------------------------------------------------
    // the tests of the computer

    /**
     * While somebody tries the thrusters out with the computer it leaves the rings to the pilot, whatever it does with the others.
     */
    static void computerTests(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("tests", 85, 256).pushed();
        final Supplier<Double> pitch = () -> (double) program.heli().thrustRing.getCollectiveDegrees();
        program.then("up", 260, rig -> {
                    rig.hold(35.0);
                    rig.level(true, true);
                }).height(35.0, 0.3).leans(0.5)
                .then("a pilot takes over", 30, rig -> {
                    rig.computer.setMode(1);
                    rig.computer.debugApplyForces = false;
                }).is("pitch", pitch::get, 2.0, 0.05);
        program.pilot(3).then("with the forces of the tests", 30, rig -> rig.computer.debugApplyForces = true).is("pitch", pitch::get, 2.0, 0.05);
        program.pilot(3).then("all the tests", 60, rig -> rig.computer.runAllTestsRequested = true).is("pitch", pitch::get, 0.667, 0.05);
        program.pilot(1).then("each of them", 120, rig -> {
        }).is("pitch", pitch::get, 0.667, 0.05).always(rig -> rig.computer.debugTargetIndex = program.trip.flight.inLeg / 10);
        program.pilot(1).then("the computer again", 400, rig -> {
            rig.computer.debugTargetIndex = 0;
            rig.computer.debugApplyForces = false;
            rig.computer.setMode(0);
        }).height(35.0, 0.3).flies(0.0, 0.0, 0.0).leans(0.5).points(0.0);
        program.fly(helper);
    }

    // ------------------------------------------------------------------------------------------------------------
    // crafts with several heads

    static void droneFunctions(final GameTestHelper helper, final boolean tilting) {
        final DroneProgram program = new DroneProgram(tilting ? "tilting drone" : "drone", 128, test -> Drone.quadcopter(test, FlightGameTests.PAD, tilting));
        final double within = tilting ? 0.5 : 1.0;
        program.then("up", 240, rig -> {
                    rig.hold(12.0);
                    rig.level(true, true);
                }).height(12.0, 0.1).leans(within).never("over it", () -> program.high() - 12.0, 0.5)
                .then("one step up", 160, rig -> press(rig.altitude, "increase_preset_altitude")).height(17.0, 0.1)
                .then("two steps down", 160, rig -> {
                    press(rig.altitude, "decrease_preset_altitude");
                    press(rig.altitude, "decrease_preset_altitude");
                }).height(7.0, 0.1).never("under it", () -> 7.0 - program.high(), 0.5)
                .then("up again", 200, rig -> rig.hold(20.0)).height(20.0, 0.1)
                .then("forwards", 200, rig -> rig.go(15, 0, 0)).flies(5.0, 0.0, 0.0).height(20.0, 0.3)
                .then("stop", 240, rig -> rig.go(0, 0, 0)).flies(0.0, 0.0, 0.0).height(20.0, 0.3).leans(within)
                .then("to the right", 200, rig -> rig.go(0, 0, 15)).flies(0.0, 0.0, 5.0).height(20.0, 0.3)
                .then("stop again", 240, rig -> rig.go(0, 0, 0)).flies(0.0, 0.0, 0.0).height(20.0, 0.3).leans(within)
                .then("a hit", 240, rig -> program.blow(0.5, 0.0, -0.4)).flies(0.0, 0.0, 0.0).height(20.0, 0.3).leans(within);
        if (tilting) {
            // (only rings that tilt turn it about its mast fast enough)
            program.points(0.0).then("round", 160, rig -> {
                        rig.level(true, false);
                        signal(rig.turning, "body_wy_pos", 15);
                    }).turns(0.2).height(20.0, 0.3)
                    .then("no more", 160, rig -> signal(rig.turning, "body_wy_pos", 0)).turns(0.0).height(20.0, 0.3).leans(within);
        }
        program.then("a route", 700, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(15, 25, 0), to(15, 20, -15))).stays(15.0, 20.0, -15.0, 0.2).flies(0.0, 0.0, 0.0)
                .leans(within);
        program.fly(helper);
    }
}
