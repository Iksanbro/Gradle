package io.github.iksanbro.aeroswashplate.content.swashplate;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * What the rotor heads need of the flight computers of another mod. The bridge to that mod (package compat) installs it when the
 * mod is there; without it nothing can be linked, and the rings only know their signals.
 */
public interface FlightComputers {
    /**
     * What a player has set a computer to that keeps it from flying its craft: it is switched off, it only shows what it would do, or
     * somebody tries out its thrusters one by one.
     */
    enum Idle {
        OFF, PREVIEW, DEBUG
    }

    /**
     * This one also answers on the client.
     *
     * @param computer what a ring is linked to
     * @return null if it is set to fly, or nobody knows
     */
    @Nullable Idle idle(Level level, BlockPos computer);

    /**
     * How a computer wants to turn its craft in this physics step, in the frame of the craft.
     *
     * @param wanted  the torque that altogether should turn it [Nm]
     * @param missing what of that it still wants after all its thrusters gave theirs
     * @param leans   whether something of the computer minds how the craft leans: it holds it level, or somebody steers it. A tilt ring that would
     *                do that by itself leaves it to the computer then.
     */
    record Turn(Vector3d wanted, Vector3d missing, boolean leans) {
    }

    /**
     * @param computer what a ring is linked to
     * @return null if the computer does not fly its craft
     */
    @Nullable Turn turn(Level level, BlockPos computer);

    /**
     * What a computer wants of a craft in this physics step, in the frame of the craft.
     *
     * @param force    what altogether should push the craft, but for the force of {@code steering} [pN]
     * @param given    what does so: its thrusters as the computer commands them, its weight and the air
     * @param course   whether something steers the craft to a side: it is asked for a force there because it should go there, or stay where it
     *                 is, and not only because it leans
     * @param steering what gives the craft its speed, null if nothing or more than one does
     */
    record Wish(Vector3dc force, Vector3dc given, boolean course, @Nullable Steering steering) {
    }

    /**
     * @param speed  the speed the craft should have [m/s]
     * @param force  what it is asked for because it has not [pN]
     * @param aside  whether nothing else pushes it across the ground
     * @param height whether nothing else keeps its height
     * @param way    where it goes, if that is known
     */
    record Steering(Vector3dc speed, Vector3dc force, boolean aside, boolean height, @Nullable Way way) {
    }

    /**
     * Where a craft goes, for its center of mass in world space.
     *
     * @param goal   where to
     * @param passes whether it flies on from there
     * @param next   where to, straight on, if that is known
     * @param round  how it flies round the goal, null if it goes there
     * @param moves  how the goal itself moves [m/s]
     * @param behind whether it flies after something: straight to the goal, whatever speed it is told to have
     */
    record Way(Vector3dc goal, boolean passes, @Nullable Vector3dc next, @Nullable Round round, Vector3dc moves, boolean behind) {
    }

    /**
     * @param axis   what it flies about, the right-handed way, of length one
     * @param radius how far from the goal [m]
     * @param speed  no faster than this [m/s]
     */
    record Round(Vector3dc axis, double radius, double speed) {
    }

    /**
     * @param up against gravity, in the frame of the craft
     * @return null if the computer does not fly its craft
     */
    @Nullable Wish wish(Level level, BlockPos computer, Vector3dc up);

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
