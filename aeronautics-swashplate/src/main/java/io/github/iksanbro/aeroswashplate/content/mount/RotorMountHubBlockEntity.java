package io.github.iksanbro.aeroswashplate.content.mount;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.HingeKinematics;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkEnd;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkRegistry;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorColliders;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorDisk;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorRegistry;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingPlane;
import io.github.iksanbro.aeroswashplate.foundation.Blueprints;
import io.github.iksanbro.aeroswashplate.foundation.CopyMap;
import io.github.iksanbro.aeroswashplate.foundation.EarlyTicks;
import io.github.iksanbro.aeroswashplate.foundation.PlateLinks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * The turning hub of a rotor mount. Each of its four sides is a bearing that holds a blade (a sub-level of its own).
 * A pitch link from a connector on the blade sets the angle of that bearing: one degree of blade pitch per degree of
 * the ring of its rotor (another link keeps its length). The hub carries every blade along with itself in every
 * physics step, at the angle of its link; a blade without a link keeps its pitch.
 */
public class RotorMountHubBlockEntity extends SwivelBearingPlateBlockEntity {
    /**
     * A link can not turn a blade further than this [rad]
     */
    private static final double MAX_ANGLE = Math.toRadians(80.0);
    /**
     * How far the ring is moved, in thought, to find which way a link turns its blade [blocks]
     */
    private static final double SIGN_PROBE = 0.01;

    /**
     * How often a hub that was copied looks for its blades: in every tick at first, then twice a second. Some tools take their time to
     * put a craft together.
     */
    private static final int BLADE_SEARCHES = 30;
    private static final int QUICK_BLADE_SEARCHES = 10;
    /**
     * How far from its place the block next to the hub can be found [blocks]
     */
    private static final double MISPLACED = 0.35;
    /**
     * A rotor slower than this stands [m/s, rad/s]
     */
    private static final double STANDS = 0.01;

    private final EarlyTicks earlyTicks = new EarlyTicks();
    private final List<BladeHinge> hinges = new ArrayList<>();
    /**
     * The hinges as they were saved, until their blades are found (see {@link #findBlades}), and the body the hub was on then
     * ({@code null} if an older version saved them)
     */
    private final List<CompoundTag> saved = new ArrayList<>();
    private @Nullable UUID savedOn;
    private int bladeSearches;
    private long lastBladeSearch = Long.MIN_VALUE;
    /**
     * What the clients know of the blades
     */
    private List<BladeHinge.Shown> shown = List.of();
    /**
     * Whether the links of the blades have been found since the hub was loaded, and how often they were looked for
     */
    private boolean driversKnown;
    private int driverSearches;
    /**
     * The blades as a spinning disk (see {@link #updateBladeMass}): their mass [kpg], the height of their center of mass
     * above the hub center along the axis [m], their moment of inertia about the axis and about an axis across it
     * through that center, averaged over a turn [kpg m^2]
     */
    private double bladeMass;
    private double bladeHeight;
    private double bladeAxialInertia;
    private double bladeCrossInertia;
    /**
     * Half the sum over the blades of mass, distance of its center from its hinge and distance of the hinge from the axis
     * (see {@link RotorDisk#hubStiffness}) [kpg m^2]
     */
    private double bladeHubMoment;

    public RotorMountHubBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    public List<BladeHinge> getHinges() {
        this.findBlades();
        return Collections.unmodifiableList(this.hinges);
    }

    void setHinges(final List<BladeHinge> newHinges) {
        this.saved.clear();
        this.hinges.clear();
        this.hinges.addAll(newHinges);
        this.setChanged();
        this.takeUpBlades();
        this.findDrivers();
    }

    /**
     * Lets go of the blades (for disassembly) and hands their hinges over.
     */
    List<BladeHinge> takeHinges() {
        this.findBlades();
        final List<BladeHinge> taken = new ArrayList<>(this.hinges);
        this.saved.clear();
        this.hinges.clear();
        this.setChanged();
        return taken;
    }

    /**
     * Hangs the blades on their hinges again after the hub was loaded. The hinges know them by the ids of their bodies. In a copy of the
     * craft these are the blades of the original, if what made the copy does not know about hinges (or an older version of this mod
     * saved it): the hub must not touch them. Its own blades are where they belong, right at its sides.
     */
    private void findBlades() {
        if (this.saved.isEmpty() || !(this.getLevel() instanceof final ServerLevel level)) {
            return;
        }
        final long time = level.getGameTime();
        final ServerSubLevel rotor = this.rotor();
        if (rotor == null || time == this.lastBladeSearch) {
            return;
        }
        this.lastBladeSearch = time;
        final RotorBlockEntity mount = RotorRegistry.findByRotor(level, rotor.getUniqueId());
        final boolean search = mount != null && (this.bladeSearches < QUICK_BLADE_SEARCHES || time % 10 == 0);
        final boolean last = search && ++this.bladeSearches >= BLADE_SEARCHES;
        for (final CompoundTag tag : List.copyOf(this.saved)) {
            BladeHinge hinge = BladeHinge.load(tag, this.getBlockPos());
            final ServerSubLevel blade = hinge != null ? subLevel(level, hinge.blade) : null;
            final boolean wrong = blade != null && !hinge.fits(blade);
            if (hinge != null && (wrong || !rotor.getUniqueId().equals(this.savedOn))) {
                // (what an older version saved does not say on which body it was, but where)
                final boolean own = !wrong && this.savedOn == null && BladeHinge.isOf(tag, this.getBlockPos());
                if (!own || blade == null) {
                    final BladeHinge found = search ? this.findBlade(level, rotor, mount, hinge) : null;
                    if (found == null && !last) {
                        continue;
                    }
                    hinge = found != null ? found : own ? hinge : null;
                }
            }
            this.saved.remove(tag);
            if (hinge != null) {
                this.hinges.add(hinge);
                this.driversKnown = false;
                this.driverSearches = 0;
            }
            this.setChanged();
        }
    }

    /**
     * @return the hinge with the blade that is at its side of the hub on it, if there is one
     */
    private @Nullable BladeHinge findBlade(final ServerLevel level, final ServerSubLevel rotor, final RotorBlockEntity mount,
                                           final BladeHinge hinge) {
        final ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return null;
        }
        final SubLevel craft = Sable.HELPER.getContaining(mount);
        final Vector3d out = rotor.logicalPose().transformNormal(normal(hinge.side));
        final Vector3d at = rotor.logicalPose().transformPosition(new Vector3d(hinge.rotorAnchor).fma(0.5, normal(hinge.side)));
        BladeHinge best = null;
        double nearest = MISPLACED;
        for (final SubLevel body : container.getAllSubLevels()) {
            if (body == rotor || body == craft || body.isRemoved()) {
                continue;
            }
            // the side points the same way for both: the blade only turns about it
            final Vector3d there = body.logicalPose().transformPositionInverse(new Vector3d(at));
            final BlockPos home = BlockPos.containing(there.x, there.y, there.z);
            final double distance = there.distance(home.getX() + 0.5, home.getY() + 0.5, home.getZ() + 0.5);
            if (distance < nearest && body.logicalPose().transformNormal(normal(hinge.side)).dot(out) > 0.95
                    && Sable.HELPER.getContaining(level, home) == body && !level.getBlockState(home).isAir()
                    && !this.isBladeOfAnother(level, body.getUniqueId())) {
                nearest = distance;
                best = hinge.withBlade(body.getUniqueId(), this.getBlockPos(), home);
            }
        }
        return best;
    }

    private boolean isBladeOfAnother(final Level level, final UUID body) {
        for (final RotorBlockEntity bearing : RotorRegistry.bearings(level)) {
            final RotorMountHubBlockEntity hub = bearing instanceof final RotorMountBlockEntity mount ? mount.getHub() : null;
            if (hub != null && hub != this && hub.hinges.stream().anyMatch(hinge -> hinge.blade.equals(body))) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        this.registerAsActor();
    }

    /**
     * Called by the mount in every tick of its own: does the tick of a hub that the level does not tick yet, because it
     * was just loaded (see {@link EarlyTicks}).
     */
    void tickEarly() {
        if (this.level != null && !this.isRemoved()) {
            this.earlyTicks.tickEarly(this.level.getGameTime(), () -> {
                this.registerAsActor();
                this.tick();
            });
        }
    }

    /**
     * The hub drives the rotor: in every physics step it has the mount set the servo that holds the rotor at the angle
     * of the shaft. Sable gives those steps only to block entities it knows of, and it learns of them when their block
     * is set; a plot loaded again (chunk unloaded and loaded, the world loaded) sets its blocks before their block
     * entities exist, so the hub was forgotten and the rotor never turned again.
     */
    private void registerAsActor() {
        EarlyTicks.registerActor(this);
    }

    @Override
    public void tick() {
        this.earlyTicks.ticked();
        super.tick();
        final Level level = this.getLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        if (PlateLinks.isStray(this)) {
            // a clone (see there): the blades hang on the hub it was made from
            this.hinges.clear();
            this.saved.clear();
            return;
        }
        if (level.getGameTime() % 10 == 0) {
            this.registerAsActor();
        }
        this.findBlades();
        if (level.getGameTime() % 10 == 0) {
            this.showBlades(level.getGameTime());
        }
        if (this.hinges.isEmpty()) {
            this.bladeMass = 0.0;
            return;
        }
        this.takeUpBlades();
        this.updateBladeMass(level);
        // (just loaded: at once, else the blades would stand without pitch until the next look for their links)
        if (!this.driversKnown || level.getGameTime() % 10 == 0) {
            this.findDrivers();
        }
    }

    /**
     * The blades as the craft feels them: a disk spinning about the axis of the hub, with the mass of the blades (as they
     * stand with no pitch). The blades are carried along by the hub, not simulated, so their mass and their spin go to
     * the craft (see {@link RotorMountBlockEntity}).
     */
    private void updateBladeMass(final Level level) {
        final Vector3d axis = normal(this.getBlockState().getValue(SwivelBearingPlateBlock.FACING));
        final Vector3d hubCenter = new Vector3d(this.getBlockPos().getX() + 0.5, this.getBlockPos().getY() + 0.5,
                this.getBlockPos().getZ() + 0.5);
        double mass = 0.0;
        double height = 0.0;
        final List<Vector3d> offsets = new ArrayList<>();
        final List<MassData> masses = new ArrayList<>();
        double hubMoment = 0.0;
        for (final BladeHinge hinge : this.hinges) {
            final ServerSubLevel blade = subLevel(level, hinge.blade);
            final MassData data = blade != null ? blade.getMassTracker() : null;
            final Vector3dc com = data != null ? data.getCenterOfMass() : null;
            if (com == null || !(data.getMass() > 0.0)) {
                continue;
            }
            // the blade's center of mass from the hub center, in the frame of the hub: the frames are alike at angle 0
            final Vector3d offset = new Vector3d(com).sub(hinge.bladeAnchor).add(hinge.rotorAnchor).sub(hubCenter);
            mass += data.getMass();
            height += data.getMass() * offset.dot(axis);
            offsets.add(offset);
            masses.add(data);
            final Vector3d out = normal(hinge.side);
            final double arm = new Vector3d(hinge.rotorAnchor).sub(hubCenter).dot(out);
            hubMoment += 0.5 * data.getMass() * arm * Math.max(0.0, offset.dot(out) - arm);
        }
        this.bladeHubMoment = hubMoment;
        if (!(mass > 0.0)) {
            this.bladeMass = 0.0;
            return;
        }
        height /= mass;
        double axial = 0.0;
        double cross = 0.0;
        final Vector3d turned = new Vector3d();
        for (int i = 0; i < masses.size(); i++) {
            final MassData data = masses.get(i);
            final double m = data.getMass();
            final Vector3d offset = offsets.get(i);
            final double along = offset.dot(axis);
            final double radial2 = offset.lengthSquared() - along * along;
            final Matrix3dc tensor = data.getInertiaTensor();
            final double own = tensor.transform(new Vector3d(axis), turned).dot(axis);
            final double trace = tensor.m00() + tensor.m11() + tensor.m22();
            axial += own + m * radial2;
            // about an axis across the rotor through the center of mass, averaged over the angle it turns
            final double up = along - height;
            cross += 0.5 * (trace - own) + m * (up * up + 0.5 * radial2);
        }
        this.bladeMass = mass;
        this.bladeHeight = height;
        this.bladeAxialInertia = axial;
        this.bladeCrossInertia = cross;
    }

    /**
     * @return the mass of the blades [kpg], 0 if none are loaded
     */
    public double getBladeMass() {
        return this.bladeMass;
    }

    /**
     * @return the height of the center of mass of the blades above the hub center, along the axis [m]
     */
    public double getBladeHeight() {
        return this.bladeHeight;
    }

    /**
     * @return the moment of inertia of the blades about the rotor axis [kpg m^2]
     */
    public double getBladeAxialInertia() {
        return this.bladeAxialInertia;
    }

    /**
     * @return how hard the pull of the blades outwards turns the craft after their disk, over the square of the speed (see
     * {@link RotorDisk#hubStiffness}) [kpg m^2]
     */
    public double getBladeHubMoment() {
        return this.bladeHubMoment;
    }

    /**
     * @return the moment of inertia of the blades about an axis across the rotor through their center of mass,
     * averaged over a turn [kpg m^2]
     */
    public double getBladeCrossInertia() {
        return this.bladeCrossInertia;
    }

    private @Nullable ServerSubLevel rotor() {
        return Sable.HELPER.getContaining(this) instanceof final ServerSubLevel rotor && !rotor.isRemoved() ? rotor : null;
    }

    private static @Nullable ServerSubLevel subLevel(final Level level, final UUID id) {
        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        return container != null && container.getSubLevel(id) instanceof final ServerSubLevel subLevel && !subLevel.isRemoved()
                ? subLevel : null;
    }

    /**
     * Finds the bodies of the blades, after assembly and whenever they are loaded again, and lets the engine know that they are carried:
     * no joint has to hold them or to keep them from touching the hub and the craft (see {@link RotorColliders} and
     * {@link #holdBlades}).
     */
    private void takeUpBlades() {
        final ServerSubLevel rotor = this.rotor();
        if (rotor == null || !(this.getLevel() instanceof final ServerLevel level)) {
            return;
        }
        for (final BladeHinge hinge : this.hinges) {
            final ServerSubLevel blade = subLevel(level, hinge.blade);
            hinge.body = blade != null && blade != rotor && hinge.fits(blade) ? blade : null;
            if (hinge.body != null) {
                RotorColliders.carry(level, hinge.body);
            }
        }
    }

    /**
     * Finds what the links of the blades end on, and for every blade the one that turns it.
     */
    private void findDrivers() {
        final Level level = this.getLevel();
        if (level == null) {
            return;
        }
        final ServerSubLevel rotor = this.rotor();
        final RotorBlockEntity mount = rotor != null ? RotorRegistry.findByRotor(level, rotor.getUniqueId()) : null;
        boolean all = mount != null;
        for (final BladeHinge hinge : this.hinges) {
            hinge.driver = null;
            hinge.driverLink = null;
            hinge.driverEnd = null;
            hinge.ring = null;
            hinge.linkTime = Long.MIN_VALUE;
            final ServerSubLevel blade = subLevel(level, hinge.blade);
            if (blade == null) {
                all = false;
                continue;
            }
            double best = Double.NEGATIVE_INFINITY;
            for (final PlotChunkHolder holder : blade.getPlot().getLoadedChunks()) {
                for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                    if (!(blockEntity instanceof final LinkConnectorBlockEntity connector) || connector.isRemoved()) {
                        continue;
                    }
                    for (final Link link : List.copyOf(connector.getLinks())) {
                        final BlockEntity other = mount != null ? this.farEnd(level, mount, hinge, connector, link) : connector.resolve(link);
                        all &= other != null;
                        // a link to another point of the same blade can not turn it
                        if (other == null || Sable.HELPER.getContaining(other) == blade) {
                            continue;
                        }
                        final double rank = this.rank(hinge, connector, other);
                        if (rank > best) {
                            best = rank;
                            hinge.driver = connector;
                            hinge.driverLink = link;
                            hinge.driverEnd = other;
                        }
                    }
                }
            }
        }
        // (a link whose other end is gone or not loaded is not looked for in every tick for ever)
        this.driversKnown = all || ++this.driverSearches >= 20;
    }

    /**
     * A blade can have several links, but only one of them can turn it. It has to be the same one on all blades of the rotor and in every
     * copy of the craft: a link to a ring of this rotor goes first, then the one next to the root of the blade, on the same edge.
     *
     * @return the higher, the sooner the link turns the blade
     */
    private double rank(final BladeHinge hinge, final LinkConnectorBlockEntity connector, final BlockEntity end) {
        final Vector3d from = new Vector3d(connector.getBlockPos().getX(), connector.getBlockPos().getY(), connector.getBlockPos().getZ())
                .sub(hinge.bladeHome.getX(), hinge.bladeHome.getY(), hinge.bladeHome.getZ());
        final Vector3d axis = normal(this.getBlockState().getValue(SwivelBearingPlateBlock.FACING));
        final double along = from.dot(new Vector3d(axis).cross(normal(hinge.side)));
        return (this.ringOfThisRotor(end) != null ? 1024.0 : 0.0) - Math.abs(from.x) - Math.abs(from.y) - Math.abs(from.z)
                + 0.25 * along + 0.0625 * from.dot(axis);
    }

    /**
     * What a link of a blade ends on. Where the connector was when the blade was a part of the craft tells, not the id the link has: a
     * copy of the craft can have the ids of the original (made by an older version of this mod, or by something that does not know about
     * links), and its blades would hang on the rings of the original. Such a link is set right.
     */
    private @Nullable BlockEntity farEnd(final Level level, final RotorBlockEntity mount, final BladeHinge hinge,
                                         final LinkConnectorBlockEntity connector, final Link link) {
        final SubLevel craft = Sable.HELPER.getContaining(mount);
        // (the blocks of the craft, the rotor and the blade faced the same way when the rotor was assembled; those of the craft may have been
        // turned since)
        final Rotation turned = mount.turnedSinceAssembly();
        final BlockPos built = mount.getBlockPos().offset(connector.getBlockPos().subtract(hinge.bladeHome).relative(hinge.side).rotate(turned));
        final BlockPos there = built.offset(link.other().offset().rotate(turned));
        if (link.other().kind() == LinkEnd.Kind.CONNECTOR) {
            final BlockEntity named = connector.resolve(link);
            return named != null ? named : this.findPartner(level, mount, hinge, connector, link, there);
        }
        if (level.isLoaded(there) && level.getBlockEntity(there) instanceof final RingBlockEntity ring
                && Sable.HELPER.getContaining(ring) == craft) {
            connector.join(link, ring, link.other().offset());
            return ring;
        }
        final BlockEntity named = connector.resolve(link);
        if (named != null && Sable.HELPER.getContaining(named) == craft) {
            // made while the rotor was assembled
            connector.join(link, named, named.getBlockPos().subtract(built).rotate(back(turned)));
            return named;
        }
        final Vector3d anchor = LinkManager.connectorWorld(connector, false);
        RingBlockEntity best = null;
        double off = named == null ? 1.0 : 0.0;
        for (final RingBlockEntity ring : LinkRegistry.rings(level)) {
            if (ring.findBearing() != mount || anchor == null) {
                continue;
            }
            if (link.other().id().equals(ring.formerLinkPointId())) {
                best = ring;
                break;
            }
            // nothing is known of the ring but how long the link to it is
            final double change = Math.abs(LinkManager.reach(connector, ring) - link.length());
            if (change < off) {
                off = change;
                best = ring;
            }
        }
        if (best == null) {
            return named;
        }
        connector.join(link, best, best.getBlockPos().subtract(built).rotate(back(turned)));
        return best;
    }

    private static Rotation back(final Rotation turned) {
        return switch (turned) {
            case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            default -> turned;
        };
    }

    /**
     * The other end of a link from a blade to a connector on the craft or on another blade of this hub, in a copy where the two do not know
     * each other by their ids any more.
     *
     * @param there where it was when the blades were a part of the craft
     */
    private @Nullable BlockEntity findPartner(final Level level, final RotorBlockEntity mount, final BladeHinge hinge,
                                              final LinkConnectorBlockEntity connector, final Link link, final BlockPos there) {
        LinkConnectorBlockEntity partner = partnerAt(level, there, Sable.HELPER.getContaining(mount), link);
        for (final BladeHinge other : this.hinges) {
            if (partner == null && other != hinge) {
                partner = partnerAt(level, there.subtract(mount.getBlockPos().relative(other.side)).offset(other.bladeHome), subLevel(level, other.blade), link);
            }
        }
        if (partner != null) {
            connector.join(link, partner, link.other().offset());
        }
        return partner;
    }

    private static @Nullable LinkConnectorBlockEntity partnerAt(final Level level, final BlockPos at, @Nullable final SubLevel body, final Link link) {
        return level.isLoaded(at) && level.getBlockEntity(at) instanceof final LinkConnectorBlockEntity partner && partner.hasLink(link.linkId())
                && Sable.HELPER.getContaining(partner) == body ? partner : null;
    }

    /**
     * The ring on the shaft of this rotor as it stands at one moment, for all blades that hang on it.
     *
     * @param twist how far the rotor has turned [rad], see {@link RingBlockEntity#rotorTwist}
     */
    private record RingNow(RingBlockEntity ring, double twist, RingPlane plane) {

        static RingNow of(final RingBlockEntity ring) {
            return new RingNow(ring, ring.rotorTwist(false), ring.plane(1.0f));
        }

        /**
         * @param azimuth where on the turning ring, at rotor twist 0 [rad]
         * @return the pitch the ring gives there [rad]
         */
        double pitchAt(final double azimuth) {
            return this.plane.at(this.ring.ringDirection(azimuth + this.twist)) / RingBlockEntity.RING_ARM;
        }
    }

    /**
     * What the link of a blade to the ring of this rotor does to it. It gives the blade exactly the pitch of the ring at the blade (one
     * degree of blade pitch per degree of the ring, zero with the ring where it was built), whatever the length and slant of the link and
     * whichever edge it is on: every rotor follows its ring alike, the two rotors of a coaxial pair get the same pitch. Which way the blade
     * turns when the ring rises comes from the link.
     * <p>
     * The ring is read where the blade is, not where the link ends on it: a link from a connector beside the blade ends some way round the
     * ring (about 27 degrees for one at the tip, one block to the side), the other way round on the mirrored upper rotor of a coaxial pair.
     * Its cyclic pitch was turned by that, one way for the lower rotor and the other way for the upper one: the craft tilted to the side of
     * where it was steered, and the two rotors no longer cancelled each other's torque. A real rotor has its pitch horns placed so that this
     * phase comes out right; here it always does.
     */
    private void measureLink(final BladeHinge hinge) {
        final LinkConnectorBlockEntity driver = hinge.driver;
        final Link link = hinge.link();
        final RingBlockEntity ring = link != null ? this.ringOfThisRotor(hinge.driverEnd) : null;
        final RotorBlockEntity mount = ring != null ? ring.findBearing() : null;
        hinge.ring = null;
        if (mount == null) {
            return;
        }
        final Quaterniondc mastTurn = mount.mastTurn();
        final Vector3d normal = normal(hinge.side);
        final Vector3d radial = mastTurn.transform(normal, new Vector3d());
        final Vector3d connector = connectorAtRest(hinge, driver);
        final Vector3d target = ring.ringPointInRotor(azimuthOf(driver, link, ring), this.getBlockPos());
        if (target == null) {
            return;
        }
        final Vector3d towards = mastTurn.transformInverse(normal(ring.towardsRotor()));
        final double up = HingeKinematics.solve(hinge.rotorAnchor, normal, connector,
                new Vector3d(target).fma(SIGN_PROBE, towards), link.length(), hinge.angle);
        final double down = HingeKinematics.solve(hinge.rotorAnchor, normal, connector,
                new Vector3d(target).fma(-SIGN_PROBE, towards), link.length(), hinge.angle);
        hinge.ring = ring;
        hinge.azimuth = Math.atan2(radial.dot(ring.ringDirection(Math.PI / 2.0)), radial.dot(ring.ringDirection(0.0)));
        hinge.sense = Math.abs(up - down) < 1.0e-9 ? 0.0 : Math.signum(up - down);
        this.findEdge(hinge, connector, mount);
    }

    /**
     * @return where the linked connector would be with the blade at angle 0, in the frame of the rotor
     */
    private static Vector3d connectorAtRest(final BladeHinge hinge, final LinkConnectorBlockEntity driver) {
        return driver.anchorLocal().sub(hinge.bladeAnchor).add(hinge.rotorAnchor);
    }

    /**
     * Notes whether the connector is on the edge of the blade that leads while the rotor turns. That is known only then: the last one is kept
     * while the rotor stands (and after loading).
     *
     * @param connector see {@link #connectorAtRest}
     */
    private void findEdge(final BladeHinge hinge, final Vector3dc connector, @Nullable final RotorBlockEntity mount) {
        if (mount == null || Math.abs(mount.getRotorRpm()) < 1.0
                || !this.getBlockState().hasProperty(SwivelBearingPlateBlock.FACING)) {
            return;
        }
        final Direction facing = this.getBlockState().getValue(SwivelBearingPlateBlock.FACING);
        // the way the blade moves: right-handed about the facing at positive rpm
        final Vector3d motion = normal(facing).cross(normal(hinge.side)).mul(Math.signum(mount.getRotorRpm()));
        final double offset = new Vector3d(connector).sub(hinge.rotorAnchor).dot(motion);
        if (Math.abs(offset) > 0.05) {
            hinge.edge = (byte) (offset > 0.0 ? 1 : -1);
        }
    }

    /**
     * @param end what a link of a blade ends on
     * @return that, if it is a ring on the shaft of this rotor
     */
    private @Nullable RingBlockEntity ringOfThisRotor(@Nullable final BlockEntity end) {
        if (end instanceof final RingBlockEntity ring) {
            final RotorBlockEntity bearing = ring.findBearing();
            if (bearing != null && this.isRotorOf(bearing)) {
                return ring;
            }
        }
        return null;
    }

    /**
     * @return where on the turning ring the link ends [rad]
     */
    private static double azimuthOf(final LinkConnectorBlockEntity driver, final Link link, final RingBlockEntity ring) {
        final double azimuth = link.other().azimuth();
        if (!Double.isNaN(azimuth)) {
            return azimuth;
        }
        final Vector3d anchor = LinkManager.connectorWorld(driver, false);
        return anchor != null ? ring.azimuthTowards(anchor) : 0.0;
    }

    private boolean isRotorOf(final RotorBlockEntity bearing) {
        final ServerSubLevel rotor = this.rotor();
        return rotor != null && bearing.isAssembled() && rotor.getUniqueId().equals(bearing.getSubLevelID());
    }

    /**
     * Turns every linked blade to where its link puts it as the rotor and the ring stand now. A pitch link is a rigid rod: the blade stands at
     * the angle of the link ({@link #holdBlades} sets it there).
     */
    void updateHinges() {
        final Level level = this.getLevel();
        final ServerSubLevel rotor = this.rotor();
        if (level == null || rotor == null || this.hinges.isEmpty()) {
            return;
        }
        // How the links are built is looked at once in a tick. (First for all of them: a repeater ring goes by the edges they are on.)
        final long time = level.getGameTime();
        for (final BladeHinge hinge : this.hinges) {
            if (hinge.driverEnd != null && hinge.driverEnd.isRemoved()) {
                hinge.driver = null;
                hinge.driverLink = null;
                hinge.driverEnd = null;
                hinge.ring = null;
                this.driversKnown = false;
            }
            if (hinge.linkTime != time) {
                hinge.linkTime = time;
                this.measureLink(hinge);
            }
        }
        RingNow now = null;
        for (final BladeHinge hinge : this.hinges) {
            if (hinge.body() == null) {
                hinge.driven = false;
                continue;
            }
            final Link link = hinge.link();
            double angle = Double.NaN;
            boolean driven = false;
            if (link != null && hinge.ring != null) {
                if (now == null || now.ring() != hinge.ring) {
                    now = RingNow.of(hinge.ring);
                }
                angle = hinge.sense * now.pitchAt(hinge.azimuth);
                driven = true;
            } else if (link != null) {
                final Vector3d target = LinkManager.otherEndWorld(hinge.driver, link, hinge.driverEnd, false);
                if (target != null) {
                    final Vector3d connector = connectorAtRest(hinge, hinge.driver);
                    this.findEdge(hinge, connector, RotorRegistry.findByRotor(level, rotor.getUniqueId()));
                    angle = HingeKinematics.solve(hinge.rotorAnchor, normal(hinge.side), connector,
                            rotor.logicalPose().transformPositionInverse(target), link.length(), hinge.angle);
                    driven = true;
                }
            }
            if (!driven) {
                hinge.edge = 0;
            } else if (Double.isFinite(angle)) {
                hinge.angle = Math.max(-MAX_ANGLE, Math.min(MAX_ANGLE, angle));
            }
            hinge.driven = driven;
        }
    }

    /**
     * @return the angle the blade really is at, from the poses [rad], or NaN if it is not loaded
     */
    public double measuredAngle(final BladeHinge hinge) {
        final Level level = this.getLevel();
        final SubLevel rotor = Sable.HELPER.getContaining(this);
        final SubLevelContainer container = level != null ? SubLevelContainer.getContainer(level) : null;
        final SubLevel blade = container != null ? container.getSubLevel(hinge.blade) : null;
        if (rotor == null || blade == null) {
            return Double.NaN;
        }
        final Quaterniond relative = new Quaterniond(rotor.logicalPose().orientation()).conjugate()
                .mul(blade.logicalPose().orientation());
        final Vector3d normal = normal(hinge.side);
        final double along = relative.x * normal.x + relative.y * normal.y + relative.z * normal.z;
        return 2.0 * Math.atan2(along, relative.w);
    }

    /**
     * Carries every blade along with the rotor, once per physics step, where its link (or, for a free blade, its own
     * pitch) puts it.
     * <p>
     * The blades are bodies of their own, but no joint of the physics engine holds them. In one physics step a blade goes straight on
     * while the hub turns, and a joint would pull it back onto its circle in the next step. At high speed (from about 100 RPM at
     * Sable's two steps per tick) such pulls no longer cancel out: they turned the rotor about its axis a little, a little differently
     * for every rotor, and the two rotors of a coaxial pair stopped cancelling each other's torque, most of all with little pitch, when
     * the air hardly damps the turning of the craft (at 256 RPM it spun the craft once a second). So the blades are set where the hub
     * holds them, moving with it, after every step. What they weigh and do to the craft is added by the rotor (see {@link BladeMass} and
     * {@link RotorBlockEntity}).
     */
    void holdBlades() {
        final ServerSubLevel rotor = this.rotor();
        if (rotor == null || this.hinges.isEmpty()) {
            return;
        }
        final Pose3d rotorPose = rotor.logicalPose();
        final Vector3dc rotorCom = rotor.getMassTracker().getCenterOfMass();
        if (rotorCom == null) {
            return;
        }
        final Vector3d center = rotorPose.transformPosition(new Vector3d(rotorCom));
        // how the rotor moves now: the blades go along with exactly that
        final RigidBodyHandle rotorBody = RigidBodyHandle.of(rotor);
        if (rotorBody == null) {
            return;
        }
        final Vector3d linear = rotorBody.getLinearVelocity(new Vector3d());
        final Vector3d angular = rotorBody.getAngularVelocity(new Vector3d());
        final boolean standing = linear.lengthSquared() < STANDS * STANDS && angular.lengthSquared() < STANDS * STANDS;
        for (final BladeHinge hinge : this.hinges) {
            final ServerSubLevel blade = hinge.body();
            final RigidBodyHandle body = blade != null ? RigidBodyHandle.of(blade) : null;
            final Vector3dc com = blade != null ? blade.getMassTracker().getCenterOfMass() : null;
            if (body == null || com == null) {
                continue;
            }
            final double angle = hinge.driven ? hinge.angle : this.measuredAngle(hinge);
            if (Double.isNaN(angle)) {
                continue;
            }
            // the blade where its bearing holds it: hinged on the rotor, turned by its pitch
            final Quaterniond turn = new Quaterniond().fromAxisAngleRad(normal(hinge.side), angle);
            final Vector3d position = new Vector3d(blade.logicalPose().rotationPoint()).sub(hinge.bladeAnchor);
            turn.transform(position).add(hinge.rotorAnchor);
            rotorPose.transformPosition(position);
            final Quaterniond orientation = new Quaterniond(rotorPose.orientation()).mul(turn);
            if (standing) {
                // where a body is set anew, the engine wakes everything around it, and what is woken all the time never comes to
                // rest: the blades of a rotor that stands are left alone as long as they are in their place
                if (!isAt(blade.logicalPose(), position, orientation)) {
                    body.teleport(position, orientation);
                }
                stop(body);
                continue;
            }
            body.teleport(position, orientation);

            // moving with the rotor at its place
            final Vector3d place = blade.logicalPose().transformPosition(new Vector3d(com));
            final Vector3d wantLinear = new Vector3d(angular).cross(place.sub(center)).add(linear);
            body.addLinearAndAngularVelocity(wantLinear.sub(body.getLinearVelocity(new Vector3d())),
                    new Vector3d(angular).sub(body.getAngularVelocity(new Vector3d())));
        }
    }

    private static void stop(final RigidBodyHandle body) {
        final Vector3d linear = body.getLinearVelocity(new Vector3d());
        final Vector3d angular = body.getAngularVelocity(new Vector3d());
        if (linear.lengthSquared() > 0.0 || angular.lengthSquared() > 0.0) {
            body.addLinearAndAngularVelocity(linear.negate(), angular.negate());
        }
    }

    /**
     * @return whether a body is at a place, as exactly as the engine knows places (it has numbers of 32 bits: thousands of blocks from the
     * middle of the world only a millimeter or two)
     */
    private static boolean isAt(final Pose3d pose, final Vector3dc position, final Quaterniondc orientation) {
        final Vector3dc at = pose.position();
        final double far = Math.max(Math.abs(at.x()), Math.max(Math.abs(at.y()), Math.abs(at.z())));
        final double exact = 1.0e-4 + 4.0 * Math.ulp((float) far);
        final Quaterniondc turned = pose.orientation();
        final double alike = turned.x() * orientation.x() + turned.y() * orientation.y() + turned.z() * orientation.z()
                + turned.w() * orientation.w();
        return at.distanceSquared(position) <= exact * exact
                && alike * alike > (1.0 - 1.0e-9) * turned.lengthSquared() * orientation.lengthSquared();
    }

    /**
     * @return whether the blade is held by a link; then its hinge and the turn the link holds it at, relative to the
     * rotor (see {@code RotorBlockEntity#idealBladeFrame})
     */
    boolean idealBladeFrame(final UUID blade, final Vector3d rotorAnchorOut, final Vector3d bladeAnchorOut,
                            final Quaterniond rotationOut) {
        for (final BladeHinge hinge : this.hinges) {
            if (hinge.blade.equals(blade)) {
                if (!hinge.driven) {
                    return false;
                }
                rotorAnchorOut.set(hinge.rotorAnchor);
                bladeAnchorOut.set(hinge.bladeAnchor);
                rotationOut.fromAxisAngleRad(normal(hinge.side), hinge.angle);
                return true;
            }
        }
        return false;
    }

    static Vector3d normal(final Direction side) {
        return new Vector3d(side.getStepX(), side.getStepY(), side.getStepZ());
    }

    // ------------------------------------------------------------------------------------------------------------

    @Override
    public Iterable<SubLevel> sable$getConnectionDependencies() {
        final List<SubLevel> dependencies = new ArrayList<>();
        final Iterable<SubLevel> parent = super.sable$getConnectionDependencies();
        if (parent != null) {
            parent.forEach(dependencies::add);
        }
        final Level level = this.getLevel();
        final SubLevelContainer container = level != null ? SubLevelContainer.getContainer(level) : null;
        if (container != null) {
            for (final BladeHinge hinge : this.getHinges()) {
                final SubLevel blade = container.getSubLevel(hinge.blade);
                if (blade != null && !blade.isRemoved()) {
                    dependencies.add(blade);
                }
            }
        }
        return dependencies.isEmpty() ? null : dependencies;
    }

    /**
     * Tells the clients what the goggles show of the blades, if it is something else than before. The pitch of a blade goes up and down in
     * every turn of a rotor with a tilted ring: a small difference can wait.
     */
    private void showBlades(final long time) {
        final double most = Math.toRadians(time % 60 == 0 ? 0.05 : 0.5);
        boolean news = this.shown.size() != this.hinges.size();
        for (int i = 0; i < this.hinges.size() && !news; i++) {
            news = !this.shown.get(i).isLike(this.hinges.get(i), most);
        }
        if (news) {
            this.shown = this.hinges.stream().map(BladeHinge::shown).toList();
            this.sendData();
        }
    }

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        final ListTag list = new ListTag();
        for (final BladeHinge hinge : this.hinges) {
            list.add(hinge.save(clientPacket));
        }
        UUID body = null;
        if (!clientPacket && !this.saved.isEmpty()) {
            // not all blades are found yet: the next time all of them are looked for again
            this.saved.forEach(hinge -> list.add(hinge.copy()));
            body = this.savedOn;
        } else if (this.getLevel() != null && Sable.HELPER.getContaining(this) instanceof final SubLevel rotor) {
            body = rotor.getUniqueId();
        }
        tag.put("BladeHinges", list);
        if (body != null && !list.isEmpty()) {
            tag.putUUID("Rotor", body);
        }
        final CopyMap blueprint = clientPacket ? null : Blueprints.saving();
        if (blueprint != null) {
            copied(tag, blueprint);
        }
    }

    /**
     * Gives the data of a hub that is copied the blades of the copy. The ones that are not copied along are left out.
     *
     * @return the same data
     */
    public static CompoundTag copied(final CompoundTag tag, final CopyMap copy) {
        final UUID rotor = tag.hasUUID("Rotor") ? copy.body(tag.getUUID("Rotor")) : null;
        if (rotor != null) {
            tag.putUUID("Rotor", rotor);
            tag.getList("BladeHinges", Tag.TAG_COMPOUND).removeIf(hinge -> !BladeHinge.copied((CompoundTag) hinge, copy));
        }
        // (else an older version saved it: the hub finds its blades by itself)
        return tag;
    }

    @Override
    protected void read(final CompoundTag from, final HolderLookup.Provider registries, final boolean clientPacket) {
        final CopyMap copy = clientPacket ? null : Blueprints.placing();
        final CompoundTag tag = copy != null ? copied(from.copy(), copy) : from;
        super.read(tag, registries, clientPacket);
        if (clientPacket && !tag.contains("BladeHinges")) {
            return;
        }
        this.hinges.clear();
        this.saved.clear();
        this.bladeSearches = 0;
        this.driversKnown = false;
        this.driverSearches = 0;
        this.savedOn = tag.hasUUID("Rotor") ? tag.getUUID("Rotor") : null;
        for (final Tag element : tag.getList("BladeHinges", Tag.TAG_COMPOUND)) {
            final CompoundTag hinge = (CompoundTag) element;
            if (!clientPacket) {
                this.saved.add(hinge.copy());
            } else if (BladeHinge.load(hinge, this.getBlockPos()) instanceof final BladeHinge loaded) {
                this.hinges.add(loaded);
            }
        }
    }
}
