package io.github.iksanbro.aeroswashplate.foundation;

import dev.ryanhcode.sable.api.physics.force.QueuedForceGroup;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Puts right how the physics engine turns a craft that turns about two of its axes at once.
 * <p>
 * Such a body starts to turn about its third axis, too, if its moments of inertia differ (Euler's equations): what stays is
 * its angular momentum, not its turning rate. Rapier, the engine behind Sable, works this out with the moments in the wrong
 * places: {@code RigidBody::angvel_with_gyroscopic_forces} takes the principal moments, which come sorted by size, for those
 * about the x, y and z axis of the body and leaves out the rotation between the two. So every craft that went from leaning
 * one way to leaning another was turned about its mast, and as little stops a craft with two rotors from turning on, it
 * turned for seconds.
 * <p>
 * For crafts that carry rotors of this mod the turning rate is changed before each physics step in such a way that the engine
 * arrives at what the equations say. This adds nothing to the craft, it takes a torque off it that does not exist. The
 * engine is watched meanwhile ({@link EngineWatch}): once it does its sums right, it is left alone.
 */
public final class HullTurning {
    /**
     * A craft that turns slower than this is left alone, it may as well go to sleep [rad/s]
     */
    private static final double SLOW = 1.0e-2;

    private static final EngineWatch ENGINE = new EngineWatch();

    /**
     * The craft that shows best in this step what the engine does, how it was turned before the step and what the difference
     * between a right and a faulty engine is on it
     */
    private static @Nullable ServerSubLevel watched;
    private static final Quaterniond WATCHED_FRAME = new Quaterniond();
    private static final Vector3d IF_FAULTY = new Vector3d();
    private static final Vector3d IF_RIGHT = new Vector3d();

    private HullTurning() {
    }

    /**
     * Before a physics step, once all forces on the craft are known.
     */
    public static void prepare(final ServerSubLevel craft, final double timeStep) {
        final RigidBodyHandle handle = RigidBodyHandle.of(craft);
        final Matrix3dc inertia = craft.getMassTracker().getInertiaTensor();
        if (handle == null || inertia == null) {
            return;
        }
        // The engine gets the queued forces first and works with the rate they leave
        final Vector3d rate = craft.logicalPose().transformNormalInverse(handle.getAngularVelocity(new Vector3d()));
        final Vector3d queued = queuedTorque(craft);
        if (queued.lengthSquared() > 0.0) {
            rate.add(inertia.invert(new Matrix3d()).transform(queued));
        }
        final Vector3d moments = principalMoments(inertia, new Vector3d());
        if (!rate.isFinite() || rate.lengthSquared() < SLOW * SLOW || !(moments.x > 0.0)) {
            return;
        }

        final Vector3d handed = new Vector3d(rate);
        if (ENGINE.isFaulty()) {
            handOver(rate, right(rate, inertia, timeStep, new Vector3d()), moments, timeStep, handed);
            if (!handed.isFinite()) {
                return;
            }
            handle.addLinearAndAngularVelocity(new Vector3d(), craft.logicalPose().transformNormal(new Vector3d(handed).sub(rate)));
        }

        final Vector3d ifFaulty = faulty(handed, moments, timeStep, new Vector3d());
        final Vector3d ifRight = right(handed, inertia, timeStep, new Vector3d());
        if (watched == null || ifFaulty.distanceSquared(ifRight) > IF_FAULTY.distanceSquared(IF_RIGHT)) {
            watched = craft;
            WATCHED_FRAME.set(craft.logicalPose().orientation());
            IF_FAULTY.set(ifFaulty);
            IF_RIGHT.set(ifRight);
        }
    }

    /**
     * After the physics step, before anything else touches the crafts.
     */
    public static void watch(final ServerLevel level, final double timeStep) {
        final ServerSubLevel craft = watched;
        watched = null;
        final RigidBodyHandle handle = craft == null || craft.isRemoved() || craft.getLevel() != level ? null : RigidBodyHandle.of(craft);
        if (handle == null) {
            return;
        }
        final Vector3d rate = WATCHED_FRAME.transformInverse(handle.getAngularVelocity(new Vector3d()));
        // At the end of the step the engine slows every body down a little
        rate.mul(1.0 + timeStep * DimensionPhysicsData.getUniversalDrag(level));
        final boolean before = ENGINE.isFaulty();
        ENGINE.judge(rate, IF_FAULTY, IF_RIGHT);
        if (ENGINE.isFaulty() != before) {
            AeroSwashplate.LOGGER.info(before
                    ? "The physics engine turns bodies about several axes the right way by now: crafts with rotors are left to it"
                    : "The physics engine turns bodies about several axes the wrong way: it is put right for crafts with rotors");
        }
    }

    private static Vector3d queuedTorque(final ServerSubLevel craft) {
        final Vector3d torque = new Vector3d();
        if (craft.getQueuedForceGroups() != null) {
            for (final QueuedForceGroup group : craft.getQueuedForceGroups().values()) {
                torque.add(group.getForceTotal().getLocalTorque());
            }
        }
        return torque;
    }

    /**
     * Tells from what becomes of the crafts whether the engine has the fault: it may be mended in a later version of Sable, and
     * to put right what is right would turn the crafts the other way.
     */
    static final class EngineWatch {
        /**
         * How many steps speak for the fault, more than against it. The versions known so far all have it.
         */
        static final int SURE = 100;
        /**
         * A step counts if the craft came this close to what one of the two makes of it, as a share of the difference between
         * them. Otherwise something else has turned it as well: the ground, a rope, another craft.
         */
        private static final double CLEAR = 0.25;
        /**
         * A difference too small to tell from rounding [rad/s]
         */
        private static final double SMALL = 1.0e-5;

        private int votes = SURE;

        boolean isFaulty() {
            return this.votes > 0;
        }

        /**
         * @param rate     turning rate the craft has after a step
         * @param ifFaulty what a faulty engine makes of the rate it was given
         * @param ifRight  what a right one makes of it
         */
        void judge(final Vector3dc rate, final Vector3dc ifFaulty, final Vector3dc ifRight) {
            final Vector3d apart = new Vector3d(ifRight).sub(ifFaulty);
            final double difference = apart.length();
            if (!(difference > SMALL)) {
                return;
            }
            // Where the craft came to on the way from one to the other: 0 is a faulty engine, 1 a right one. What turned it
            // across this way says nothing: it always carries the hubs of its rotors with it.
            final Vector3d beside = new Vector3d(rate).sub(ifFaulty);
            final double way = beside.dot(apart) / (difference * difference);
            if (beside.fma(-way, apart).length() > difference) {
                return;
            }
            if (Math.abs(way) < CLEAR) {
                this.votes = Math.min(SURE, this.votes + 1);
            } else if (Math.abs(way - 1.0) < CLEAR) {
                this.votes = Math.max(-SURE, this.votes - 1);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * The turning rate of a body after a step without any torque: seen from the body its angular momentum turns the other way,
     * so in space it stays as it is.
     *
     * @param rate    turning rate in the frame of the body [rad/s]
     * @param inertia inertia tensor in that frame [kpg m^2]
     */
    static Vector3d right(final Vector3dc rate, final Matrix3dc inertia, final double timeStep, final Vector3d dest) {
        final Vector3d momentum = inertia.transform(rate, new Vector3d());
        final Matrix3d inverse = inertia.invert(new Matrix3d());
        dest.set(rate);
        // the body turns with the rate it has after the step, which is what is looked for
        for (int i = 0; i < 3; i++) {
            final double speed = dest.length();
            if (!(speed > 0.0)) {
                break;
            }
            final double x = dest.x / speed;
            final double y = dest.y / speed;
            final double z = dest.z / speed;
            inverse.transform(dest.set(momentum).rotateAxis(-speed * timeStep, x, y, z));
        }
        return dest;
    }

    /**
     * The same the way Rapier works it out.
     *
     * @param moments principal moments of inertia, the smallest first [kpg m^2]
     */
    static Vector3d faulty(final Vector3dc rate, final Vector3dc moments, final double timeStep, final Vector3d dest) {
        final Vector3d momentum = new Vector3d(rate).mul(moments);
        final double length = momentum.length();
        momentum.fma(-timeStep, new Vector3d(rate).cross(momentum));
        final double longer = momentum.length();
        if (longer > 0.0) {
            momentum.mul(length / longer);
        }
        return dest.set(momentum.x / moments.x(), momentum.y / moments.y(), momentum.z / moments.z());
    }

    /**
     * @param wanted the turning rate there should be after the step
     * @return the turning rate a faulty engine makes that of
     */
    static Vector3d handOver(final Vector3dc rate, final Vector3dc wanted, final Vector3dc moments, final double timeStep, final Vector3d dest) {
        dest.set(rate);
        final Vector3d made = new Vector3d();
        for (int i = 0; i < 4; i++) {
            faulty(dest, moments, timeStep, made);
            dest.add(wanted.x() - made.x, wanted.y() - made.y, wanted.z() - made.z);
        }
        return dest;
    }

    /**
     * @return the principal moments of an inertia tensor, the smallest first
     */
    static Vector3d principalMoments(final Matrix3dc tensor, final Vector3d dest) {
        final double xy = tensor.m10();
        final double xz = tensor.m20();
        final double yz = tensor.m21();
        final double mean = (tensor.m00() + tensor.m11() + tensor.m22()) / 3.0;
        final double x = tensor.m00() - mean;
        final double y = tensor.m11() - mean;
        final double z = tensor.m22() - mean;
        final double spread = Math.sqrt((x * x + y * y + z * z + 2.0 * (xy * xy + xz * xz + yz * yz)) / 6.0);
        if (!(spread > 1.0e-12 * Math.abs(mean))) {
            return dest.set(mean);
        }
        final double determinant = x * (y * z - yz * yz) - xy * (xy * z - yz * xz) + xz * (xy * yz - y * xz);
        final double angle = Math.acos(Math.max(-1.0, Math.min(1.0, determinant / (2.0 * spread * spread * spread)))) / 3.0;
        final double most = mean + 2.0 * spread * Math.cos(angle);
        final double least = mean + 2.0 * spread * Math.cos(angle + 2.0 * Math.PI / 3.0);
        return dest.set(least, 3.0 * mean - most - least, most);
    }
}
