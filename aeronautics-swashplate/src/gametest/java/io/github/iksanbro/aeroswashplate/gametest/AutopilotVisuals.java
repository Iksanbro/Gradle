package io.github.iksanbro.aeroswashplate.gametest;

import ace.flight.navigation.NavigationProfileDraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import org.joml.Vector3d;

/**
 * Part of the client check, only with the mod Create: Flight Control: a coaxial helicopter on an open deck flies a route by itself, with the
 * rings as they come.
 */
final class AutopilotVisuals {
    /**
     * The chunks take a while until they tick, and a craft is assembled only then
     */
    private static final int WAIT = 60;
    private static final int FLIES = 80;
    private static final int LAST = FLIES + 560;
    static final int END = WAIT + LAST;
    private static Helicopter heli;
    private static FlightControlRig rig;

    private AutopilotVisuals() {
    }

    static void tick(final ServerLevel level, final ServerPlayer player, final int time) {
        final int t = time == 0 ? 0 : Math.max(1, time - WAIT);
        switch (t) {
            case 0 -> {
                final BlockPos ground = new BlockPos(60, 100, 680);
                for (final BlockPos pos : BlockPos.betweenClosed(ground.offset(-12, -1, -12), ground.offset(12, -1, 12))) {
                    level.setBlock(pos, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                }
                heli = new Helicopter(level, ground, 4, false);
                heli.raft = true;
                heli.build();
                FlightControlRig.loadRaft(heli);
            }
            case 25 -> VisualCheck.shot("a1_raft");
            case 26 -> heli.assemble();
            case 32 -> {
                heli.find();
                rig = new FlightControlRig(heli, FakePlayerFactory.getMinecraft(level));
                rig.pointForward(rig.speed, rig.turning, rig.pilot);
                rig.link(heli.mounts.getLast().getBlockPos());
                rig.start(rig.attitude, rig.altitude, rig.speed, rig.turning, rig.pilot, rig.terminal);
                rig.hold(Double.NaN);
                rig.level(false, false);
                heli.motor(256);
                // (as somebody places it: it only shows what it would do)
                preview(true);
            }
            case 36 -> SignalVisuals.goggles(player, true);
            case 64 -> VisualCheck.shot("a1_what_is_missing");
            case 66 -> {
                SignalVisuals.goggles(player, false);
                preview(false);
            }
            case FLIES -> rig.fly(NavigationProfileDraft.EndBehavior.HOLD_LAST_TARGET, to(0, 10, 0), to(0, 12, -30), to(25, 8, -30));
            case FLIES + 60 -> VisualCheck.shot("a2_climbs");
            case FLIES + 130 -> VisualCheck.shot("a3_leans_into_the_way");
            case FLIES + 190 -> VisualCheck.shot("a4_flies");
            case FLIES + 330 -> VisualCheck.shot("a5_second_leg");
            case FLIES + 500 -> VisualCheck.shot("a6_there");
            case FLIES + 502 -> SignalVisuals.goggles(player, true);
            case FLIES + 540 -> VisualCheck.shot("a7_goggles");
            case FLIES + 542 -> SignalVisuals.goggles(player, false);
            case LAST -> {
                heli.remove();
                return;
            }
            default -> {
            }
        }
        if (t < 32) {
            VisualCheck.watch(level, player, new Vector3d(heli.ground.getX() + 0.5, heli.ground.getY() + 2.5, heli.ground.getZ() + 0.5), 7.5, 3.0, 5.5);
        } else if (t > 66 && t <= FLIES + 501 || t > FLIES + 542) {
            VisualCheck.watch(level, player, heli.position(), 9.0, 3.0, 6.0);
        } else {
            final BlockPos ring = heli.tiltRing.getBlockPos();
            VisualCheck.watch(level, player, heli.craft.logicalPose().transformPosition(new Vector3d(ring.getX() + 0.5, ring.getY() + 0.5, ring.getZ() + 0.5)), 3.1, 0.5, -0.6);
        }
    }

    private static void preview(final boolean only) {
        rig.computer.workDryRun = only;
        rig.computer.sendData();
    }

    /**
     * @return straight to there, with the nose ahead, from above the place where the craft stood on the ground
     */
    private static NavigationProfileDraft.PathDraft to(final double x, final double height, final double z) {
        return new NavigationProfileDraft.PathDraft(heli.ground.getX() + 0.5 + x, heli.ground.getY() + height, heli.ground.getZ() + 0.5 + z,
                NavigationProfileDraft.AxisDraft.fixedAngle(0.0), NavigationProfileDraft.AxisDraft.fixedAngle(0.0), NavigationProfileDraft.AxisDraft.velocityDirection());
    }
}
