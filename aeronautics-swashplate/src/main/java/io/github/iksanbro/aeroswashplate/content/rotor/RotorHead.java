package io.github.iksanbro.aeroswashplate.content.rotor;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.AeroConfig;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.ComputerLink;
import io.github.iksanbro.aeroswashplate.content.swashplate.FlightComputers;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingStack;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A rotor head as a flight computer of another mod sees it ({@link ComputerLink}): one thruster that can lean its force, made of
 * the rings on a shaft and the one or two rotors they give their pitch to. The computer asks for a force, this finds how
 * the rings have to stand for it, and gives them that in every physics step before the blades are measured. Nothing else pushes the
 * craft: what the computer gets is what the air does with the blades.
 * <ul>
 *     <li><b>Thrust:</b> the height of the thrust ring, from the thrust the rotors make per pitch now.</li>
 *     <li><b>Lean:</b> the tilt ring. The disk of a rotor follows it a little late, so the ring leads by that much.</li>
 *     <li><b>Turning about the mast:</b> a thruster that only pushes cannot do that, and the computer does not know that the air also drags
 *     the rotors round. What it still wants there after all its thrusters gave theirs, and what the drag of rotors that do not cancel
 *     each other takes, the repeater ring of a coaxial pair gives by its pitch difference. Without one, several heads on a craft do it
 *     together ({@link TorqueMix}), like those of a quadcopter. And with one big rotor the head across at the end of the tail pushes
 *     against its drag.</li>
 *     <li><b>Going somewhere:</b> a craft its rotors carry has to lean for that. As long as the computer steers it to a side the
 *     {@link CoursePilot} says how the heads that lift it have to stand, instead of the force the computer has for each of them.</li>
 * </ul>
 * A player's signal on a ring goes before the computer: that ring stays the player's, and the computer is told what it can still do.
 */
final class RotorHead {
    /**
     * Time in which the disks should be where the computer wants them, if they would need longer by themselves [s]
     */
    private static final double DISK_TIME = 0.1;
    /**
     * The blades turn the craft after their disk as if their thrust acted higher up the mast. No higher than this [blocks]: with
     * hardly any thrust that would be anywhere. That height goes by the thrust of about this long [s]: the computer reckons with it for the
     * thrust it asks for next, and the two would chase each other.
     */
    private static final double HIGHEST = 8.0;
    private static final double HEIGHT_TIME = 0.5;
    /**
     * With less pitch than this the pitch difference turns the craft less instead of growing without end [rad]. A light craft on big rotors
     * hovers with not much more.
     */
    private static final double LEAST_PITCH = Math.toRadians(0.25);
    /**
     * A head that pushes the craft round is at least so far from the center of mass [m]
     */
    private static final double LEAST_LEVER = 2.0;
    /**
     * Heads that lean round the craft use this much of how far they can lean for what the computer does not know of
     */
    private static final double ROUND_SHARE = 0.5;
    /**
     * How far the rings go for a computer, whatever pitch is set on them for a full signal: that is for the signals. The blades are lifted by
     * no more than this [rad]. With the pitch difference of a pair and the cyclic pitch on top of it ({@link AngleHold#MAX_PITCH}) the rings
     * are at the end of their way then, and the thrust still grows evenly with the pitch.
     */
    private static final double MOST_PITCH = Math.toRadians(35.0);
    private static final double MOST_DIFFERENCE = Math.toRadians(20.0);
    /**
     * The heads that push along the same line are said to push with no more than this many times the weight of the craft, those that carry it and
     * those across: big rotors on a light craft could do a lot more. A computer leaves away what is less than a few percent of the most for a
     * head that pushes both ways. With hardly any gravity it is this many times that of so much [m/s^2].
     */
    private static final double MOST_PUSH = 4.0;
    private static final double MOST_PUSH_ACROSS = 1.0;
    private static final double LEAST_GRAVITY = 2.0;
    /**
     * How slowly the head learns what else turns the craft [s], and how much of its lean it may use against that
     */
    private static final double TRIM_TIME = 1.0;
    private static final double TRIM_SHARE = 0.5;
    /**
     * With hardly any thrust and slow blades the disks hardly hold the craft: no torque is asked of them if it is less than this for
     * their power [m]
     */
    private static final double LEAST_HOLD = 0.02;
    /**
     * The rotors hold a craft against every turn, and the computer does not reckon with that. As long as it wants the craft to turn on, this
     * many times what it wants goes against that, up to all of it. When it wants to stop the craft that helps, and stays.
     */
    private static final double URGE = 4.0;
    /**
     * This much of what the rotors can do to stop a craft that turns is counted on, and at least so much [rad/s^2]
     */
    private static final double STOPS = 0.7;
    private static final double LEAST_STOP = 0.02;
    /**
     * A craft turns to its heading no faster than this [rad/s], nor than this for how fast its rotors turn: they lift unevenly then
     */
    private static final double FASTEST_TURN = 2.0;
    private static final double FASTEST_FOR_SPIN = 0.2;
    /**
     * More than any rotors can turn a craft with [Nm]
     */
    private static final double LOTS = 1.0e12;
    /**
     * How much further it is to a heading that may be further than anybody knows
     */
    private static final double FAR = 1.0e6;

    /**
     * A rotor of the head
     *
     * @param sense  how the pitch of its blades along the mast of the head goes with the height of its ring: 1 or -1
     * @param facing 1 if the mast points where its bearing faces, else -1
     */
    private record Rotor(RotorBlockEntity bearing, RingStack rings, RotorBlockEntity.ControlSample sample, int sense, int facing) {
        /**
         * @return pitch of its blades, positive pushes along the mast [rad]
         */
        double pitch() {
            return this.facing * this.sample.pitch;
        }

        double thrust() {
            return this.facing * this.sample.thrust;
        }

        double climbing() {
            return this.facing * this.sample.climbing;
        }

        /**
         * @return 1 if it turns right-handed about the mast, else -1
         */
        int spin() {
            return this.facing * this.sample.sense;
        }
    }

    private final RingBlockEntity ring;
    private final ServerSubLevel craft;
    private final List<Rotor> rotors = new ArrayList<>(2);
    private final List<RotorBlockEntity> bearings = new ArrayList<>(2);

    // all in the frame of the craft
    private final Vector3d mast = new Vector3d();
    private int sense = 1;
    // thrust of the rotors of this head with 10 degrees of pitch, as fast as the craft flies and standing still, and what the others along the same axis
    // do to the stream
    private double power;
    private double still;
    // and what their sails push it with besides, because the craft carries them through the air
    private double rests;
    private double allPower;
    private double otherPitch;
    // how much further both blades of a pair would have to be pitched for what it pushes more than two equal rotors: the stronger one has more pitch [rad]
    private double uneven;
    private double climbing;
    private double turning;
    private double thrust;
    private double arm;
    private double stiffness;
    private double lag;

    /**
     * What the rings are to do in this step: whether the computer has the head, the thrust it gets along the mast, and the least and the
     * most it can get [pN]
     */
    private boolean follows;
    private double wanted;
    private double lowest;
    private double highest;
    /**
     * Whether the head pushes both ways, and whether a signal of the player holds its thrust
     */
    private boolean both;
    private boolean isPlayers;
    /**
     * Torque about the mast that the repeater ring is to make [Nm]
     */
    private double torque;
    /**
     * What the weight of the hubs and the tail rotor do to the craft without the computer knowing, the share of it that this head is to
     * make up for [Nm]
     */
    private final Vector3d unknown = new Vector3d();
    /**
     * What the computer wants to lean the craft with, but did not get out of its thrusters, the share of it that this head gives [Nm]
     */
    private final Vector3d missing = new Vector3d();
    /**
     * How its lift turns the craft otherwise than the computer thinks [Nm]
     */
    private final Vector3d shifted = new Vector3d();
    /**
     * Whether the computer minds how the craft leans: a tilt ring that holds the angle of the craft by itself leaves it to the computer then
     */
    private boolean minds;
    /**
     * The force to a side with which it helps to turn the craft about the mast [pN]
     */
    private final Vector3d around = new Vector3d();
    /**
     * What the pilot has the head do, null as long as the computer does not steer the craft to a side
     */
    private CoursePilot.@Nullable Order order;

    private RotorHead(final RingBlockEntity ring, final ServerSubLevel craft) {
        this.ring = ring;
        this.craft = craft;
    }

    /**
     * All heads of a level that are linked to a computer, once per physics step.
     */
    static List<RotorHead> find(final List<RotorBlockEntity> bearings) {
        if (FlightComputers.get() == null) {
            return List.of();
        }
        List<RotorHead> heads = null;
        for (final RotorBlockEntity bearing : bearings) {
            // (only on crafts, see RotorAerodynamics#holdAngles)
            if (bearing.isRemoved() || !(Sable.HELPER.getContaining(bearing) instanceof final ServerSubLevel craft) || craft.isRemoved()) {
                continue;
            }
            final RingStack rings = bearing.getRings();
            final RingBlockEntity ring = rings != null ? rings.first().linkedRing() : null;
            if (ring == null) {
                continue;
            }
            if (heads == null) {
                heads = new ArrayList<>(2);
            }
            RotorHead head = null;
            for (final RotorHead known : heads) {
                if (known.ring == ring) {
                    head = known;
                }
            }
            if (head == null) {
                head = new RotorHead(ring, craft);
                heads.add(head);
            }
            head.bearings.add(bearing);
        }
        return heads != null ? heads : List.of();
    }

    BlockPos position() {
        return this.ring.getBlockPos();
    }

    ServerSubLevel craft() {
        return this.craft;
    }

    ComputerLink link() {
        return this.ring.computerLink();
    }

    /**
     * @return the computer of this head, null if it flies another craft than the one the head sits on
     */
    @Nullable BlockPos computerOnCraft() {
        final BlockPos computer = this.link().computer(this.position());
        return computer != null && this.isOnItsCraft(computer) ? computer : null;
    }

    boolean follows() {
        return this.follows;
    }

    boolean has(final RotorBlockEntity bearing) {
        return this.bearings.contains(bearing);
    }

    /**
     * @return whether a signal holds the thrust ring
     */
    boolean isPlayers() {
        return this.isPlayers;
    }

    /**
     * @return what the head can push its craft up with [pN], along the y-axis of the craft; what it does if a player holds its thrust
     */
    double lifts() {
        if (Math.abs(this.mast.y) < 0.5) {
            return 0.0;
        }
        final double most = this.isPlayers ? this.thrust * this.mast.y : this.mast.y > 0.0 ? this.highest : -this.lowest;
        return Math.max(0.0, most);
    }

    /**
     * @return what it can carry in the air around it, standing still [pN], no matter how much that is for its craft
     */
    double carries() {
        if (this.isPlayers || Math.abs(this.mast.y) < 0.5 || !(this.power > 0.0)) {
            return this.lifts();
        }
        final double way = this.way();
        final double shared = (this.power * way * MOST_PITCH + this.otherPitch) / this.allPower;
        return Math.max(0.0, way * this.still * BladeElementModel.thrust(way * MOST_PITCH, shared, 0.0, this.turning, AeroConfig.windmill()));
    }

    /**
     * @return mean speed its rotors give their sails [m/s]
     */
    double bladeSpeed() {
        return this.turning;
    }

    /**
     * @return the least it can push it up with, negative if it can push it down
     */
    double least() {
        return this.mast.y > 0.0 ? this.lowest : -this.highest;
    }

    /**
     * @return what it is to push it up with
     */
    double push() {
        return this.wanted * this.mast.y;
    }

    /**
     * It lifts something else than the computer told it to: with the center of mass beside the mast that turns the craft.
     */
    void lift(final double thrust) {
        final double before = this.push();
        this.wanted = Math.max(this.lowest, Math.min(this.highest, thrust * Math.signum(this.mast.y)));
        this.shifted.add(this.from().cross(0.0, this.push() - before, 0.0));
    }

    /**
     * @return whether a tilt ring can lean the craft on its course: not while a signal holds it
     */
    boolean tilts() {
        final SwashplateBlockEntity tilt = this.ring.tiltRing();
        return tilt != null && !tilt.hasSignal();
    }

    /**
     * @param leans whether its tilt ring leans the craft
     */
    void addTo(final RotorSum sum, final Pose3d pose, final boolean leans) {
        for (final Rotor rotor : this.rotors) {
            sum.add(rotor.sample, pose, this.mast.y * rotor.facing, leans);
        }
    }

    /**
     * @param force force to a side, in the frame of the craft [pN]
     * @return the cyclic pitch that leans the thrust of this head for it, as the turn it makes [rad]
     */
    Vector3d leanFor(final Vector3dc force) {
        final double lean = mostLean();
        final Vector3d turn = this.across(force, this.wanted);
        if (turn.length() > lean) {
            turn.normalize(lean);
        }
        return turn.div(AeroConfig.flapping());
    }

    void obey(final CoursePilot.Order order) {
        this.order = order;
    }

    /**
     * What the rotors did in the last step, and what the head can do as they are now.
     *
     * @param all the rotors of the level
     */
    void measure(final List<RotorBlockEntity> all) {
        final Direction towards = this.ring.towardsRotor();
        this.mast.set(towards.getStepX(), towards.getStepY(), towards.getStepZ());
        this.rotors.clear();
        for (final RotorBlockEntity bearing : this.bearings) {
            final Rotor rotor = this.sample(bearing);
            if (rotor != null) {
                this.rotors.add(rotor);
            }
        }
        this.sense = 1;
        for (final Rotor rotor : this.rotors) {
            this.sense = rotor.sense;
            if (rotor.rings.repeater() == null) {
                break;
            }
        }

        this.power = 0.0;
        this.still = 0.0;
        this.rests = 0.0;
        this.allPower = 0.0;
        this.otherPitch = 0.0;
        this.climbing = 0.0;
        this.turning = 0.0;
        this.thrust = 0.0;
        this.stiffness = 0.0;
        double arms = 0.0;
        double weights = 0.0;
        double late = 0.0;
        for (final Rotor rotor : this.rotors) {
            final RotorBlockEntity.ControlSample sample = rotor.sample;
            // (a rotor whose blades go the other way round works against the head)
            if (rotor.sense == this.sense) {
                this.power += sample.power;
                this.still += sample.still;
                this.rests += rotor.facing * sample.rests;
                this.climbing += sample.power * rotor.climbing();
                this.turning += sample.power * sample.turning;
            } else {
                this.otherPitch += sample.power * rotor.pitch();
            }
            this.allPower += sample.power;
            this.thrust += rotor.thrust();
            this.stiffness += sample.hubStiffness;
            // where the thrust acts, along the mast from the center of mass
            final double weight = Math.abs(sample.thrust) + 1.0e-3 * sample.power + 1.0e-6;
            arms += weight * rotor.facing * sample.from.dot(sample.axis);
            late += weight * (sample.diskTime + sample.cyclicTime);
            weights += weight;
        }
        if (this.power > 0.0) {
            this.climbing /= this.power;
            this.turning /= this.power;
        }
        this.arm = weights > 0.0 ? arms / weights : 0.0;
        this.lag = weights > 0.0 ? late / weights : 0.0;
        this.uneven = 0.0;
        if (this.isPair() && this.power > 0.0) {
            final Rotor upper = this.repeating();
            final Rotor lower = this.repeated();
            this.uneven = 0.5 * (upper.pitch() - lower.pitch()) * (upper.sample.power - lower.sample.power) / this.power;
        }
        // the others on this craft along the same axis: the air streams through all of them alike (RotorAerodynamics#sharePitch)
        for (final RotorBlockEntity bearing : all) {
            if (!this.bearings.contains(bearing) && !bearing.isRemoved() && Sable.HELPER.getContaining(bearing) == this.craft) {
                final RotorBlockEntity.ControlSample sample = new RotorBlockEntity.ControlSample();
                final int facing = this.facing(bearing);
                if (facing != 0 && bearing.sampleControl(sample)) {
                    this.allPower += sample.power;
                    this.otherPitch += sample.power * facing * sample.pitch;
                }
            }
        }
    }

    /**
     * @return 1 if a bearing faces along the mast, -1 against it, 0 across
     */
    private int facing(final RotorBlockEntity bearing) {
        final Direction facing = bearing.getBlockState().getValue(SwivelBearingBlock.FACING);
        return (int) Math.round(this.mast.x * facing.getStepX() + this.mast.y * facing.getStepY() + this.mast.z * facing.getStepZ());
    }

    private @Nullable Rotor sample(final RotorBlockEntity bearing) {
        final RingStack rings = bearing.getRings();
        final RotorBlockEntity.ControlSample sample = new RotorBlockEntity.ControlSample();
        final int facing = this.facing(bearing);
        if (rings == null || facing == 0 || !bearing.sampleControl(sample)) {
            return null;
        }
        final int sense;
        if (rings.repeater() != null) {
            // this ring sees to it itself that its rotor gets more pitch when the ring it repeats rises
            sense = rings.first().towardsRotor() == this.ring.towardsRotor() ? 1 : -1;
        } else {
            sense = edge(bearing);
        }
        return new Rotor(bearing, rings, sample, sense, facing);
    }

    /**
     * @return 1 if the blades of a rotor get more pitch when their ring rises, -1 if they are linked on their trailing edge
     */
    private static int edge(final RotorBlockEntity bearing) {
        final RotorMountHubBlockEntity hub = bearing instanceof final RotorMountBlockEntity mount ? mount.getHub() : null;
        int edges = 0;
        if (hub != null) {
            for (final BladeHinge hinge : hub.getHinges()) {
                if (hinge.isDriven()) {
                    edges += hinge.edge();
                }
            }
        }
        return edges < 0 ? -1 : 1;
    }

    /**
     * @return whether the head sits across the craft: its rotor does not carry it, but pushes it to a side, or its tail round
     */
    private boolean isAcross() {
        return Math.abs(this.mast.y) < 0.5;
    }

    /**
     * @return whether the computer has the tilt ring now. A ring that holds the angle of the craft leaves that to a computer only if that
     * minds how the craft leans, or flies it somewhere.
     */
    private boolean givesTilt() {
        return this.tilts() && (this.order != null || this.minds || !this.ring.tiltRing().isHoldingAngle());
    }

    /**
     * @return how far a tilt ring can lean the disks [rad]
     */
    private static double mostLean() {
        return AeroConfig.flapping() * AngleHold.MAX_PITCH;
    }

    /**
     * @return how far the tilt ring can lean the disks for the computer now [rad]
     */
    private double lean() {
        return this.givesTilt() ? mostLean() : 0.0;
    }

    /**
     * @return the most the head is said to push with [pN]
     */
    private double mostPush() {
        double mass = this.craft.getMassTracker().getMass();
        final BlockPos computer = this.link().computer(this.position());
        if (computer != null && this.ring.getLevel() != null && Sable.HELPER.getContaining(this.ring.getLevel(), computer) instanceof final ServerSubLevel other
                && other != this.craft && !other.isRemoved()) {
            // (a head on a bearing)
            mass += other.getMassTracker().getMass();
        }
        final double gravity = DimensionPhysicsData.getGravity(this.craft.getLevel(), this.craft.logicalPose().position()).length();
        return (this.isAcross() ? MOST_PUSH_ACROSS : MOST_PUSH) * mass * Math.max(LEAST_GRAVITY, gravity) * this.power / this.allPower;
    }

    /**
     * @return whether the computer may count on that. On a course the craft leans as a whole: the head pushes along its mast, unless
     * several of them turn the craft by it.
     */
    private boolean leansForComputer() {
        return this.lean() > 0.0 && (this.order == null || this.order.round() != null);
    }

    /**
     * Tells the computer what the head can do now.
     */
    void report(final long gameTime, final double timeStep) {
        final ComputerLink link = this.ring.computerLink();
        final double way = this.way();
        final double most = Math.max(0.0, way > 0.0 ? this.highest : -this.lowest);
        // Without a tilt ring the thrust always points along the mast, and it does not matter where on it it acts: next to the center of mass
        // the computer is done with its sums soonest.
        double at = 0.0;
        if (this.leansForComputer()) {
            // the blades pull the craft after their disk, as if the thrust acted that much further up the mast
            final double steady = link.steadyThrust(Math.abs(this.thrust), 1.0 - Math.exp(-timeStep / HEIGHT_TIME), gameTime);
            at = this.arm + Math.min(HIGHEST, this.stiffness / Math.max(steady, 0.05 * most + 1.0e-6));
        }
        final Vector3d center = new Vector3d(this.mast).mul(at - this.ringArm());

        final double now = way * this.thrust;
        final Direction towards = this.ring.towardsRotor();
        final Direction pushes = way * (this.isPlayers && now < 0.0 ? -1.0 : 1.0) < 0.0 ? towards.getOpposite() : towards;
        final double halfAngle = this.leansForComputer() ? Math.toDegrees(this.lean()) : 0.0;
        if (this.isPlayers) {
            link.report(pushes, Math.abs(now), Math.abs(now), Math.abs(now), halfAngle, center, false, gameTime);
        } else {
            link.report(pushes, most, 0.0, Math.abs(now), halfAngle, center, this.both, gameTime);
        }
    }

    /**
     * @return where the block with the link is, along the mast from the center of mass [m]
     */
    private double ringArm() {
        final Vector3dc center = this.craft.getMassTracker().getCenterOfMass();
        final BlockPos pos = this.ring.getBlockPos();
        return center == null ? 0.0 : new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).sub(center).dot(this.mast);
    }

    /**
     * @param pitch pitch of the blades along the mast [rad]
     * @return thrust of the head along the mast with that, as fast as it moves now [pN]
     */
    private double thrustAt(final double pitch) {
        if (!(this.power > 0.0)) {
            return 0.0;
        }
        final double mean = pitch + this.uneven;
        final double shared = (this.power * mean + this.otherPitch) / this.allPower;
        return this.power * BladeElementModel.thrust(mean, shared, this.climbing, this.turning, AeroConfig.windmill()) + this.rests;
    }

    /**
     * @param wanted thrust along the mast [pN]
     * @return pitch of the blades along the mast for it [rad]
     */
    private double pitchFor(final double wanted) {
        final double relative = (wanted - this.rests) / this.power;
        final double still = (this.power * relative * BladeElementModel.REFERENCE_PITCH + this.otherPitch) / this.allPower;
        final double shared = BladeElementModel.sharedPitchFor(still, this.power / this.allPower, this.climbing, this.turning, AeroConfig.windmill());
        return BladeElementModel.pitchFor(relative, shared, this.climbing, this.turning, AeroConfig.windmill()) - this.uneven;
    }

    /**
     * @param spin  the way round of a rotor about an axis, 1: right-handed, or -1
     * @param pitch pitch of its blades [rad]
     * @return what the air on its blades does to the craft, about that axis [Nm]
     */
    private static double dragOn(final int spin, final RotorBlockEntity.ControlSample sample, final double pitch) {
        final double sin = Math.sin(pitch);
        return -spin * (sample.profileTorque + sample.pitchTorque * sin * sin);
    }

    /**
     * @return whether the head has two rotors that turn against each other, with a repeater ring between them
     */
    private boolean isPair() {
        final Rotor upper = this.repeating();
        final Rotor lower = this.repeated();
        return upper != null && lower != null && upper.spin() == -lower.spin();
    }

    /**
     * @return the pitch of a pair without the difference between its rotors, that of any other head as it should be [rad]
     */
    private double pitchOfAll() {
        return this.isPair() ? 0.5 * (this.repeating().pitch() + this.repeated().pitch()) : this.pitchFor(this.wanted);
    }

    /**
     * @return the rotor with the repeater ring
     */
    private @Nullable Rotor repeating() {
        for (final Rotor rotor : this.rotors) {
            if (rotor.rings.repeater() != null) {
                return rotor;
            }
        }
        return null;
    }

    private @Nullable Rotor repeated() {
        for (final Rotor rotor : this.rotors) {
            if (rotor.rings.repeater() == null) {
                return rotor;
            }
        }
        return null;
    }

    /**
     * Takes the force the computer asks for.
     */
    void aim(final long gameTime) {
        final ComputerLink link = this.ring.computerLink();
        this.follows = link.isActive(gameTime) && this.power > 0.0;
        final FlightComputers.Turn turn = this.follows ? this.turnOf() : null;
        this.minds = turn != null && turn.leans();
        this.torque = 0.0;
        this.unknown.zero();
        this.missing.zero();
        this.shifted.zero();
        this.around.zero();
        final UpperRingBlockEntity upper = this.ring.thrustRing();
        final RingBlockEntity lifting = upper != null ? upper : this.ring;
        this.isPlayers = lifting.hasSignal();
        this.both = this.isAcross() || upper != null && upper.goesBothWays();
        final double way = this.way();
        final double push = this.power > 0.0 ? this.mostPush() : 0.0;
        final double most = way * Math.max(0.0, Math.min(push, way * this.thrustAt(way * MOST_PITCH)));
        final double back = this.both ? -way * Math.max(0.0, Math.min(push, -way * this.thrustAt(-way * MOST_PITCH))) : 0.0;
        this.lowest = Math.min(most, back);
        this.highest = Math.max(most, back);
        // the disk leans, the thrust stays what it is: that is the whole length of the force
        final Vector3dc force = link.force();
        this.wanted = this.isPlayers ? this.thrust
                : Math.max(this.lowest, Math.min(this.highest, Math.copySign(force.length(), force.dot(this.mast))));
    }

    /**
     * @return where along the mast the head pushes: up, also one that hangs under its craft. One across the craft pushes both ways.
     */
    private double way() {
        return this.mast.y < -0.5 ? -1.0 : 1.0;
    }

    /**
     * Shares the torque about the masts of a craft out among its heads, after all of them know what thrust they are to give.
     *
     * @param all the rotors of the level
     */
    static void turn(final List<RotorHead> heads, final List<RotorBlockEntity> all, final long gameTime, final double timeStep) {
        final List<RotorHead> left = new ArrayList<>(heads);
        left.removeIf(head -> !head.follows);
        // (the heads that carry a craft first: what they leave is a matter of its tail rotor)
        left.sort(Comparator.comparingDouble(head -> -Math.abs(head.wanted)));
        final Map<ServerSubLevel, List<RotorHead>> carried = new HashMap<>();
        while (!left.isEmpty()) {
            final RotorHead first = left.getFirst();
            final List<RotorHead> group = new ArrayList<>(left);
            group.removeIf(head -> head.craft != first.craft || Math.abs(head.mast.dot(first.mast)) < 0.5);
            left.removeAll(group);
            final double drag = first.drag(group, all);
            final List<RotorHead> carrying = carried.putIfAbsent(first.craft, group);
            if (carrying == null) {
                final FlightComputers.Turn turn = turnOf(group);
                double torque = -drag;
                double given = 0.0;
                if (turn != null) {
                    final double turns = first.turning().dot(first.mast);
                    final double asked = turn.wanted().dot(first.mast);
                    given = asked - turn.missing().dot(first.mast);
                    final Turning goes = first.stoppable(new Turning(asked, turn.rate().dot(first.mast)), turns, turn.heading(), group, left, drag, gameTime, timeStep);
                    // (what the engine slows it down with the computer does not know, either)
                    torque += turn.missing().dot(first.mast) + goes.torque - asked + letTurn(goes.torque, turns, goes.rate, first.holdBack(group, all))
                            + first.slowsDown() * goes.rate;
                }
                if (!first.turnWith(group, torque, given)) {
                    first.pushRound(left, torque, group);
                }
            } else if (!first.turnWith(group, -drag, 0.0)) {
                carrying.forEach(head -> head.unknown.fma(drag / carrying.size(), first.mast));
            }
        }
        carried.values().forEach(group -> {
            weigh(group, all);
            makeUp(group);
        });
    }

    /**
     * What the disks have to lean the craft with on top of what the computer has them do:
     * <ul>
     *     <li>On its way up a craft gets all the thrust there is, and the computer wants even more. It then does not get far enough with its
     *     sums to find out how the thrust has to lean, but it knows by how much it is off.</li>
     *     <li>It may be lifted by more or less than the computer thinks ({@link #lift}).</li>
     *     <li>The disks stay behind a craft that leans, and hold it back.</li>
     * </ul>
     *
     * @param group the heads that carry the craft
     */
    private static void makeUp(final List<RotorHead> group) {
        final RotorHead first = group.getFirst();
        final FlightComputers.Turn turn = turnOf(group);
        if (turn == null || first.order != null && first.order.own() == null) {
            return;
        }
        final Vector3dc mast = first.mast;
        double all = 0.0;
        double held = 0.0;
        for (final RotorHead head : group) {
            all += head.lean() * Math.max(0.0, head.holds());
            held += head.lean() > 0.0 ? head.heldBack() : 0.0;
        }
        final Vector3d missing = new Vector3d(turn.missing());
        group.forEach(head -> missing.sub(head.shifted));
        missing.fma(-missing.dot(mast), mast);
        final Vector3d rate = new Vector3d(turn.rate()).fma(-turn.rate().dot(mast), mast);
        final Vector3d faster = first.turning().fma(-first.turning().dot(mast), mast).sub(rate);
        missing.fma(held, rate);
        final double size = faster.length();
        if (size > 1.0e-9) {
            missing.fma(urge(turn.wanted().dot(faster) / size, held * size) / size, faster);
        }
        if (all > 0.0) {
            for (final RotorHead head : group) {
                missing.mul(head.lean() * Math.max(0.0, head.holds()) / all, head.missing);
            }
        }
    }

    /**
     * @return the torque its disks turn the craft with for every radian they lean, with the thrust they are to give [Nm]
     */
    private double holds() {
        return this.wanted * this.arm + this.stiffness;
    }

    /**
     * The hubs of the rotors are bodies of their own. The computer only weighs the blocks of the craft, and one at the end of a long tail
     * pulls that down.
     *
     * @param group the heads that carry the craft
     */
    private static void weigh(final List<RotorHead> group, final List<RotorBlockEntity> all) {
        final ServerSubLevel craft = group.getFirst().craft;
        final Vector3d moment = new Vector3d();
        for (final RotorBlockEntity bearing : all) {
            if (!bearing.isRemoved() && Sable.HELPER.getContaining(bearing) == craft && bearing.getRotor() instanceof final ServerSubLevel hub) {
                final Vector3dc at = hub.logicalPose().position();
                final Vector3d weight = DimensionPhysicsData.getGravity(craft.getLevel(), at).mul(hub.getMassTracker().getMass(), new Vector3d());
                moment.add(at.sub(craft.logicalPose().position(), new Vector3d()).cross(weight));
            }
        }
        craft.logicalPose().transformNormalInverse(moment);
        group.forEach(head -> head.unknown.fma(1.0 / group.size(), moment));
    }

    /**
     * @param group the heads on this craft along the same axis, this one among them
     * @return what the air on the rotors along that axis does to the craft, about the mast of this one [Nm]: with the pitch the heads are
     * to have, but without what the pairs among them do by their pitch difference
     */
    private double drag(final List<RotorHead> group, final List<RotorBlockEntity> all) {
        double drag = 0.0;
        for (final RotorHead head : group) {
            for (final Rotor rotor : head.rotors) {
                drag += this.same(head) * dragOn(rotor.spin(), rotor.sample, head.pitchOfAll());
            }
        }
        // and the rotors without a computer
        final RotorBlockEntity.ControlSample sample = new RotorBlockEntity.ControlSample();
        for (final RotorBlockEntity bearing : all) {
            if (group.stream().noneMatch(head -> head.bearings.contains(bearing)) && !bearing.isRemoved()
                    && Sable.HELPER.getContaining(bearing) == this.craft && this.facing(bearing) != 0 && bearing.sampleControl(sample)) {
                drag += dragOn(this.facing(bearing) * sample.sense, sample, sample.pitch);
            }
        }
        return drag;
    }

    /**
     * @param group the heads on this craft along the same axis, this one among them
     * @return the torque the rotors hold the craft back with when it turns about the mast, for its speed [Nm s/rad]. A craft that turns takes
     * some speed off those that turn the other way round, and gives it to the others: the air drags them less, and more. And those beside its
     * middle fly round it: the air drags them back. The disk of one across the craft follows it late, like those that carry it when it leans.
     */
    private double holdBack(final List<RotorHead> group, final List<RotorBlockEntity> all) {
        double torque = 0.0;
        final RotorBlockEntity.ControlSample sample = new RotorBlockEntity.ControlSample();
        for (final RotorBlockEntity bearing : all) {
            if (!bearing.isRemoved() && Sable.HELPER.getContaining(bearing) == this.craft && this.facing(bearing) == 0 && bearing.sampleControl(sample)) {
                torque += Math.max(0.0, sample.thrust * sample.from.dot(sample.axis) + sample.hubStiffness) * sample.diskTime + sample.turnDamping;
            }
        }
        for (final RotorHead head : group) {
            final double beside = head.beside(this.mast).lengthSquared();
            for (final Rotor rotor : head.rotors) {
                if (rotor.sample.spin > 0.0) {
                    torque += Math.abs(dragOn(1, rotor.sample, head.pitchOfAll())) / rotor.sample.spin + beside * rotor.sample.sideDamping;
                }
            }
        }
        return torque;
    }

    /**
     * @return what the engine slows a craft down with that turns about this mast, for its speed: it does that to all that moves [Nm s/rad]
     */
    private double slowsDown() {
        return DimensionPhysicsData.getUniversalDrag(this.craft.getLevel()) * this.inertia();
    }

    /**
     * @return moment of inertia of the craft about this mast [kg m^2]
     */
    private double inertia() {
        return this.craft.getMassTracker().getInertiaTensor().transform(this.mast, new Vector3d()).dot(this.mast);
    }

    /**
     * @return how the craft turns, in its own frame [rad/s]
     */
    private Vector3d turning() {
        return this.craft.logicalPose().transformNormalInverse(RigidBodyHandle.of(this.craft).getAngularVelocity(new Vector3d()));
    }

    /**
     * The computer wants a craft to turn as fast as somebody has it turn, and reckons that it goes on like that by itself then.
     *
     * @param wanted what the computer wants to turn the craft with [Nm]
     * @param turns  how fast it turns [rad/s]
     * @param rate   how fast somebody has it turn
     * @param held   what the rotors hold it back with, for its speed [Nm s/rad]
     * @return what lets it do so
     */
    static double letTurn(final double wanted, final double turns, final double rate, final double held) {
        return held * rate + urge(wanted, held * (turns - rate));
    }

    /**
     * @param wanted what the computer wants to turn the craft with
     * @param back   what would let it turn as if nothing held it back
     * @return the part of that to add
     */
    private static double urge(final double wanted, final double back) {
        return wanted * back > 0.0 ? Math.signum(back) * Math.min(Math.abs(back), URGE * Math.abs(wanted)) : 0.0;
    }

    /**
     * How a craft is to turn about a mast
     *
     * @param torque what is to turn it [Nm]
     * @param rate   how fast somebody has it turn [rad/s]
     */
    private record Turning(double torque, double rate) {
    }

    /**
     * What holds the heading of a craft asks for a torque by how far off that is, more than the rotors of most crafts can give. Such a craft would get
     * faster until shortly before it has its heading, turn past it, and swing to and fro. So it turns no faster than its rotors can stop it there.
     *
     * @param asked   what the computer wants, about the mast of this head
     * @param turns   how fast it turns [rad/s]
     * @param heading what it turns to, null if there is no such thing
     * @param group   the heads along this mast
     * @param others  those that are not
     * @param drag    what the air on the rotors turns it with [Nm]
     * @return how it may turn
     */
    private Turning stoppable(final Turning asked, final double turns, @Nullable final FlightComputers.Heading heading, final List<RotorHead> group,
                              final List<RotorHead> others, final double drag, final long gameTime, final double timeStep) {
        if (heading == null || this.isAcross()) {
            return asked;
        }
        final double left = heading.left() * this.mast.y;
        final double inertia = this.inertia();
        double slowest = Double.POSITIVE_INFINITY;
        for (final RotorHead head : group) {
            for (final Rotor rotor : head.rotors) {
                slowest = Math.min(slowest, rotor.sample.spin);
            }
        }
        final int way = left > 0.0 ? 1 : -1;
        final double brakes = Math.max(LEAST_STOP, STOPS * (this.mostTurn(group, others, -way) - way * drag) / inertia);
        double fastest = Math.min(FASTEST_TURN, FASTEST_FOR_SPIN * slowest);
        double goes = 0.0;
        final double limited;
        if (heading.further()) {
            // (nobody knows how far it is: when that much is left it has to be able to stop. Then the terminal has it turn slower and slower.)
            fastest = Math.min(fastest, Math.sqrt(2.0 * brakes * Math.abs(left)));
            limited = Braking.limit(asked.torque / inertia, left * FAR, turns, 0.0, brakes, fastest);
        } else {
            // (the same head every time: which one is the first may change)
            final RotorHead knows = group.stream().min(Comparator.comparing(RotorHead::position)).orElse(this);
            goes = knows.link().pilot().headingRate().follow(left, this.craft.logicalPose().orientation(), this.mast, gameTime, timeStep);
            limited = Braking.limit(asked.torque / inertia, left, turns - goes, 0.0, brakes, fastest);
            fastest = Math.min(fastest, Braking.allowed(left, brakes));
        }
        return Double.isFinite(limited) ? new Turning(inertia * limited, goes + way * Math.min(way * (asked.rate - goes), fastest)) : asked;
    }

    /**
     * @param way 1 or -1
     * @return the most these heads can turn the craft with that way round about the mast of this one [Nm]
     */
    private double mostTurn(final List<RotorHead> group, final List<RotorHead> others, final int way) {
        final List<RotorHead> pairs = pairs(group);
        double most = 0.0;
        for (final RotorHead head : pairs) {
            most += head.mostDiffer(this.same(head) * way);
        }
        if (pairs.isEmpty()) {
            most = this.mostRound(this.leaning(group)) + Math.abs(this.mix(group, way * LOTS, false));
        }
        if (!(most > 0.0)) {
            for (final RotorHead head : this.tail(others)) {
                final double lever = way * head.lever(this.mast);
                most += Math.max(lever * head.highest, lever * head.lowest);
            }
        }
        return most;
    }

    /**
     * Turns the craft by how hard its rotors work against each other.
     *
     * @param group  the heads on this craft along the same axis, this one among them
     * @param torque about the mast of this one, on top of what the computer has its thrusters do [Nm]
     * @param given  what that is
     * @return whether these heads can do that
     */
    private boolean turnWith(final List<RotorHead> group, final double torque, final double given) {
        final List<RotorHead> pairs = pairs(group);
        if (!pairs.isEmpty()) {
            for (final RotorHead head : pairs) {
                head.torque = this.same(head) * torque / pairs.size();
            }
            return true;
        }
        final double round = this.leanRound(group, torque, given);
        return this.mix(group, torque - round, true) != 0.0 || round != 0.0;
    }

    /**
     * @return those of the heads that turn the craft by their pitch difference
     */
    private static List<RotorHead> pairs(final List<RotorHead> group) {
        final List<RotorHead> pairs = new ArrayList<>(group);
        // (a player can hold on to a repeater ring)
        pairs.removeIf(head -> !head.isPair() || head.repeating().rings.repeater().hasSignal());
        return pairs;
    }

    /**
     * Heads that turn one way lift more, and those that turn the other way less ({@link TorqueMix}).
     *
     * @param torque about the mast of this one [Nm]
     * @param gives  whether they are to do that
     * @return what they can do of that [Nm]
     */
    private double mix(final List<RotorHead> group, final double torque, final boolean gives) {
        final int count = group.size();
        final double[] grips = new double[count];
        final double[] least = new double[count];
        final double[] x = new double[count];
        final double[] z = new double[count];
        final double[] up = new double[count];
        final double[] down = new double[count];
        final Vector3d acrossX = Math.abs(this.mast.y) > 0.5 ? new Vector3d(1.0, 0.0, 0.0) : new Vector3d(0.0, 1.0, 0.0);
        final Vector3d acrossZ = this.mast.cross(acrossX, new Vector3d());
        for (int i = 0; i < count; i++) {
            final RotorHead head = group.get(i);
            final double pitch = head.pitchOfAll();
            for (final Rotor rotor : head.rotors) {
                final double strength = -rotor.spin() * rotor.sample.pitchTorque * BladeElementModel.REFERENCE_PITCH / head.power;
                grips[i] += strength * Math.sin(2.0 * pitch);
                least[i] += strength * Math.sin(2.0 * Math.copySign(LEAST_PITCH, pitch));
            }
            final Vector3d from = head.from();
            x[i] = from.dot(acrossX);
            z[i] = from.dot(acrossZ);
            final double more = head.isPlayers ? 0.0 : head.highest - head.wanted;
            final double less = head.isPlayers ? 0.0 : head.wanted - head.lowest;
            up[i] = this.same(head) > 0 ? more : less;
            down[i] = this.same(head) > 0 ? less : more;
        }
        final double[] given = TorqueMix.thrusts(torque, grips, least, x, z, up, down);
        double turned = 0.0;
        for (int i = 0; i < count; i++) {
            turned += grips[i] * given[i];
            if (gives) {
                group.get(i).wanted += this.same(group.get(i)) * given[i];
            }
        }
        return turned;
    }

    /**
     * Heads beside the middle of the craft lean round it, each to its own side.
     *
     * @param group  the heads on this craft along the same axis, this one among them
     * @param torque about the mast of this one, on top of what the computer has them do by leaning [Nm]
     * @param given  what that is: they can always do less than that
     * @return what they can do of that [Nm]
     */
    private double leanRound(final List<RotorHead> group, final double torque, final double given) {
        final List<RotorHead> leaning = this.leaning(group);
        final double most = this.mostRound(leaning);
        final double more = most > 0.0 ? Math.max(Math.min(-most, given), Math.min(Math.max(most, given), given + torque)) - given : 0.0;
        if (more != 0.0) {
            final double levers = this.levers(leaning);
            for (final RotorHead head : leaning) {
                head.around.set(this.mast).cross(head.beside(this.mast)).mul(more / levers);
            }
        }
        return more;
    }

    /**
     * @return those of the heads that can lean
     */
    private List<RotorHead> leaning(final List<RotorHead> group) {
        final List<RotorHead> leaning = new ArrayList<>(group);
        leaning.removeIf(head -> !(head.lean() > 0.0) || !(head.holds() > LEAST_HOLD * head.power));
        return leaning;
    }

    private double levers(final List<RotorHead> leaning) {
        double levers = 0.0;
        for (final RotorHead head : leaning) {
            levers += head.beside(this.mast).lengthSquared();
        }
        return levers;
    }

    /**
     * @return the most they can turn the craft with by leaning round it [Nm]
     */
    private double mostRound(final List<RotorHead> leaning) {
        final double levers = this.levers(leaning);
        if (leaning.size() < 2 || !(levers > LEAST_LEVER * LEAST_LEVER)) {
            return 0.0;
        }
        double most = Double.POSITIVE_INFINITY;
        for (final RotorHead head : leaning) {
            most = Math.min(most, ROUND_SHARE * head.lean() * Math.abs(head.wanted) * levers / head.beside(this.mast).length());
        }
        return most;
    }

    /**
     * @return the way from an axis through the center of mass to its first rotor
     */
    private Vector3d beside(final Vector3dc axis) {
        final Vector3d from = this.from();
        return from.fma(-from.dot(axis), axis);
    }

    /**
     * One big rotor cannot turn the craft: the heads across at the end of its tail do. The computer knows that, but not what the air does to
     * the big one, and what is little for a head that pushes both ways it leaves away.
     *
     * @param others heads that have not got their thrust for good yet
     * @param torque about this mast, on top of what the computer has them do [Nm]
     * @param group  the heads along this mast
     */
    private void pushRound(final List<RotorHead> others, final double torque, final List<RotorHead> group) {
        final List<RotorHead> tail = this.tail(others);
        double levers = 0.0;
        for (final RotorHead head : tail) {
            levers += head.lever(this.mast) * head.lever(this.mast);
        }
        for (final RotorHead head : tail) {
            final double before = head.wanted;
            head.wanted = Math.max(head.lowest, Math.min(head.highest, before + torque * head.lever(this.mast) / levers));
            // (it is not at the height of the center of mass, so that also rolls the craft)
            final Vector3d moment = head.from().cross(head.mast).mul((head.wanted - before) / group.size());
            group.forEach(other -> other.unknown.add(moment));
        }
    }

    /**
     * @return those of the heads that push the tail of this craft round
     */
    private List<RotorHead> tail(final List<RotorHead> others) {
        final List<RotorHead> tail = new ArrayList<>(others);
        tail.removeIf(head -> head.craft != this.craft || head.isPlayers || Math.abs(head.lever(this.mast)) < LEAST_LEVER);
        return tail;
    }

    /**
     * @param axis an axis through the center of mass
     * @return the torque about it for every pN along the mast of this head [m]
     */
    private double lever(final Vector3dc axis) {
        return this.from().cross(this.mast).dot(axis);
    }

    /**
     * @return where the first rotor is, from the center of mass
     */
    Vector3d from() {
        return this.craft.logicalPose().transformNormalInverse(new Vector3d(this.rotors.getFirst().sample.from));
    }

    /**
     * @return 1 if the mast of another head points where that of this one does, -1 if the other way
     */
    private int same(final RotorHead other) {
        return other.mast.dot(this.mast) > 0.0 ? 1 : -1;
    }

    /**
     * Gives the rings what that needs.
     */
    void steer(final long gameTime, final double timeStep) {
        if (!this.follows) {
            return;
        }
        final ComputerLink link = this.ring.computerLink();
        final UpperRingBlockEntity upper = this.ring.thrustRing();
        final SwashplateBlockEntity tilt = this.ring.tiltRing();
        final double pitch = Math.max(-MOST_PITCH, Math.min(MOST_PITCH, this.pitchFor(this.wanted)));
        final double raised = Math.toDegrees(pitch) * this.sense;
        if (upper != null && !this.isPlayers) {
            upper.steer(raised, timeStep);
        }

        if (tilt != null) {
            tilt.lead(this.order != null ? this.tilts() : this.minds);
            // (without a thrust ring this one lifts, too)
            final double lift = upper == null ? raised : 0.0;
            if (this.givesTilt()) {
                final Vector3dc own = this.order != null ? this.order.own() : null;
                final boolean leads = this.order == null || own != null;
                // (the thrust is what the player made it if the thrust ring is the player's)
                final Vector3d turn = leads ? this.cyclic(link, link.force(), this.wanted, gameTime, timeStep) : new Vector3d();
                if (this.order != null) {
                    final Vector3d round = this.order.round() != null ? this.leanFor(this.around.add(this.order.round(), new Vector3d())) : new Vector3d();
                    if (own != null) {
                        round.fma(turn.dot(own) - round.dot(own), own);
                    }
                    turn.set(round).add(this.order.turn());
                }
                if (turn.length() > AngleHold.MAX_PITCH) {
                    turn.normalize(AngleHold.MAX_PITCH);
                }
                tilt.steer(lift, this.mast.cross(turn, turn).mul(this.sense * Math.toDegrees(1.0)), timeStep);
                if (leads) {
                    this.follow(link, tilt, gameTime, timeStep);
                }
            } else if (upper == null && this.tilts()) {
                tilt.raise(lift, timeStep);
            }
        }
        this.differ(timeStep);
    }

    /**
     * @param thrust thrust along the mast that is to lean [pN]
     * @return the cyclic pitch that leans the disks as the force does, as the turn it makes [rad]
     */
    private Vector3d cyclic(final ComputerLink link, final Vector3dc force, final double thrust, final long gameTime, final double timeStep) {
        final double lean = this.lean();
        final Vector3d turn = this.disk(link, gameTime);
        if (!(lean > 0.0)) {
            return new Vector3d();
        }
        final Vector3d wanted = this.across(force, thrust);

        // The computer was told of a thrust at one height. The moment it wants is that of the thrust where it really acts, and of
        // the blades that pull at the hub.
        final double told = Math.abs(thrust) * (this.ringArm() + link.center().dot(this.mast));
        final double real = Math.abs(thrust) * this.arm + this.stiffness;
        if (told > 0.0 && real > 0.0) {
            wanted.mul(Math.max(0.2, Math.min(2.0, told / real)));
        }
        final double far = wanted.length();
        if (far > 1.0e-9) {
            wanted.normalize(Math.min(Math.atan(far), lean));
        }
        if (this.holds() > LEAST_HOLD * this.power) {
            wanted.fma(1.0 / this.holds(), this.missing);
        }
        wanted.add(this.across(this.around, thrust));
        final BlockPos computer = link.computer(this.ring.getBlockPos());
        if (computer != null && this.isOnItsCraft(computer)) {
            wanted.add(this.trim(link, lean, gameTime, timeStep));
        }
        if (wanted.length() > lean) {
            wanted.normalize(lean);
        }

        // the disks follow the ring with their lag: the ring goes further for as long as they are on their way
        final Vector3d lead = wanted.sub(turn).mul(Math.max(1.0, this.lag / DISK_TIME)).add(turn);
        if (lead.length() > lean) {
            lead.normalize(lean);
        }
        return lead.div(AeroConfig.flapping());
    }

    /**
     * @return the torque the disks hold the craft back with when it leans, for its speed, with the blades that go up and down with it [Nm s/rad]
     */
    private double heldBack() {
        double times = 0.0;
        double weights = 0.0;
        double damping = 0.0;
        for (final Rotor rotor : this.rotors) {
            final double weight = Math.abs(rotor.sample.thrust) + 1.0e-3 * rotor.sample.power + 1.0e-6;
            times += weight * rotor.sample.diskTime;
            weights += weight;
            damping += rotor.sample.turnDamping;
        }
        return weights > 0.0 ? Math.max(0.0, this.holds()) * times / weights + damping : 0.0;
    }

    /**
     * @param thrust thrust along the mast that is to lean [pN]
     * @return how far the disks have to lean for their thrust to point as a force does, as a turn of the mast: the tangent of the angle
     */
    private Vector3d across(final Vector3dc force, final double thrust) {
        final Vector3d across = new Vector3d(force).fma(-force.dot(this.mast), this.mast);
        final double soft = 0.02 * this.power;
        across.mul(thrust / (thrust * thrust + soft * soft));
        return this.mast.cross(across, across);
    }

    /**
     * In forward flight the air drags the rotors back, high above the center of mass, and turns the craft backwards. The computer was
     * told of a force that acts in one point and knows nothing of that, nor of the weight of the hubs and what the tail rotor does on
     * its own: it would have to let the craft lean before it asks for something against it.
     *
     * @return the lean of the disks that makes up for that, as a turn of the mast [rad]
     */
    private Vector3d trim(final ComputerLink link, final double lean, final long gameTime, final double timeStep) {
        final Vector3dc spin = RigidBodyHandle.of(this.craft).getAngularVelocity(new Vector3d());
        final Vector3d other = new Vector3d();
        final Vector3d thrust = new Vector3d();
        double holds = 0.0;
        for (final Rotor rotor : this.rotors) {
            final RotorBlockEntity.ControlSample sample = rotor.sample;
            // the thrust of the leaning disk, and the pull of its blades
            sample.axis.mul(sample.thrust, thrust);
            final double angle = sample.diskTilt.length();
            if (angle > 1.0e-9) {
                BladeElementModel.rotateAbout(thrust, sample.diskTilt.div(angle, new Vector3d()), angle);
            }
            other.add(sample.moment).sub(sample.from.cross(thrust, new Vector3d())).fma(-sample.hubStiffness, sample.diskTilt);
            // and the blades that go up and down with a craft that turns
            other.fma(sample.turnDamping, spin).fma(-sample.turnDamping * spin.dot(sample.axis), sample.axis);
            holds += sample.thrust * sample.from.dot(sample.axis) + sample.hubStiffness;
        }
        this.craft.logicalPose().transformNormalInverse(other);
        other.add(this.unknown).fma(-other.dot(this.mast), this.mast);
        final Vector3d known = link.trim(gameTime);
        known.lerp(other, 1.0 - Math.exp(-timeStep / TRIM_TIME));
        if (!known.isFinite()) {
            known.zero();
        }
        if (!(holds > LEAST_HOLD * this.power)) {
            return new Vector3d();
        }
        final Vector3d trim = known.mul(-1.0 / holds, new Vector3d());
        final double most = TRIM_SHARE * lean;
        return trim.length() > most ? trim.normalize(most) : trim;
    }

    /**
     * @return how the disks lean by what the ring gave them so far, as a turn of the mast [rad]
     */
    private Vector3d disk(final ComputerLink link, final long gameTime) {
        final Vector3d now = new Vector3d();
        double weights = 0.0;
        for (final Rotor rotor : this.rotors) {
            now.fma(rotor.sample.power, rotor.sample.diskTilt);
            weights += rotor.sample.power;
        }
        if (weights > 0.0) {
            this.craft.logicalPose().transformNormalInverse(now.div(weights));
        }
        return link.disk(now, gameTime);
    }

    /**
     * The disks a step later, with the ring as it stands now.
     */
    private void follow(final ComputerLink link, final SwashplateBlockEntity tilt, final long gameTime, final double timeStep) {
        final Vector3d given = new Vector3d(tilt.getState().cyclicDeg()).cross(this.mast)
                .mul(this.sense * AeroConfig.flapping() * Math.toRadians(1.0));
        final double keep = this.lag > 1.0e-4 ? Math.exp(-timeStep / this.lag) : 0.0;
        this.disk(link, gameTime).mul(keep).fma(1.0 - keep, given);
    }

    /**
     * Turns the craft about the mast by the pitch difference of a coaxial pair.
     */
    private void differ(final double timeStep) {
        final Rotor upper = this.repeating();
        final RepeaterRingBlockEntity repeater = upper != null ? upper.rings.repeater() : null;
        if (repeater == null || repeater.hasSignal()) {
            return;
        }
        double difference = 0.0;
        if (this.isPair()) {
            // what the air does to the rotor that works harder turns the craft against its way round
            difference = BladeElementModel.differentialFor(-upper.spin() * this.torque, this.gripOfPair(), this.pitchOfAll() + this.uneven, this.fades(), LEAST_PITCH);
        }
        difference = Math.max(-MOST_DIFFERENCE, Math.min(MOST_DIFFERENCE, difference));
        repeater.steer(Math.toDegrees(difference) * upper.sense, timeStep);
    }

    /**
     * @param way 1 or -1
     * @return the most a pair can turn the craft with that way round about the mast by its pitch difference [Nm]
     */
    private double mostDiffer(final int way) {
        return Math.max(0.0, BladeElementModel.mostByDifferential(-this.repeating().spin() * way, this.gripOfPair(), this.pitchOfAll() + this.uneven, this.fades(),
                MOST_DIFFERENCE));
    }

    /**
     * @return drag torque of one rotor of a pair per square of the sine of its pitch, the mean of both [Nm]
     */
    private double gripOfPair() {
        return 0.5 * (this.repeating().sample.pitchTorque + this.repeated().sample.pitchTorque);
    }

    /**
     * How much less the pitch difference of a pair does the greater it is. One rotor is stronger than the other, by its sails or because it goes faster
     * through the air as the craft turns: and just that one has to work harder to stop that. With more pitch it lifts more than the other one lifts
     * less, so both together get less pitch.
     */
    private double fades() {
        final RotorBlockEntity.ControlSample one = this.repeating().sample;
        final RotorBlockEntity.ControlSample other = this.repeated().sample;
        // (the drag also grows with the square of the difference, for the stronger one more)
        return (one.power - other.power) / this.power - 0.25 * (one.pitchTorque - other.pitchTorque) / this.gripOfPair() - 0.25 * (one.faster - other.faster);
    }

    /**
     * @param group heads on the same craft
     * @return how the computer wants to turn it, null if it says nothing about that
     */
    private static FlightComputers.@Nullable Turn turnOf(final List<RotorHead> group) {
        return group.stream().map(RotorHead::turnOf).filter(Objects::nonNull).findFirst().orElse(null);
    }

    private FlightComputers.@Nullable Turn turnOf() {
        final FlightComputers computers = FlightComputers.get();
        final BlockPos computer = this.ring.computerLink().computer(this.ring.getBlockPos());
        // (a head on a bearing of its craft: what the computer says of the craft is not in its frame)
        return computers == null || computer == null || !this.isOnItsCraft(computer) ? null : computers.turn(this.ring.getLevel(), computer);
    }

    private boolean isOnItsCraft(final BlockPos computer) {
        return this.ring.getLevel() != null && Sable.HELPER.getContaining(this.ring.getLevel(), computer) == this.craft;
    }
}
