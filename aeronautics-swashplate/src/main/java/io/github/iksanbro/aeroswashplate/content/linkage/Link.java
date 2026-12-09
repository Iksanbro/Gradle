package io.github.iksanbro.aeroswashplate.content.linkage;

import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/**
 * A pitch link (rod with ball joints at both ends) between a connector and another link point.
 * Both connectors of a connector-connector link keep a record of it; the owner draws it and drops its item.
 *
 * @param linkId shared by the two records of the same link
 * @param other  the far end
 * @param length rest length [blocks]
 * @param owner  whether this record owns the link
 * @param geometry the ring geometry the length was measured with: links to rings made before the rings got their
 *                 casing on one end (1) are fitted to the new joint once
 */
public record Link(UUID linkId, LinkEnd other, double length, boolean owner, int geometry) {
    public static final int GEOMETRY = 2;

    public Link(final UUID linkId, final LinkEnd other, final double length, final boolean owner) {
        this(linkId, other, length, owner, GEOMETRY);
    }

    public Link withOther(final LinkEnd newOther) {
        return new Link(this.linkId, newOther, this.length, this.owner, this.geometry);
    }

    public Link withLength(final double newLength) {
        return new Link(this.linkId, this.other, newLength, this.owner, GEOMETRY);
    }

    public CompoundTag save() {
        final CompoundTag tag = new CompoundTag();
        tag.putUUID("LinkId", this.linkId);
        tag.put("Other", this.other.save());
        tag.putDouble("Length", this.length);
        tag.putBoolean("Owner", this.owner);
        tag.putInt("Geometry", this.geometry);
        return tag;
    }

    public static Link load(final CompoundTag tag) {
        return new Link(tag.hasUUID("LinkId") ? tag.getUUID("LinkId") : UUID.randomUUID(),
                LinkEnd.load(tag.getCompound("Other")), tag.getDouble("Length"), tag.getBoolean("Owner"),
                tag.contains("Geometry") ? tag.getInt("Geometry") : 1);
    }
}
