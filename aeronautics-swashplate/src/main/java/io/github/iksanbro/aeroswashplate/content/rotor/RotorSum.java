package io.github.iksanbro.aeroswashplate.content.rotor;

import dev.ryanhcode.sable.companion.math.Pose3dc;
import io.github.iksanbro.aeroswashplate.AeroConfig;
import org.joml.Vector2d;
import org.joml.Vector2dc;
import org.joml.Vector3d;

/**
 * What the rotors that carry a craft do to it when it leans, added up: what {@link AngleHold} has to know of them.
 */
public final class RotorSum {
    /**
     * The thrust flutters with every gust: the gains need not [s]
     */
    private static final double SMOOTH = 0.15;

    private double moment;
    private double leaning;
    private double lifted;
    private double diskTime;
    private double cyclicTime;
    private double weights;
    private double lift;
    private final Vector3d damping = new Vector3d();
    private double blades;
    private final Vector3d tilt = new Vector3d();
    private final Vector3d followed = new Vector3d();

    private boolean known;
    private final Vector2d diskTilt = new Vector2d();
    private final Vector2d diskPitch = new Vector2d();

    /**
     * What the rotors were like before says nothing about them any more.
     */
    public void forget() {
        this.known = false;
    }

    public void begin() {
        this.moment = 0.0;
        this.leaning = 0.0;
        this.lifted = 0.0;
        this.diskTime = 0.0;
        this.cyclicTime = 0.0;
        this.weights = 0.0;
        this.lift = 0.0;
        this.damping.zero();
        this.blades = 0.0;
        this.tilt.zero();
        this.followed.zero();
    }

    /**
     * @param craft  the craft the rotor sits on
     * @param facing how much its axis points to the top of the craft, 1 or -1
     * @param leans  whether its ring may lean its disk now
     */
    public void add(final RotorBlockEntity.ControlSample sample, final Pose3dc craft, final double facing, final boolean leans) {
        final double arm = sample.from.dot(sample.axis);
        // a rotor beside the center of mass goes up and down when the craft turns
        final Vector3d beside = craft.transformNormalInverse(sample.from.cross(sample.axis, new Vector3d()));
        this.damping.add(sample.climbDamping * beside.x * beside.x + sample.turnDamping,
                sample.climbDamping * beside.x * beside.z,
                sample.climbDamping * beside.z * beside.z + sample.turnDamping);
        this.blades += sample.turnDamping;
        // the thrust leans with the disk, and the blades pull the hub after it
        final double turns = sample.thrust * arm + sample.hubStiffness;
        // the disks of a coaxial pair lean alike; one that does little counts little
        final double weight = Math.abs(turns) + 1.0e-3 * sample.bladeMoment + 1.0e-6;
        this.moment += turns;
        if (leans) {
            this.leaning += weight;
            this.lifted += sample.bladeMoment * (1.0 - AeroConfig.flapping());
        }
        this.diskTime += weight * sample.diskTime;
        this.cyclicTime += weight * sample.cyclicTime;
        this.tilt.fma(weight, sample.diskTilt);
        this.followed.fma(weight, sample.diskPitch);
        this.weights += weight;
        this.lift += sample.thrust * facing;
    }

    /**
     * @param craft where to put it. Its inertia is not a matter of its rotors.
     * @param pose  where the craft is
     * @return false if no rotor works
     */
    public boolean end(final AngleHold.Craft craft, final Pose3dc pose, final double timeStep) {
        if (!(this.weights > 0.0)) {
            this.known = false;
            return false;
        }
        final double keep = this.known ? Math.exp(-timeStep / SMOOTH) : 0.0;
        craft.diskMoment = craft.diskMoment * keep + this.moment * (1.0 - keep);
        craft.liftMoment = craft.liftMoment * keep + this.lifted * (1.0 - keep);
        craft.dampingX = craft.dampingX * keep + this.damping.x * (1.0 - keep);
        craft.dampingXY = craft.dampingXY * keep + this.damping.y * (1.0 - keep);
        craft.dampingY = craft.dampingY * keep + this.damping.z * (1.0 - keep);
        craft.diskTime = this.diskTime / this.weights;
        craft.fitTime = this.cyclicTime / this.weights;
        craft.flapping = AeroConfig.flapping() * this.leaning / this.weights;
        this.known = true;
        pose.transformNormalInverse(this.tilt.div(this.weights));
        pose.transformNormalInverse(this.followed.div(this.weights));
        this.diskTilt.set(this.tilt.x, this.tilt.z);
        this.diskPitch.set(this.followed.x, this.followed.z);
        return true;
    }

    /**
     * @return how far their disks are turned from the mast, about the x and z axes of the craft [rad]
     */
    public Vector2dc diskTilt() {
        return this.diskTilt;
    }

    /**
     * @return the cyclic pitch their disks follow, as the turn it makes [rad]
     */
    public Vector2dc diskPitch() {
        return this.diskPitch;
    }

    /**
     * @return the part of what slows a turn of the craft that comes from blades which move up and down with it while their rotor does not
     * [Nm s/rad]
     */
    public double bladeDamping() {
        return this.blades;
    }

    /**
     * @return what they push the craft up with, along their masts [pN]
     */
    public double lift() {
        return this.lift;
    }
}
