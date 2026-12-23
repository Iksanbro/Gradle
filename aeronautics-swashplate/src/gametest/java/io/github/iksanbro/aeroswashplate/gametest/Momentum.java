package io.github.iksanbro.aeroswashplate.gametest;

import dev.ryanhcode.sable.api.physics.force.QueuedForceGroup;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Vector3d;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps books on the angular momentum of a craft in the air, together with the hubs of the rotors it carries. Only the forces
 * queued on them may change it, those of the air in the first place, and the drag of the physics engine. What is left over
 * came from nowhere.
 */
final class Momentum {
    private static final Map<ServerSubLevel, Momentum> BOOKS = new ConcurrentHashMap<>();
    /**
     * How long the air lets a craft with two rotors turn on, about [s]
     */
    private static final double LASTS = 6.0;

    static {
        // (after the hooks of the mod: the forces of the rotors are queued by then)
        SableEventPlatform.INSTANCE.onPhysicsTick((system, timeStep) -> {
            BOOKS.keySet().removeIf(ServerSubLevel::isRemoved);
            BOOKS.forEach((craft, book) -> {
                if (craft.getLevel() == system.getLevel()) {
                    book.before();
                }
            });
        });
        SableEventPlatform.INSTANCE.onPostPhysicsTick((system, timeStep) -> BOOKS.forEach((craft, book) -> {
            if (craft.getLevel() == system.getLevel() && !craft.isRemoved()) {
                book.after(timeStep);
            }
        }));
    }

    private final ServerSubLevel craft;
    /**
     * The craft and the hubs of its rotors: bearings hold them together
     */
    private final List<ServerSubLevel> parts;
    private final Vector3d queued = new Vector3d();
    private @Nullable Vector3d last;
    /**
     * How fast the craft turns because of torques that came from nowhere, in its own frame [rad/s]
     */
    final Vector3d ghost = new Vector3d();

    private Momentum(final List<ServerSubLevel> parts) {
        this.craft = parts.get(0);
        this.parts = List.copyOf(parts);
    }

    /**
     * @param parts the craft first
     */
    static Momentum watch(final List<ServerSubLevel> parts) {
        final Momentum book = new Momentum(parts);
        BOOKS.put(parts.get(0), book);
        return book;
    }

    static void forget(final ServerSubLevel craft) {
        BOOKS.remove(craft);
    }

    /**
     * Starts anew, after the ground or another craft has touched this one.
     */
    void clear() {
        this.ghost.zero();
        this.last = null;
    }

    private Vector3d center() {
        final Vector3d center = new Vector3d();
        double mass = 0.0;
        for (final ServerSubLevel part : this.parts) {
            center.fma(part.getMassTracker().getMass(), part.logicalPose().position());
            mass += part.getMassTracker().getMass();
        }
        return center.div(mass);
    }

    private void before() {
        this.queued.zero();
        final Vector3d center = this.center();
        for (final ServerSubLevel part : this.parts) {
            if (part.getQueuedForceGroups() == null) {
                continue;
            }
            final Vector3d force = new Vector3d();
            final Vector3d torque = new Vector3d();
            for (final QueuedForceGroup group : part.getQueuedForceGroups().values()) {
                force.add(group.getForceTotal().getLocalForce());
                torque.add(group.getForceTotal().getLocalTorque());
            }
            part.logicalPose().transformNormal(force);
            part.logicalPose().transformNormal(torque);
            this.queued.add(torque).add(new Vector3d(part.logicalPose().position()).sub(center).cross(force));
        }
    }

    private void after(final double timeStep) {
        final Vector3d center = this.center();
        final Vector3d now = new Vector3d();
        for (final ServerSubLevel part : this.parts) {
            final RigidBodyHandle handle = part.isRemoved() ? null : RigidBodyHandle.of(part);
            if (handle == null) {
                this.last = null;
                return;
            }
            final Vector3d spin = part.logicalPose().transformNormalInverse(handle.getAngularVelocity(new Vector3d()));
            now.add(part.logicalPose().transformNormal(part.getMassTracker().getInertiaTensor().transform(spin)));
            now.add(new Vector3d(part.logicalPose().position()).sub(center)
                    .cross(handle.getLinearVelocity(new Vector3d()).mul(part.getMassTracker().getMass())));
        }
        if (this.last != null) {
            final double drag = 1.0 + timeStep * DimensionPhysicsData.getUniversalDrag((ServerLevel) this.craft.getLevel());
            final Vector3d nowhere = new Vector3d(now).sub(new Vector3d(this.last).add(this.queued).div(drag));
            this.craft.logicalPose().transformNormalInverse(nowhere);
            this.ghost.mul(Math.exp(-timeStep / LASTS)).add(this.craft.getMassTracker().getInertiaTensor().invert(new Matrix3d()).transform(nowhere));
        }
        this.last = now;
    }

    /**
     * @return turning about the mast that came from nowhere [deg/s]
     */
    double yaw() {
        return Math.toDegrees(this.ghost.y);
    }

    /**
     * @return leaning that came from nowhere [deg/s]
     */
    double lean() {
        return Math.toDegrees(Math.hypot(this.ghost.x, this.ghost.z));
    }
}
