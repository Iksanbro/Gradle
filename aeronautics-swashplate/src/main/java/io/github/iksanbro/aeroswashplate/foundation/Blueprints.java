package io.github.iksanbro.aeroswashplate.foundation;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.schematic.SubLevelSchematicSerializationContext;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Crafts that are copied the way Sable means it: into a schematic of Create, or with a tool of another mod that uses the same
 * thing. While the blocks are written, Sable knows which bodies come along and how they are called in the blueprint, while they
 * are placed it knows which new bodies they became.
 */
public final class Blueprints {
    /**
     * A copy, and what its ids are made of. Two copies of the same blueprint have nothing in common.
     */
    private static final Map<SubLevelSchematicSerializationContext, UUID> COPIES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private Blueprints() {
    }

    /**
     * @return how the block that is saved right now has to be written, {@code null} if it does not go into a blueprint
     */
    public static @Nullable CopyMap saving() {
        final SubLevelSchematicSerializationContext context = context(SubLevelSchematicSerializationContext.Type.SAVE);
        return context != null ? new SableMap(context, null) : null;
    }

    /**
     * @return how the block that is loaded right now has to be read, {@code null} if it does not come from a blueprint
     */
    public static @Nullable CopyMap placing() {
        final SubLevelSchematicSerializationContext context = context(SubLevelSchematicSerializationContext.Type.PLACE);
        return context != null ? new SableMap(context, COPIES.computeIfAbsent(context, c -> UUID.randomUUID())) : null;
    }

    /**
     * @return while a blueprint is made: whether the block there goes into it, too
     */
    public static boolean comesAlong(final Level level, final BlockPos pos) {
        final SubLevelSchematicSerializationContext context = context(SubLevelSchematicSerializationContext.Type.SAVE);
        if (context == null) {
            return false;
        }
        final SubLevel body = Sable.HELPER.getContaining(level, pos);
        if (body != null && context.getMapping(body) != null) {
            return true;
        }
        final BoundingBox3i box = context.getBoundingBox();
        return box != null && box.contains(pos.getX(), pos.getY(), pos.getZ());
    }

    private static @Nullable SubLevelSchematicSerializationContext context(final SubLevelSchematicSerializationContext.Type type) {
        final SubLevelSchematicSerializationContext context = SubLevelSchematicSerializationContext.getCurrentContext();
        return context != null && context.getType() == type ? context : null;
    }

    /**
     * @param copy what the ids of the copy are made of, {@code null} to leave the ids as they are (in the blueprint)
     */
    private record SableMap(SubLevelSchematicSerializationContext context, @Nullable UUID copy) implements CopyMap {
        @Override
        public @Nullable UUID body(final UUID body) {
            final SubLevelSchematicSerializationContext.SchematicMapping mapping = this.context.getMapping(body);
            return mapping != null ? mapping.newUUID() : null;
        }

        @Override
        public @Nullable BlockPos block(final UUID body, final BlockPos pos) {
            final SubLevelSchematicSerializationContext.SchematicMapping mapping = this.context.getMapping(body);
            return mapping != null ? mapping.transform().apply(pos) : null;
        }

        @Override
        public UUID id(final UUID id) {
            return this.copy == null ? id : UUID.nameUUIDFromBytes((this.copy + "/" + id).getBytes(StandardCharsets.UTF_8));
        }
    }
}
