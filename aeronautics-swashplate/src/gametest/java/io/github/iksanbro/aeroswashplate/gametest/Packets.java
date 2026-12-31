package io.github.iksanbro.aeroswashplate.gametest;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What the blocks send to every player near them: of single blocks (see {@link #follow}), and of all with
 * {@code -Daeroswashplate.packets=true}.
 */
public final class Packets {
    static final boolean COUNTS = Boolean.getBoolean("aeroswashplate.packets");
    /**
     * Who wants to be sent in this tick: however often a block asks, it is sent once
     */
    private static final Set<BlockEntity> ASKED = new LinkedHashSet<>();
    /**
     * Number and size by the name of the block
     */
    private static final Map<String, long[]> SENT = new TreeMap<>();
    private static long ticks;
    /**
     * What single blocks told the players last
     */
    private static final Map<BlockEntity, Told> TOLD = new IdentityHashMap<>();

    static {
        if (COUNTS) {
            NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> {
                ticks++;
                for (final BlockEntity blockEntity : ASKED) {
                    final long[] sent = SENT.computeIfAbsent(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntity.getType()).getPath(), name -> new long[2]);
                    sent[0]++;
                    sent[1] += size(blockEntity);
                }
                ASKED.clear();
            });
        }
    }

    private Packets() {
    }

    public static void sent(final BlockEntity blockEntity) {
        if (!(blockEntity.getLevel() instanceof ServerLevel)) {
            return;
        }
        if (COUNTS) {
            ASKED.add(blockEntity);
        }
        final Told told = TOLD.get(blockEntity);
        if (told != null) {
            told.hear(blockEntity);
        }
    }

    /**
     * What a player knows of a block that has just come into view
     */
    static Told follow(final BlockEntity blockEntity) {
        final Told told = new Told();
        told.hear(blockEntity);
        told.times = 0;
        TOLD.put(blockEntity, told);
        return told;
    }

    static void leave(final BlockEntity blockEntity) {
        TOLD.remove(blockEntity);
    }

    static final class Told {
        CompoundTag data = new CompoundTag();
        /**
         * In how many ticks something was sent since
         */
        int times;
        private long tick = Long.MIN_VALUE;

        private void hear(final BlockEntity blockEntity) {
            final long now = blockEntity.getLevel().getGameTime();
            this.data = blockEntity.getUpdateTag(blockEntity.getLevel().registryAccess());
            if (this.tick != now) {
                this.tick = now;
                this.times++;
            }
        }
    }

    private static long size(final BlockEntity blockEntity) {
        final long[] size = new long[1];
        try (DataOutputStream out = new DataOutputStream(new OutputStream() {
            @Override
            public void write(final int b) {
                size[0]++;
            }

            @Override
            public void write(final byte[] b, final int off, final int len) {
                size[0] += len;
            }
        })) {
            NbtIo.write(blockEntity.getUpdateTag(blockEntity.getLevel().registryAccess()), out);
        } catch (final IOException e) {
            throw new IllegalStateException(e);
        }
        return size[0];
    }

    /**
     * @return what was sent since the last time this was called
     */
    static String take() {
        final StringBuilder text = new StringBuilder();
        long bytes = 0;
        for (final Map.Entry<String, long[]> entry : SENT.entrySet()) {
            final long[] sent = entry.getValue();
            bytes += sent[1];
            text.append(String.format(Locale.ROOT, ", %s %.1f a second of %d bytes", entry.getKey(), 20.0 * sent[0] / Math.max(1, ticks), sent[1] / sent[0]));
        }
        text.insert(0, String.format(Locale.ROOT, "%.1f KB a second to every player", 20.0 * bytes / 1024.0 / Math.max(1, ticks)));
        SENT.clear();
        ticks = 0;
        return text.toString();
    }
}
