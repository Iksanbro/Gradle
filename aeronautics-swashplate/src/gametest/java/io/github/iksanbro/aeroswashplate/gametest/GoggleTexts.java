package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * What the goggles say about every block of the mod in the scenes of the client check. The texts are made on the client only (Create asks
 * for the width of the letters), so this is no test of the server.
 */
final class GoggleTexts {
    /**
     * A sign before nothing, a number that is none, a text without its translation or without its value
     */
    private static final Pattern NONSENSE = Pattern.compile("(?<![\\d.])[-+]0(?:\\.0+)?(?![\\d.])|NaN|Infinity|∞|\uFFFD|aeroswashplate\\.|%[sd]|%%");
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");

    /**
     * Every kind of line with the first example of it
     */
    private static final Map<String, String> READ = new TreeMap<>();
    private static final Map<String, String> MAKES_NO_SENSE = new TreeMap<>();

    private GoggleTexts() {
    }

    static void read(final ClientLevel level, final ChunkPos around) {
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) {
                read(level.getChunkSource().getChunkNow(around.x + x, around.z + z));
            }
        }
        for (final SubLevel craft : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            for (final PlotChunkHolder holder : craft.getPlot().getLoadedChunks()) {
                read(holder.getChunk());
            }
        }
    }

    private static void read(final LevelChunk chunk) {
        if (chunk == null) {
            return;
        }
        for (final BlockEntity blockEntity : List.copyOf(chunk.getBlockEntities().values())) {
            final var block = BuiltInRegistries.BLOCK.getKey(blockEntity.getBlockState().getBlock());
            if (block.getNamespace().equals(AeroSwashplate.MOD_ID) && blockEntity instanceof final IHaveGoggleInformation informer) {
                final List<Component> lines = new ArrayList<>();
                informer.addToGoggleTooltip(lines, false);
                for (final Component line : lines) {
                    final String text = block.getPath() + ": " + line.getString().trim();
                    READ.putIfAbsent(NUMBER.matcher(text).replaceAll("N"), text);
                    if (NONSENSE.matcher(text).find()) {
                        MAKES_NO_SENSE.putIfAbsent(NUMBER.matcher(text).replaceAll("N"), text);
                    }
                }
            }
        }
    }

    static void report() {
        READ.values().forEach(line -> AeroSwashplate.LOGGER.info("[goggles] {}", line));
        AeroSwashplate.LOGGER.info("[visual] goggles: {} kinds of lines, without sense: {}", READ.size(), MAKES_NO_SENSE.values());
    }
}
