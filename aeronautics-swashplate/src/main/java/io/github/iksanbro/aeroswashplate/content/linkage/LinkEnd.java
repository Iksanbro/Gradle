package io.github.iksanbro.aeroswashplate.content.linkage;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;

import java.util.UUID;

/**
 * The far end of a link, seen from a connector.
 *
 * @param kind    what the link is attached to there
 * @param id      id of that link point ({@link LinkPoint#linkPointId()})
 * @param offset  where it was, relative to the connector, the last time both were in the same frame. Copies of a
 *                structure (schematics) find their partner by it; after an assembly moved the two apart, the id does.
 * @param azimuth for a swashplate ring: where on the turning ring the link sits [rad]; NaN until it is known again
 *                after the structure was rotated
 */
public record LinkEnd(Kind kind, UUID id, BlockPos offset, float azimuth) {

    public enum Kind {
        CONNECTOR, RING
    }

    public LinkEnd withOffset(final BlockPos newOffset) {
        return new LinkEnd(this.kind, this.id, newOffset, this.azimuth);
    }

    public LinkEnd withAzimuth(final float newAzimuth) {
        return new LinkEnd(this.kind, this.id, this.offset, newAzimuth);
    }

    /**
     * @return whether the place on the ring is still to be found (after the structure was rotated, for example)
     */
    public boolean azimuthUnknown() {
        return this.kind == Kind.RING && Float.isNaN(this.azimuth);
    }

    public LinkEnd withId(final UUID newId) {
        return new LinkEnd(this.kind, newId, this.offset, this.azimuth);
    }

    public CompoundTag save() {
        final CompoundTag tag = new CompoundTag();
        tag.putString("Kind", this.kind.name());
        tag.putUUID("Id", this.id);
        tag.put("Offset", NbtUtils.writeBlockPos(this.offset));
        tag.putFloat("Azimuth", this.azimuth);
        return tag;
    }

    public static LinkEnd load(final CompoundTag tag) {
        Kind kind;
        try {
            kind = Kind.valueOf(tag.getString("Kind"));
        } catch (final IllegalArgumentException e) {
            kind = Kind.CONNECTOR;
        }
        final BlockPos offset = NbtUtils.readBlockPos(tag, "Offset").orElse(BlockPos.ZERO);
        return new LinkEnd(kind, tag.hasUUID("Id") ? tag.getUUID("Id") : new UUID(0, 0), offset, tag.getFloat("Azimuth"));
    }
}
