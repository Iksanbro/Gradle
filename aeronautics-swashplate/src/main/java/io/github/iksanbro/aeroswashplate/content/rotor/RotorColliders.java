package io.github.iksanbro.aeroswashplate.content.rotor;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelObserver;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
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
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Rotors touch nothing: neither the ground nor crafts.
 * <p>
 * A blade that turns through the ground hits other blocks in every step. For every hard contact Sable sends particles and
 * three sounds to the players: a craft that tipped over with its rotors running made two thousand sounds a second. Leaves,
 * glass and other fragile blocks are broken by every blade that comes by, each with its drops. And the engine worked out
 * contacts between all of them, while the hub carries the blades on in the next step anyway.
 * <p>
 * The engine knows a body by the blocks it is given. It is not given those of a rotor (see
 * {@code RapierPhysicsPipelineMixin}): the body keeps its speed, players still stand on it and hit it. A part that comes off its
 * rotor gets its blocks back.
 * <p>
 * A blade is not told its weight either: the craft bears it already (see {@code RotorMountHubBlockEntity#updateBladeMass}), and the
 * hub sets the blade where it belongs. Falling a little in every step and being set back kept the blades of a parked craft moving for
 * ever, and what moves is worked out: a parked helicopter cost the server more than a flying one.
 * <p>
 * What is a part of a rotor is saved with it: a loaded body moves at once, but its bearing may tick a moment later, and blades
 * in the ground would be thrown out of it meanwhile.
 */
public final class RotorColliders {
    /**
     * What a rotor said last about one of its parts
     */
    private static final class Claim {
        private long time;
        /**
         * whether the hub carries the part: a blade
         */
        private boolean carried;
    }

    /**
     * What the engine is told of the mass of a blade: that it has none. Nothing moves such a body but its own speed.
     */
    private record NoMass(@Nullable Vector3dc getCenterOfMass) implements MassData {
        private static final Matrix3dc NONE = new Matrix3d().zero();

        @Override
        public double getMass() {
            return 0.0;
        }

        @Override
        public double getInverseMass() {
            return 0.0;
        }

        @Override
        public Matrix3dc getInertiaTensor() {
            return NONE;
        }

        @Override
        public Matrix3dc getInverseInertiaTensor() {
            return NONE;
        }
    }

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
     * The parts without colliders
     */
    private static final Map<ServerSubLevel, Claim> HIDDEN = new HashMap<>();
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
        hide(level, part, level.getGameTime());
    }

    /**
     * Claims a blade for the next ticks: the hub sets it where it belongs in every physics step.
     */
    public static void carry(final ServerLevel level, final ServerSubLevel blade) {
        final Claim claim = hide(level, blade, level.getGameTime());
        if (!claim.carried) {
            claim.carried = true;
            weigh(level, blade);
        }
    }

    private static Claim hide(final ServerLevel level, final ServerSubLevel part, final long time) {
        Claim claim = HIDDEN.get(part);
        if (claim == null) {
            claim = new Claim();
            HIDDEN.put(part, claim);
            save(part, true);
            handOver(level, part, true);
        }
        claim.time = time;
        return claim;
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
                if (!part.isRemoved() && isSaved(part) && !HIDDEN.containsKey(part)) {
                    hide(level, part, time + LOADING);
                }
            }
        }
        if (HIDDEN.isEmpty()) {
            return;
        }
        final Iterator<Map.Entry<ServerSubLevel, Claim>> parts = HIDDEN.entrySet().iterator();
        while (parts.hasNext()) {
            final Map.Entry<ServerSubLevel, Claim> entry = parts.next();
            final ServerSubLevel part = entry.getKey();
            if (part.isRemoved()) {
                parts.remove();
            } else if (part.getLevel() == level && time - entry.getValue().time > TIMEOUT) {
                parts.remove();
                save(part, false);
                // (the engine only takes blocks inside the bounds it knows)
                if (entry.getValue().carried) {
                    weigh(level, part);
                }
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

    /**
     * @param mass the mass of a body
     * @return what the engine is told of it
     */
    public static MassData massForEngine(final MassData mass) {
        for (final Map.Entry<ServerSubLevel, Claim> entry : HIDDEN.entrySet()) {
            if (entry.getValue().carried && entry.getKey().getMassTracker() == mass) {
                return new NoMass(mass.getCenterOfMass());
            }
        }
        return mass;
    }

    /**
     * @param bounds the bounds of a body, in its plot
     * @return what the engine is told of them
     */
    public static BoundingBox3ic roomForEngine(final ServerSubLevel part, final BoundingBox3ic bounds) {
        final Claim claim = HIDDEN.isEmpty() ? null : HIDDEN.get(part);
        final Vector3dc center = claim != null && claim.carried ? part.getMassTracker().getCenterOfMass() : null;
        if (center == null) {
            return bounds;
        }
        final int x = within(center.x(), bounds.minX(), bounds.maxX());
        final int y = within(center.y(), bounds.minY(), bounds.maxY());
        final int z = within(center.z(), bounds.minZ(), bounds.maxZ());
        return new BoundingBox3i(x, y, z, x, y, z);
    }

    private static int within(final double at, final int least, final int most) {
        return Math.max(least, Math.min(most, (int) Math.floor(at)));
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
     * Tells the engine the mass and the bounds of a part once more.
     */
    private static void weigh(final ServerLevel level, final ServerSubLevel part) {
        final ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container != null && !part.isRemoved()) {
            container.physicsSystem().getPipeline().onStatsChanged(part);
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
