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
     * The disk of a rotor leans no further [rad]
     */
    private static final double MOST_LEAN = Math.toRadians(30.0);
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
     * A craft that goes somewhere may lean at least this far, whatever the ring that holds its angle is set to [rad]
     */
    private static final double LEAST_ANGLE = Math.toRadians(3.0);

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
    // thrust of the rotors of this head with 10 degrees of pitch, and what the others along the same axis do to the stream
    private double power;
    private double allPower;
    private double otherPitch;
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
    private Height height = NOTHING;
    private double wanted;
    private double lowest;
    private double highest;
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
     * Whether the computer minds how the craft leans: a tilt ring that holds the angle of the craft by itself leaves it to the computer then
     */
    private boolean minds;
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
        return this.height.isPlayers;
    }

    /**
     * @return what the head can push its craft up with [pN], along the y-axis of the craft; what it does if a player holds its thrust
     */
    double lifts() {
        if (Math.abs(this.mast.y) < 0.5) {
            return 0.0;
        }
        final double most = this.height.isPlayers ? this.thrust * this.mast.y : this.mast.y > 0.0 ? this.highest : -this.lowest;
        return Math.max(0.0, most);
    }

    /**
     * @return the least it can push it up with, negative if it can push it down
     */
    double least() {
        return this.mast.y > 0.0 ? this.lowest : -this.highest;
    }

    void lift(final double thrust) {
        this.wanted = Math.max(this.lowest, Math.min(this.highest, thrust * Math.signum(this.mast.y)));
    }

    /**
     * @return the most cyclic pitch the tilt ring may give for a course [rad], 0 if it cannot or a signal holds it
     */
    double mostCyclic() {
        return Math.min(AngleHold.MAX_PITCH, this.cyclicRange(true));
    }

    /**
     * @param leaves whether a ring that holds the angle of the craft by itself leaves that to the computer
     * @return the most cyclic pitch the tilt ring gives for the computer [rad]
     */
    private double cyclicRange(final boolean leaves) {
        final SwashplateBlockEntity tilt = this.ring.tiltRing();
        if (tilt == null || tilt.hasSignal()) {
            return 0.0;
        }
        return switch (tilt.getMixing()) {
            case HOLD_ANGLE -> leaves ? AngleHold.MAX_PITCH : 0.0;
            case SERVOS, CYCLIC_ONLY -> Math.toRadians(Math.abs(tilt.getPitchRange()));
            default -> 0.0;
        };
    }

    /**
     * @return how far the craft may lean [rad]: a ring that holds its angle has a setting for that
     */
    double mostLean() {
        final SwashplateBlockEntity tilt = this.ring.tiltRing();
        return tilt != null && tilt.getMixing() == SwashplateBlockEntity.MixingMode.HOLD_ANGLE
                ? Math.max(LEAST_ANGLE, Math.toRadians(Math.abs(tilt.getPitchRange()))) : CourseHold.MOST_LEAN;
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
        final double lean = this.lean();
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
     * What the rings can do about the thrust.
     *
     * @param range      pitch at most, as the ring goes for a "+" signal [rad]
     * @param both       whether it may go as far the other way
     * @param isPlayers  whether a signal holds the ring
     */
    private record Height(double range, boolean both, boolean isPlayers) {
    }

    private static final Height NOTHING = new Height(0.0, false, false);

    private Height height() {
        final UpperRingBlockEntity upper = this.ring.thrustRing();
        if (upper != null) {
            return new Height(Math.toRadians(upper.getPitchRange()), upper.goesBothWays(), upper.hasSignal());
        }
        final SwashplateBlockEntity tilt = this.ring.tiltRing();
        final boolean lifts = tilt != null && (tilt.getMixing() == SwashplateBlockEntity.MixingMode.SERVOS
                || tilt.getMixing() == SwashplateBlockEntity.MixingMode.COLLECTIVE_ONLY);
        return lifts ? new Height(Math.toRadians(tilt.getPitchRange()), false, tilt.hasSignal()) : new Height(0.0, false, false);
    }

    /**
     * @return how far the tilt ring can lean the disks for the computer [rad]
     */
    private double lean() {
        return Math.min(AeroConfig.flapping() * this.cyclicRange(this.minds), MOST_LEAN);
    }

    /**
     * @return whether the computer may count on that. On a course the craft leans as a whole: the head pushes along its mast, unless
     * several of them turn the craft by it.
     */
    private boolean leansForComputer() {
        return this.lean() > 0.0 && (this.order == null || this.order.round());
    }

    /**
     * Tells the computer what the head can do now.
     */
    void report(final long gameTime, final double timeStep) {
        final ComputerLink link = this.ring.computerLink();
        final Height height = this.height;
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
        final Direction pushes = way * (height.isPlayers && now < 0.0 ? -1.0 : 1.0) < 0.0 ? towards.getOpposite() : towards;
        final double halfAngle = this.leansForComputer() ? Math.toDegrees(this.lean()) : 0.0;
        if (height.isPlayers) {
            link.report(pushes, Math.abs(now), Math.abs(now), Math.abs(now), halfAngle, center, false, gameTime);
        } else {
            link.report(pushes, most, 0.0, Math.abs(now), halfAngle, center, height.both, gameTime);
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
        final double shared = (this.power * pitch + this.otherPitch) / this.allPower;
        return this.power * BladeElementModel.thrust(pitch, shared, this.climbing, this.turning);
    }

    /**
     * @param wanted thrust along the mast [pN]
     * @return pitch of the blades along the mast for it [rad]
     */
    private double pitchFor(final double wanted) {
        final double relative = wanted / this.power;
        final double still = (this.power * relative * BladeElementModel.REFERENCE_PITCH + this.otherPitch) / this.allPower;
        final double shared = BladeElementModel.sharedPitchFor(still, this.power / this.allPower, this.climbing, this.turning);
        return BladeElementModel.pitchFor(relative, shared, this.climbing, this.turning);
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
        this.height = this.height();
        final double range = Math.abs(this.height.range);
        final double way = this.way();
        final double most = way * Math.max(0.0, way * this.thrustAt(way * range));
        final double back = this.height.both ? -way * Math.max(0.0, -way * this.thrustAt(-way * range)) : 0.0;
        this.lowest = Math.min(most, back);
        this.highest = Math.max(most, back);
        // the disk leans, the thrust stays what it is: that is the whole length of the force
        final Vector3dc force = link.force();
        this.wanted = this.height.isPlayers ? this.thrust
                : Math.max(this.lowest, Math.min(this.highest, Math.copySign(force.length(), force.dot(this.mast))));
    }

    /**
     * @return where along the mast the head pushes when its ring goes for a "+" signal, 1 or -1
     */
    private double way() {
        return this.height.range * this.sense < 0.0 ? -1.0 : 1.0;
    }

    /**
     * Shares the torque about the masts of a craft out among its heads, after all of them know what thrust they are to give.
     *
     * @param all the rotors of the level
     */
    static void turn(final List<RotorHead> heads, final List<RotorBlockEntity> all) {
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
                final double torque = turn == null ? -drag
                        : turn.missing().dot(first.mast) + urge(turn.wanted().dot(first.mast), first.holdBack(group)) - drag;
                if (!first.turnWith(group, torque)) {
                    first.pushRound(left, torque, group);
                }
            } else if (!first.turnWith(group, -drag)) {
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
     *     <li>The disks stay behind a craft that leans, and hold it back.</li>
     * </ul>
     *
     * @param group the heads that carry the craft
     */
    private static void makeUp(final List<RotorHead> group) {
        final RotorHead first = group.getFirst();
        final FlightComputers.Turn turn = turnOf(group);
        if (turn == null || first.order != null) {
            return;
        }
        final Vector3dc mast = first.mast;
        double all = 0.0;
        double held = 0.0;
        for (final RotorHead head : group) {
            all += head.lean() * Math.max(0.0, head.holds());
            held += head.lean() > 0.0 ? head.heldBack() : 0.0;
        }
        final Vector3d missing = turn.missing().fma(-turn.missing().dot(mast), mast);
        final Vector3d back = first.turning();
        back.fma(-back.dot(mast), mast).mul(held);
        final double size = back.length();
        if (size > 1.0e-9) {
            missing.fma(urge(turn.wanted().dot(back) / size, size) / size, back);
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
     * @return the torque that would let the craft turn about the mast as if the rotors did not hold it [Nm]. A craft that turns takes some
     * speed off those that turn the other way round, and gives it to the others: the air drags them less, and more.
     */
    private double holdBack(final List<RotorHead> group) {
        final double turning = this.turning().dot(this.mast);
        double torque = 0.0;
        for (final RotorHead head : group) {
            for (final Rotor rotor : head.rotors) {
                if (rotor.sample.spin > 0.0) {
                    torque += Math.abs(dragOn(1, rotor.sample, head.pitchOfAll())) * turning / rotor.sample.spin;
                }
            }
        }
        return torque;
    }

    /**
     * @return how the craft turns, in its own frame [rad/s]
     */
    private Vector3d turning() {
        return this.craft.logicalPose().transformNormalInverse(RigidBodyHandle.of(this.craft).getAngularVelocity(new Vector3d()));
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
     * Turns the craft by how hard its rotors work against each other.
     *
     * @param group  the heads on this craft along the same axis, this one among them
     * @param torque about the mast of this one [Nm]
     * @return whether these heads can do that
     */
    private boolean turnWith(final List<RotorHead> group, final double torque) {
        final List<RotorHead> pairs = new ArrayList<>(group);
        // (a player can hold on to a repeater ring)
        pairs.removeIf(head -> !head.isPair() || head.repeating().rings.repeater().hasSignal());
        if (!pairs.isEmpty()) {
            for (final RotorHead head : pairs) {
                head.torque = this.same(head) * torque / pairs.size();
            }
            return true;
        }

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
            final double more = head.height.isPlayers ? 0.0 : head.highest - head.wanted;
            final double less = head.height.isPlayers ? 0.0 : head.wanted - head.lowest;
            up[i] = this.same(head) > 0 ? more : less;
            down[i] = this.same(head) > 0 ? less : more;
        }
        final double[] given = TorqueMix.thrusts(torque, grips, least, x, z, up, down);
        boolean turned = false;
        for (int i = 0; i < count; i++) {
            group.get(i).wanted += this.same(group.get(i)) * given[i];
            turned |= given[i] != 0.0;
        }
        return turned;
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
        final List<RotorHead> tail = new ArrayList<>(others);
        tail.removeIf(head -> head.craft != this.craft || head.height.isPlayers || Math.abs(head.lever(this.mast)) < LEAST_LEVER);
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
        final double range = Math.abs(this.height.range);
        final double pitch = Math.max(-range, Math.min(range, this.pitchFor(this.wanted)));
        final double raised = Math.toDegrees(pitch) * this.sense;
        if (upper != null && !this.height.isPlayers) {
            upper.steer(raised, timeStep);
        }

        if (tilt != null) {
            tilt.lead(this.order != null ? this.mostCyclic() > 0.0 : this.minds);
            if (this.order != null && !tilt.hasSignal()) {
                tilt.steer(upper == null && range > 0.0 ? raised : 0.0, this.mast.cross(this.order.turn(), new Vector3d()).mul(this.sense * Math.toDegrees(1.0)), timeStep);
            } else if (!tilt.hasSignal() && (this.minds || tilt.getMixing() != SwashplateBlockEntity.MixingMode.HOLD_ANGLE)) {
                // (the thrust is what the player made it if the thrust ring is the player's)
                final Vector3d cyclic = this.cyclic(link, link.force(), this.wanted, gameTime, timeStep);
                tilt.steer(upper == null && range > 0.0 ? raised : 0.0, cyclic, timeStep);
                this.follow(link, tilt, gameTime, timeStep);
            }
        }
        this.differ(timeStep);
    }

    /**
     * @param thrust thrust along the mast that is to lean [pN]
     * @return the cyclic pitch of the tilt ring that leans the disks as the force does [deg]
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
        return this.mast.cross(lead, new Vector3d()).mul(this.sense * Math.toDegrees(1.0) / AeroConfig.flapping());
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
            final double strength = 0.5 * (upper.sample.pitchTorque + this.repeated().sample.pitchTorque);
            difference = BladeElementModel.differentialFor(-upper.spin() * this.torque, strength, this.pitchOfAll(), LEAST_PITCH);
        }
        final double range = Math.abs(repeater.getRange());
        repeater.steer(Math.max(-range, Math.min(range, Math.toDegrees(difference) * upper.sense)), timeStep);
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
