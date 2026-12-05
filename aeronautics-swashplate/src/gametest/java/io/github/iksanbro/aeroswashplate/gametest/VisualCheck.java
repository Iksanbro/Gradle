package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.bearing.SailBlock;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.compact.CompactRotorBearingBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;

/**
 * Development only (not part of the mod jar): builds compact rotor bearings in a singleplayer world, spins them up and
 * takes screenshots, so their look can be checked without a person at the keyboard.
 * Enabled with {@code -Daeroswashplate.visualCheck=true} (the {@code visualCheck} run, see build.gradle).
 */
@EventBusSubscriber(modid = AeroSwashplate.MOD_ID, value = Dist.CLIENT)
public final class VisualCheck {
    private static final boolean ENABLED = Boolean.getBoolean("aeroswashplate.visualCheck");

    private static volatile String pendingShot;
    private static volatile boolean finished;
    private static int serverTicks = -1;
    private static BlockPos bearing;
    private static BlockPos lonely;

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
        final int t = ++serverTicks;

        switch (t) {
            case 20 -> build(level, player);
            // the bare bearing, before anything is assembled
            case 100 -> look(level, player, lonely, 1.9, 0.9, 2.3);
            case 115 -> shot("1_bare_side");
            case 120 -> look(level, player, lonely, 1.2, 2.2, 1.6);
            case 135 -> shot("2_bare_top");
            // the rotor, assembled and turning
            case 140 -> motor(level, 64);
            case 200 -> look(level, player, bearing, 1.6, 0.2, 2.6);
            case 215 -> shot("3_rotor64_side");
            case 220 -> look(level, player, bearing, 1.2, 2.0, 1.9);
            case 235 -> shot("4_rotor64_top");
            case 240 -> look(level, player, bearing, 4.5, 2.5, 5.5);
            case 255 -> shot("5_rotor64_wide");
            case 260 -> motor(level, 256);
            case 360 -> {
                report(level, "256");
                look(level, player, bearing, 1.6, 0.2, 2.6);
            }
            case 375 -> shot("6_rotor256_side");
            case 390 -> finished = true;
            default -> {
                if (t > 140 && t % 40 == 0) {
                    report(level, "t=" + t);
                }
            }
        }
    }

    @SubscribeEvent
    public static void clientTick(final ClientTickEvent.Post event) {
        if (!ENABLED) {
            return;
        }
        final Minecraft minecraft = Minecraft.getInstance();
        minecraft.options.hideGui = true;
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

    private static void shot(final String name) {
        pendingShot = name;
    }

    private static void build(final ServerLevel level, final ServerPlayer player) {
        player.setGameMode(GameType.SPECTATOR);
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);

        final BlockPos base = new BlockPos(0, 100, 40);
        for (final BlockPos pos : BlockPos.betweenClosed(base.offset(-8, -1, -8), base.offset(8, 8, 8))) {
            level.setBlock(pos, pos.getY() == base.getY() - 1 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        }

        // a rotor: motor, compact bearing, shaft out on top, 8 sails
        bearing = base.above(2);
        level.setBlock(bearing.below(2), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(bearing, compact(), 3);
        level.setBlock(bearing.above(), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(bearing.above(2), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        final BlockState sail = AllBlocks.SAIL.getDefaultState().setValue(SailBlock.FACING, Direction.UP);
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                level.setBlock(bearing.relative(side, r), sail, 3);
            }
        }
        level.setBlock(bearing.below(), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
        motor(level, 0);

        // a plain shaft column, to tell rendering problems of the scene from problems of the bearing
        for (int dy = 0; dy < 4; dy++) {
            level.setBlock(base.offset(3, dy, -3), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        }

        // a bare bearing next to it, to see its sides
        lonely = base.offset(-4, 1, -3);
        level.setBlock(lonely, compact(), 3);
        AeroSwashplate.LOGGER.info("[visual] built at {}", bearing);
    }

    private static BlockState compact() {
        return AeroRegistry.COMPACT_ROTOR_BEARING.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP);
    }

    private static void motor(final ServerLevel level, final int rpm) {
        if (level.getBlockEntity(bearing.below()) instanceof final SmartBlockEntity motor) {
            motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
            AeroSwashplate.LOGGER.info("[visual] motor set to {}", rpm);
        } else {
            AeroSwashplate.LOGGER.info("[visual] motor is gone: {}", level.getBlockState(bearing.below()));
        }
    }

    private static void report(final ServerLevel level, final String stage) {
        final BlockEntity be = level.getBlockEntity(bearing);
        final BlockEntity motor = level.getBlockEntity(bearing.below());
        final BlockEntity above = level.getBlockEntity(bearing.above());
        AeroSwashplate.LOGGER.info("[visual] {}: bearing={} motor={} above={} rpm={} overstressed={} thrust={}",
                stage,
                be instanceof final CompactRotorBearingBlockEntity c ? (c.isAssembled() ? "assembled " : "loose ") + c.getSpeed() : level.getBlockState(bearing),
                motor instanceof final KineticBlockEntity k ? k.getSpeed() + (k.isOverStressed() ? " OVERSTRESSED" : "") : level.getBlockState(bearing.below()),
                above instanceof final KineticBlockEntity k ? k.getSpeed() : level.getBlockState(bearing.above()),
                be instanceof final CompactRotorBearingBlockEntity c ? c.getRotorRpm() : 0,
                be instanceof final KineticBlockEntity k ? k.isOverStressed() : false,
                be instanceof final CompactRotorBearingBlockEntity c ? c.getRotorThrust() : 0);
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
