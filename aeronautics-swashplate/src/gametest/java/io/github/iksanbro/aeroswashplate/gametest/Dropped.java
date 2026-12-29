package io.github.iksanbro.aeroswashplate.gametest;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The items a test has dropped, for tests that are alone in their batch. What earlier tests left lying about is not among them, though it can
 * turn up at any time: it comes back with its chunk, some ticks after something came near.
 */
final class Dropped {
    private static final Set<UUID> ITEMS = new HashSet<>();

    static {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent event) -> {
            if (event.getEntity() instanceof ItemEntity && !event.getLevel().isClientSide() && !event.loadedFromDisk()) {
                ITEMS.add(event.getEntity().getUUID());
            }
        });
    }

    private Dropped() {
    }

    /**
     * From here on it counts. What lies about goes, too: a new item would merge into it.
     */
    static void begin(final ServerLevel level) {
        for (final ItemEntity item : level.getEntities(EntityType.ITEM, item -> true)) {
            item.discard();
        }
        ITEMS.clear();
    }

    /**
     * @return the items that lie about and were dropped since {@link #begin}
     */
    static List<? extends ItemEntity> items(final ServerLevel level) {
        return level.getEntities(EntityType.ITEM, item -> item.isAlive() && ITEMS.contains(item.getUUID()));
    }
}
