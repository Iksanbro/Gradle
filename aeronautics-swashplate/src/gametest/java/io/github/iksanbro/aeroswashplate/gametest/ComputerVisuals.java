package io.github.iksanbro.aeroswashplate.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import org.joml.Vector3d;

/**
 * Part of the client check, only with the mod Create: Flight Control: a helicopter on the flight control computer, and what the goggles show on
 * its rings.
 */
final class ComputerVisuals {
    /**
     * The chunks take a while until they tick, and a craft is assembled only then
     */
    private static final int WAIT = 60;
    private static final int LAST = 320;
    static final int END = WAIT + LAST;
    private static Helicopter heli;

    private ComputerVisuals() {
    }

    static boolean available() {
        return ModList.get().isLoaded("create_flight_control");
    }

    static void tick(final ServerLevel level, final ServerPlayer player, final int time) {
        final int t = time == 0 ? 0 : Math.max(1, time - WAIT);
        switch (t) {
            case 0 -> {
                final BlockPos ground = new BlockPos(60, 100, 540);
                for (final BlockPos pos : BlockPos.betweenClosed(ground.offset(-12, -1, -12), ground.offset(12, -1, 12))) {
                    level.setBlock(pos, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                }
                heli = new Helicopter(level, ground, 4, true).build();
                FlightControlRig.load(heli);
            }
            case 26 -> heli.assemble();
            case 32 -> {
                heli.find().tune(40);
                heli.thrustRing.setPitchRange(5);
                final FlightControlRig rig = new FlightControlRig(heli, FakePlayerFactory.getMinecraft(level));
                rig.link(heli.tiltRing.getBlockPos());
                rig.start();
                rig.level(true, false);
                rig.hold(12.0);
                heli.motor(256);
            }
            case 200 -> VisualCheck.shot("c1_computer_hover");
            case 202 -> SignalVisuals.goggles(player, true);
            case 240 -> VisualCheck.shot("c2_goggles_tilt_ring");
            case 280 -> VisualCheck.shot("c3_goggles_thrust_ring");
            // the pilot takes over
            case 282 -> heli.control(8, 0, 0, 0, 0, 0);
            case 310 -> VisualCheck.shot("c4_goggles_signal_first");
            case 312 -> SignalVisuals.goggles(player, false);
            case LAST -> {
                heli.remove();
                return;
            }
            default -> {
            }
        }
        if (t < 32) {
            VisualCheck.watch(level, player, new Vector3d(heli.ground.getX() + 0.5, heli.ground.getY() + 4.5, heli.ground.getZ() + 1.5), 11.0, 2.0, 5.0);
        } else if (t <= 201 || t > 312) {
            VisualCheck.watch(level, player, heli.position(), 9.0, 1.5, 4.0);
        } else {
            // beside the cabin, at arm's length from the mast
            final BlockEntity at = t <= 240 ? heli.tiltRing : heli.thrustRing;
            final BlockPos pos = at.getBlockPos();
            final Vector3d middle = heli.craft.logicalPose().transformPosition(new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
            VisualCheck.watch(level, player, middle, 3.1, 0.3, 0.6);
        }
    }
}
