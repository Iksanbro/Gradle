package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlock;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Development only (not part of the mod jar): builds the multiblock swashplate (ring, rotor mount, blades, connectors
 * and links) in a singleplayer world, spins it up, tilts the ring and takes screenshots, so its look can be checked
 * without a person at the keyboard.
 * Enabled with {@code -Daeroswashplate.visualCheck=true} (the {@code visualCheck} run, see build.gradle).
 */
@EventBusSubscriber(modid = AeroSwashplate.MOD_ID, value = Dist.CLIENT)
public final class VisualCheck {
    private static final boolean ENABLED = Boolean.getBoolean("aeroswashplate.visualCheck");
    /**
     * "flight": only the helicopter, "goggles": only what the goggles show
     */
    private static final String PART = System.getProperty("aeroswashplate.visualCheck.part", "");

    private static volatile String pendingShot;
    private static volatile boolean finished;
    private static volatile boolean showGui;
    private static int serverTicks = -1;
    private static BlockPos motorPos;
    private static BlockPos ring;
    private static BlockPos upper;
    private static BlockPos mount;
    private static BlockPos connectorPair;
    private static BlockPos smallMount;
    private static BlockPos horizontalMount;
    private static BlockPos coaxialRepeater;
    private static BlockPos pairTilt;

    private VisualCheck() {
    }

    @SubscribeEvent
    public static void serverTick(final ServerTickEvent.Post event) {
        if (!ENABLED || finished) {
            return;
        }
        final MinecraftServer server = event.getServer();
        final List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) {
            return;
        }
        final ServerPlayer player = players.get(0);
        final ServerLevel level = server.overworld();
        if (flightTicks >= 0) {
            flight(level, player, flightTicks++);
            return;
        }
        final int t = ++serverTicks;
        if (t == 21 && !PART.isEmpty()) {
            flightTicks = PART.equals("goggles") ? FLIGHT_END : 0;
            motor(level, 128);
            return;
        }

        switch (t) {
            case 20 -> build(level, player);
            // the multiblock before it turns
            case 100 -> look(level, player, upper, 3.4, 1.0, 4.2);
            case 115 -> shot("1_multiblock_side");
            case 120 -> look(level, player, upper, 1.0, -0.2, 1.7);
            case 135 -> shot("2_rings_closeup");
            case 140 -> look(level, player, ring, 0.15, 0.15, 1.35);
            case 155 -> shot("3_lower_ring_frequencies");
            case 159 -> report(level, "before assembly");
            // turning, rings level
            case 160 -> motor(level, 12);
            case 260 -> look(level, player, upper, 3.4, 1.0, 4.2);
            case 275 -> shot("4_turning_neutral");
            // the upper ring goes up: every blade pitches the same way
            case 280 -> level.setBlock(upper.south(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            case 320 -> look(level, player, upper, 1.2, 0.1, 1.5);
            case 335 -> shot("5_upper_raised");
            // and the lower ring leans towards its powered side
            case 340 -> level.setBlock(ring.north(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            case 380 -> look(level, player, upper, 3.8, 0.4, 3.2);
            case 395 -> shot("6_collective_and_cyclic");
            case 400 -> look(level, player, upper, 1.3, -0.1, 1.2);
            case 415 -> shot("7_rings_raised_tilted");
            case 420 -> look(level, player, smallMount, 1.3, 0.5, 1.7);
            case 435 -> shot("8_mount_core_turning");
            case 440 -> look(level, player, smallMount, -1.0, 0.25, 1.9);
            case 455 -> shot("9_mount_core_side");
            case 458 -> look(level, player, smallMount.above(), -1.1, -0.35, 0.45);
            case 472 -> shot("10_repeater_reverse");
            case 474 -> report(level, "repeater " + (level.getBlockEntity(smallMount.above()) instanceof final RepeaterRingBlockEntity r
                    ? "reversing=" + r.isReversing() + " speed=" + r.getSpeed() : "missing")
                    + " shaft above=" + (level.getBlockEntity(smallMount.above(2)) instanceof final com.simibubi.create.content.kinetics.base.KineticBlockEntity k ? k.getSpeed() : 0));
            case 476 -> look(level, player, horizontalMount.west(), 1.2, 1.6, 3.6);
            case 490 -> shot("11_horizontal_rings");
            case 492 -> look(level, player, horizontalMount.west(), -0.6, 0.5, 1.8);
            case 506 -> shot("12_horizontal_rings_closeup");
            case 508 -> look(level, player, coaxialRepeater.below(), 1.9, 0.1, 1.3);
            case 522 -> shot("13_tie_rods");
            case 528 -> look(level, player, pairTilt, 1.5, 0.7, 1.1);
            case 542 -> shot("14_pair_rest");
            case 543 -> level.setBlock(pairTilt.above().east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            case 580 -> shot("15_pair_up");
            case 581 -> {
                if (level.getBlockEntity(pairTilt.above()) instanceof final UpperRingBlockEntity pairThrust) {
                    pairThrust.setPitchRange(-45);
                }
            }
            case 640 -> shot("16_pair_down");
            case 641 -> level.setBlock(pairTilt.north(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            case 670 -> shot("17_pair_down_tilted");
            // the first rotor at top speed, its rings raised and tilted: blades and links must stay together
            case 672 -> motor(level, 256);
            case 772 -> look(level, player, upper, 3.4, 1.0, 4.2);
            case 787 -> shot("18_fast_rotor");
            case 790 -> look(level, player, upper, 1.2, 0.1, 1.5);
            case 805 -> shot("19_fast_rotor_closeup");
            // the angle hold mode on the casing
            case 808 -> {
                if (level.getBlockEntity(pairTilt) instanceof final io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity hold) {
                    hold.setMixing(io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity.MixingMode.HOLD_ANGLE);
                    hold.setPitchRange(20);
                }
                look(level, player, pairTilt, -1.3, 0.5, 1.0);
            }
            case 830 -> shot("20_angle_hold");
            case 833 -> {
                report(level, "end");
                flightTicks = 0;
            }
            default -> {
                if (t > 160 && t % 40 == 0) {
                    report(level, "t=" + t);
                }
            }
        }
    }

    private static final int FLIGHT_END = 502;
    private static int flightTicks = -1;
    private static @Nullable Helicopter heli;
    private static double trim;

    /**
     * A coaxial helicopter takes off and flies to the north on the angle hold, the camera beside it.
     */
    private static void flight(final ServerLevel level, final ServerPlayer player, final int t) {
        if (t == 0) {
            final BlockPos ground = new BlockPos(60, 100, 600);
            for (final BlockPos pos : BlockPos.betweenClosed(ground.offset(-12, -1, -12), ground.offset(12, -1, 12))) {
                level.setBlock(pos, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
            }
            heli = new Helicopter(level, ground, 4, true).build();
        }
        if (t >= FLIGHT_END) {
            goggles(level, player, t - FLIGHT_END);
            return;
        }
        if (t < 26) {
            watch(level, player, new Vector3d(heli.ground.getX() + 0.5, heli.ground.getY() + 4.5, heli.ground.getZ() + 1.5), 11.0, 2.0, 5.0);
        }
        switch (t) {
            case 25 -> shot("21_helicopter");
            case 26 -> heli.assemble();
            case 32 -> {
                heli.find().tune(18);
                heli.thrustRing.setPitchRange(4);
                heli.tiltRing.setMixing(SwashplateBlockEntity.MixingMode.HOLD_ANGLE);
                heli.tiltRing.setPitchRange(20);
                heli.motor(128);
            }
            case 215 -> shot("22_flight_hover");
            case 320 -> shot("23_flight_leaning");
            case 350 -> shot("24_flight_leaning_close");
            case 500 -> shot("25_flight_level_again");
            case FLIGHT_END - 1 -> {
                AeroSwashplate.LOGGER.info("[visual] flight: leans {}, {} links, thrust {} and {}, gyroscope {} and {}", heli.lean().length(), heli.links(),
                        heli.mounts.get(0).getRotorThrust(), heli.mounts.get(1).getRotorThrust(), heli.mounts.get(0).getGyroscope(), heli.mounts.get(1).getGyroscope());
                heli.remove();
                return;
            }
            default -> {
            }
        }
        if (t > 32) {
            pilot(t < 104 ? Double.NaN : t < 184 ? 3.0 : 0.0, t >= 224 && t < 360 ? 15 : 0);
            final boolean close = t > 325 && t <= 352;
            watch(level, player, heli.position().add(0.0, close ? 2.0 : 1.0, 0.0), close ? 4.5 : 11.0, close ? 0.6 : 1.0, close ? 2.5 : 2.0);
        }
    }

    /**
     * What the goggles show on the rotor mount and on the tilt ring under it.
     */
    private static void goggles(final ServerLevel level, final ServerPlayer player, final int t) {
        switch (t) {
            case 0 -> {
                // the goggles do not show anything to spectators
                player.setGameMode(GameType.CREATIVE);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                player.setItemSlot(EquipmentSlot.HEAD, AllItems.GOGGLES.asStack());
                showGui = true;
                look(level, player, mount, 0.7, 1.9, 0.9);
            }
            case 60 -> {
                report(level, "goggles");
                shot("26_goggles_mount");
            }
            case 64 -> look(level, player, ring, -1.2, 0.3, 1.6);
            case 100 -> shot("27_goggles_tilt_ring");
            case 104 -> {
                showGui = false;
                player.setGameMode(GameType.SPECTATOR);
                if (PART.isEmpty()) {
                    // Ponder screens pause the game: the rest runs on client ticks
                    ponderTicks = 0;
                } else {
                    finished = true;
                }
            }
            default -> {
            }
        }
    }

    /**
     * @param climb speed to climb with [m/s], NaN for no thrust
     */
    private static void pilot(final double climb, final int north) {
        int thrust = 0;
        if (!Double.isNaN(climb)) {
            final double error = climb - heli.velocity().y;
            trim = Math.max(0.0, Math.min(15.0, trim + 0.05 * error));
            thrust = (int) Math.round(Math.max(0.0, Math.min(15.0, trim + error)));
        }
        heli.control(thrust, north, 0, 0, 0, 0);
    }

    private static void watch(final ServerLevel level, final ServerPlayer player, final Vector3d target, final double ox, final double oy, final double oz) {
        final float yaw = (float) Math.toDegrees(Math.atan2(ox, -oz));
        final float pitch = (float) Math.toDegrees(Math.atan2(oy, Math.sqrt(ox * ox + oz * oz)));
        player.teleportTo(level, target.x + ox, target.y + oy - player.getEyeHeight(), target.z + oz, yaw, pitch);
    }

    private static int ponderTicks = -1;

    private static void ponderTimeline() {
        if (ponderTicks < 0) {
            return;
        }
        switch (ponderTicks++) {
            case 1 -> ponder("aeroswashplate:link_connector");
            case 140 -> shot("p1_mount_intro");
            case 390 -> shot("p2_mount_links");
            case 690 -> shot("p3_mount_turning");
            case 700 -> ponder("aeroswashplate:swashplate");
            case 860 -> shot("p4_rings_lower");
            case 1200 -> shot("p5_rings_upper");
            case 1210 -> ponder("aeroswashplate:swashplate_repeater_ring");
            case 1510 -> shot("p6_coaxial_reverse");
            case 1690 -> shot("p7_coaxial_mirror");
            case 1780 -> shot("p8_coaxial_balance");
            case 1920 -> shot("p9_coaxial_differential");
            case 1930 -> finished = true;
            default -> {
            }
        }
    }

    @SubscribeEvent
    public static void clientTick(final ClientTickEvent.Post event) {
        if (!ENABLED) {
            return;
        }
        final Minecraft minecraft = Minecraft.getInstance();
        minecraft.options.hideGui = !showGui;
        ponderTimeline();
        final String shot = pendingShot;
        if (shot != null) {
            pendingShot = null;
            Screenshot.grab(minecraft.gameDirectory, shot + ".png", minecraft.getMainRenderTarget(),
                    message -> AeroSwashplate.LOGGER.info("[visual] screenshot {}: {}", shot, message.getString()));
        }
        if (finished && minecraft.level != null) {
            AeroSwashplate.LOGGER.info("[visual] done");
            minecraft.stop();
        }
    }

    private static void ponder(final String item) {
        final Minecraft minecraft = Minecraft.getInstance();
        AeroSwashplate.LOGGER.info("[visual] ponder {}", item);
        minecraft.execute(() -> minecraft.setScreen(net.createmod.ponder.foundation.ui.PonderUI.of(
                new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                        net.minecraft.resources.ResourceLocation.parse(item))))));
    }

    private static void shot(final String name) {
        pendingShot = name;
    }

    private static void build(final ServerLevel level, final ServerPlayer player) {
        player.setGameMode(GameType.SPECTATOR);
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);

        final BlockPos base = new BlockPos(0, 100, 600);
        for (final BlockPos pos : BlockPos.betweenClosed(base.offset(-8, -1, -8), base.offset(8, 8, 8))) {
            level.setBlock(pos, pos.getY() == base.getY() - 1 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        }

        // motor, lower ring, upper ring, rotor mount; a blade of three sails on every side, a connector on its leading edge
        motorPos = base;
        ring = base.above();
        upper = ring.above();
        mount = upper.above();
        level.setBlock(motorPos, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
        level.setBlock(ring, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(upper, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(mount, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP), 3);
        final BlockState sail = dev.simulated_team.simulated.index.SimBlocks.WHITE_SYMMETRIC_SAIL.getDefaultState()
                .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Y);
        final List<LinkConnectorBlockEntity> connectors = new ArrayList<>();
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 3; r++) {
                level.setBlock(mount.relative(side, r), sail, 3);
            }
            final Direction edge = side.getCounterClockWise();
            final BlockPos connector = mount.relative(side, 2).relative(edge);
            level.setBlock(connector, AeroRegistry.LINK_CONNECTOR.get().defaultBlockState().setValue(LinkConnectorBlock.FACING, edge), 3);
            if (level.getBlockEntity(connector) instanceof final LinkConnectorBlockEntity be) {
                connectors.add(be);
            }
        }
        motor(level, 0);
        if (level.getBlockEntity(upper) instanceof final UpperRingBlockEntity upperBe) {
            for (final LinkConnectorBlockEntity connector : connectors) {
                AeroSwashplate.LOGGER.info("[visual] link {}: {}", connector.getBlockPos(), LinkManager.connect(connector, upperBe));
            }
            upperBe.getLink().setFrequency(true, new ItemStack(Items.REDSTONE));
            upperBe.getLink().setFrequency(false, new ItemStack(Items.GOLD_INGOT));
        }
        if (level.getBlockEntity(ring) instanceof final SwashplateBlockEntity ringBe) {
            for (final Direction side : Direction.Plane.HORIZONTAL) {
                ringBe.getLink(side).setFrequency(true, new ItemStack(Items.RED_DYE));
                ringBe.getLink(side).setFrequency(false, new ItemStack(side == Direction.SOUTH ? Items.LIME_DYE : Items.BLUE_DYE));
            }
        }

        // a small mount, one sail per side, to see the core that stays and the hub that turns
        smallMount = base.offset(5, 1, 4);
        level.setBlock(smallMount.below(), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
        level.setBlock(smallMount, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP), 3);
        // a repeater ring with its reverse on: the shaft above it turns the other way
        level.setBlock(smallMount.above(), AeroRegistry.REPEATER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        if (level.getBlockEntity(smallMount.above()) instanceof final RepeaterRingBlockEntity repeater) {
            repeater.setReversing(true);
        }
        level.setBlock(smallMount.above(2), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            level.setBlock(smallMount.relative(side), sail, 3);
        }
        if (level.getBlockEntity(smallMount.below()) instanceof final SmartBlockEntity small) {
            small.getBehaviour(ScrollValueBehaviour.TYPE).setValue(8);
        }

        // the rings on their side: a horizontal shaft driving a rotor mount that faces east
        horizontalMount = base.offset(-4, 3, 5);
        level.setBlock(horizontalMount.west(3), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.EAST), 3);
        level.setBlock(horizontalMount.west(2), AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.X), 3);
        level.setBlock(horizontalMount.west(), AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.X), 3);
        level.setBlock(horizontalMount, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.EAST), 3);
        final BlockState sideSail = dev.simulated_team.simulated.index.SimBlocks.WHITE_SYMMETRIC_SAIL.getDefaultState()
                .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X);
        for (final Direction side : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.UP, Direction.DOWN}) {
            for (int r = 1; r <= 2; r++) {
                level.setBlock(horizontalMount.relative(side, r), sideSail, 3);
            }
            final org.joml.Vector3d motion = new org.joml.Vector3d(1, 0, 0).cross(side.getStepX(), side.getStepY(), side.getStepZ());
            final Direction edge = Direction.getNearest(motion.x, motion.y, motion.z);
            final BlockPos connector = horizontalMount.relative(side, 2).relative(edge);
            level.setBlock(connector, AeroRegistry.LINK_CONNECTOR.get().defaultBlockState().setValue(LinkConnectorBlock.FACING, edge), 3);
            if (level.getBlockEntity(connector) instanceof final LinkConnectorBlockEntity be
                    && level.getBlockEntity(horizontalMount.west()) instanceof final UpperRingBlockEntity ringBe) {
                LinkManager.connect(be, ringBe);
            }
        }
        if (level.getBlockEntity(horizontalMount.west(3)) instanceof final SmartBlockEntity horizontalMotor) {
            horizontalMotor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(8);
        }
        level.setBlock(horizontalMount.west().north(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);

        // a coaxial stack: the tie rods from the upper ring of the lower rotor to the repeater ring of the upper one
        coaxialRepeater = base.offset(6, 4, -5);
        level.setBlock(coaxialRepeater.below(4), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
        level.setBlock(coaxialRepeater.below(3), AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(coaxialRepeater.below(2), AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(coaxialRepeater.below(), AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP), 3);
        level.setBlock(coaxialRepeater, AeroRegistry.REPEATER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(coaxialRepeater.above(), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            level.setBlock(coaxialRepeater.below().relative(side), sail, 3);
        }
        if (level.getBlockEntity(coaxialRepeater) instanceof final RepeaterRingBlockEntity coaxial) {
            coaxial.setReversing(true);
        }
        if (level.getBlockEntity(coaxialRepeater.below(4)) instanceof final SmartBlockEntity coaxialMotor) {
            coaxialMotor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(6);
        }
        level.setBlock(coaxialRepeater.below(2).west(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);

        // a tilt ring with a thrust ring on it and a long travel: the two rings must move as one, across the joint
        pairTilt = base.offset(-6, 0, -6);
        level.setBlock(pairTilt.below(), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
        level.setBlock(pairTilt, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(pairTilt.above(), AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(pairTilt.above(2), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        if (level.getBlockEntity(pairTilt.below()) instanceof final SmartBlockEntity pairMotor) {
            pairMotor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(32);
        }
        if (level.getBlockEntity(pairTilt.above()) instanceof final UpperRingBlockEntity pairThrust) {
            pairThrust.setPitchRange(45);
        }

        // two connectors on two blocks, linked to each other
        connectorPair = base.offset(-4, 0, -3);
        level.setBlock(connectorPair, Blocks.OAK_PLANKS.defaultBlockState(), 3);
        level.setBlock(connectorPair.above(), AeroRegistry.LINK_CONNECTOR.get().defaultBlockState().setValue(LinkConnectorBlock.FACING, Direction.UP), 3);
        level.setBlock(connectorPair.offset(2, 1, 0), Blocks.OAK_PLANKS.defaultBlockState(), 3);
        level.setBlock(connectorPair.offset(2, 1, 1), AeroRegistry.LINK_CONNECTOR.get().defaultBlockState().setValue(LinkConnectorBlock.FACING, Direction.SOUTH), 3);
        if (level.getBlockEntity(connectorPair.above()) instanceof final LinkConnectorBlockEntity a
                && level.getBlockEntity(connectorPair.offset(2, 1, 1)) instanceof final LinkConnectorBlockEntity b) {
            AeroSwashplate.LOGGER.info("[visual] pair link: {}", LinkManager.connect(a, b));
        }
        AeroSwashplate.LOGGER.info("[visual] built at {}", mount);
    }

    private static void motor(final ServerLevel level, final int rpm) {
        if (level.getBlockEntity(motorPos) instanceof final SmartBlockEntity motor) {
            motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
            AeroSwashplate.LOGGER.info("[visual] motor set to {}", rpm);
        }
    }

    private static void report(final ServerLevel level, final String stage) {
        final BlockEntity be = level.getBlockEntity(mount);
        if (be instanceof final RotorMountBlockEntity m) {
            final RotorMountHubBlockEntity hub = m.getHub();
            final StringBuilder hinges = new StringBuilder();
            if (hub != null) {
                for (final BladeHinge hinge : hub.getHinges()) {
                    hinges.append(String.format(java.util.Locale.ROOT, " %s:%s %.1f/%.1f", hinge.side().getName(),
                            hinge.isDriven() ? "linked" : "free", Math.toDegrees(hinge.angle()), Math.toDegrees(hub.measuredAngle(hinge))));
                }
            }
            final StringBuilder items = new StringBuilder();
            for (final net.minecraft.world.entity.item.ItemEntity item : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(mount).inflate(16))) {
                items.append(' ').append(item.getItem()).append('@').append(item.blockPosition().toShortString());
            }
            final double collective = level.getBlockEntity(upper) instanceof final UpperRingBlockEntity u ? u.getCollectiveDegrees() : Double.NaN;
            AeroSwashplate.LOGGER.info("[visual] {}: assembled={} rpm={} thrust={} collective={}{} items:{}", stage, m.isAssembled(), m.getRotorRpm(),
                    m.getRotorThrust(), collective, hinges, items);
        } else {
            AeroSwashplate.LOGGER.info("[visual] {}: mount is {}", stage, level.getBlockState(mount));
        }
    }

    private static void look(final ServerLevel level, final ServerPlayer player, final BlockPos target,
                             final double ox, final double oy, final double oz) {
        final double x = target.getX() + 0.5 + ox;
        final double z = target.getZ() + 0.5 + oz;
        final double eye = target.getY() + 0.5 + oy;
        final double y = eye - player.getEyeHeight();
        final double dx = -ox;
        final double dy = -oy;
        final double dz = -oz;
        final float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        final float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        player.teleportTo(level, x, y, z, yaw, pitch);
    }
}
