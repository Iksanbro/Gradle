package io.github.iksanbro.aeroswashplate.content.rotor;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelObserver;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Rotors with blades touch nothing: neither the ground nor crafts.
 * <p>
 * A blade that turns through the ground hits other blocks in every step. For every hard contact Sable sends particles and
 * three sounds to the players: a craft that tipped over with its rotors running made two thousand sounds a second. Leaves,
 * glass and other fragile blocks are broken by every blade that comes by, each with its drops. And the engine worked out
 * contacts between all of them, while the hub carries the blades on in the next step anyway.
 * <p>
 * The engine knows a body by the blocks it is given. It is not given those of a rotor (see
 * {@code RapierPhysicsPipelineMixin}): the body keeps its mass, its joints and its speed, players still stand on it and hit it.
 * A part that comes off its rotor gets its blocks back.
 * <p>
 * What is a part of a rotor is saved with it: a loaded body moves at once, but its bearing may tick a moment later, and blades
 * in the ground would be thrown out of it meanwhile.
 */
public final class RotorColliders {
    /**
     * A part that no rotor has claimed for this many ticks has come off
     */
    private static final long TIMEOUT = 3;
    /**
     * A part that was just loaded has this many ticks more until its rotor has to claim it
     */
    private static final long LOADING = 10;
    /**
     * In the data that Sable saves with a body: it is a part of a rotor
     */
    private static final String SAVED = AeroSwashplate.MOD_ID + ":rotor_part";

    /**
     * The parts without colliders, and when a rotor claimed them last
     */
    private static final Map<ServerSubLevel, Long> HIDDEN = new HashMap<>();
    /**
     * Bodies added since the last physics step (what was saved with them only comes after they are added)
     */
    private static final List<ServerSubLevel> ADDED = new ArrayList<>();

    private RotorColliders() {
    }

    /**
     * Once for every level, when its bodies can be watched.
     */
    public static void watch(final Level level, final SubLevelContainer container) {
        if (level instanceof ServerLevel) {
            container.addObserver(new SubLevelObserver() {
                @Override
                public void onSubLevelAdded(final SubLevel subLevel) {
                    if (subLevel instanceof final ServerSubLevel part) {
                        ADDED.add(part);
                    }
                }
            });
        }
    }

    /**
     * Claims a part of a rotor for the next ticks.
     */
    public static void claim(final ServerLevel level, final ServerSubLevel part) {
        if (HIDDEN.put(part, level.getGameTime()) == null) {
            save(part, true);
            handOver(level, part, true);
        }
    }

    /**
     * Before every physics step: loaded parts of rotors lose their colliders again, those that have come off get them back.
     */
    public static void update(final ServerLevel level) {
        final long time = level.getGameTime();
        final Iterator<ServerSubLevel> added = ADDED.iterator();
        while (added.hasNext()) {
            final ServerSubLevel part = added.next();
            if (part.getLevel() == level) {
                added.remove();
                if (!part.isRemoved() && isSaved(part) && HIDDEN.putIfAbsent(part, time + LOADING) == null) {
                    handOver(level, part, true);
                }
            }
        }
        if (HIDDEN.isEmpty()) {
            return;
        }
        final Iterator<Map.Entry<ServerSubLevel, Long>> parts = HIDDEN.entrySet().iterator();
        while (parts.hasNext()) {
            final Map.Entry<ServerSubLevel, Long> entry = parts.next();
            final ServerSubLevel part = entry.getKey();
            if (part.isRemoved()) {
                parts.remove();
            } else if (part.getLevel() == level && time - entry.getValue() > TIMEOUT) {
                parts.remove();
                save(part, false);
                handOver(level, part, false);
            }
        }
    }

    public static void clear(final ServerLevel level) {
        HIDDEN.keySet().removeIf(part -> part.getLevel() == level);
        ADDED.removeIf(part -> part.getLevel() == level);
    }

    /**
     * @return whether the blocks of a chunk belong to a part of a rotor and are kept from the engine
     */
    public static boolean isHidden(final ServerLevel level, final int chunkX, final int chunkZ) {
        if (HIDDEN.isEmpty()) {
            return false;
        }
        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        final LevelPlot plot = container != null ? container.getPlot(chunkX, chunkZ) : null;
        return plot != null && plot.getSubLevel() instanceof final ServerSubLevel part && HIDDEN.containsKey(part);
    }

    public static boolean isHidden(final ServerSubLevel part) {
        return HIDDEN.containsKey(part);
    }

    private static boolean isSaved(final ServerSubLevel part) {
        final CompoundTag data = part.getUserDataTag();
        return data != null && data.getBoolean(SAVED);
    }

    private static void save(final ServerSubLevel part, final boolean hidden) {
        // (others may keep something there as well)
        final CompoundTag data = part.getUserDataTag();
        if (hidden) {
            final CompoundTag tag = data != null ? data : new CompoundTag();
            tag.putBoolean(SAVED, true);
            part.setUserDataTag(tag);
        } else if (data != null) {
            data.remove(SAVED);
            if (data.isEmpty()) {
                part.setUserDataTag(null);
            }
        }
    }

    /**
     * Tells the engine about all blocks of a part once more.
     */
    private static void handOver(final ServerLevel level, final ServerSubLevel part, final boolean hidden) {
        final ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || part.isRemoved()) {
            return;
        }
        final PhysicsPipeline pipeline = container.physicsSystem().getPipeline();
        for (final PlotChunkHolder holder : part.getPlot().getLoadedChunks()) {
            final LevelChunk chunk = holder.getChunk();
            for (int i = 0; i < chunk.getSectionsCount(); i++) {
                final LevelChunkSection section = chunk.getSection(i);
                if (section.hasOnlyAir()) {
                    continue;
                }
                final SectionPos at = SectionPos.of(chunk.getPos(), chunk.getSectionYFromSectionIndex(i));
                if (!hidden) {
                    pipeline.handleChunkSectionAddition(section, at.x(), at.y(), at.z(), true);
                    continue;
                }
                // (a whole section only adds blocks to those the engine has of a body, a changed block also takes one away)
                for (int x = 0; x < 16; x++) {
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            final BlockState state = section.getBlockState(x, y, z);
                            if (!state.isAir()) {
                                pipeline.handleBlockChange(at, section, x, y, z, state, state);
                            }
                        }
                    }
                }
            }
        }
    }
}
