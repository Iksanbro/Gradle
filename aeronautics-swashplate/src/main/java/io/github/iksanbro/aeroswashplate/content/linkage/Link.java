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
 */
public record Link(UUID linkId, LinkEnd other, double length, boolean owner) {

    public Link withOther(final LinkEnd newOther) {
        return new Link(this.linkId, newOther, this.length, this.owner);
    }

    public CompoundTag save() {
        final CompoundTag tag = new CompoundTag();
        tag.putUUID("LinkId", this.linkId);
        tag.put("Other", this.other.save());
        tag.putDouble("Length", this.length);
        tag.putBoolean("Owner", this.owner);
        return tag;
    }

    public static Link load(final CompoundTag tag) {
        return new Link(tag.hasUUID("LinkId") ? tag.getUUID("LinkId") : UUID.randomUUID(),
                LinkEnd.load(tag.getCompound("Other")), tag.getDouble("Length"), tag.getBoolean("Owner"));
    }
}
