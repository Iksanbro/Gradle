package io.github.iksanbro.aeroswashplate.compat.flight;

import ace.flight.api.IFCCSwivelMount;
import ace.flight.block.FlightControlComputerBlockEntity;
import ace.flight.physics.AllocationResult;
import io.github.iksanbro.aeroswashplate.content.swashplate.FlightComputers;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * The flight control computer of the mod Create: Flight Control. It takes the rotor heads for thrusters (the mixin
 * {@code RotorHeadMixin} makes them some), and {@code RotorHead} asks it here for what a thruster is not told. Not loaded without that
 * mod.
 */
public final class FlightControlBridge implements FlightComputers {
    private FlightControlBridge() {
    }

    public static void register() {
        FlightComputers.install(new FlightControlBridge());
    }

    /**
     * @param pos what a thruster is linked to: a computer, or a bearing of the craft that is linked to one
     */
    private static @Nullable BlockEntity owner(final Level level, final BlockPos pos) {
        return level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
    }

    @Override
    public @Nullable Vector3d missingTorque(final Level level, final BlockPos computer) {
        if (!(owner(level, computer) instanceof final FlightControlComputerBlockEntity block)) {
            return null;
        }
        final AllocationResult result = block.getLastResult();
        if (result == null) {
            return null;
        }
        final double[] wanted = result.targetTorque();
        final double[] given = result.actualTorque();
        return wanted == null || given == null || wanted.length < 3 || given.length < 3 ? null
                : new Vector3d(wanted[0] - given[0], wanted[1] - given[1], wanted[2] - given[2]);
    }

    @Override
    public int numberOf(final Level level, final BlockPos computer, final BlockPos ring) {
        return owner(level, computer) instanceof final FlightControlComputerBlockEntity block ? Math.max(0, block.getThrusterIndex(ring)) : 0;
    }

    @Override
    public boolean knows(final Level level, final BlockPos computer, final BlockPos ring) {
        if (!level.isLoaded(computer)) {
            return true;
        }
        final BlockEntity owner = level.getBlockEntity(computer);
        return owner instanceof final FlightControlComputerBlockEntity block && block.getThrusterIndex(ring) > 0
                || owner instanceof final IFCCSwivelMount mount && mount.hasFCCMountedThruster(ring);
    }

    @Override
    public void forget(final Level level, final BlockPos computer, final BlockPos ring) {
        final BlockEntity owner = owner(level, computer);
        if (owner instanceof final FlightControlComputerBlockEntity block) {
            block.removeThrusterAt(ring);
        } else if (owner instanceof final IFCCSwivelMount mount) {
            mount.removeFCCMountedThruster(ring);
        }
    }
}
