package io.github.iksanbro.aeroswashplate.content.swashplate;

import io.github.iksanbro.aeroswashplate.content.rotor.CourseGuide.Onwards;
import io.github.iksanbro.aeroswashplate.content.rotor.Curve;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.List;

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
     * @param rate    how fast somebody has it turn [rad/s]: 0 about the axes where nobody does, or where the computer minds an angle
     * @param heading the heading that something of the computer holds, null if nothing does
     * @param leans   whether something of the computer minds how the craft leans: it holds it level, or somebody steers it. A tilt ring that would
     *                do that by itself leaves it to the computer then.
     */
    record Turn(Vector3dc wanted, Vector3dc missing, Vector3dc rate, @Nullable Heading heading, boolean leans) {
    }

    /**
     * What a craft is turned to about its upright axis.
     *
     * @param left    how far it still has to turn there, the right-handed way [rad]
     * @param further whether it may be further than that
     */
    record Heading(double left, boolean further) {
    }

    /**
     * @param computer what a ring is linked to
     * @return null if the computer does not fly its craft
     */
    @Nullable Turn turn(Level level, BlockPos computer);

    /**
     * What a computer wants of a craft in this physics step, in the frame of the craft.
     *
     * @param force    what altogether should push the craft, but for the forces of {@code steering} and {@code keeps} [pN]
     * @param given    what does so: its thrusters as the computer commands them, and its weight and the air, if it minds them
     * @param thrust   its thrusters alone, the rotor heads among them
     * @param weighs   whether it does. A computer that does not leaves the weight of the craft to something else, or lets it sink.
     * @param course   whether something steers the craft to a side: it is asked for a force there because it should go there, or stay where it
     *                 is, and not only because it leans
     * @param steering what gives the craft its speed, null if nothing or more than one does
     * @param keeps    what keeps it in a height, or so far away from something
     */
    record Wish(Vector3dc force, Vector3dc given, Vector3dc thrust, boolean weighs, boolean course, @Nullable Steering steering, List<Keep> keeps) {
    }

    /**
     * @param speed  the speed the craft should have [m/s]
     * @param force  what it is asked for because it has not [pN]
     * @param aside  whether nothing else pushes it across the ground, but for {@link Wish#keeps}
     * @param height whether nothing else keeps its height
     * @param free   which way across the ground it may go as it likes, of length one: only how it leans is a matter of the computer there. Null if there is
     *               no such way.
     * @param way    where it goes, if that is known
     */
    record Steering(Vector3dc speed, Vector3dc force, boolean aside, boolean height, @Nullable Vector3dc free, @Nullable Way way) {
    }

    /**
     * What keeps the craft in a place asks for a force by how far off that is, and by how fast the craft goes there.
     *
     * @param way     where to, in the frame of a craft that stands level, of length one
     * @param asked   how it wants the speed to change that way [m/s^2]
     * @param left    how far it is that way, negative if it is behind the craft [m]. NaN if only what it asks for tells.
     * @param spring  how much of that it asks for by the way that is left [1/s^2]
     * @param damping and by the speed [1/s]
     */
    record Keep(Vector3dc way, double asked, double left, double spring, double damping) {
    }

    /**
     * Where a craft goes, for its center of mass in world space.
     *
     * @param goal   where to
     * @param passes whether it flies on from there
     * @param next   how, if that is known
     * @param round  how it flies round the goal, null if it goes there
     * @param curve  the curve it is to fly to the goal along, null if it goes straight there or nobody knows how
     * @param later  the curve it will have when it is in the height of that, null if there is none
     * @param moves  how the goal itself moves [m/s]
     * @param behind whether it flies after something: straight to the goal, whatever speed it is told to have
     * @param speed  the speed it should have, if it is told less only because its nose does not point there [m/s]; null if what it is told counts
     */
    record Way(Vector3dc goal, boolean passes, @Nullable Next next, @Nullable Round round, @Nullable Curve curve, @Nullable Later later, Vector3dc moves,
               boolean behind, @Nullable Vector3dc speed) {
    }

    /**
     * How a craft flies on from its goal.
     *
     * @param goal    where to
     * @param onwards how
     * @param from    where that begins: at the goal before, or further on
     * @param begins  which way it sets out there, of length one; null if that is the way it comes
     */
    record Next(Vector3dc goal, Onwards onwards, Vector3dc from, @Nullable Vector3dc begins) {
    }

    /**
     * A curve that will be laid only when the craft is in the height of it.
     *
     * @param curve how it will go if the craft flies there as it is told
     * @param far   how far up or down that height is [m]
     */
    record Later(Curve curve, double far) {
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
