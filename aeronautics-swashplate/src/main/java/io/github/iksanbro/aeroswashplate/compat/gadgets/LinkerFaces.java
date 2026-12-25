package io.github.iksanbro.aeroswashplate.compat.gadgets;

import io.github.iksanbro.aeroswashplate.foundation.ControllerLevels;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * The linker of Create Aeronautics: Gadgets &amp; Gizmos puts a plate on a face of a block, and the controllers it links give the
 * block redstone through that plate, in 15 steps. A block of this mod also gets the exact value behind that redstone, as a
 * percentage.
 * <p>
 * No class of the other mod is needed here: the mixin ControllerRedstoneCompatMixin calls this.
 */
public final class LinkerFaces {
    /**
     * The mod with the controllers and the linker
     */
    public static final String MOD_ID = "createthrusters";

    /**
     * @param plate where the plate is, next to the block
     * @param side  the face of the block it is on
     */
    private record Face(ResourceKey<Level> dimension, BlockPos plate, Direction side) {
    }

    /**
     * What every controller gives through the plates, only used on the server. A plate gives the strongest, like redstone.
     */
    private static final Map<Face, ControllerLevels> GIVEN = new HashMap<>();

    private LinkerFaces() {
    }

    /**
     * A controller gives something else through a plate.
     *
     * @param source   the channel of the controller
     * @param value    part of a full signal, 0..1
     * @param redstone what the plate gives for it as redstone, 0..15
     */
    public static void give(final Level level, final BlockPos plate, final Direction side, final String source, final double value, final int redstone) {
        if (level.isClientSide) {
            return;
        }
        final Face face = new Face(level.dimension(), plate.immutable(), side);
        final ControllerLevels known = GIVEN.get(face);
        if (known == null && blockBehind(level, face) == null) {
            return;
        }
        final ControllerLevels given = known != null ? known : new ControllerLevels(1);
        given.give(source, new ControllerLevels.Given(0, value, redstone));
        // (also if it is the same again: a block that was just loaded waits for that)
        tell(level, face, given);
    }

    /**
     * A controller takes back all it gave, or one of its channels: it was broken, moved or linked to something else.
     *
     * @param source name of the channel, or the beginning of the names of its channels
     */
    public static void clear(final @Nullable Level level, final @Nullable String source) {
        if (level == null || level.getServer() == null || source == null || source.isBlank()) {
            return;
        }
        for (final Map.Entry<Face, ControllerLevels> entry : List.copyOf(GIVEN.entrySet())) {
            if (entry.getValue().release(name -> name.equals(source) || name.startsWith(source + ":"))) {
                final ServerLevel where = level.getServer().getLevel(entry.getKey().dimension());
                if (where != null) {
                    tell(where, entry.getKey(), entry.getValue());
                }
            }
        }
    }

    public static void clear() {
        GIVEN.clear();
    }

    /**
     * @return the block of this mod the plate is on, null if there is none or it is not loaded
     */
    private static @Nullable PercentInputs blockBehind(final Level level, final Face face) {
        final BlockPos pos = face.plate().relative(face.side().getOpposite());
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof final PercentInputs block ? block : null;
    }

    private static void tell(final Level level, final Face face, final ControllerLevels given) {
        if (given.isEmpty()) {
            GIVEN.remove(face);
        } else {
            GIVEN.put(face, given);
        }
        final PercentInputs block = blockBehind(level, face);
        if (block != null) {
            final int redstone = given.sources().values().stream().mapToInt(ControllerLevels.Given::redstone).max().orElse(0);
            block.give(MOD_ID + ":" + face.side().getSerializedName(), block.inputOn(face.side()), given.get(0), redstone);
        }
    }
}
