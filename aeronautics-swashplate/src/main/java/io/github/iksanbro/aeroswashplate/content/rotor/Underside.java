package io.github.iksanbro.aeroswashplate.content.rotor;

import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * How close the ground is under the hull of a craft: a craft that leans brings one edge of it down.
 */
final class Underside {
    /**
     * That much stays free [m]
     */
    private static final double GAP = 0.15;
    /**
     * It does not look further down than this [m]
     */
    private static final double DEEPEST = 8.0;
    /**
     * The corners of the hull and the middle of its edges
     */
    private static final int[][] PLACES = {{0, 0}, {0, 1}, {0, 2}, {1, 0}, {1, 2}, {2, 0}, {2, 1}, {2, 2}};

    /**
     * Those places, from the center of mass in the frame of the craft, and how far they may go down [m]
     */
    private final Vector3d[] places = new Vector3d[PLACES.length];
    private final double[] free = new double[PLACES.length];
    private long looked = Long.MIN_VALUE;

    Underside() {
        for (int i = 0; i < PLACES.length; i++) {
            this.places[i] = new Vector3d();
        }
    }

    /**
     * Looks down, once per tick. (Down is where it is in every dimension: along the y-axis.)
     *
     * @param lean the craft leans no further than this [rad]
     */
    void look(final ServerSubLevel craft, final double lean, final long gameTime) {
        final Vector3dc center = craft.getMassTracker().getCenterOfMass();
        if (this.looked == gameTime || center == null) {
            return;
        }
        this.looked = gameTime;
        final Pose3dc pose = craft.logicalPose();
        final BoundingBox3ic box = craft.getPlot().getBoundingBox();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < PLACES.length; i++) {
            final Vector3d place = this.places[i];
            place.set(Mth.lerp(0.5 * PLACES[i][0], box.minX(), box.maxX() + 1), box.minY(), Mth.lerp(0.5 * PLACES[i][1], box.minZ(), box.maxZ() + 1)).sub(center);
            final Vector3d at = pose.transformNormal(new Vector3d(place)).add(pose.position());
            final double deep = Math.min(DEEPEST, Math.hypot(place.x, place.z) * Math.sin(lean) + GAP);
            this.free[i] = down(craft.getLevel(), at, deep, pos) - GAP;
        }
    }

    /**
     * @return how far it is from a point down to a block that something could stand on, or more than {@code deep} [m]
     */
    private static double down(final ServerLevel level, final Vector3dc at, final double deep, final BlockPos.MutableBlockPos pos) {
        final int x = Mth.floor(at.x());
        final int z = Mth.floor(at.z());
        final LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) {
            return Double.POSITIVE_INFINITY;
        }
        // (a bit up as well: an edge may be in the ground already)
        for (int y = Mth.floor(at.y() + GAP); y >= Mth.floor(at.y() - deep); y--) {
            final VoxelShape shape = chunk.getBlockState(pos.set(x, y, z)).getCollisionShape(level, pos);
            if (!shape.isEmpty()) {
                return at.y() - y - shape.max(Direction.Axis.Y);
            }
        }
        return Double.POSITIVE_INFINITY;
    }

    /**
     * @param side a direction across the mast, in the frame of the craft, of length one
     * @return how much further the craft may lean there [rad], negative if it is too far already
     */
    double free(final Vector3dc side) {
        double least = Math.PI / 2.0;
        for (int i = 0; i < PLACES.length; i++) {
            final double reach = this.places[i].x * side.x() + this.places[i].z * side.z();
            if (reach > 0.5 && this.free[i] < reach) {
                least = Math.min(least, Math.asin(Math.max(-1.0, this.free[i] / reach)));
            }
        }
        return least;
    }
}
