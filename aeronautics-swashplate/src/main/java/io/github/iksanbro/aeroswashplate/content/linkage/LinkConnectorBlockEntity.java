package io.github.iksanbro.aeroswashplate.content.linkage;

import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.api.schematic.requirement.SpecialBlockEntityItemRequirement;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.ryanhcode.sable.Sable;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.Blueprints;
import io.github.iksanbro.aeroswashplate.foundation.CopyMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Keeps the pitch links attached to a connector. Links are data, not blocks: they pass through other blocks.
 */
public class LinkConnectorBlockEntity extends SmartBlockEntity
        implements LinkPoint, SpecialBlockEntityItemRequirement, TransformableBlockEntity, IHaveGoggleInformation {
    /**
     * The ball of the joint sits this far out of the face the connector is mounted on [blocks]
     */
    public static final double BALL_HEIGHT = 4.5 / 16.0;
    /**
     * The item of a link in the data of a blueprint
     */
    private static final String ITEM = "Item";
    /**
     * No link on one body goes further than this [blocks]: the ends were on different bodies
     */
    private static final double LONGEST_OFFSET = LinkManager.MAX_LENGTH + 2.0;

    private UUID id = UUID.randomUUID();
    private final List<Link> links = new ArrayList<>();
    private boolean registered;

    public LinkConnectorBlockEntity(final BlockEntityType<?> type, final BlockPos pos, final BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(final List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public UUID linkPointId() {
        return this.id;
    }

    public List<Link> getLinks() {
        return Collections.unmodifiableList(this.links);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (!this.isRemoved()) {
            this.register();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.registered || this.level != null && this.level.getGameTime() % 20 == 0) {
            this.register();
        }
        if (this.level != null && !this.level.isClientSide) {
            this.findLostAzimuths();
            this.fitOldLinks();
        }
    }

    /**
     * Links to a ring made before the rings got their casing on one end were measured to a joint in the middle of the
     * ring block; the joint is now on the visible ring. They are made longer or shorter by the change once, so the
     * blades keep their pitch.
     * <p>
     * A link that lost its length is as long as its ends are apart.
     */
    private void fitOldLinks() {
        for (final Link link : new ArrayList<>(this.links)) {
            if (Double.isNaN(link.length())) {
                final Vector3d from = LinkManager.connectorWorld(this, false);
                final Vector3d to = LinkManager.otherEndWorld(this, link, false);
                if (from != null && to != null) {
                    this.replaceLink(link.linkId(), link.withLength(Math.max(1.0e-3, from.distance(to))));
                }
                continue;
            }
            if (link.geometry() >= Link.GEOMETRY) {
                continue;
            }
            if (link.other().kind() != LinkEnd.Kind.RING) {
                this.replaceLink(link.linkId(), link.withLength(link.length()));
                continue;
            }
            if (link.other().azimuthUnknown() || !(this.resolve(link) instanceof final RingBlockEntity ring)) {
                continue;
            }
            final Vector3d anchor = LinkManager.connectorWorld(this, false);
            if (anchor == null) {
                continue;
            }
            final double azimuth = link.other().azimuth();
            final double change = anchor.distance(ring.ringPointWorld(azimuth, false)) - anchor.distance(ring.legacyRingPointWorld(azimuth));
            this.replaceLink(link.linkId(), link.withLength(link.length() + change));
        }
    }

    /**
     * After the structure was rotated, the place of a link on its ring is found again: the point of the ring
     * closest to this connector, like when the link was made.
     */
    private void findLostAzimuths() {
        for (final Link link : new ArrayList<>(this.links)) {
            if (link.other().azimuthUnknown() && this.resolve(link) instanceof final RingBlockEntity ring) {
                final Vector3d anchor = LinkManager.connectorWorld(this, false);
                if (anchor != null) {
                    final float azimuth = (float) ring.azimuthTowards(anchor);
                    this.replaceLinkEnd(link.linkId(), end -> end.withAzimuth(azimuth));
                }
            }
        }
    }

    private void register() {
        final Level level = this.getLevel();
        if (level == null) {
            return;
        }
        // a copy of a structure (a schematic) brings the same id along: the copy takes a new one
        final BlockPos known = LinkRegistry.get(level, this.id);
        if (!level.isClientSide && known != null && !known.equals(this.worldPosition) && level.isLoaded(known)
                && level.getBlockEntity(known) instanceof final LinkConnectorBlockEntity other && other != this
                && other.id.equals(this.id)) {
            this.id = UUID.randomUUID();
            this.notifyUpdate();
        }
        LinkRegistry.put(level, this.id, this.worldPosition);
        LinkRegistry.addConnector(this);
        this.registered = true;
        this.settle();
    }

    /**
     * Makes sure that the links to what is on the same body (or like this connector in the world) name what is there. In a copy of a
     * craft they came with the ids of the original, and once the rotor is assembled the id is all that is left to go by: the links would
     * lead to the original.
     */
    public void settle() {
        final Level level = this.getLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        for (final Link link : List.copyOf(this.links)) {
            final BlockEntity inPlace = this.inPlace(link);
            if (inPlace != null && this.isMeant(link, inPlace)) {
                this.join(link, inPlace, link.other().offset());
            } else if (!this.findTurned(link)) {
                final BlockEntity partner = this.resolve(link);
                if (partner != null && partner == inPlace) {
                    this.join(link, partner, link.other().offset());
                } else if (link.other().offset().distSqr(BlockPos.ZERO) > LONGEST_OFFSET * LONGEST_OFFSET) {
                    this.findPlace(link, partner);
                }
            }
        }
        this.findLostAzimuths();
    }

    /**
     * A copy that was turned by a tool that does not turn the links with it (the structure block, for one): what the link ends on is a
     * quarter turn or more away from where it was.
     */
    private boolean findTurned(final Link link) {
        final LinkEnd end = link.other();
        for (final Rotation rotation : List.of(Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90)) {
            final BlockPos offset = end.offset().rotate(rotation);
            final BlockEntity turned = offset.equals(end.offset()) ? null : this.inPlace(link.withOther(
                    new LinkEnd(end.kind(), end.id(), offset, end.azimuth())));
            if (turned != null && this.isMeant(link, turned)) {
                this.replaceLinkEnd(link.linkId(), e -> e.withAzimuth(e.kind() == LinkEnd.Kind.RING ? Float.NaN : e.azimuth()));
                this.join(link, turned, offset);
                if (turned instanceof final LinkConnectorBlockEntity partner) {
                    partner.join(partner.link(link.linkId()), this, BlockPos.ZERO.subtract(offset));
                }
                return true;
            }
        }
        return false;
    }

    /**
     * A link that was made while the rotor was assembled does not know where its ends were on the same body. Once they are on one again it
     * can be noted, for a copy of the craft to go by.
     *
     * @param partner what the link ends on, by its id
     */
    private void findPlace(final Link link, @Nullable final BlockEntity partner) {
        if (partner != null && this.isOnSameBody(partner.getBlockPos())) {
            this.join(link, partner, partner.getBlockPos().subtract(this.worldPosition));
            if (partner instanceof final LinkConnectorBlockEntity connector) {
                connector.join(connector.link(link.linkId()), this, this.worldPosition.subtract(partner.getBlockPos()));
            }
        } else if (link.other().kind() == LinkEnd.Kind.RING) {
            // a copy that was made before that: its ring took a new id, but remembers the old one
            for (final RingBlockEntity ring : LinkRegistry.rings(this.getLevel())) {
                if (link.other().id().equals(ring.formerLinkPointId()) && this.isOnSameBody(ring.getBlockPos())
                        && LinkManager.isWithinReach(this, ring)) {
                    this.join(link, ring, ring.getBlockPos().subtract(this.worldPosition));
                    return;
                }
            }
        }
    }

    /**
     * Notes what a link ends on, on both ends.
     *
     * @param offset where that is from here, if both were on the same body
     */
    public void join(final Link link, final BlockEntity partner, final BlockPos offset) {
        final UUID partnerId = ((LinkPoint) partner).linkPointId();
        if (!partnerId.equals(link.other().id()) || !offset.equals(link.other().offset())) {
            this.replaceLinkEnd(link.linkId(), end -> new LinkEnd(end.kind(), partnerId, offset, end.azimuth()));
        }
        if (partner instanceof final LinkConnectorBlockEntity connector) {
            final Link back = connector.link(link.linkId());
            if (back != null && !this.id.equals(back.other().id())) {
                connector.replaceLinkEnd(link.linkId(), end -> end.withId(this.id));
            }
        }
    }

    @Override
    public void invalidate() {
        if (this.level != null) {
            LinkRegistry.remove(this.level, this.id, this.worldPosition);
            LinkRegistry.removeConnector(this);
        }
        this.registered = false;
        super.invalidate();
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * @return where the ball of the joint is, in the coordinates of the level or plot the connector is in
     */
    public Vector3d anchorLocal() {
        final Direction facing = this.getBlockState().hasProperty(LinkConnectorBlock.FACING)
                ? this.getBlockState().getValue(LinkConnectorBlock.FACING) : Direction.UP;
        final double out = 0.5 - BALL_HEIGHT;
        return new Vector3d(this.worldPosition.getX() + 0.5 - facing.getStepX() * out,
                this.worldPosition.getY() + 0.5 - facing.getStepY() * out,
                this.worldPosition.getZ() + 0.5 - facing.getStepZ() * out);
    }

    /**
     * Finds the block entity at the far end of a link: at its place on the same body, else (the rotor is assembled) by its id.
     */
    public @Nullable BlockEntity resolve(final Link link) {
        final Level level = this.getLevel();
        if (level == null) {
            return null;
        }
        final BlockEntity inPlace = this.inPlace(link);
        if (inPlace != null && this.isMeant(link, inPlace)) {
            return inPlace;
        }
        final LinkEnd end = link.other();
        final BlockPos known = LinkRegistry.get(level, end.id());
        BlockEntity named = known != null && level.isLoaded(known) ? level.getBlockEntity(known) : null;
        if (!(named instanceof final LinkPoint point) || !point.linkPointId().equals(end.id())
                || named instanceof final LinkConnectorBlockEntity partner && !partner.isLinkedBy(link.linkId(), this.id)
                || !LinkManager.isWithinReach(this, named)) {
            // (gone, or it belongs to the original of the craft this one is a copy of)
            named = null;
        }
        return inPlace != null && (named == null || !this.isOnSameBody(named.getBlockPos())) ? inPlace : named;
    }

    /**
     * @return the connector at the other end of a link, however far away it is by now: it may have come off with its blade
     */
    private @Nullable LinkConnectorBlockEntity partner(final Link link) {
        final Level level = this.getLevel();
        if (level == null || link.other().kind() != LinkEnd.Kind.CONNECTOR) {
            return null;
        }
        if (this.resolve(link) instanceof final LinkConnectorBlockEntity near) {
            return near;
        }
        final BlockPos known = LinkRegistry.get(level, link.other().id());
        return known != null && level.isLoaded(known) && level.getBlockEntity(known) instanceof final LinkConnectorBlockEntity far
                && far.isLinkedBy(link.linkId(), this.id) ? far : null;
    }

    /**
     * @return what is where a link ended the last time both ends were on the same body (or in the world), if they still are and a link
     * can end on it
     */
    private @Nullable BlockEntity inPlace(final Link link) {
        final LinkEnd end = link.other();
        final BlockPos there = this.worldPosition.offset(end.offset());
        if (this.level == null || !this.level.isLoaded(there)) {
            return null;
        }
        final BlockEntity blockEntity = this.level.getBlockEntity(there);
        final boolean fits = end.kind() == LinkEnd.Kind.RING ? blockEntity instanceof RingBlockEntity
                : blockEntity != this && blockEntity instanceof final LinkConnectorBlockEntity partner && partner.hasLink(link.linkId());
        return fits && (((LinkPoint) blockEntity).linkPointId().equals(end.id()) || this.isOnSameBody(there)) ? blockEntity : null;
    }

    /**
     * @param there what is {@link #inPlace}
     * @return whether that is surely what the link ends on, whatever has its id: a copy of a craft brings the ids of the original along
     */
    private boolean isMeant(final Link link, final BlockEntity there) {
        return !(there instanceof final RingBlockEntity ring) || link.other().id().equals(ring.linkPointId())
                || link.other().id().equals(ring.formerLinkPointId());
    }

    /**
     * @return whether this connector knows the link and that it ends on {@code other}
     */
    private boolean isLinkedBy(final UUID linkId, final UUID other) {
        final Link link = this.link(linkId);
        return link != null && link.other().id().equals(other);
    }

    private boolean isOnSameBody(final BlockPos pos) {
        return this.level != null && this.level.isLoaded(pos)
                && Sable.HELPER.getContaining(this.level, pos) == Sable.HELPER.getContaining(this.level, this.worldPosition);
    }

    public @Nullable Link link(final UUID linkId) {
        for (final Link link : this.links) {
            if (link.linkId().equals(linkId)) {
                return link;
            }
        }
        return null;
    }

    public boolean hasLink(final UUID linkId) {
        return this.link(linkId) != null;
    }

    void addLink(final Link link) {
        this.links.add(link);
        this.notifyUpdate();
    }

    boolean removeLink(final UUID linkId) {
        final boolean removed = this.links.removeIf(link -> link.linkId().equals(linkId));
        if (removed) {
            this.notifyUpdate();
        }
        return removed;
    }

    private void replaceLink(final UUID linkId, final Link replacement) {
        for (int i = 0; i < this.links.size(); i++) {
            if (this.links.get(i).linkId().equals(linkId)) {
                this.links.set(i, replacement);
            }
        }
        this.setChanged();
        this.notifyUpdate();
    }

    void replaceLinkEnd(final UUID linkId, final java.util.function.UnaryOperator<LinkEnd> change) {
        for (int i = 0; i < this.links.size(); i++) {
            final Link link = this.links.get(i);
            if (link.linkId().equals(linkId)) {
                this.links.set(i, link.withOther(change.apply(link.other())));
            }
        }
        this.notifyUpdate();
    }

    /**
     * The block was broken: the links go with it, their items drop.
     * <p>
     * Two connectors both know the link between them, but it has one item. The one that owns the link has it. The other one only drops it if
     * it can take the link off the owner: that one may be somewhere that is not loaded, and would drop the same item again one day.
     */
    void onBroken() {
        final Level level = this.getLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        int items = 0;
        for (final Link link : List.copyOf(this.links)) {
            final LinkConnectorBlockEntity partner = this.partner(link);
            final boolean taken = partner != null && partner.removeLink(link.linkId());
            if (link.owner() || link.other().kind() == LinkEnd.Kind.RING || taken) {
                items++;
            }
        }
        this.links.clear();
        if (items > 0) {
            Containers.dropItemStack(level, this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.5,
                    this.worldPosition.getZ() + 0.5, new ItemStack(AeroRegistry.LINK_ITEM.get(), items));
        }
    }

    /**
     * The structure was rotated or mirrored (a schematic, a contraption): so are the offsets to the partners.
     */
    @Override
    public void transform(final BlockEntity blockEntity, final StructureTransform transform) {
        for (int i = 0; i < this.links.size(); i++) {
            final Link link = this.links.get(i);
            final LinkEnd end = link.other();
            final LinkEnd moved = new LinkEnd(end.kind(), end.id(), transform.applyWithoutOffset(end.offset()),
                    end.kind() == LinkEnd.Kind.RING ? Float.NaN : end.azimuth());
            this.links.set(i, link.withOther(moved));
        }
        this.notifyUpdate();
    }

    @Override
    public boolean addToGoggleTooltip(final List<Component> tooltip, final boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ").append(Component.translatable("block." + AeroSwashplate.MOD_ID + ".link_connector")
                .withStyle(ChatFormatting.WHITE)));
        tooltip.add(Component.literal("     ").append(Component.translatable(AeroSwashplate.MOD_ID + ".connector.links",
                this.links.size()).withStyle(ChatFormatting.GRAY)));
        return true;
    }

    @Override
    public ItemRequirement getRequiredItems(final BlockState state) {
        final ItemStack items = linkItems(this.links);
        return items.isEmpty() ? ItemRequirement.NONE : new ItemRequirement(ItemRequirement.ItemUseType.CONSUME, items);
    }

    /**
     * @param saved the data of a connector
     * @return the items its links are made of
     */
    public static ItemStack linkItems(final CompoundTag saved) {
        return linkItems(loadLinks(saved));
    }

    private static ItemStack linkItems(final List<Link> links) {
        // (one of the two connectors of a link has its item)
        return new ItemStack(AeroRegistry.LINK_ITEM.get(), (int) links.stream().filter(Link::owner).count());
    }

    private static List<Link> loadLinks(final CompoundTag saved) {
        return saved.getList("Links", Tag.TAG_COMPOUND).stream().map(link -> Link.load((CompoundTag) link)).toList();
    }

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putUUID("LinkPointId", this.id);
        final boolean intoBlueprint = !clientPacket && Blueprints.saving() != null;
        final ListTag list = new ListTag();
        for (final Link link : this.links) {
            if (intoBlueprint && this.staysBehind(link)) {
                continue;
            }
            final CompoundTag saved = link.save();
            if (intoBlueprint && link.owner()) {
                saved.put(ITEM, itemOfLink());
            }
            list.add(saved);
        }
        tag.put("Links", list);
    }

    /**
     * @return whether only one end of a link goes into the blueprint that is made: then the link does not
     */
    private boolean staysBehind(final Link link) {
        final BlockEntity partner = this.resolve(link);
        return partner != null && partner.getLevel() != null && !Blueprints.comesAlong(partner.getLevel(), partner.getBlockPos());
    }

    /**
     * The item of a link, for the tools that look for items in the data of a blueprint to tell what it costs. (Create asks
     * {@link #getRequiredItems}.)
     */
    private static CompoundTag itemOfLink() {
        final CompoundTag item = new CompoundTag();
        item.putString("id", AeroRegistry.LINK_ITEM.getId().toString());
        item.putInt("count", 1);
        return item;
    }

    /**
     * Gives the data of a connector that is copied its own ids, the same ones its partners get.
     *
     * @return the same data
     */
    public static CompoundTag copied(final CompoundTag tag, final CopyMap copy) {
        copy.rename(tag, "LinkPointId");
        for (final Tag element : tag.getList("Links", Tag.TAG_COMPOUND)) {
            final CompoundTag link = (CompoundTag) element;
            copy.rename(link, "LinkId");
            copy.rename(link.getCompound("Other"), "Id");
        }
        return tag;
    }

    @Override
    protected void read(final CompoundTag saved, final HolderLookup.Provider registries, final boolean clientPacket) {
        final CopyMap copy = clientPacket ? null : Blueprints.placing();
        final CompoundTag tag = copy != null ? copied(saved.copy(), copy) : saved;
        super.read(tag, registries, clientPacket);
        if (tag.hasUUID("LinkPointId")) {
            final UUID read = tag.getUUID("LinkPointId");
            if (!read.equals(this.id) && this.level != null && this.registered) {
                LinkRegistry.remove(this.level, this.id, this.worldPosition);
                this.registered = false;
            }
            this.id = read;
        }
        this.links.clear();
        this.links.addAll(loadLinks(tag));
    }
}
