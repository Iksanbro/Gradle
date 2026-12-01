package dev.wiremod.content;

import com.simibubi.create.api.schematic.requirement.SpecialEntityItemRequirement;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.content.schematics.requirement.ItemRequirement.ItemUseType;
import dev.wiremod.WireConfig;
import dev.wiremod.client.ClientHooks;
import dev.wiremod.network.WireIndex;
import dev.wiremod.network.WireNetwork;
import dev.wiremod.registry.ModItems;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.SynchedEntityData.Builder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;

public class WireNodeEntity extends Entity implements SpecialEntityItemRequirement {
   public static final float HEIGHT = 0.02F;
   public static final double INSET = 0.02;
   private static final EntityDataAccessor<Byte> DATA_FACE = SynchedEntityData.defineId(WireNodeEntity.class, EntityDataSerializers.BYTE);
   private static final EntityDataAccessor<CompoundTag> DATA_STATE = SynchedEntityData.defineId(WireNodeEntity.class, EntityDataSerializers.COMPOUND_TAG);
   private static final EntityDataAccessor<Byte> DATA_POWER = SynchedEntityData.defineId(WireNodeEntity.class, EntityDataSerializers.BYTE);
   private Direction face = Direction.UP;
   private final List<WireLink> links = new ArrayList<>();
   private final LongOpenHashSet incoming = new LongOpenHashSet();
   private int inputPower;
   private int outputPower;
   private Rotation pendingRotation = Rotation.NONE;
   public long indexedHostKey = Long.MIN_VALUE;
   public Direction indexedFace;
   public long[] indexedPairs = new long[0];
   public boolean countedActive;
   public int accumulated;
   public int missingHostTicks;

   public WireNodeEntity(EntityType<? extends WireNodeEntity> type, Level level) {
      super(type, level);
      this.noPhysics = true;
   }

   public static Vec3 normalOf(Direction face) {
      return new Vec3((double)face.getStepX(), (double)face.getStepY(), (double)face.getStepZ());
   }

   public static Vec3 faceCenter(BlockPos host, Direction face) {
      return Vec3.atCenterOf(host).add(normalOf(face).scale(0.5));
   }

   public static Vec3 entityPosFor(BlockPos host, Direction face) {
      Vec3 center = faceCenter(host, face).subtract(normalOf(face).scale(0.02));
      return center.subtract(0.0, 0.01F, 0.0);
   }

   public void placeOn(BlockPos host, Direction face) {
      this.setFaceInternal(face);
      Vec3 p = entityPosFor(host, face);
      this.moveTo(p.x, p.y, p.z, 0.0F, 0.0F);
   }

   public BlockPos getHost() {
      return BlockPos.containing(this.getX(), this.getY() + 0.01F, this.getZ());
   }

   public Direction getFace() {
      return this.face;
   }

   public Vec3 faceCenter() {
      return faceCenter(this.getHost(), this.face);
   }

   public List<WireLink> links() {
      return Collections.unmodifiableList(this.links);
   }

   public boolean hasIncoming(long pairId) {
      return this.incoming.contains(pairId);
   }

   public boolean hasAnyIncoming() {
      return !this.incoming.isEmpty();
   }

   public long[] incomingArray() {
      return this.incoming.toLongArray();
   }

   public boolean isEmptyNode() {
      return this.links.isEmpty() && this.incoming.isEmpty();
   }

   public boolean isSource() {
      return !this.links.isEmpty();
   }

   public boolean isTarget() {
      return !this.incoming.isEmpty();
   }

   public int getInputPower() {
      return this.inputPower;
   }

   public int getOutputPower() {
      return this.outputPower;
   }

   public void addLink(WireLink link) {
      this.links.add(link);
      this.pushState();
   }

   public int removeLinksIf(Predicate<WireLink> filter) {
      int before = this.links.size();
      this.links.removeIf(filter);
      int removed = before - this.links.size();
      if (removed > 0) {
         this.pushState();
      }

      return removed;
   }

   public void addIncoming(long pairId) {
      if (this.incoming.add(pairId)) {
         this.pushState();
      }
   }

   public int incomingCount() {
      return this.incoming.size();
   }

   public void removeIncoming(long pairId) {
      if (this.incoming.remove(pairId)) {
         this.pushState();
      }
   }

   public void setLinksColor(int rgb) {
      for (WireLink l : this.links) {
         l.color = rgb;
      }

      this.pushState();
   }

   public void rebaseLink(WireLink link, BlockPos newOffset) {
      if (!link.offset.equals(newOffset)) {
         link.offset = newOffset;
         link.clearPath();
         this.pushState();
      }
   }

   public void mergeFrom(WireNodeEntity other) {
      boolean changed = false;

      for (WireLink l : other.links) {
         boolean exists = false;

         for (WireLink mine : this.links) {
            if (mine.sameAs(l)) {
               exists = true;
               break;
            }
         }

         if (!exists) {
            WireLink copy = WireLink.load(l.save());
            if (copy != null) {
               this.links.add(copy);
            }

            changed = true;
         }
      }

      LongIterator var8 = other.incoming.iterator();

      while (var8.hasNext()) {
         long id = (Long)var8.next();
         changed |= this.incoming.add(id);
      }

      if (changed) {
         this.pushState();
      }
   }

   public void setInputPower(int value) {
      if (value != this.inputPower) {
         this.inputPower = value;
         this.entityData.set(DATA_POWER, this.packPower());
      }
   }

   public void setOutputPowerRaw(int value) {
      if (value != this.outputPower) {
         this.outputPower = value;
         this.entityData.set(DATA_POWER, this.packPower());
      }
   }

   private byte packPower() {
      return (byte)((this.inputPower & 15) << 4 | this.outputPower & 15);
   }

   private void setFaceInternal(Direction newFace) {
      this.face = newFace;
      this.entityData.set(DATA_FACE, (byte)newFace.get3DDataValue());
   }

   private void pushState() {
      this.entityData.set(DATA_STATE, this.writeState());
      WireIndex.of(this.level()).reindex(this);
   }

   private CompoundTag writeState() {
      CompoundTag tag = new CompoundTag();
      ListTag list = new ListTag();

      for (WireLink l : this.links) {
         list.add(l.save());
      }

      tag.put("Links", list);
      tag.put("In", new LongArrayTag(this.incoming.toLongArray()));
      return tag;
   }

   private void readState(CompoundTag tag) {
      this.links.clear();
      ListTag list = tag.getList("Links", 10);

      for (int i = 0; i < list.size(); i++) {
         WireLink l = WireLink.load(list.getCompound(i));
         if (l != null) {
            this.links.add(l);
         }
      }

      this.incoming.clear();

      for (long id : tag.getLongArray("In")) {
         this.incoming.add(id);
      }
   }

   protected void defineSynchedData(Builder builder) {
      builder.define(DATA_FACE, (byte)Direction.UP.get3DDataValue());
      builder.define(DATA_STATE, new CompoundTag());
      builder.define(DATA_POWER, (byte)0);
   }

   public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
      super.onSyncedDataUpdated(key);
      if (this.level().isClientSide()) {
         if (DATA_FACE.equals(key)) {
            this.face = Direction.from3DDataValue((Byte)this.entityData.get(DATA_FACE));
            WireIndex.of(this.level()).reindex(this);
         } else if (DATA_STATE.equals(key)) {
            this.readState((CompoundTag)this.entityData.get(DATA_STATE));
            WireIndex.of(this.level()).reindex(this);
         } else if (DATA_POWER.equals(key)) {
            int v = (Byte)this.entityData.get(DATA_POWER) & 255;
            this.inputPower = v >> 4;
            this.outputPower = v & 15;
         }
      }
   }

   protected void readAdditionalSaveData(CompoundTag tag) {
      this.setFaceInternal(Direction.from3DDataValue(tag.getByte("Face")));
      this.readState(tag.getCompound("State"));
      this.entityData.set(DATA_STATE, this.writeState());
      this.inputPower = tag.getByte("PowerIn") & 15;
      this.outputPower = tag.getByte("PowerOut") & 15;
      this.entityData.set(DATA_POWER, this.packPower());
   }

   protected void addAdditionalSaveData(CompoundTag tag) {
      tag.putByte("Face", (byte)this.face.get3DDataValue());
      tag.put("State", this.writeState());
      tag.putByte("PowerIn", (byte)this.inputPower);
      tag.putByte("PowerOut", (byte)this.outputPower);
   }

   public float rotate(Rotation rotation) {
      if (rotation != Rotation.NONE) {
         this.transform(Mirror.NONE, rotation);
         this.pendingRotation = rotation;
      }

      return this.getYRot();
   }

   public float mirror(Mirror mirror) {
      if (mirror != Mirror.NONE) {
         this.transform(conjugate(mirror, this.pendingRotation), Rotation.NONE);
      }

      this.pendingRotation = Rotation.NONE;
      return this.getYRot();
   }

   public void moveWithBlocks(BlockPos newHost, Rotation rotation, LongSet moved) {
      BlockPos oldHost = this.getHost();

      for (WireLink l : this.links) {
         if (moved.contains(oldHost.offset(l.offset).asLong())) {
            if (rotation != Rotation.NONE) {
               l.offset = l.offset.rotate(rotation);
               l.targetFace = rotation.rotate(l.targetFace);
               l.transformPath(Mirror.NONE, rotation);
            }
         } else {
            l.clearPath();
         }

         l.cachedTarget = null;
      }

      Direction newFace = rotation.rotate(this.face);
      this.setFaceInternal(newFace);
      this.entityData.set(DATA_STATE, this.writeState());
      Vec3 pos = entityPosFor(newHost, newFace);
      this.setPos(pos.x, pos.y, pos.z);
      this.hasImpulse = true;
   }

   private static Mirror conjugate(Mirror mirror, Rotation applied) {
      boolean quarterTurn = applied == Rotation.CLOCKWISE_90 || applied == Rotation.COUNTERCLOCKWISE_90;
      if (!quarterTurn) {
         return mirror;
      } else {
         return mirror == Mirror.LEFT_RIGHT ? Mirror.FRONT_BACK : Mirror.LEFT_RIGHT;
      }
   }

   private void transform(Mirror mirror, Rotation rotation) {
      this.setFaceInternal(rotation.rotate(mirror.mirror(this.face)));

      for (WireLink l : this.links) {
         l.offset = mirrorOffset(l.offset, mirror).rotate(rotation);
         l.targetFace = rotation.rotate(mirror.mirror(l.targetFace));
         l.transformPath(mirror, rotation);
         l.cachedTarget = null;
      }

      this.pushState();
   }

   private static BlockPos mirrorOffset(BlockPos p, Mirror mirror) {
      return switch (mirror) {
         case LEFT_RIGHT -> new BlockPos(p.getX(), p.getY(), -p.getZ());
         case FRONT_BACK -> new BlockPos(-p.getX(), p.getY(), p.getZ());
         default -> p;
      };
   }

   public ItemRequirement getRequiredItems() {
      int wires = 0;

      for (WireLink l : this.links) {
         if (!l.rope) {
            wires++;
         }
      }

      return wires != 0 && WireConfig.consumeWire
         ? new ItemRequirement(ItemUseType.CONSUME, new ItemStack((ItemLike)ModItems.SIGNAL_WIRE.get(), wires))
         : ItemRequirement.NONE;
   }

   public void tick() {
      if (this.level().isClientSide() && this.indexedFace != null && (this.getHost().asLong() != this.indexedHostKey || this.getFace() != this.indexedFace)) {
         WireIndex.of(this.level()).reindex(this);
      }
   }

   public boolean hurt(DamageSource source, float amount) {
      if (this.isInvulnerableTo(source)) {
         return false;
      } else {
         if (this.level() instanceof ServerLevel serverLevel && source.getEntity() instanceof Player player) {
            int removed = WireNetwork.breakNode(serverLevel, this, player);
            if (removed > 0) {
               player.displayClientMessage(Component.translatable("message.wiremod.removed", new Object[]{removed}).withStyle(ChatFormatting.YELLOW), true);
            }

            return true;
         }

         return false;
      }
   }

   public InteractionResult interact(Player player, InteractionHand hand) {
      ItemStack held = player.getItemInHand(hand);
      if (hand == InteractionHand.MAIN_HAND && held.isEmpty() && ConsoleBlock.is(this.level(), this.getHost())) {
         return ConsoleBlock.useEmptyHand(this.level(), this.getHost(), player);
      } else if (held.getItem() instanceof DyeItem dye) {
         if (!this.level().isClientSide() && !this.links.isEmpty()) {
            this.setLinksColor(dye.getDyeColor().getTextureDiffuseColor() & 16777215);
         }

         return InteractionResult.sidedSuccess(this.level().isClientSide());
      } else if (held.getItem() instanceof WireItem) {
         if (!player.isShiftKeyDown() && ConsoleBlock.is(this.level(), this.getHost())) {
            if (this.level().isClientSide()) {
               ClientHooks.openChannelSelect(this.getHost(), this.face);
            }

            return InteractionResult.sidedSuccess(this.level().isClientSide());
         } else {
            if (this.level() instanceof ServerLevel serverLevel) {
               WireItem.handleFaceClick(serverLevel, player, held, this.getHost(), this.face, null);
            }

            return InteractionResult.sidedSuccess(this.level().isClientSide());
         }
      } else {
         return InteractionResult.PASS;
      }
   }

   public boolean isPickable() {
      return !this.isRemoved();
   }

   public float getPickRadius() {
      return 0.07F;
   }

   public ItemStack getPickResult() {
      return new ItemStack((ItemLike)ModItems.SIGNAL_WIRE.get());
   }

   public PushReaction getPistonPushReaction() {
      return PushReaction.IGNORE;
   }

   public boolean isIgnoringBlockTriggers() {
      return true;
   }

   public boolean displayFireAnimation() {
      return false;
   }
}
