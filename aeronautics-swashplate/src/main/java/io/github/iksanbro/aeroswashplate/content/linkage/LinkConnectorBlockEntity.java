package io.github.iksanbro.aeroswashplate.content.linkage;

import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.api.schematic.requirement.SpecialBlockEntityItemRequirement;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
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
     */
    private void fitOldLinks() {
        for (final Link link : new ArrayList<>(this.links)) {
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
            final UUID old = this.id;
            this.id = UUID.randomUUID();
            this.renamePartners(old);
            this.notifyUpdate();
        }
        LinkRegistry.put(level, this.id, this.worldPosition);
        LinkRegistry.addConnector(this);
        this.registered = true;
    }

    /**
     * Partners next to us (same frame) still know our old id.
     */
    private void renamePartners(final UUID oldId) {
        for (final Link link : this.links) {
            if (link.other().kind() == LinkEnd.Kind.CONNECTOR
                    && this.resolve(link) instanceof final LinkConnectorBlockEntity partner) {
                partner.replaceLinkEnd(link.linkId(), end -> end.withId(this.id));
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
     * Finds the block entity at the far end of a link: at its last known place, else by its id.
     */
    public @Nullable BlockEntity resolve(final Link link) {
        final Level level = this.getLevel();
        if (level == null) {
            return null;
        }
        final LinkEnd end = link.other();
        final BlockPos guess = this.worldPosition.offset(end.offset());
        if (level.isLoaded(guess)) {
            final BlockEntity blockEntity = level.getBlockEntity(guess);
            if (blockEntity instanceof final LinkPoint point && point.linkPointId().equals(end.id())) {
                return blockEntity;
            }
            // a copy of a structure (a schematic): the partner is where it should be and links back to us
            if (end.kind() == LinkEnd.Kind.CONNECTOR && blockEntity instanceof final LinkConnectorBlockEntity partner
                    && partner.hasLink(link.linkId())) {
                return blockEntity;
            }
            // a copy of a ring, which took a new id
            if (end.kind() == LinkEnd.Kind.RING && blockEntity instanceof final RingBlockEntity ring
                    && end.id().equals(ring.formerLinkPointId())) {
                if (!level.isClientSide) {
                    this.replaceLinkEnd(link.linkId(), e -> e.withId(ring.linkPointId()));
                }
                return blockEntity;
            }
        }
        final BlockPos known = LinkRegistry.get(level, end.id());
        if (known != null && level.isLoaded(known)) {
            final BlockEntity blockEntity = level.getBlockEntity(known);
            if (blockEntity instanceof final LinkPoint point && point.linkPointId().equals(end.id())) {
                return blockEntity;
            }
        }
        return null;
    }

    public boolean hasLink(final UUID linkId) {
        for (final Link link : this.links) {
            if (link.linkId().equals(linkId)) {
                return true;
            }
        }
        return false;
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
     */
    void onBroken() {
        final Level level = this.getLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        int items = 0;
        for (final Link link : new ArrayList<>(this.links)) {
            if (link.other().kind() == LinkEnd.Kind.CONNECTOR && this.resolve(link) instanceof final LinkConnectorBlockEntity partner) {
                partner.removeLink(link.linkId());
            }
            items++;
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
        int owned = 0;
        for (final Link link : this.links) {
            if (link.owner()) {
                owned++;
            }
        }
        return owned == 0 ? ItemRequirement.NONE
                : new ItemRequirement(ItemRequirement.ItemUseType.CONSUME, new ItemStack(AeroRegistry.LINK_ITEM.get(), owned));
    }

    @Override
    protected void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putUUID("LinkPointId", this.id);
        final ListTag list = new ListTag();
        for (final Link link : this.links) {
            list.add(link.save());
        }
        tag.put("Links", list);
    }

    @Override
    protected void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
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
        for (final Tag element : tag.getList("Links", Tag.TAG_COMPOUND)) {
            this.links.add(Link.load((CompoundTag) element));
        }
    }
}
