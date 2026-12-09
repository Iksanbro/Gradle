package io.github.iksanbro.aeroswashplate.content.mount;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.constraint.RotaryConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.RotaryConstraintHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.simulated_team.simulated.config.server.physics.SimPhysics;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlock;
import dev.simulated_team.simulated.service.SimConfigService;
import io.github.iksanbro.aeroswashplate.content.compact.CompactRotorHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.HingeKinematics;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorRegistry;
import io.github.iksanbro.aeroswashplate.content.rotor.SwivelPropellerBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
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
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * The turning hub of a rotor mount. Each of its four sides is a free bearing that holds a blade (a sub-level of its
 * own). A pitch link from a connector on the blade sets the angle of that bearing: the blade turns so that the link
 * keeps its length while the swashplate ring under it moves. Without a link the blade turns freely.
 */
public class RotorMountHubBlockEntity extends CompactRotorHubBlockEntity {
    /**
     * Sign between the right-handed angle of a blade about the side normal and the angle of Sable's rotary motor
     */
    static final double MOTOR_SIGN = 1.0;
    /**
     * A link can not turn a blade further than this [rad]
     */
    private static final double MAX_ANGLE = Math.toRadians(80.0);
    private static final double MIN_INERTIA = 10.0;
    /**
     * The blades are held much harder than by a swivel bearing: the link moves them all the time while the rotor
     * turns, and something on a turning blade pushes back with a steady torque, so a softer servo stops about a
     * degree short of small changes of pitch
     */
    private static final double SERVO_GAIN = 20.0;

    private final List<BladeHinge> hinges = new ArrayList<>();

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
    public void tick() {
        super.tick();
        final Level level = this.getLevel();
        if (level == null || level.isClientSide || this.hinges.isEmpty()) {
            return;
        }
        this.ensureHinges();
        if (level.getGameTime() % 10 == 0) {
            this.findDrivers();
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
        for (final BladeHinge hinge : this.hinges) {
            if (hinge.handle != null && hinge.handle.isValid()) {
                continue;
            }
            final ServerSubLevel blade = subLevel(level, hinge.blade);
            if (blade == null || blade == rotor) {
                continue;
            }
            final Vector3d normal = normal(hinge.side);
            final RotaryConstraintConfiguration configuration = new RotaryConstraintConfiguration(
                    new Vector3d(hinge.rotorAnchor), new Vector3d(hinge.bladeAnchor).fma(-0.001, normal), normal, normal);
            final RotaryConstraintHandle handle = pipeline.addConstraint(rotor, blade, configuration);
            if (handle != null) {
                handle.setContactsEnabled(false);
                hinge.handle = handle;
            }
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
        for (final BladeHinge hinge : this.hinges) {
            hinge.driver = null;
            hinge.driverLink = null;
            final ServerSubLevel blade = subLevel(level, hinge.blade);
            if (blade == null) {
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
    }

    /**
     * @return the far end of the link of a blade in the plot of the rotor. A ring on the shaft of this rotor is taken
     * as the bearing holds it: the blade pitch then follows the ring exactly, without the small offset of a loaded
     * rotor that is pushed off its bearing (that offset would give the two rotors of a coaxial pair different pitch).
     */
    private @Nullable Vector3d targetInRotor(final LinkConnectorBlockEntity driver, final Link link, final Pose3d rotorPose) {
        if (driver.resolve(link) instanceof final RingBlockEntity ring) {
            final SwivelPropellerBearingBlockEntity bearing = ring.findBearing();
            if (bearing != null && this.isRotorOf(bearing)) {
                double azimuth = link.other().azimuth();
                if (Double.isNaN(azimuth)) {
                    final Vector3d anchor = LinkManager.connectorWorld(driver, false);
                    azimuth = anchor != null ? ring.azimuthTowards(anchor) : 0.0;
                }
                final Vector3d target = ring.ringPointInRotor(azimuth, this.getBlockPos());
                if (target != null) {
                    return target;
                }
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
        final SwivelPropellerBearingBlockEntity bearing = rotor != null && this.getLevel() != null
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

    private boolean isRotorOf(final SwivelPropellerBearingBlockEntity bearing) {
        final ServerSubLevel rotor = this.rotor();
        return rotor != null && rotor.getUniqueId().equals(bearing.getSubLevelID());
    }

    /**
     * Sets the bearing servos for this physics sub-step: every linked blade turns to where its link puts it.
     */
    void updateHinges() {
        final Level level = this.getLevel();
        final ServerSubLevel rotor = this.rotor();
        if (level == null || rotor == null || this.hinges.isEmpty()) {
            return;
        }
        final SimPhysics physics = SimConfigService.INSTANCE.server().physics;
        final double stiffness = ((Number) physics.swivelBearingStiffness.get()).doubleValue();
        final double damping = ((Number) physics.swivelBearingDamping.get()).doubleValue();
        final double friction = ((Number) physics.swivelBearingFriction.get()).doubleValue();
        final Pose3d rotorPose = rotor.logicalPose();

        for (final BladeHinge hinge : this.hinges) {
            final RotaryConstraintHandle handle = hinge.handle;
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
                    hinge.edge = this.edgeOf(hinge, c0);
                    double angle = HingeKinematics.solve(hinge.rotorAnchor, normal, c0, target, link.length(), hinge.angle);
                    angle = Math.max(-MAX_ANGLE, Math.min(MAX_ANGLE, angle));
                    hinge.angle = angle;
                    final double scale = this.inertiaScale(rotor, subLevel(level, hinge.blade), normal);
                    handle.setMotor(RotaryConstraintHandle.DEFAULT_AXIS, MOTOR_SIGN * angle,
                            SERVO_GAIN * stiffness * scale, SERVO_GAIN * damping * scale, false, 0.0);
                    handle.setContactsEnabled(false);
                    driven = true;
                }
            }
            if (!driven) {
                handle.setMotor(RotaryConstraintHandle.DEFAULT_AXIS, 0.0, 0.0, friction, false, 0.0);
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
     * Like Simulated's swivel bearing servo: stiffness grows with the moment of inertia about the axis.
     */
    private double inertiaScale(final ServerSubLevel rotor, @Nullable final ServerSubLevel blade, final Vector3d normal) {
        final Vector3d scratch = new Vector3d();
        final double rotorInertia = rotor.getMassTracker().getInertiaTensor().transform(normal, scratch).dot(normal);
        if (blade == null) {
            return Math.max(MIN_INERTIA, rotorInertia);
        }
        final double bladeInertia = blade.getMassTracker().getInertiaTensor().transform(normal, scratch).dot(normal);
        return Math.max(MIN_INERTIA, Math.max(rotorInertia, bladeInertia));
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
                if (blade != null) {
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
