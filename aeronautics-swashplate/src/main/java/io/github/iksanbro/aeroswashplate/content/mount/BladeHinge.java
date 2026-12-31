package io.github.iksanbro.aeroswashplate.content.mount;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.CopyMap;
import io.github.iksanbro.aeroswashplate.foundation.Saved;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.UUID;

/**
 * A free bearing on a side of a rotor mount hub: a blade (its own sub-level) turns about the side normal.
 * Its angle comes from a pitch link on the blade, else it turns freely.
 */
public final class BladeHinge {
    final Direction side;
    final UUID blade;
    /**
     * center of the side face of the hub, in the plot of the rotor
     */
    final Vector3d rotorAnchor;
    /**
     * the same point in the plot of the blade
     */
    final Vector3d bladeAnchor;
    /**
     * the block of the blade next to the hub, in the plot of the blade
     */
    final BlockPos bladeHome;

    // runtime
    /**
     * The blade, {@code null} while it is not loaded
     */
    @Nullable ServerSubLevel body;
    double angle;
    @Nullable LinkConnectorBlockEntity driver;
    @Nullable Link driverLink;
    /**
     * What the link ends on
     */
    @Nullable BlockEntity driverEnd;
    boolean driven;
    /**
     * The ring on the shaft of this rotor the link ends on, if it does, as it was looked at in the tick {@link #linkTime}: where the blade is
     * on it, at rotor twist 0 [rad], and whether it pitches up (1) or down (-1) when the ring rises there
     */
    @Nullable RingBlockEntity ring;
    double azimuth;
    double sense;
    long linkTime = Long.MIN_VALUE;
    /**
     * +1 if the connector that drives the blade sits on its leading edge (raising the ring raises the pitch), -1 on its
     * trailing edge, 0 if unknown (not turning, or no link)
     */
    byte edge;

    /**
     * @param hub       where the hub is, in the plot of the rotor
     * @param bladeHome the block of the blade next to it, in the plot of the blade
     */
    BladeHinge(final Direction side, final UUID blade, final BlockPos hub, final BlockPos bladeHome) {
        this.side = side;
        this.blade = blade;
        this.rotorAnchor = faceOf(hub, side);
        this.bladeAnchor = faceOf(bladeHome, side.getOpposite());
        this.bladeHome = bladeHome;
    }

    /**
     * @return the middle of a face of a block
     */
    private static Vector3d faceOf(final BlockPos pos, final Direction side) {
        return new Vector3d(pos.getX() + 0.5 + 0.5 * side.getStepX(), pos.getY() + 0.5 + 0.5 * side.getStepY(),
                pos.getZ() + 0.5 + 0.5 * side.getStepZ());
    }

    /**
     * @return where the bearing holds the blade, in the frame of the rotor
     */
    public Vector3d rotorAnchor() {
        return new Vector3d(this.rotorAnchor);
    }

    /**
     * @return where the bearing holds the blade, in the frame of the blade
     */
    public Vector3d bladeAnchor() {
        return new Vector3d(this.bladeAnchor);
    }

    public Direction side() {
        return this.side;
    }

    public UUID blade() {
        return this.blade;
    }

    /**
     * @return the link that holds the blade, if there is one
     */
    @Nullable Link link() {
        return this.driver != null && !this.driver.isRemoved() && this.driverLink != null ? this.driver.link(this.driverLink.linkId()) : null;
    }

    /**
     * @return the angle the link holds the blade at [rad], right-handed about the side normal
     */
    public double angle() {
        return this.angle;
    }

    public boolean isDriven() {
        return this.driven;
    }

    /**
     * @return +1: the link sits on the leading edge of the blade, -1: on the trailing edge, 0: unknown
     */
    public int edge() {
        return this.edge;
    }

    /**
     * @return the blade, if it is loaded
     */
    @Nullable ServerSubLevel body() {
        return this.body != null && !this.body.isRemoved() ? this.body : null;
    }

    /**
     * @return whether the block this hinge holds can be one of that blade. (Broken data would throw the blade out of the world.)
     */
    boolean fits(final ServerSubLevel blade) {
        return blade.getPlot().contains(this.bladeHome.getX(), this.bladeHome.getZ()) && !blade.getLevel().isOutsideBuildHeight(this.bladeHome);
    }

    /**
     * @param toClients whether it is for the clients. They save it too: the schematic and quill of Create copies a craft as the game of the
     *                  player knows it. (Where the anchors are, they find out from the blocks.)
     */
    CompoundTag save(final boolean toClients) {
        final CompoundTag tag = new CompoundTag();
        tag.putString("Side", this.side.getSerializedName());
        tag.putUUID("Blade", this.blade);
        tag.put("Home", NbtUtils.writeBlockPos(this.bladeHome));
        if (!toClients) {
            tag.putDouble("RX", this.rotorAnchor.x);
            tag.putDouble("RY", this.rotorAnchor.y);
            tag.putDouble("RZ", this.rotorAnchor.z);
            tag.putDouble("BX", this.bladeAnchor.x);
            tag.putDouble("BY", this.bladeAnchor.y);
            tag.putDouble("BZ", this.bladeAnchor.z);
        }
        tag.putDouble("Angle", this.angle);
        tag.putBoolean("Driven", this.driven);
        tag.putByte("Edge", this.edge);
        return tag;
    }

    /**
     * What the players can see of a blade
     */
    record Shown(UUID blade, double angle, boolean driven, byte edge) {
        /**
         * @param most angle nobody misses [rad]
         */
        boolean isLike(final BladeHinge hinge, final double most) {
            return this.blade.equals(hinge.blade) && this.driven == hinge.driven && this.edge == hinge.edge && Math.abs(this.angle - hinge.angle) <= most;
        }
    }

    Shown shown() {
        return new Shown(this.blade, this.angle, this.driven, this.edge);
    }

    /**
     * @param hub where the hub is
     */
    static @Nullable BladeHinge load(final CompoundTag tag, final BlockPos hub) {
        final Direction side = Direction.byName(tag.getString("Side"));
        if (side == null || !tag.hasUUID("Blade")) {
            return null;
        }
        final BladeHinge hinge = new BladeHinge(side, tag.getUUID("Blade"), hub, NbtUtils.readBlockPos(tag, "Home").orElse(BlockPos.ZERO));
        hinge.angle = Saved.number(tag, "Angle", Math.PI / 2.0);
        hinge.driven = tag.getBoolean("Driven");
        hinge.edge = tag.getByte("Edge");
        return hinge;
    }

    /**
     * @return whether saved data are of a hinge of the hub there, and not of another hub it is a copy of
     */
    static boolean isOf(final CompoundTag tag, final BlockPos hub) {
        final Direction side = Direction.byName(tag.getString("Side"));
        return side != null && faceOf(hub, side).distanceSquared(tag.getDouble("RX"), tag.getDouble("RY"), tag.getDouble("RZ")) < 1.0e-4;
    }

    /**
     * @return this hinge with another blade on it
     */
    BladeHinge withBlade(final UUID newBlade, final BlockPos hub, final BlockPos home) {
        final BladeHinge hinge = new BladeHinge(this.side, newBlade, hub, home);
        hinge.angle = this.angle;
        hinge.driven = this.driven;
        hinge.edge = this.edge;
        return hinge;
    }

    /**
     * Gives the data of a hinge that is copied the blade of the copy.
     *
     * @return whether the blade is in the copy
     */
    static boolean copied(final CompoundTag tag, final CopyMap copy) {
        if (!tag.hasUUID("Blade")) {
            return false;
        }
        final UUID original = tag.getUUID("Blade");
        final UUID blade = copy.body(original);
        final BlockPos home = NbtUtils.readBlockPos(tag, "Home").map(pos -> copy.block(original, pos)).orElse(null);
        if (blade == null || home == null) {
            return false;
        }
        tag.putUUID("Blade", blade);
        tag.put("Home", NbtUtils.writeBlockPos(home));
        return true;
    }
}
