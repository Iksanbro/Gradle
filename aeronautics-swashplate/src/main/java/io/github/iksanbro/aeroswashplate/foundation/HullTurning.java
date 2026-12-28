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
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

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
 * For crafts that carry rotors of this mod, and for crafts and their parts that an analog bearing turns against each other, the
 * turning rate is changed before each physics step in such a way that the engine arrives at what the equations say. This adds nothing to the craft, it takes a torque off it that does not exist. The
 * engine is watched meanwhile ({@link EngineWatch}): once it does its sums right, it is left alone.
 */
public final class HullTurning {
    /**
     * A craft that turns slower than this is left alone, it may as well go to sleep [rad/s]
     */
    private static final double SLOW = 1.0e-2;

    private static final EngineWatch ENGINE = new EngineWatch();

    /**
     * The craft that shows best in this step what the engine does
     */
    private static @Nullable Seen seen;

    /**
     * One step of a craft that no bearing turns, in the frame of the craft before the step
     *
     * @param frame    how the craft was turned before the step
     * @param ifFaulty the turning rate a faulty engine leaves it with [rad/s]
     * @param ifRight  the one a right engine does
     * @param upright  how much a turning rate turns the craft about the vertical: its angular momentum about it, for that of one rad/s about it
     */
    private record Seen(ServerSubLevel craft, Quaterniond frame, Vector3d ifFaulty, Vector3d ifRight, Vector3d upright) {
        /**
         * @return how well the two can be told apart [rad/s]
         */
        double clear() {
            return Math.abs(new Vector3d(this.ifRight).sub(this.ifFaulty).dot(this.upright));
        }
    }

    /**
     * Bodies that a bearing turns against each other in this step
     */
    private static final Map<ServerSubLevel, Step> JOINED = new IdentityHashMap<>();

    /**
     * One step of a body on a bearing, in the frame of the body before the step
     *
     * @param frame how the body was turned before the step
     * @param rate  its turning rate before the step, with the forces known by then [rad/s]
     * @param free  what the step makes of that rate if no joint and no contact turns the body [rad/s]
     */
    private record Step(Quaterniond frame, Vector3d rate, Vector3d free) {
    }

    private HullTurning() {
    }

    /**
     * While the bodies queue their forces for a physics step: a bearing turns this one against another. Both turn about more
     * than one of their axes as soon as one of them is not balanced on the bearing.
     */
    public static void join(final ServerSubLevel body) {
        JOINED.put(body, null);
    }

    /**
     * Before a physics step, once all forces are known.
     *
     * @param crafts crafts with rotors
     */
    public static void prepare(final ServerLevel level, final Set<ServerSubLevel> crafts, final double timeStep) {
        JOINED.keySet().removeIf(body -> body.isRemoved() || body.getLevel() != level);
        for (final ServerSubLevel craft : crafts) {
            if (!JOINED.containsKey(craft)) {
                prepare(craft, timeStep);
            }
        }
        JOINED.replaceAll((body, step) -> prepare(body, timeStep));
    }

    /**
     * @return the step the body is about to make, {@code null} if there is nothing to put right
     */
    private static @Nullable Step prepare(final ServerSubLevel craft, final double timeStep) {
        final RigidBodyHandle handle = RigidBodyHandle.of(craft);
        final Matrix3dc inertia = craft.getMassTracker().getInertiaTensor();
        if (handle == null || inertia == null) {
            return null;
        }
        // The engine gets the queued forces first and works with the rate they leave
        final Vector3d rate = craft.logicalPose().transformNormalInverse(handle.getAngularVelocity(new Vector3d()));
        final Vector3d queued = queuedTorque(craft);
        if (queued.lengthSquared() > 0.0) {
            rate.add(inertia.invert(new Matrix3d()).transform(queued));
        }
        final Vector3d moments = principalMoments(inertia, new Vector3d());
        if (!rate.isFinite() || rate.lengthSquared() < SLOW * SLOW || !(moments.x > 0.0)) {
            return null;
        }

        final Vector3d handed = new Vector3d(rate);
        if (ENGINE.isFaulty()) {
            handOver(rate, right(rate, inertia, timeStep, new Vector3d()), moments, timeStep, handed);
            if (!handed.isFinite()) {
                return null;
            }
            handle.addLinearAndAngularVelocity(new Vector3d(), craft.logicalPose().transformNormal(new Vector3d(handed).sub(rate)));
        }

        final Vector3d ifFaulty = faulty(handed, moments, timeStep, new Vector3d());
        final Vector3d ifRight = right(handed, inertia, timeStep, new Vector3d());
        if (JOINED.containsKey(craft)) {
            // (a bearing turns it as well: what becomes of it does not tell what the engine does)
            return new Step(new Quaterniond(craft.logicalPose().orientation()), rate, ENGINE.isFaulty() ? ifFaulty : ifRight);
        }
        final Vector3d up = craft.logicalPose().transformNormalInverse(new Vector3d(0.0, 1.0, 0.0));
        final Vector3d upright = inertia.transform(up, new Vector3d());
        final Seen step = new Seen(craft, new Quaterniond(craft.logicalPose().orientation()), ifFaulty, ifRight, upright.div(up.dot(upright)));
        if (seen == null || step.clear() > seen.clear()) {
            seen = step;
        }
        return null;
    }

    /**
     * After the physics step, before anything else touches the crafts.
     */
    public static void watch(final ServerLevel level, final double timeStep) {
        // At the end of the step the engine slows every body down a little
        final double drag = 1.0 + timeStep * DimensionPhysicsData.getUniversalDrag(level);
        JOINED.forEach((body, step) -> {
            if (step != null && !body.isRemoved()) {
                keepMomentum(body, step, drag);
            }
        });
        JOINED.clear();
        final Seen step = seen;
        seen = null;
        final RigidBodyHandle handle = step == null || step.craft.isRemoved() || step.craft.getLevel() != level ? null : RigidBodyHandle.of(step.craft);
        if (handle == null) {
            return;
        }
        final Vector3d rate = step.frame.transformInverse(handle.getAngularVelocity(new Vector3d())).mul(drag);
        final boolean before = ENGINE.isFaulty();
        ENGINE.judge(rate, step.ifFaulty, step.ifRight, step.upright, timeStep);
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
     * The engine works out what a joint does to a body with the body as it stood before the step, and then turns the body: with
     * other moments of inertia in the directions of the world its angular momentum is another one. What a joint gives to one of
     * its two bodies it takes from the other, so the two would turn on together after the bearing has stopped.
     */
    private static void keepMomentum(final ServerSubLevel body, final Step step, final double drag) {
        final RigidBodyHandle handle = RigidBodyHandle.of(body);
        final Matrix3dc inertia = body.getMassTracker().getInertiaTensor();
        if (handle == null || inertia == null) {
            return;
        }
        final Vector3d rate = handle.getAngularVelocity(new Vector3d());
        final Vector3d kept = kept(step.rate, step.free, step.frame.transformInverse(rate, new Vector3d()).mul(drag), step.frame,
                body.logicalPose().orientation(), inertia).div(drag);
        body.logicalPose().transformNormal(kept);
        if (kept.isFinite()) {
            handle.addLinearAndAngularVelocity(new Vector3d(), kept.sub(rate));
        }
    }

    /**
     * @param rate    turning rate before the step, in the frame of the body then
     * @param free    what the step would make of it without joints and contacts, in the same frame
     * @param made    what the step made of it, in the same frame
     * @param before  how the body was turned before the step
     * @param after   how it is turned after it
     * @param inertia inertia tensor in the frame of the body
     * @return the turning rate that belongs to the angular momentum after the step, in the frame of the body after it
     */
    static Vector3d kept(final Vector3dc rate, final Vector3dc free, final Vector3dc made, final Quaterniondc before, final Quaterniondc after,
                         final Matrix3dc inertia) {
        final Vector3d momentum = inertia.transform(new Vector3d(made).sub(free).add(rate));
        after.transformInverse(before.transform(momentum));
        return inertia.invert(new Matrix3d()).transform(momentum);
    }

    /**
     * Tells from what becomes of the crafts whether the engine has the fault: it may be mended in a later version of Sable, and
     * to put right what is right would turn the crafts the other way.
     * <p>
     * Only what turns a craft about the vertical tells that. The hubs of its rotors hang on it, too, and when it just turns to another heading they
     * pull at it the same way in every step, as a right engine would let its own blocks do. But whatever flies round an axis does not pull at the
     * others about that axis.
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
         * A difference too small to tell from what else happens to a craft in a step [rad/s]
         */
        private static final double SMALL = 1.0e-4;
        /**
         * The faster a craft turns the more of that there is: a difference that is a smaller share than this of how far the axis turns that it turns
         * about does not count, either
         */
        private static final double SHARE = 0.1;

        private int votes = SURE;

        boolean isFaulty() {
            return this.votes > 0;
        }

        /**
         * @param rate     turning rate the craft has after a step
         * @param ifFaulty what a faulty engine makes of the rate it was given
         * @param ifRight  what a right one makes of it
         * @param upright  how much each of them turns it about the vertical
         */
        void judge(final Vector3dc rate, final Vector3dc ifFaulty, final Vector3dc ifRight, final Vector3dc upright, final double timeStep) {
            final Vector3d apart = new Vector3d(ifRight).sub(ifFaulty);
            final double difference = apart.dot(upright);
            if (!(Math.abs(difference) > Math.max(SMALL, SHARE * rate.lengthSquared() * timeStep))) {
                return;
            }
            // Where the craft came to on the way from one to the other: 0 is a faulty engine, 1 a right one. What turned it
            // across this way says nothing: it always carries the hubs of its rotors with it.
            final Vector3d beside = new Vector3d(rate).sub(ifFaulty);
            final double way = beside.dot(upright) / difference;
            if (beside.fma(-way, apart).length() > apart.length()) {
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
