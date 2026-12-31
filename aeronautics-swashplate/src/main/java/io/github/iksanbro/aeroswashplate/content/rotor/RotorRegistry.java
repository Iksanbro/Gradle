package io.github.iksanbro.aeroswashplate.content.rotor;

import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Server-side bookkeeping of the active rotors of every level.
 * <p>
 * A rotor is the sub-level assembled by a {@link RotorBlockEntity}, its hub. Its blades are sub-levels of their own on the
 * hinges of the hub. Both are "managed": their sails are handled by our blade element model instead of Sable's sail lift.
 * Everything here runs on the server thread (game ticks and Sable physics ticks).
 */
public final class RotorRegistry {
    /**
     * Managed sub-levels expire if their bearing stops refreshing them for this many ticks
     */
    private static final long MANAGED_TIMEOUT = 3;

    /**
     * (in a singleplayer world the client comes here, too, when it leaves its level)
     */
    private static final Map<Level, LevelRotors> LEVELS = Collections.synchronizedMap(new WeakHashMap<>());

    private RotorRegistry() {
    }

    private static final class LevelRotors {
        final Set<RotorBlockEntity> bearings = new LinkedHashSet<>();
        final Map<UUID, RotorBlockEntity> byRotor = new HashMap<>();
        final Map<UUID, Long> managed = new HashMap<>();
        long lastCleanup;
    }

    private static LevelRotors of(final Level level) {
        return LEVELS.computeIfAbsent(level, l -> new LevelRotors());
    }

    public static void register(final RotorBlockEntity bearing, final UUID rotor) {
        final LevelRotors rotors = of(bearing.getLevel());
        rotors.bearings.add(bearing);
        if (rotors.byRotor.get(rotor) != bearing) {
            rotors.byRotor.values().removeIf(b -> b == bearing);
            rotors.byRotor.put(rotor, bearing);
        }
    }

    public static void unregister(final RotorBlockEntity bearing) {
        final Level level = bearing.getLevel();
        if (level == null) {
            return;
        }
        final LevelRotors rotors = LEVELS.get(level);
        if (rotors != null) {
            rotors.bearings.remove(bearing);
            rotors.byRotor.values().removeIf(b -> b == bearing);
        }
    }

    /**
     * @return a snapshot of the registered bearings of a level
     */
    public static List<RotorBlockEntity> bearings(final Level level) {
        final LevelRotors rotors = LEVELS.get(level);
        if (rotors == null || rotors.bearings.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(rotors.bearings);
    }

    /**
     * @return the rotor whose hub is the sub-level with the given id
     */
    public static @Nullable RotorBlockEntity findByRotor(final Level level, @Nullable final UUID rotor) {
        if (rotor == null) {
            return null;
        }
        final LevelRotors rotors = LEVELS.get(level);
        if (rotors == null) {
            return null;
        }
        final RotorBlockEntity bearing = rotors.byRotor.get(rotor);
        return bearing == null || bearing.isRemoved() ? null : bearing;
    }

    /**
     * Marks a sub-level as having its sails handled by a rotor for the next few ticks.
     */
    public static void markManaged(final Level level, final UUID subLevel) {
        final LevelRotors rotors = of(level);
        final long time = level.getGameTime();
        rotors.managed.put(subLevel, time);

        if (time - rotors.lastCleanup > 100) {
            rotors.lastCleanup = time;
            final Iterator<Map.Entry<UUID, Long>> iterator = rotors.managed.entrySet().iterator();
            while (iterator.hasNext()) {
                if (time - iterator.next().getValue() > MANAGED_TIMEOUT) {
                    iterator.remove();
                }
            }
            rotors.bearings.removeIf(RotorBlockEntity::isRemoved);
            rotors.byRotor.values().removeIf(RotorBlockEntity::isRemoved);
        }
    }

    /**
     * @return {@code true} if the sails of this sub-level are handled by a rotor (and Sable's own sail lift must be skipped)
     */
    public static boolean isManaged(final Level level, final UUID subLevel) {
        final LevelRotors rotors = LEVELS.get(level);
        if (rotors == null || rotors.managed.isEmpty()) {
            return false;
        }
        final Long time = rotors.managed.get(subLevel);
        return time != null && level.getGameTime() - time <= MANAGED_TIMEOUT;
    }

    public static void clear(final Level level) {
        LEVELS.remove(level);
    }
}
