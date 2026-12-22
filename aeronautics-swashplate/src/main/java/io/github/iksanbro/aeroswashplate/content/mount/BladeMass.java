package io.github.iksanbro.aeroswashplate.content.mount;

import dev.ryanhcode.sable.api.block.BlockSubLevelLiftProvider;
import dev.ryanhcode.sable.api.physics.mass.MassTracker;
import dev.ryanhcode.sable.api.sublevel.KinematicContraption;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.physics.floating_block.FloatingClusterContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * The mass of the blades of a rotor mount, given to the craft the mount is on.
 * <p>
 * The blades are bodies of their own, but the hub carries them along in every physics step (see
 * {@link RotorMountHubBlockEntity}): their own motion is set, not simulated, so their mass would not count. Sable adds the
 * mass of the contraptions on a sub-level to it (that is how a Create contraption on a craft weighs on it); the blades
 * are given to the craft the same way, as a disk spinning about the rotor axis. Their spin is not part of it: the push
 * the craft gets when the rotor speeds up or slows down is added by the rotor (see
 * {@code SwivelPropellerBearingBlockEntity#applyRotorInertia}), and the disk of the blades as a gyroscope keeps its own
 * plane in the air (see {@link io.github.iksanbro.aeroswashplate.content.rotor.RotorDisk}), held to the mast through its
 * hinges, which pass no gyroscopic moment on to the craft.
 * <p>
 * Nothing of it is drawn, collides or lifts: it is only mass.
 */
final class BladeMass implements KinematicContraption {
    private final Tracker tracker = new Tracker();
    private final FloatingClusterContainer floating = new FloatingClusterContainer();
    private final BooleanSupplier valid;

    BladeMass(final BooleanSupplier valid) {
        this.valid = valid;
    }

    /**
     * @param mass         the mass of all blades [kpg]
     * @param centerOfMass their center of mass, in the frame of the craft
     * @param inertia      their inertia tensor about that center, in the frame of the craft
     * @return whether anything changed
     */
    boolean set(final double mass, final Vector3dc centerOfMass, final Matrix3dc inertia) {
        final Tracker t = this.tracker;
        if (t.mass == mass && t.center.equals(centerOfMass) && t.inertia.equals(inertia)) {
            return false;
        }
        t.mass = mass;
        t.inverseMass = mass > 0.0 ? 1.0 / mass : 0.0;
        t.center.set(centerOfMass);
        t.inertia.set(inertia);
        t.inertia.invert(t.inverseInertia);
        return true;
    }

    double mass() {
        return this.tracker.mass;
    }

    @Override
    public void sable$getLocalBounds(final BoundingBox3i bounds) {
        final Vector3dc c = this.tracker.center;
        final int x = (int) Math.floor(c.x());
        final int y = (int) Math.floor(c.y());
        final int z = (int) Math.floor(c.z());
        bounds.minX = x;
        bounds.minY = y;
        bounds.minZ = z;
        bounds.maxX = x;
        bounds.maxY = y;
        bounds.maxZ = z;
    }

    @Override
    public BlockGetter sable$blockGetter() {
        return EmptyBlockGetter.INSTANCE;
    }

    @Override
    public MassTracker sable$getMassTracker() {
        return this.tracker;
    }

    /**
     * The blades' mass sits at their center of mass, in the frame of the craft.
     */
    @Override
    public Vector3dc sable$getPosition(final double partialTick) {
        return this.tracker.center;
    }

    @Override
    public Quaterniond sable$getOrientation(final double partialTick) {
        return new Quaterniond();
    }

    @Override
    public Map<BlockPos, BlockSubLevelLiftProvider.LiftProviderContext> sable$liftProviders() {
        return Map.of();
    }

    @Override
    public FloatingClusterContainer sable$getFloatingClusterContainer() {
        return this.floating;
    }

    @Override
    public boolean sable$shouldCollide() {
        return false;
    }

    @Override
    public boolean sable$isValid() {
        return this.tracker.mass > 0.0 && this.valid.getAsBoolean();
    }

    private static final class Tracker extends MassTracker {
        private double mass;
        private double inverseMass;
        private final Vector3d center = new Vector3d();
        private final Matrix3d inertia = new Matrix3d().zero();
        private final Matrix3d inverseInertia = new Matrix3d().zero();

        @Override
        public double getMass() {
            return this.mass;
        }

        @Override
        public double getInverseMass() {
            return this.inverseMass;
        }

        @Override
        public Vector3dc getCenterOfMass() {
            return this.center;
        }

        @Override
        public Matrix3dc getInertiaTensor() {
            return this.inertia;
        }

        @Override
        public Matrix3dc getInverseInertiaTensor() {
            return this.inverseInertia;
        }
    }
}
