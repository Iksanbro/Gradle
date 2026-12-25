package io.github.iksanbro.aeroswashplate.compat.mixin.flight;

import ace.flight.api.IFCCThruster;
import ace.flight.api.IFCCToolGunSelectionRedirect;
import io.github.iksanbro.aeroswashplate.content.swashplate.ComputerLink;
import io.github.iksanbro.aeroswashplate.content.swashplate.FlightComputers;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Makes a rotor head a thruster of the flight computers of the mod Create: Flight Control. The lowest ring of its shaft stands for
 * all of it: the tool gun takes that one, whichever part is clicked. What the head can do, and how it does what the computer asks for,
 * is up to {@link io.github.iksanbro.aeroswashplate.content.rotor.RotorHead}. Only applied if that mod is there (see
 * neoforge.mods.toml).
 */
@Mixin({SwashplateBlockEntity.class, UpperRingBlockEntity.class})
public abstract class RotorHeadMixin implements IFCCThruster, IFCCToolGunSelectionRedirect {
    @Unique
    private RingBlockEntity aeroswashplate$ring() {
        return (RingBlockEntity) (Object) this;
    }

    @Unique
    private ComputerLink aeroswashplate$link() {
        return this.aeroswashplate$ring().computerLink();
    }

    @Unique
    private long aeroswashplate$time() {
        final RingBlockEntity ring = this.aeroswashplate$ring();
        return ring.getLevel() != null ? ring.getLevel().getGameTime() : 0L;
    }

    @Override
    public @Nullable BlockPos getFCCToolGunSelectionAnchorPos() {
        final RingBlockEntity head = this.aeroswashplate$ring().headRing();
        return head != null ? head.getBlockPos() : null;
    }

    // ------------------------------------------------------------------------------------------------------------
    // the link
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public void setFCCLinked(final BlockPos thruster, final BlockPos computer) {
        final RingBlockEntity ring = this.aeroswashplate$ring();
        final BlockPos before = this.getFCCLinkedComputerPos();
        ring.linkToComputer(computer);
        final FlightComputers computers = FlightComputers.get();
        if (before != null && !before.equals(computer) && computers != null && ring.getLevel() != null) {
            computers.forget(ring.getLevel(), before, ring.getBlockPos());
        }
    }

    @Override
    public void clearFCCLinked() {
        this.aeroswashplate$ring().linkToComputer(null);
    }

    @Override
    public boolean isFCCLinked() {
        return this.aeroswashplate$link().isLinked();
    }

    @Override
    public boolean isFCCLinkConfigurationValid() {
        return this.isFCCLinked() && !this.aeroswashplate$ring().isRemoved();
    }

    @Override
    public @Nullable BlockPos getFCCLinkedComputerPos() {
        return this.aeroswashplate$link().computer(this.aeroswashplate$ring().getBlockPos());
    }

    // ------------------------------------------------------------------------------------------------------------
    // what the head can do
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public Direction getFCCNozzleDir() {
        final Direction pushes = this.aeroswashplate$link().pushes();
        return (pushes != null ? pushes : this.aeroswashplate$ring().towardsRotor()).getOpposite();
    }

    @Override
    public float getFCCMaxThrust() {
        return (float) this.aeroswashplate$link().capacity(this.aeroswashplate$time());
    }

    @Override
    public float getFCCMinimumThrust() {
        return (float) this.aeroswashplate$link().minimum(this.aeroswashplate$time());
    }

    @Override
    public float getFCCHalfAngleDeg() {
        return (float) this.aeroswashplate$link().halfAngle();
    }

    @Override
    public float[] getFCCThrustCenterOffset() {
        final Vector3dc center = this.aeroswashplate$link().center();
        return new float[]{(float) center.x(), (float) center.y(), (float) center.z()};
    }

    @Override
    public boolean isFCCReversible() {
        return this.aeroswashplate$link().isReversible();
    }

    /**
     * The blades go through zero pitch like through any other: nothing has to stop first.
     */
    @Override
    public boolean bypassesFCCReversalSwitchThreshold() {
        return true;
    }

    @Override
    public boolean isFCCActive() {
        return this.aeroswashplate$link().capacity(this.aeroswashplate$time()) > 0.0;
    }

    // ------------------------------------------------------------------------------------------------------------
    // what the computer wants
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public void setFCCControlActive(final boolean active) {
        this.aeroswashplate$link().setActive(active, this.aeroswashplate$time());
    }

    @Override
    public void setFCCAllocatedForce(final double[] force) {
        if (force == null || force.length < 3) {
            this.aeroswashplate$link().setForce(0.0, 0.0, 0.0, this.aeroswashplate$time());
        } else {
            this.aeroswashplate$link().setForce(force[0], force[1], force[2], this.aeroswashplate$time());
        }
    }

    @Override
    public double @Nullable [] getFCCDebugAllocatedForce() {
        final Vector3dc force = this.aeroswashplate$link().force();
        return this.isFCCDebugControlActive() ? new double[]{force.x(), force.y(), force.z()} : null;
    }

    @Override
    public double getFCCDebugAppliedForceMagnitude() {
        return this.aeroswashplate$link().thrust(this.aeroswashplate$time());
    }

    @Override
    public float getFCCDebugThrottle() {
        final double capacity = this.getFCCMaxThrust();
        return this.isFCCDebugControlActive() && capacity > 0.0
                ? (float) Math.min(1.0, this.aeroswashplate$link().force().length() / capacity) : 0.0F;
    }

    @Override
    public boolean isFCCDebugControlActive() {
        return this.aeroswashplate$link().isActive(this.aeroswashplate$time());
    }
}
