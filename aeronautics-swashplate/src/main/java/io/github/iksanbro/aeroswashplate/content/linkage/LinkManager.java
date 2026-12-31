package io.github.iksanbro.aeroswashplate.content.linkage;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.List;
import java.util.UUID;

/**
 * Creating, removing and locating pitch links.
 */
public final class LinkManager {
    /**
     * Longest link [blocks]
     */
    public static final double MAX_LENGTH = 3.0;
    /**
     * How far apart the ends of a link can get, with everything that moves [blocks]. What is further away is not what the link ends on:
     * the blade came off its rotor and lies somewhere, or it is a copy that knows the ring of the original by its id.
     */
    private static final double REACH = MAX_LENGTH + 5.0;
    /**
     * Most links one connector can hold
     */
    public static final int MAX_LINKS_PER_CONNECTOR = 4;

    private LinkManager() {
    }

    // ------------------------------------------------------------------------------------------------------------
    // positions

    /**
     * @param render on the client, use the smooth render pose of a sub-level instead of its tick pose
     * @return a position in the coordinates of the level or plot {@code blockPos} is in, in world space
     */
    public static Vector3d toWorld(final Level level, final BlockPos blockPos, final Vector3dc local, final boolean render) {
        if (render && level.isClientSide) {
            return LinkClientHelper.toWorld(blockPos, local);
        }
        final SubLevel subLevel = Sable.HELPER.getContaining(level, blockPos);
        return subLevel != null ? subLevel.logicalPose().transformPosition(local, new Vector3d()) : new Vector3d(local);
    }

    /**
     * @return world position of the joint of a link point: the ball of a connector, or the point on a ring
     */
    public static @Nullable Vector3d pointWorld(final BlockEntity point, final double azimuth, final boolean render) {
        if (point instanceof final LinkConnectorBlockEntity connector && point.getLevel() != null) {
            return toWorld(point.getLevel(), point.getBlockPos(), connector.anchorLocal(), render);
        }
        if (point instanceof final RingBlockEntity ring) {
            return ring.ringPointWorld(Double.isNaN(azimuth) ? 0.0 : azimuth, render);
        }
        return null;
    }

    public static @Nullable Vector3d connectorWorld(final LinkConnectorBlockEntity connector, final boolean render) {
        return pointWorld(connector, 0, render);
    }

    /**
     * @return {@link #REACH} of a connector there: on a body that is bigger than the world everything is further away
     */
    public static double reachAt(final Level level, final BlockPos connector) {
        final SubLevel body = Sable.HELPER.getContaining(level, connector);
        return REACH * (body != null ? Math.max(1.0, body.logicalPose().scale().x()) : 1.0);
    }

    /**
     * @return whether a link from the connector can end there, see {@link #REACH}
     */
    static boolean isWithinReach(final LinkConnectorBlockEntity connector, final BlockEntity other) {
        final Level level = connector.getLevel();
        if (level == null) {
            return false;
        }
        final BlockPos a = connector.getBlockPos();
        final BlockPos b = other.getBlockPos();
        final double reach = reachAt(level, a);
        return toWorld(level, a, new Vector3d(a.getX() + 0.5, a.getY() + 0.5, a.getZ() + 0.5), false)
                .distanceSquared(toWorld(level, b, new Vector3d(b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5), false)) <= reach * reach;
    }

    /**
     * @return world position of the far end of a link, or {@code null} if it is not loaded
     */
    public static @Nullable Vector3d otherEndWorld(final LinkConnectorBlockEntity from, final Link link, final boolean render) {
        return otherEndWorld(from, link, from.resolve(link), render);
    }

    /**
     * @param other what the link ends on
     */
    public static @Nullable Vector3d otherEndWorld(final LinkConnectorBlockEntity from, final Link link, @Nullable final BlockEntity other,
                                                   final boolean render) {
        if (other == null) {
            return null;
        }
        double azimuth = link.other().azimuth();
        if (Double.isNaN(azimuth) && other instanceof final RingBlockEntity ring) {
            final Vector3d anchor = connectorWorld(from, false);
            azimuth = anchor != null ? ring.azimuthTowards(anchor) : 0.0;
        }
        return pointWorld(other, azimuth, render);
    }

    // ------------------------------------------------------------------------------------------------------------
    // editing

    /**
     * @return how long a link from the connector to {@code other} would be, NaN if one of them is missing
     */
    public static double reach(final LinkConnectorBlockEntity connector, final BlockEntity other) {
        final Vector3d a = connectorWorld(connector, false);
        if (a == null) {
            return Double.NaN;
        }
        final double azimuth = other instanceof final RingBlockEntity ring ? ring.azimuthTowards(a) : 0.0;
        final Vector3d b = pointWorld(other, azimuth, false);
        return b == null ? Double.NaN : a.distance(b);
    }

    public enum Result {
        OK, TOO_LONG, SAME_POINT, MISSING, FULL
    }

    /**
     * Links a connector to another connector or to a swashplate ring. On a ring, the link sits at the point of the
     * ring closest to the connector.
     */
    public static Result connect(final LinkConnectorBlockEntity connector, final BlockEntity other) {
        if (other == connector) {
            return Result.SAME_POINT;
        }
        if (connector.getLinks().size() >= MAX_LINKS_PER_CONNECTOR
                || other instanceof final LinkConnectorBlockEntity partner && partner.getLinks().size() >= MAX_LINKS_PER_CONNECTOR) {
            return Result.FULL;
        }
        final Vector3d a = connectorWorld(connector, false);
        if (a == null) {
            return Result.MISSING;
        }
        final double azimuth = other instanceof final RingBlockEntity ring ? ring.azimuthTowards(a) : 0.0;
        final Vector3d b = pointWorld(other, azimuth, false);
        if (b == null || !(other instanceof final LinkPoint point)) {
            return Result.MISSING;
        }
        final double length = a.distance(b);
        if (length > MAX_LENGTH + 1.0e-6) {
            return Result.TOO_LONG;
        }
        final UUID linkId = UUID.randomUUID();
        final BlockPos offset = other.getBlockPos().subtract(connector.getBlockPos());
        if (other instanceof final LinkConnectorBlockEntity partner) {
            connector.addLink(new Link(linkId, new LinkEnd(LinkEnd.Kind.CONNECTOR, point.linkPointId(), offset, 0), length, true));
            partner.addLink(new Link(linkId, new LinkEnd(LinkEnd.Kind.CONNECTOR, connector.linkPointId(),
                    connector.getBlockPos().subtract(other.getBlockPos()), 0), length, false));
        } else {
            connector.addLink(new Link(linkId, new LinkEnd(LinkEnd.Kind.RING, point.linkPointId(), offset, (float) azimuth), length, true));
        }
        return Result.OK;
    }

    /**
     * Removes a link from both of its ends.
     *
     * @param drop whether the link item drops, at the middle of the link
     */
    public static void disconnect(final LinkConnectorBlockEntity connector, final Link link, final boolean drop) {
        final Level level = connector.getLevel();
        if (level == null) {
            return;
        }
        final Vector3d a = connectorWorld(connector, false);
        final Vector3d b = otherEndWorld(connector, link, false);
        if (link.other().kind() == LinkEnd.Kind.CONNECTOR && connector.resolve(link) instanceof final LinkConnectorBlockEntity partner) {
            partner.removeLink(link.linkId());
        }
        connector.removeLink(link.linkId());
        if (drop && !level.isClientSide && a != null) {
            final Vector3d at = b != null ? new Vector3d(a).add(b).mul(0.5) : a;
            Containers.dropItemStack(level, at.x, at.y, at.z, new ItemStack(AeroRegistry.LINK_ITEM.get()));
        }
    }

    /**
     * A swashplate ring is gone: links to it are removed, their items drop at the connectors.
     */
    public static void ringRemoved(final RingBlockEntity ring) {
        final Level level = ring.getLevel();
        if (level == null) {
            return;
        }
        for (final LinkConnectorBlockEntity connector : LinkRegistry.connectors(level)) {
            // a copy: disconnecting changes the list of the connector
            for (final Link link : List.copyOf(connector.getLinks())) {
                if (endsOn(connector, link, ring)) {
                    disconnect(connector, link, true);
                }
            }
        }
    }

    /**
     * @return whether a link of the connector ends on the ring
     */
    public static boolean endsOn(final LinkConnectorBlockEntity connector, final Link link, final RingBlockEntity ring) {
        return link.other().kind() == LinkEnd.Kind.RING && link.other().id().equals(ring.linkPointId()) && isWithinReach(connector, ring);
    }
}
