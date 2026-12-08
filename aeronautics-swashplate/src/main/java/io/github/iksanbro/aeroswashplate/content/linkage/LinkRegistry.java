package io.github.iksanbro.aeroswashplate.content.linkage;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Where the loaded link points of a level are, by id, on the server and on the client. Assembly moves blocks into
 * other plots; their link ids stay, so links find each other again here.
 */
public final class LinkRegistry {
    private static final Map<Level, Map<UUID, BlockPos>> POINTS = new WeakHashMap<>();
    private static final Map<Level, Set<LinkConnectorBlockEntity>> CONNECTORS = new WeakHashMap<>();

    private LinkRegistry() {
    }

    public static void put(final Level level, final UUID id, final BlockPos pos) {
        POINTS.computeIfAbsent(level, l -> new HashMap<>()).put(id, pos.immutable());
    }

    public static void remove(final Level level, final UUID id, final BlockPos pos) {
        final Map<UUID, BlockPos> points = POINTS.get(level);
        if (points != null && pos.equals(points.get(id))) {
            points.remove(id);
        }
    }

    public static @Nullable BlockPos get(final Level level, final UUID id) {
        final Map<UUID, BlockPos> points = POINTS.get(level);
        return points == null ? null : points.get(id);
    }

    public static void addConnector(final LinkConnectorBlockEntity connector) {
        if (connector.getLevel() != null) {
            CONNECTORS.computeIfAbsent(connector.getLevel(), l -> new LinkedHashSet<>()).add(connector);
        }
    }

    public static void removeConnector(final LinkConnectorBlockEntity connector) {
        if (connector.getLevel() != null) {
            final Set<LinkConnectorBlockEntity> set = CONNECTORS.get(connector.getLevel());
            if (set != null) {
                set.remove(connector);
            }
        }
    }

    /**
     * @return a snapshot of the loaded connectors of the level
     */
    public static List<LinkConnectorBlockEntity> connectors(final Level level) {
        final Collection<LinkConnectorBlockEntity> set = CONNECTORS.get(level);
        if (set == null) {
            return List.of();
        }
        final List<LinkConnectorBlockEntity> list = new ArrayList<>(set.size());
        for (final LinkConnectorBlockEntity connector : set) {
            if (!connector.isRemoved()) {
                list.add(connector);
            }
        }
        return list;
    }

    public static void clear(final Level level) {
        POINTS.remove(level);
        CONNECTORS.remove(level);
    }
}
