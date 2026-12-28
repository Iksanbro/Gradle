package io.github.iksanbro.aeroswashplate.gametest;

import ace.flight.block.AltitudeHoldBlockEntity;
import ace.flight.block.AngularVelocityCouplerBlockEntity;
import ace.flight.block.AttitudeHoldBlockEntity;
import ace.flight.block.ControllerStressRules;
import ace.flight.block.DistanceCouplerBlockEntity;
import ace.flight.block.FlightControlComputerBlockEntity;
import ace.flight.block.ForwardIndicatorBlockEntity;
import ace.flight.block.ForwardIndicatorLinkTarget;
import ace.flight.block.MouseFlightControllerBlockEntity;
import ace.flight.block.NavigationTerminalBlockEntity;
import ace.flight.block.VelocityCouplerBlockEntity;
import ace.flight.control.AttitudeHoldMode;
import ace.flight.control.BodyForwardFacing;
import ace.flight.item.FlightControlToolGunItem;
import ace.flight.item.NavigationProfileItem;
import ace.flight.navigation.NavigationProfileDraft;
import com.simibubi.create.AllBlocks;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The flight control computer of the mod Create: Flight Control with its two stabilizers on a test craft, linked with its tool gun like a
 * player links them. Only touched if the mod is there.
 */
final class FlightControlRig {
    /**
     * The test it is part of, null outside of one
     */
    private final @Nullable GameTestHelper helper;
    private final ServerLevel level;
    private final int ground;
    private final Player player;
    private final ItemStack gun;
    private @Nullable ServerSubLevel craft;
    FlightControlComputerBlockEntity computer;
    AttitudeHoldBlockEntity attitude;
    AltitudeHoldBlockEntity altitude;
    // only on the raft
    VelocityCouplerBlockEntity speed;
    AngularVelocityCouplerBlockEntity turning;
    MouseFlightControllerBlockEntity pilot;
    NavigationTerminalBlockEntity terminal;
    ForwardIndicatorBlockEntity forward;

    /**
     * Puts the blocks into the cabin, before the helicopter is assembled.
     */
    static void load(final Helicopter heli) {
        load(heli.level, heli.at(0, 2, 1));
    }

    /**
     * Puts the computer there, and the stabilizers to the east and to the west of it.
     */
    static void load(final ServerLevel level, final BlockPos pos) {
        level.setBlock(pos, block("flight_control_computer"), 3);
        level.setBlock(pos.east(), block("attitude_hold"), 3);
        level.setBlock(pos.west(), block("altitude_hold"), 3);
    }

    /**
     * The same with all that a craft needs to fly by itself, in the cabin of a {@link Drone} that is to fly north.
     */
    static void loadDrone(final Drone drone) {
        load(drone.level, drone.at(0, 2, 0));
        drone.level.setBlock(drone.at(0, 2, -1), block("forward_indicator").setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH), 3);
        drone.level.setBlock(drone.at(-1, 2, -1), block("velocity_coupler"), 3);
        drone.level.setBlock(drone.at(1, 2, -1), block("navigation_terminal"), 3);
        drone.level.setBlock(drone.at(-1, 2, 1), block("angular_velocity_coupler"), 3);
    }

    /**
     * All that a craft needs to fly by itself, on a raft that is to fly north.
     */
    static void loadRaft(final Helicopter heli) {
        loadRaft(heli, Direction.NORTH);
    }

    /**
     * @param forward the side of the raft that is its front
     */
    static void loadRaft(final Helicopter heli, final Direction forward) {
        final BlockState stand = Blocks.SPRUCE_PLANKS.defaultBlockState();
        // the computer and the navigation terminal behind the motor, the flight terminal with the seat in front of it
        heli.put(0, 1, 1, stand);
        heli.put(0, 2, 1, block("flight_control_computer"));
        heli.put(-1, 1, 1, stand);
        heli.put(-1, 2, 1, block("navigation_terminal"));
        heli.put(0, 1, -1, stand);
        heli.put(0, 2, -1, block("mouse_flight_controller"));
        heli.put(0, 1, -2, AllBlocks.SEATS.get(DyeColor.WHITE).getDefaultState());
        // (at its edge)
        heli.put(3 * forward.getStepX(), 0, 4 * forward.getStepZ(), block("forward_indicator").setValue(HorizontalDirectionalBlock.FACING, forward.getOpposite()));
        heli.put(1, 1, 1, block("angular_velocity_coupler"));
        heli.put(-1, 1, -1, block("velocity_coupler"));
        heli.put(-2, 1, 0, block("altitude_hold"));
        heli.put(-2, 1, -1, block("attitude_hold"));
    }

    static BlockState block(final String name) {
        return BuiltInRegistries.BLOCK.get(id(name)).defaultBlockState();
    }

    private static ResourceLocation id(final String path) {
        return ResourceLocation.fromNamespaceAndPath("create_flight_control", path);
    }

    /**
     * @param ground height the ground is at
     */
    private FlightControlRig(@Nullable final GameTestHelper helper, final ServerLevel level, final Player player, final int ground) {
        this.helper = helper;
        this.level = level;
        this.ground = ground;
        this.player = player;
        this.gun = new ItemStack(BuiltInRegistries.ITEM.get(id("flight_control_tool_gun")));
        this.require(!this.gun.isEmpty(), "the tool gun should be there");
        // (the stabilizers need a turning shaft otherwise)
        level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withSuppressedOutput(), "gamerule " + ControllerStressRules.RULE_NAME + " false");
        this.require(!ControllerStressRules.requiresStress(level), "the game rule should be off");
    }

    private FlightControlRig(final GameTestHelper helper, final int ground) {
        this(helper, helper.getLevel(), helper.makeMockPlayer(GameType.SURVIVAL), ground);
    }

    /**
     * On the assembled craft, outside of a test.
     */
    FlightControlRig(final Helicopter heli, final Player player) {
        this(null, heli.level, player, heli.ground.getY());
        this.find(heli.craft);
    }

    private void require(final boolean condition, final String message) {
        if (this.helper != null) {
            this.helper.assertTrue(condition, message);
        } else if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    /**
     * On the assembled craft.
     */
    FlightControlRig(final Helicopter heli) {
        this(heli.helper, heli.ground.getY(), heli.craft);
    }

    FlightControlRig(final GameTestHelper helper, final int ground, final ServerSubLevel craft) {
        this(helper, ground);
        this.find(craft);
    }

    /**
     * Before the craft is assembled.
     */
    static FlightControlRig onTheGround(final Helicopter heli) {
        final FlightControlRig rig = new FlightControlRig(heli.helper, heli.ground.getY());
        rig.take(List.of(heli.level.getBlockEntity(heli.at(0, 2, 1)), heli.level.getBlockEntity(heli.at(1, 2, 1)), heli.level.getBlockEntity(heli.at(-1, 2, 1))));
        return rig;
    }

    /**
     * Finds the blocks on the assembled craft.
     */
    void find(final ServerSubLevel craft) {
        this.craft = craft;
        this.take(on(craft));
    }

    private static List<BlockEntity> on(final ServerSubLevel craft) {
        final List<BlockEntity> found = new ArrayList<>();
        for (final PlotChunkHolder holder : craft.getPlot().getLoadedChunks()) {
            found.addAll(holder.getChunk().getBlockEntities().values());
        }
        return found;
    }

    /**
     * @return a block of the assembled craft that not every craft has
     */
    <T extends BlockEntity> T other(final Class<T> kind) {
        final List<T> found = this.others(kind);
        this.require(found.size() == 1, found.size() + " blocks are a " + kind.getSimpleName());
        return found.getFirst();
    }

    <T extends BlockEntity> List<T> others(final Class<T> kind) {
        return on(this.craft).stream().filter(kind::isInstance).map(kind::cast).toList();
    }

    private void take(final List<BlockEntity> blockEntities) {
        this.computer = null;
        this.attitude = null;
        this.altitude = null;
        this.speed = null;
        this.turning = null;
        this.pilot = null;
        this.terminal = null;
        this.forward = null;
        for (final BlockEntity blockEntity : blockEntities) {
            switch (blockEntity) {
                case final FlightControlComputerBlockEntity found -> this.computer = found;
                // (this one is an attitude stabilizer as well)
                case final MouseFlightControllerBlockEntity found -> this.pilot = found;
                case final AttitudeHoldBlockEntity found -> this.attitude = found;
                case final AltitudeHoldBlockEntity found -> this.altitude = found;
                case final VelocityCouplerBlockEntity found -> this.speed = found;
                case final AngularVelocityCouplerBlockEntity found -> this.turning = found;
                case final NavigationTerminalBlockEntity found -> this.terminal = found;
                case final ForwardIndicatorBlockEntity found -> this.forward = found;
                default -> {
                }
            }
        }
        this.require(this.computer != null && this.attitude != null && this.altitude != null, "the computer and its stabilizers should be there");
    }

    /**
     * Clicks a block with the tool gun.
     */
    void click(final BlockPos pos) {
        final BlockState state = this.level.getBlockState(pos);
        final BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
        this.player.setItemInHand(InteractionHand.MAIN_HAND, this.gun);
        final ItemInteractionResult used = state.useItemOn(this.gun, this.level, this.player, InteractionHand.MAIN_HAND, hit);
        if (used.consumesAction()) {
            return;
        }
        this.require(used != ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
                || !state.useWithoutItem(this.level, this.player, hit).consumesAction(), "a click with the tool gun should not do something else, " + state);
        this.gun.useOn(new UseOnContext(this.player, InteractionHand.MAIN_HAND, hit));
    }

    /**
     * @return the block the tool gun has selected, null for none
     */
    BlockPos selected() {
        return FlightControlToolGunItem.getSelected(this.gun);
    }

    /**
     * Clicks a block and then the computer.
     */
    void link(final BlockPos pos) {
        this.click(pos);
        this.require(this.selected() != null, "the tool gun should take " + this.level.getBlockState(pos));
        this.click(this.computer.getBlockPos());
    }

    /**
     * Clicks a rotor head and the bearing it stands on, and then the bearing and the computer.
     */
    void link(final BlockPos head, final BlockPos bearing) {
        this.click(head);
        this.click(bearing);
        this.require(this.selected() == null, "the bearing should take the rotor head");
        this.link(bearing);
    }

    /**
     * @return where the only block of the mod Create: Flight Control of that name is on the assembled craft
     */
    BlockPos where(final String name) {
        final List<BlockPos> found = on(this.craft).stream().filter(blockEntity -> blockEntity.getBlockState().is(block(name).getBlock())).map(BlockEntity::getBlockPos).toList();
        this.require(found.size() == 1, found.size() + " blocks are a " + name);
        return found.getFirst();
    }

    /**
     * Has a distance regulator of the craft listen to a sensor of the craft, and links it.
     */
    void measure(final DistanceCouplerBlockEntity regulator, final BlockPos sensor) {
        this.click(sensor);
        this.require(sensor.equals(this.selected()), "the tool gun should take the sensor");
        this.click(regulator.getBlockPos());
        this.require(regulator.isSensorLinked(sensor), "the regulator should listen to the sensor");
        if (!this.computer.hasLinkedControllerAt(regulator.getBlockPos())) {
            this.link(regulator.getBlockPos());
            this.require(this.computer.hasLinkedControllerAt(regulator.getBlockPos()), "the distance regulator should be linked");
        }
    }

    /**
     * Links the stabilizers, and switches the computer on: what it commands is carried out.
     */
    void start() {
        this.start(this.attitude, this.altitude);
    }

    /**
     * Links these controllers, and switches the computer on.
     */
    void start(final BlockEntity... controllers) {
        for (final BlockEntity controller : controllers) {
            this.link(controller.getBlockPos());
            this.require(this.computer.hasLinkedControllerAt(controller.getBlockPos()), controller + " should be linked");
        }
        this.computer.workDryRun = false;
        this.computer.setMode(0);
        this.computer.setWorking(true);
    }

    /**
     * Tells controllers which way is forward: by a click on the indicator and one on each of them.
     */
    void pointForward(final BlockEntity... controllers) {
        for (final BlockEntity controller : controllers) {
            this.click(this.forward.getBlockPos());
            this.require(this.forward.getBlockPos().equals(this.selected()), "the tool gun should take the forward indicator");
            this.click(controller.getBlockPos());
            this.require(controller instanceof final ForwardIndicatorLinkTarget target && target.isLinkedToForwardIndicator(this.forward.getBlockPos()),
                    controller + " should know which way is forward");
        }
    }

    /**
     * Puts a route into the navigation terminal, as an item by a click on it, and switches it on.
     */
    void fly(final NavigationProfileDraft.EndBehavior end, final NavigationProfileDraft.PathDraft... paths) {
        this.fly(new NavigationProfileDraft("test", List.of(paths), end));
    }

    void fly(final NavigationProfileDraft route) {
        final ItemStack profile = new ItemStack(BuiltInRegistries.ITEM.get(id("navigation_profile")));
        NavigationProfileItem.createWaypointRoute(profile, route.toWaypointRoute(this.level.dimension().location()));
        this.clickTerminal(profile);
        this.require(this.terminal.hasNavigationProfile(), "the terminal should have taken the profile");
        this.terminal.setDefaultEnabled(this.terminal.getConfigRevision(), true);
    }

    /**
     * Takes the route out of the navigation terminal, by a click with nothing in the hand.
     */
    void eject() {
        this.clickTerminal(ItemStack.EMPTY);
        this.require(!this.terminal.hasNavigationProfile(), "the terminal should have given the profile back");
    }

    private void clickTerminal(final ItemStack stack) {
        final BlockPos pos = this.terminal.getBlockPos();
        this.player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        this.level.getBlockState(pos).useItemOn(stack, this.level, this.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(pos.above()), Direction.UP, pos, false));
    }

    /**
     * The pilot sits down in the seat of the raft, in front of the flight terminal, and takes over.
     */
    void sit() {
        final BlockPos seat = this.pilot.getBlockPos().offset(0, -1, -1);
        this.require(AllBlocks.SEATS.contains(this.level.getBlockState(seat).getBlock()) && this.pilot.setLinkedMouseSeat(seat), "the flight terminal should know its seat");
        this.pilot.setDefaultEnabled(true);
        this.pilot.applyRedstoneSignal("toggle_mouse_control", true, true, 15);
        this.pilot.applyRedstoneSignal("toggle_mouse_control", false, false, 0);
        this.require(this.pilot.mouseControlEnabled, "the flight terminal should follow the pilot");
    }

    /**
     * Where the pilot looks: the craft is to turn its nose there.
     *
     * @param heading from north to the east [deg]
     * @param up      over the horizon [deg]
     */
    void look(final double heading, final double up) {
        final double flat = Math.cos(Math.toRadians(up));
        this.pilot.setTargetDirection(flat * Math.sin(Math.toRadians(heading)), Math.sin(Math.toRadians(up)), -flat * Math.cos(Math.toRadians(heading)), false);
    }

    /**
     * Takes the craft from the speed regulator, and gives it back: with the redstone signal for its switch.
     */
    void coast(final boolean coasts) {
        this.speed.applyRedstoneSignal("master_switch", coasts, coasts, coasts ? 15 : 0);
    }

    /**
     * Redstone signals on the speed regulator: along the craft forwards, up and to the right, backwards, down and to the left if negative.
     */
    void go(final int forwards, final int up, final int right) {
        this.speed.vzSignalNeg = Math.max(0, forwards);
        this.speed.vzSignalPos = Math.max(0, -forwards);
        this.speed.vySignalPos = Math.max(0, up);
        this.speed.vySignalNeg = Math.max(0, -up);
        this.speed.vxSignalPos = Math.max(0, right);
        this.speed.vxSignalNeg = Math.max(0, -right);
    }

    /**
     * Sets how fast the speed regulator may have the craft fly, in all directions [m/s].
     */
    void limit(final double speed) {
        this.speed.maxVxPos = this.speed.maxVxNeg = this.speed.maxVyPos = this.speed.maxVyNeg = this.speed.maxVzPos = this.speed.maxVzNeg = speed;
    }

    /**
     * Sets how fast the turning regulator may have the craft turn about its upright axis [rad/s].
     */
    void limitTurning(final double rate) {
        this.turning.maxWyPos = this.turning.maxWyNeg = rate;
    }

    /**
     * Switches the computer off and on again, like with its button.
     */
    void on(final boolean on) {
        this.computer.setWorking(on);
    }

    /**
     * @return the number the computer knows a thruster by, 0 for none
     */
    int numberOf(final BlockPos thruster) {
        return this.computer.getThrusterIndex(thruster);
    }

    /**
     * Sets the altitude stabilizer.
     *
     * @param height height over the ground to hold [blocks], NaN: it is off
     */
    void hold(final double height) {
        final boolean on = !Double.isNaN(height);
        this.altitude.setConfig(on, 10.0, 5.0, 1, true, on ? this.ground + height : 0.0, 0.0, 5.0);
    }

    /**
     * Sets the attitude stabilizer, with the gains it has when it is placed.
     */
    void level(final boolean on, final boolean heading) {
        this.attitude.setConfig(5.0, 1.0, heading ? AttitudeHoldMode.LEVEL : AttitudeHoldMode.LEVEL_NO_YAW, BodyForwardFacing.NORTH, on);
    }
}
