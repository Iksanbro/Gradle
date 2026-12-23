package io.github.iksanbro.aeroswashplate.gametest;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A stand for crafts: free to turn every way, but not to move. After every physics step the craft is moved back, together
 * with its rotors, so that its center of mass stays at a point. Seen from the craft nothing holds it, it falls freely:
 * no joint pushes on it, its rotors do not weigh on it, and there is no wind.
 */
final class FreeFall {
    private static final Map<ServerSubLevel, Held> HELD = new ConcurrentHashMap<>();

    static {
        SableEventPlatform.INSTANCE.onPhysicsTick((system, timeStep) -> {
            HELD.keySet().removeIf(ServerSubLevel::isRemoved);
            HELD.forEach((craft, held) -> {
                if (craft.getLevel() != system.getLevel()) {
                    return;
                }
                held.stay(craft, false);
                final RigidBodyHandle handle = RigidBodyHandle.of(craft);
                if (handle != null && held.torque.lengthSquared() > 0.0) {
                    handle.applyAngularImpulse(new Vector3d(held.torque).mul(timeStep));
                }
            });
        });
        SableEventPlatform.INSTANCE.onPostPhysicsTick((system, timeStep) -> HELD.forEach((craft, held) -> {
            if (craft.getLevel() == system.getLevel() && !craft.isRemoved()) {
                held.stay(craft, true);
            }
        }));
    }

    private FreeFall() {
    }

    static final class Held {
        private final Vector3d point;
        private final List<ServerSubLevel> rotors = new ArrayList<>();
        /**
         * A torque on the craft in every step, in its own frame [Nm]
         */
        final Vector3d torque = new Vector3d();
        /**
         * Keeps the craft from turning about its own mast, as a perfect tail rotor does (a joint would hold it about the
         * vertical, which is another axis as soon as the craft leans)
         */
        boolean tail;
        private Quaterniond last;

        private Held(final Vector3d point) {
            this.point = point;
        }

        /**
         * @param place after the step: also back to where it was
         */
        private void stay(final ServerSubLevel craft, final boolean place) {
            final RigidBodyHandle handle = RigidBodyHandle.of(craft);
            if (handle == null) {
                return;
            }
            final Vector3d back = handle.getLinearVelocity(new Vector3d()).negate();
            final Vector3d move = new Vector3d(this.point).sub(craft.logicalPose().position());
            final Vector3d turn = new Vector3d();
            final Quaterniond orientation = new Quaterniond(craft.logicalPose().orientation());
            if (this.tail) {
                final Vector3d mast = craft.logicalPose().transformNormal(new Vector3d(0.0, 1.0, 0.0));
                turn.set(mast).mul(-handle.getAngularVelocity(new Vector3d()).dot(mast));
                if (place) {
                    // back by what it turned about the mast in this step
                    if (this.last != null) {
                        final Quaterniond step = new Quaterniond(this.last).conjugate().mul(orientation);
                        orientation.mul(new Quaterniond(0.0, step.y, 0.0, step.w).normalize().conjugate());
                    }
                    this.last = new Quaterniond(orientation);
                }
            }
            handle.addLinearAndAngularVelocity(back, turn);
            if (place) {
                handle.teleport(new Vector3d(this.point), orientation);
            }
            for (final ServerSubLevel rotor : this.rotors) {
                final RigidBodyHandle part = rotor.isRemoved() ? null : RigidBodyHandle.of(rotor);
                if (part != null) {
                    part.addLinearAndAngularVelocity(back, new Vector3d());
                    if (place) {
                        part.teleport(new Vector3d(rotor.logicalPose().position()).add(move), new Quaterniond(rotor.logicalPose().orientation()));
                    }
                }
            }
        }

        /**
         * Sets the craft turning, its rotors with it.
         *
         * @param rate change of the rate, in the frame of the craft [rad/s]
         */
        void kick(final ServerSubLevel craft, final Vector3d rate) {
            final Vector3d world = craft.logicalPose().transformNormal(new Vector3d(rate));
            RigidBodyHandle.of(craft).addLinearAndAngularVelocity(new Vector3d(), world);
            for (final ServerSubLevel rotor : this.rotors) {
                final Vector3d arm = new Vector3d(rotor.logicalPose().position()).sub(craft.logicalPose().position());
                RigidBodyHandle.of(rotor).addLinearAndAngularVelocity(new Vector3d(world).cross(arm), world);
            }
        }
    }

    static Held hold(final ServerSubLevel craft, final List<RotorMountBlockEntity> mounts) {
        final List<ServerSubLevel> rotors = new ArrayList<>();
        for (final RotorMountBlockEntity mount : mounts) {
            rotors.add((ServerSubLevel) SubLevelContainer.getContainer(craft.getLevel()).getSubLevel(mount.getSubLevelID()));
        }
        return holdWith(craft, rotors);
    }

    /**
     * @param parts what turns on the craft and moves along with it
     */
    static Held holdWith(final ServerSubLevel craft, final List<ServerSubLevel> parts) {
        final Held held = new Held(new Vector3d(craft.logicalPose().position()));
        held.rotors.addAll(parts);
        HELD.put(craft, held);
        return held;
    }

    static void release(final ServerSubLevel craft) {
        HELD.remove(craft);
    }
}
