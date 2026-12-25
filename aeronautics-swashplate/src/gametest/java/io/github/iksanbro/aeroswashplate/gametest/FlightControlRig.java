package io.github.iksanbro.aeroswashplate.gametest;

import ace.flight.block.AltitudeHoldBlockEntity;
import ace.flight.block.AttitudeHoldBlockEntity;
import ace.flight.block.ControllerStressRules;
import ace.flight.block.FlightControlComputerBlockEntity;
import ace.flight.control.AttitudeHoldMode;
import ace.flight.control.BodyForwardFacing;
import ace.flight.item.FlightControlToolGunItem;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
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
    FlightControlComputerBlockEntity computer;
    AttitudeHoldBlockEntity attitude;
    AltitudeHoldBlockEntity altitude;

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

    private static BlockState block(final String name) {
        return BuiltInRegistries.BLOCK.get(id(name)).defaultBlockState();
    }

    private static ResourceLocation id(final String path) {
        return ResourceLocation.fromNamespaceAndPath("create_flight_control", path);
    }

    /**
     * @param ground height the ground is at
     */
    private FlightControlRig(@Nullable final GameTestHelper helper, final ServerLevel level, final Player player, final int ground) {
        // (a setting of the server: without it the stabilizers need a turning shaft)
        ControllerStressRules.setServerRequiresStress(false);
        this.helper = helper;
        this.level = level;
        this.ground = ground;
        this.player = player;
        this.gun = new ItemStack(BuiltInRegistries.ITEM.get(id("flight_control_tool_gun")));
        this.require(!this.gun.isEmpty(), "the tool gun should be there");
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
        final List<BlockEntity> found = new ArrayList<>();
        for (final PlotChunkHolder holder : craft.getPlot().getLoadedChunks()) {
            found.addAll(holder.getChunk().getBlockEntities().values());
        }
        this.take(found);
    }

    private void take(final List<BlockEntity> blockEntities) {
        this.computer = null;
        this.attitude = null;
        this.altitude = null;
        for (final BlockEntity blockEntity : blockEntities) {
            switch (blockEntity) {
                case final FlightControlComputerBlockEntity found -> this.computer = found;
                case final AttitudeHoldBlockEntity found -> this.attitude = found;
                case final AltitudeHoldBlockEntity found -> this.altitude = found;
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
     * Links the stabilizers, and switches the computer on: what it commands is carried out.
     */
    void start() {
        this.link(this.attitude.getBlockPos());
        this.link(this.altitude.getBlockPos());
        this.require(this.computer.hasLinkedControllerAt(this.attitude.getBlockPos()) && this.computer.hasLinkedControllerAt(this.altitude.getBlockPos()),
                "the stabilizers should be linked");
        this.computer.workDryRun = false;
        this.computer.setMode(0);
        this.computer.setWorking(true);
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
