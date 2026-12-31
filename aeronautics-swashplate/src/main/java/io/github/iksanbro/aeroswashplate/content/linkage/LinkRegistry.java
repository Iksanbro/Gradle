package io.github.iksanbro.aeroswashplate.content.linkage;

import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Where the loaded link points of a level are, by id, on the server and on the client. Assembly moves blocks into
 * other plots; their link ids stay, so links find each other again here.
 */
public final class LinkRegistry {
    /**
     * (in a singleplayer world the threads of the server and of the client both come here, each for its own levels)
     */
    private static final Map<Level, Points> LEVELS = Collections.synchronizedMap(new WeakHashMap<>());

    private LinkRegistry() {
    }

    /**
     * The link points of a level. Nothing in here may hold on to the level: those of Ponder scenes and of the previews of schematics are
     * never unloaded, just dropped.
     */
    private static final class Points {
        final Map<UUID, BlockPos> places = new HashMap<>();
        final Map<BlockPos, WeakReference<LinkConnectorBlockEntity>> connectors = new LinkedHashMap<>();
    }

    private static Points of(final Level level) {
        return LEVELS.computeIfAbsent(level, l -> new Points());
    }

    public static void put(final Level level, final UUID id, final BlockPos pos) {
        of(level).places.put(id, pos.immutable());
    }

    public static void remove(final Level level, final UUID id, final BlockPos pos) {
        final Points points = LEVELS.get(level);
        if (points != null) {
            points.places.remove(id, pos);
        }
    }

    public static @Nullable BlockPos get(final Level level, final UUID id) {
        final Points points = LEVELS.get(level);
        return points == null ? null : points.places.get(id);
    }

    /**
     * @return the loaded rings of the level
     */
    public static List<RingBlockEntity> rings(final Level level) {
        final Points points = LEVELS.get(level);
        final List<RingBlockEntity> rings = new ArrayList<>();
        if (points != null) {
            for (final BlockPos pos : List.copyOf(points.places.values())) {
                if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof final RingBlockEntity ring) {
                    rings.add(ring);
                }
            }
        }
        return rings;
    }

    public static void addConnector(final LinkConnectorBlockEntity connector) {
        final Level level = connector.getLevel();
        if (level != null) {
            final Points points = of(level);
            final WeakReference<LinkConnectorBlockEntity> known = points.connectors.get(connector.getBlockPos());
            if (known == null || known.get() != connector) {
                points.connectors.put(connector.getBlockPos().immutable(), new WeakReference<>(connector));
            }
        }
    }

    public static void removeConnector(final LinkConnectorBlockEntity connector) {
        final Points points = connector.getLevel() != null ? LEVELS.get(connector.getLevel()) : null;
        final WeakReference<LinkConnectorBlockEntity> known = points != null ? points.connectors.get(connector.getBlockPos()) : null;
        if (known != null && known.get() == connector) {
            points.connectors.remove(connector.getBlockPos());
        }
    }

    /**
     * @return a snapshot of the loaded connectors of the level
     */
    public static List<LinkConnectorBlockEntity> connectors(final Level level) {
        final Points points = LEVELS.get(level);
        if (points == null || points.connectors.isEmpty()) {
            return List.of();
        }
        final List<LinkConnectorBlockEntity> list = new ArrayList<>(points.connectors.size());
        for (final WeakReference<LinkConnectorBlockEntity> reference : points.connectors.values()) {
            final LinkConnectorBlockEntity connector = reference.get();
            if (connector != null && !connector.isRemoved()) {
                list.add(connector);
            }
        }
        return list;
    }

    public static void clear(final Level level) {
        LEVELS.remove(level);
    }
}
