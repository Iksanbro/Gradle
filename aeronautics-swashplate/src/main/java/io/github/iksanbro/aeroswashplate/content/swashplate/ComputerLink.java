package io.github.iksanbro.aeroswashplate.content.swashplate;

import io.github.iksanbro.aeroswashplate.content.rotor.CoursePilot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * The link of a ring to a flight computer of another mod (see {@link FlightComputers}), which sees the whole rotor head as one
 * thruster: what it is told of the head, and the force it asks for. {@code RotorHead} makes the rings give that force.
 */
public final class ComputerLink {
    /**
     * A command counts for this many ticks. A working computer renews it in every physics step.
     */
    private static final long FRESH = 2;

    /**
     * The block of the computer, from this one: the two move together when their craft is assembled or copied
     */
    private @Nullable BlockPos offset;

    private boolean active;
    private final Vector3d force = new Vector3d();
    private long commandTime = Long.MIN_VALUE / 2;

    private @Nullable Direction pushes;
    private double capacity;
    private double minimum;
    private double thrust;
    private double halfAngle;
    private final Vector3d center = new Vector3d();
    private boolean reversible;
    private long reportTime = Long.MIN_VALUE / 2;

    /**
     * How the disks of the head lean as the tilt it was given takes them there, as a turn of the mast in the frame of the block
     * [rad], and when that was
     */
    private final Vector3d disk = new Vector3d();
    private long diskTime = Long.MIN_VALUE / 2;
    /**
     * What turns the craft besides the lean of its disks, in the frame of the block [Nm], and when that was
     */
    private final Vector3d trim = new Vector3d();
    private long trimTime = Long.MIN_VALUE / 2;
    /**
     * Thrust of the head without its ups and downs [pN], and when that was
     */
    private double steadyThrust;
    private long steadyTime = Long.MIN_VALUE / 2;
    private final CoursePilot pilot = new CoursePilot();

    /**
     * @param ring     position of the ring
     * @param computer position of the computer, null for none
     */
    public void link(final BlockPos ring, @Nullable final BlockPos computer) {
        this.offset = computer != null ? computer.subtract(ring) : null;
        this.active = false;
        this.force.zero();
    }

    public boolean isLinked() {
        return this.offset != null;
    }

    public @Nullable BlockPos computer(final BlockPos ring) {
        return this.offset != null ? ring.offset(this.offset) : null;
    }

    // ------------------------------------------------------------------------------------------------------------
    // from the computer
    // ------------------------------------------------------------------------------------------------------------

    /**
     * @param active whether the computer flies the craft: also when it needs no force from this head
     */
    public void setActive(final boolean active, final long gameTime) {
        this.active = active;
        this.commandTime = gameTime;
    }

    /**
     * @param x force it asks for, in the frame of the block [pN]
     */
    public void setForce(final double x, final double y, final double z, final long gameTime) {
        if (Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)) {
            this.force.set(x, y, z);
        } else {
            this.force.zero();
        }
        this.commandTime = gameTime;
    }

    /**
     * @return whether a computer flies the craft now
     */
    public boolean isActive(final long gameTime) {
        return this.offset != null && this.active && gameTime - this.commandTime <= FRESH;
    }

    public Vector3dc force() {
        return this.force;
    }

    // ------------------------------------------------------------------------------------------------------------
    // to the computer
    // ------------------------------------------------------------------------------------------------------------

    /**
     * Tells the computer what the head can do as it is now.
     *
     * @param pushes     where to it pushes
     * @param capacity   the most it can push [pN]
     * @param minimum    the least it can push [pN]: as much as the most when the player holds the thrust
     * @param thrust     what it pushes now [pN]
     * @param halfAngle  how far it can lean its force to any side [deg]
     * @param center     where the force acts, from the middle of the block with the link [blocks]
     * @param reversible whether it can push the other way as well
     */
    public void report(final Direction pushes, final double capacity, final double minimum, final double thrust, final double halfAngle,
                       final Vector3dc center, final boolean reversible, final long gameTime) {
        this.pushes = pushes;
        this.capacity = positive(capacity);
        this.minimum = Math.min(positive(minimum), this.capacity);
        this.thrust = positive(thrust);
        this.halfAngle = positive(halfAngle);
        if (center.isFinite()) {
            this.center.set(center);
        }
        this.reversible = reversible;
        this.reportTime = gameTime;
    }

    private static double positive(final double value) {
        return Double.isFinite(value) ? Math.max(0.0, value) : 0.0;
    }

    /**
     * @return where to the head pushes, null as long as no rotor has turned on it
     */
    public @Nullable Direction pushes() {
        return this.pushes;
    }

    /**
     * @return whether a rotor turns on the head, so that what it says of itself counts
     */
    public boolean isReported(final long gameTime) {
        return gameTime - this.reportTime <= FRESH;
    }

    /**
     * @return the most the head can push [pN], 0 while no rotor turns on it
     */
    public double capacity(final long gameTime) {
        return this.isReported(gameTime) ? this.capacity : 0.0;
    }

    public double minimum(final long gameTime) {
        return this.isReported(gameTime) ? this.minimum : 0.0;
    }

    /**
     * @return what the head pushes now [pN]
     */
    public double thrust(final long gameTime) {
        return this.isReported(gameTime) ? this.thrust : 0.0;
    }

    public double halfAngle() {
        return this.halfAngle;
    }

    public Vector3dc center() {
        return this.center;
    }

    public boolean isReversible() {
        return this.reversible;
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * @param now how the disks of the head really lean, for when it was not known until now
     */
    public Vector3d disk(final Vector3dc now, final long gameTime) {
        if (gameTime - this.diskTime > FRESH) {
            this.disk.set(now);
        }
        this.diskTime = gameTime;
        return this.disk;
    }

    /**
     * @return what else turned the craft, nothing if that was too long ago
     */
    public Vector3d trim(final long gameTime) {
        if (gameTime - this.trimTime > FRESH) {
            this.trim.zero();
        }
        this.trimTime = gameTime;
        return this.trim;
    }

    /**
     * @param now   what the head pushes in this step [pN]
     * @param share how much of the difference counts in one step
     * @return what it has pushed lately [pN]
     */
    public double steadyThrust(final double now, final double share, final long gameTime) {
        if (gameTime - this.steadyTime > FRESH || !Double.isFinite(this.steadyThrust)) {
            this.steadyThrust = now;
        }
        this.steadyThrust += share * (now - this.steadyThrust);
        this.steadyTime = gameTime;
        return this.steadyThrust;
    }

    /**
     * @return what flies the craft on a course, if this head is the first of those that lift it
     */
    public CoursePilot pilot() {
        return this.pilot;
    }

    void write(final CompoundTag tag) {
        if (this.offset != null) {
            tag.put("FlightComputer", NbtUtils.writeBlockPos(this.offset));
        }
    }

    void read(final CompoundTag tag) {
        this.offset = NbtUtils.readBlockPos(tag, "FlightComputer").orElse(null);
    }
}
