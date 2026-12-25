package io.github.iksanbro.aeroswashplate.content.swashplate;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * What the rotor heads need of the flight computers of another mod. The bridge to that mod (package compat) installs it when the
 * mod is there; without it nothing can be linked, and the rings only know their signals.
 */
public interface FlightComputers {
    /**
     * @param computer what a ring is linked to
     * @return the torque the computer still wants after all its thrusters gave theirs, in this physics step, in the frame of its
     * craft [Nm], null if there is none
     */
    @Nullable Vector3d missingTorque(Level level, BlockPos computer);

    /**
     * @return the number the computer knows the thruster at {@code ring} by, from 1 on; 0 if it does not know it
     */
    int numberOf(Level level, BlockPos computer, BlockPos ring);

    /**
     * @return false if what the ring is linked to is gone or does not know the ring any more. As long as nobody can tell (it is not
     * loaded) it does.
     */
    boolean knows(Level level, BlockPos computer, BlockPos ring);

    /**
     * The ring with the link is gone.
     */
    void forget(Level level, BlockPos computer, BlockPos ring);

    /**
     * @return the bridge, null without the other mod
     */
    static @Nullable FlightComputers get() {
        return Holder.installed;
    }

    static void install(final FlightComputers computers) {
        Holder.installed = computers;
    }

    final class Holder {
        private static @Nullable FlightComputers installed;

        private Holder() {
        }
    }
}
