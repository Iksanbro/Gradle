package io.github.iksanbro.aeroswashplate.content.mount;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.constraint.FreeConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.FreeConstraintHandle;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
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
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorRegistry;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.EarlyTicks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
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

    private final EarlyTicks earlyTicks = new EarlyTicks();
    private final List<BladeHinge> hinges = new ArrayList<>();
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
     * (see {@link io.github.iksanbro.aeroswashplate.content.rotor.RotorDisk#hubStiffness}) [kpg m^2]
     */
    private double bladeHubMoment;

    public RotorMountHubBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    public List<BladeHinge> getHinges() {
        return Collections.unmodifiableList(this.hinges);
    }

    void setHinges(final List<BladeHinge> newHinges) {
        this.removeHandles();
        this.hinges.clear();
        this.hinges.addAll(newHinges);
        this.setChanged();
        this.ensureHinges();
        this.findDrivers();
    }

    /**
     * Detaches the blades (for disassembly) and hands their hinges over.
     */
    List<BladeHinge> takeHinges() {
        this.removeHandles();
        final List<BladeHinge> taken = new ArrayList<>(this.hinges);
        this.hinges.clear();
        this.setChanged();
        return taken;
    }

    private void removeHandles() {
        for (final BladeHinge hinge : this.hinges) {
            hinge.removeHandle();
        }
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
        if (level.getGameTime() % 10 == 0) {
            this.registerAsActor();
        }
        if (this.hinges.isEmpty()) {
            this.bladeMass = 0.0;
            return;
        }
        this.ensureHinges();
        this.updateBladeMass(level);
        // (just loaded: at once, else the blades would stand without pitch until the next look for their links)
        if (!this.driversKnown || level.getGameTime() % 10 == 0) {
            this.findDrivers();
        }
        if (level.getGameTime() % 10 == 0) {
            // for the goggles
            this.sendData();
        }
    }

    @Override
    public void invalidate() {
        this.removeHandles();
        super.invalidate();
    }

    @Override
    public void remove() {
        this.removeHandles();
        super.remove();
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
     * {@link io.github.iksanbro.aeroswashplate.content.rotor.RotorDisk#hubStiffness}) [kpg m^2]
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
     * (Re)creates the bearing constraints, after assembly and whenever the blades are loaded again.
     */
    private void ensureHinges() {
        if (!(this.getLevel() instanceof final ServerLevel level)) {
            return;
        }
        final ServerSubLevel rotor = this.rotor();
        final ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (rotor == null || container == null) {
            return;
        }
        final PhysicsPipeline pipeline = container.physicsSystem().getPipeline();
        final RotorBlockEntity bearing = RotorRegistry.findByRotor(level, rotor.getUniqueId());
        final ServerSubLevel craft = bearing != null && Sable.HELPER.getContaining(bearing) instanceof final ServerSubLevel found
                && !found.isRemoved() && found != rotor ? found : null;
        for (final BladeHinge hinge : this.hinges) {
            ensureCraftHandle(pipeline, level, hinge, craft, bearing);
            if (hinge.handle != null && hinge.handle.isValid()) {
                continue;
            }
            final ServerSubLevel blade = subLevel(level, hinge.blade);
            if (blade == null || blade == rotor) {
                continue;
            }
            // The blade is carried along by the hub in every physics step (see holdBlades): the bearing only keeps the
            // two from touching. A rotating joint pulling the blade back onto its circle in every step turned the
            // rotor about its axis at high speed (see holdBlades).
            final FreeConstraintHandle handle = pipeline.addConstraint(rotor, blade, new FreeConstraintConfiguration(
                    new Vector3d(hinge.rotorAnchor), new Vector3d(hinge.bladeAnchor), new Quaterniond()));
            if (handle != null) {
                handle.setContactsEnabled(false);
                hinge.handle = handle;
            }
        }
    }

    /**
     * Keeps a blade from touching the craft its rotor is mounted on, see {@link BladeHinge#craftHandle}.
     */
    private static void ensureCraftHandle(final PhysicsPipeline pipeline, final ServerLevel level, final BladeHinge hinge,
                                          @Nullable final ServerSubLevel craft, @Nullable final RotorBlockEntity bearing) {
        final UUID craftId = craft != null ? craft.getUniqueId() : null;
        if (hinge.craftHandle != null && hinge.craftHandle.isValid() && java.util.Objects.equals(craftId, hinge.craft)) {
            return;
        }
        hinge.removeCraftHandle();
        final ServerSubLevel blade = subLevel(level, hinge.blade);
        if (craft == null || bearing == null || blade == null) {
            return;
        }
        final BlockPos at = bearing.getBlockPos();
        final FreeConstraintHandle handle = pipeline.addConstraint(craft, blade, new FreeConstraintConfiguration(
                new Vector3d(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5), new Vector3d(hinge.bladeAnchor), new Quaterniond()));
        if (handle != null) {
            handle.setContactsEnabled(false);
            hinge.craftHandle = handle;
            hinge.craft = craftId;
        }
    }

    /**
     * Finds, for every blade, the connector on it whose link drives the bearing.
     */
    private void findDrivers() {
        final Level level = this.getLevel();
        if (level == null) {
            return;
        }
        boolean all = true;
        for (final BladeHinge hinge : this.hinges) {
            hinge.driver = null;
            hinge.driverLink = null;
            final ServerSubLevel blade = subLevel(level, hinge.blade);
            if (blade == null) {
                all = false;
                continue;
            }
            search:
            for (final PlotChunkHolder holder : blade.getPlot().getLoadedChunks()) {
                for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                    if (!(blockEntity instanceof final LinkConnectorBlockEntity connector) || connector.isRemoved()) {
                        continue;
                    }
                    for (final Link link : connector.getLinks()) {
                        final BlockEntity other = connector.resolve(link);
                        all &= other != null;
                        // a link to another point of the same blade can not turn it
                        if (other != null && Sable.HELPER.getContaining(other) != blade) {
                            hinge.driver = connector;
                            hinge.driverLink = link;
                            break search;
                        }
                    }
                }
            }
        }
        // (a link whose other end is gone or not loaded is not looked for in every tick for ever)
        this.driversKnown = all || ++this.driverSearches >= 20;
    }

    /**
     * @return the far end of the link of a blade in the plot of the rotor. A ring on the shaft of this rotor is taken
     * as the bearing holds it: the blade pitch then follows the ring exactly, without the small offset of a loaded
     * rotor that is pushed off its bearing (that offset would give the two rotors of a coaxial pair different pitch).
     */
    private @Nullable Vector3d targetInRotor(final LinkConnectorBlockEntity driver, final Link link, final Pose3d rotorPose) {
        final RingBlockEntity ring = this.ringOfThisRotor(driver, link);
        if (ring != null) {
            final Vector3d target = ring.ringPointInRotor(azimuthOf(driver, link, ring), this.getBlockPos());
            if (target != null) {
                return target;
            }
        }
        final Vector3d target = LinkManager.otherEndWorld(driver, link, false);
        return target != null ? rotorPose.transformPositionInverse(target) : null;
    }

    /**
     * @param c0 the linked connector with the blade at angle 0, in the frame of the rotor
     * @return +1 if the connector is on the edge of the blade that leads while the rotor turns, -1 if it trails, 0 if the
     * rotor does not turn
     */
    private byte edgeOf(final BladeHinge hinge, final Vector3d c0) {
        final ServerSubLevel rotor = this.rotor();
        final RotorBlockEntity bearing = rotor != null && this.getLevel() != null
                ? RotorRegistry.findByRotor(this.getLevel(), rotor.getUniqueId()) : null;
        if (bearing == null || Math.abs(bearing.getRotorRpm()) < 1.0
                || !this.getBlockState().hasProperty(SwivelBearingPlateBlock.FACING)) {
            return 0;
        }
        final Direction facing = this.getBlockState().getValue(SwivelBearingPlateBlock.FACING);
        // the way the blade moves: right-handed about the facing at positive rpm
        final Vector3d motion = normal(facing).cross(normal(hinge.side)).mul(Math.signum(bearing.getRotorRpm()));
        final double offset = new Vector3d(c0).sub(hinge.rotorAnchor).dot(motion);
        return (byte) (offset > 0.05 ? 1 : offset < -0.05 ? -1 : 0);
    }

    /**
     * @return the ring the link of a blade ends on, if it is a ring on the shaft of this rotor
     */
    private @Nullable RingBlockEntity ringOfThisRotor(final LinkConnectorBlockEntity driver, final Link link) {
        if (driver.resolve(link) instanceof final RingBlockEntity ring) {
            final RotorBlockEntity bearing = ring.findBearing();
            if (bearing != null && this.isRotorOf(bearing)) {
                return ring;
            }
        }
        return null;
    }

    /**
     * @return where the blade itself is on the ring, at rotor twist 0 (see {@link RingBlockEntity#liftAt}): the rotor and
     * the ring are alike in their frames then
     */
    private static double bladeAzimuth(final RingBlockEntity ring, final BladeHinge hinge) {
        final Vector3d radial = normal(hinge.side);
        return Math.atan2(radial.dot(ring.ringDirection(Math.PI / 2.0)), radial.dot(ring.ringDirection(0.0)));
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
        return rotor != null && rotor.getUniqueId().equals(bearing.getSubLevelID());
    }

    /**
     * Sets the bearing servos for this physics sub-step: every linked blade turns to where its link puts it.
     */
    void updateHinges(final double timeStep) {
        final Level level = this.getLevel();
        final ServerSubLevel rotor = this.rotor();
        if (level == null || rotor == null || this.hinges.isEmpty()) {
            return;
        }
        final Pose3d rotorPose = rotor.logicalPose();

        for (final BladeHinge hinge : this.hinges) {
            final PhysicsConstraintHandle handle = hinge.handle;
            if (handle == null || !handle.isValid()) {
                hinge.driven = false;
                continue;
            }
            final Vector3d normal = normal(hinge.side);
            boolean driven = false;
            final LinkConnectorBlockEntity driver = hinge.driver;
            final Link link = driver != null && !driver.isRemoved() && hinge.driverLink != null
                    ? current(driver, hinge.driverLink.linkId()) : null;
            if (link != null) {
                final Vector3d target = this.targetInRotor(driver, link, rotorPose);
                if (target != null) {
                    // the connector as it would be with the blade at angle 0, in the frame of the rotor
                    final Vector3d c0 = driver.anchorLocal().sub(hinge.bladeAnchor).add(hinge.rotorAnchor);
                    // known only while the rotor turns: the last one is kept while it stands (and after loading)
                    final byte edge = this.edgeOf(hinge, c0);
                    if (edge != 0) {
                        hinge.edge = edge;
                    }
                    final RingBlockEntity ring = this.ringOfThisRotor(driver, link);
                    double angle;
                    if (ring != null) {
                        // A link to the ring of this rotor gives the blade exactly the pitch of the ring at the blade
                        // (one degree of blade pitch per degree of the ring, zero with the ring where it was built),
                        // whatever the length and slant of the link and whichever edge it is on: every rotor follows its
                        // ring alike, the two rotors of a coaxial pair get the same pitch. Which way the blade turns
                        // when the ring rises comes from the link. The ring is read where the blade is, not where the
                        // link ends on it: a link from a connector beside the blade ends some way round the ring
                        // (about 27 degrees for one at the tip, one block to the side), the other way round on the
                        // mirrored upper rotor of a coaxial pair. Its cyclic pitch was turned by that, one way for the
                        // lower rotor and the other way for the upper one: the craft tilted to the side of where it was
                        // steered, and the two rotors no longer cancelled each other's torque. A real rotor has its
                        // pitch horns placed so that this phase comes out right; here it always does.
                        final Vector3d towards = normal(ring.towardsRotor());
                        final double up = HingeKinematics.solve(hinge.rotorAnchor, normal, c0,
                                new Vector3d(target).fma(SIGN_PROBE, towards), link.length(), hinge.angle);
                        final double down = HingeKinematics.solve(hinge.rotorAnchor, normal, c0,
                                new Vector3d(target).fma(-SIGN_PROBE, towards), link.length(), hinge.angle);
                        final double sign = Math.abs(up - down) < 1.0e-9 ? 0.0 : Math.signum(up - down);
                        angle = sign * ring.liftAt(bladeAzimuth(ring, hinge)) / RingBlockEntity.RING_ARM;
                    } else {
                        angle = HingeKinematics.solve(hinge.rotorAnchor, normal, c0, target, link.length(), hinge.angle);
                    }
                    // a pitch link is a rigid rod: the blade stands at the angle of the link (holdBlades sets it there)
                    hinge.angle = Math.max(-MAX_ANGLE, Math.min(MAX_ANGLE, angle));
                    driven = true;
                }
            }
            if (!driven) {
                hinge.edge = 0;
            }
            hinge.driven = driven;
        }
    }

    private static @Nullable Link current(final LinkConnectorBlockEntity connector, final UUID linkId) {
        for (final Link link : connector.getLinks()) {
            if (link.linkId().equals(linkId)) {
                return link;
            }
        }
        return null;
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
     * The blades are bodies of their own on bearings of the hub. In one physics step a blade goes straight on while the
     * hub turns, and the bearing pulls it back onto its circle in the next step. At high speed (from about 100 RPM at
     * Sable's two steps per tick) those pulls no longer cancel out: they turn the rotor about its axis a little, a
     * little differently for every rotor, and the two rotors of a coaxial pair stopped cancelling each other's torque,
     * most of all with little pitch, when the air hardly damps the turning of the craft (at 256 RPM it spun the craft
     * once a second). Before every step the blades are now set where their bearings hold them, moving with the
     * rotor: the bearings have nothing left to pull back.
     */
    void holdBlades(final double timeStep) {
        this.holdBlades(timeStep, false);
    }

    /**
     * Sets the blades back where they belong after a physics step, so that they are drawn (and measured) there.
     */
    void placeBlades(final double timeStep) {
        this.holdBlades(timeStep, true);
    }

    private void holdBlades(final double timeStep, final boolean afterStep) {
        final Level level = this.getLevel();
        final ServerSubLevel rotor = this.rotor();
        if (level == null || rotor == null || this.hinges.isEmpty() || timeStep <= 0.0) {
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

        if (!(level instanceof final ServerLevel serverLevel) || SubLevelContainer.getContainer(serverLevel) == null) {
            return;
        }
        final PhysicsPipeline pipeline = SubLevelContainer.getContainer(serverLevel).physicsSystem().getPipeline();
        for (final BladeHinge hinge : this.hinges) {
            final ServerSubLevel blade = subLevel(level, hinge.blade);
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
            pipeline.teleport(blade, position, orientation);

            // moving with the rotor at its place, and turning with its link
            final Vector3d place = blade.logicalPose().transformPosition(new Vector3d(com));
            final Vector3d wantLinear = new Vector3d(angular).cross(new Vector3d(place).sub(center)).add(linear);
            final Vector3d wantAngular = new Vector3d(angular);
            if (afterStep) {
                body.addLinearAndAngularVelocity(wantLinear.sub(body.getLinearVelocity(new Vector3d())),
                        wantAngular.sub(body.getAngularVelocity(new Vector3d())));
                continue;
            }
            if (hinge.driven && !Double.isNaN(hinge.heldAngle)) {
                final Vector3d pitchAxis = rotorPose.transformNormal(normal(hinge.side));
                wantAngular.fma(HingeKinematics.closest(angle - hinge.heldAngle, 0.0) / timeStep, pitchAxis);
            }
            hinge.heldAngle = hinge.driven ? angle : Double.NaN;
            body.addLinearAndAngularVelocity(wantLinear.sub(body.getLinearVelocity(new Vector3d())),
                    wantAngular.sub(body.getAngularVelocity(new Vector3d())));
        }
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
            for (final BladeHinge hinge : this.hinges) {
                final SubLevel blade = container.getSubLevel(hinge.blade);
                if (blade != null && !blade.isRemoved()) {
                    dependencies.add(blade);
                }
            }
        }
        return dependencies.isEmpty() ? null : dependencies;
    }

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        final ListTag list = new ListTag();
        for (final BladeHinge hinge : this.hinges) {
            list.add(hinge.save());
        }
        tag.put("BladeHinges", list);
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (!clientPacket || tag.contains("BladeHinges")) {
            this.removeHandles();
            this.hinges.clear();
            for (final Tag element : tag.getList("BladeHinges", Tag.TAG_COMPOUND)) {
                final BladeHinge hinge = BladeHinge.load((CompoundTag) element);
                if (hinge != null) {
                    this.hinges.add(hinge);
                }
            }
        }
    }
}
