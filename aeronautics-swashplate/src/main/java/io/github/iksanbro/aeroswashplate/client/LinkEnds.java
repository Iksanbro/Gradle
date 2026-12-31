package io.github.iksanbro.aeroswashplate.client;

import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkEnd;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkRegistry;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Where the links end on the rings. The connectors have the links, so all of them have to be looked through: that is done once in a frame
 * for all rings that are drawn in it.
 */
public final class LinkEnds {
    private static final Map<UUID, List<LinkEnd>> ENDS = new HashMap<>();
    /**
     * The level they are of, null if a new frame has begun
     */
    private static WeakReference<Level> level = new WeakReference<>(null);

    private LinkEnds() {
    }

    public static void onFrame(final RenderFrameEvent.Pre event) {
        level.clear();
    }

    /**
     * @return the ends of the links on a ring
     */
    static List<LinkEnd> on(final RingBlockEntity ring) {
        if (ring.getLevel() != level.get()) {
            ENDS.clear();
            level = new WeakReference<>(ring.getLevel());
            for (final LinkConnectorBlockEntity connector : LinkRegistry.connectors(ring.getLevel())) {
                for (final Link link : connector.getLinks()) {
                    final LinkEnd end = link.other();
                    if (end.kind() == LinkEnd.Kind.RING && !end.azimuthUnknown()) {
                        ENDS.computeIfAbsent(end.id(), id -> new ArrayList<>()).add(end);
                    }
                }
            }
        }
        return ENDS.getOrDefault(ring.linkPointId(), List.of());
    }
}
