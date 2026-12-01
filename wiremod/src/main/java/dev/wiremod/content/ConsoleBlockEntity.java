package dev.wiremod.content;

import dev.wiremod.network.WireNetwork;
import dev.wiremod.network.WirePayloads;
import dev.wiremod.registry.ModBlockEntities;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntListIterator;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

public class ConsoleBlockEntity extends BlockEntity {
   public static final int MAX_KEYS = 32;
   public static final int PULSE_TICKS = 4;
   public static final float STICK_PX = 30.0F;
   private static final double REACH_MARGIN = 3.0;
   @Nullable
   private UUID user;
   private final IntOpenHashSet pressed = new IntOpenHashSet();
   private final IntOpenHashSet levers = new IntOpenHashSet();
   private final IntOpenHashSet latched = new IntOpenHashSet();
   private final IntOpenHashSet pulsing = new IntOpenHashSet();
   private final Int2LongOpenHashMap pulseUntil = new Int2LongOpenHashMap();
   private int speedX;
   private int speedY;
   private float stickX;
   private float stickY;
   private final int[] padLevels = new int[KeyNames.PAD_AXES.length];
   private static final Map<Level, Long2ObjectOpenHashMap<ConsoleBlockEntity.Session>> MOVED = new WeakHashMap<>();
   private static final long MOVED_TTL = 100L;

   public ConsoleBlockEntity(BlockPos pos, BlockState state) {
      super((BlockEntityType)ModBlockEntities.CONSOLE.get(), pos, state);
   }

   @Nullable
   public static ConsoleBlockEntity at(BlockGetter level, BlockPos pos) {
      return level.getBlockEntity(pos) instanceof ConsoleBlockEntity be ? be : null;
   }

   public boolean isLever(int channel) {
      return this.levers.contains(channel);
   }

   public int level(int channel) {
      int axis = KeyNames.padAxisIndex(channel);
      if (axis >= 0) {
         return this.padLevels[axis];
      } else if (KeyNames.isMove(channel)) {
         boolean stick = this.levers.contains(channel);

         float v = switch (channel) {
            case 1020 -> -(stick ? this.stickX : (float)this.speedX);
            case 1021 -> stick ? this.stickX : (float)this.speedX;
            case 1022 -> -(stick ? this.stickY : (float)this.speedY);
            default -> stick ? this.stickY : (float)this.speedY;
         };
         return Mth.clamp(Math.round(v), 0, 15);
      } else if (this.levers.contains(channel)) {
         return this.latched.contains(channel) ? 15 : 0;
      } else if (KeyNames.isWheel(channel)) {
         return this.pulsing.contains(channel) ? 15 : 0;
      } else {
         return this.pressed.contains(channel) ? 15 : 0;
      }
   }

   public boolean isActive(int channel) {
      return this.level(channel) > 0;
   }

   private boolean isUser(Player player) {
      this.claimMovedSession();
      return player.getUUID().equals(this.user);
   }

   @Nullable
   public ConsoleBlockEntity.Session takeSession() {
      if (this.user != null && this.level != null) {
         ConsoleBlockEntity.Session s = new ConsoleBlockEntity.Session(
            this.user, this.pressed.toIntArray(), (int[])this.padLevels.clone(), this.level.getGameTime()
         );
         this.user = null;
         return s;
      } else {
         return null;
      }
   }

   public static void carrySession(ServerLevel level, BlockPos newPos, ConsoleBlockEntity.Session session) {
      MOVED.computeIfAbsent(level, l -> new Long2ObjectOpenHashMap()).put(newPos.asLong(), session);
   }

   private void claimMovedSession() {
      if (this.user == null && this.level instanceof ServerLevel serverLevel) {
         Long2ObjectOpenHashMap<ConsoleBlockEntity.Session> map = MOVED.get(serverLevel);
         if (map != null && !map.isEmpty()) {
            long now = serverLevel.getGameTime();
            map.values().removeIf(sx -> now - sx.time() > 100L);
            ConsoleBlockEntity.Session s = (ConsoleBlockEntity.Session)map.remove(this.worldPosition.asLong());
            if (s != null) {
               this.user = s.user();

               for (int key : s.pressed()) {
                  if (this.accepts(key)) {
                     this.pressed.add(key);
                  }
               }

               if (s.pad().length == this.padLevels.length) {
                  System.arraycopy(s.pad(), 0, this.padLevels, 0, this.padLevels.length);
               }

               this.onStateChanged();
            }
         }
      }
   }

   public boolean accepts(int channel) {
      if (this.getBlockState().getBlock() instanceof ConsoleBlock console && console.accepts(channel)) {
         return true;
      }

      return false;
   }

   @Nullable
   public ServerPlayer tryOccupy(ServerPlayer player) {
      ServerPlayer current = this.validUser();
      if (current != null && current != player) {
         return current;
      } else {
         if (!this.isUser(player)) {
            this.releaseAll();
            this.user = player.getUUID();
         }

         return null;
      }
   }

   public void stopUsing(Player player) {
      if (this.isUser(player)) {
         this.user = null;
         this.releaseAll();
      }
   }

   public void setKey(Player player, int key, boolean down) {
      if (this.isUser(player) && this.accepts(key) && !KeyNames.isMove(key) && !KeyNames.isPadAxis(key) && this.level != null) {
         if (KeyNames.isWheel(key)) {
            if (down) {
               if (this.levers.contains(key)) {
                  this.toggleLatched(key);
               } else {
                  this.pulseUntil.put(key, this.level.getGameTime() + 4L);
                  this.pulsing.add(key);
               }

               this.click();
               this.onStateChanged();
            }
         } else {
            if (down) {
               if (this.pressed.size() >= 32 || !this.pressed.add(key)) {
                  return;
               }

               if (this.levers.contains(key)) {
                  this.toggleLatched(key);
               }

               this.click();
            } else if (!this.pressed.remove(key)) {
               return;
            }

            this.onStateChanged();
         }
      }
   }

   public void mouseMove(Player player, float dx, float dy, int sx, int sy) {
      if (this.isUser(player) && Float.isFinite(dx) && Float.isFinite(dy)) {
         int before = this.moveSignature();
         float newX = Mth.clamp(this.stickX + dx / 30.0F, -15.0F, 15.0F);
         float newY = Mth.clamp(this.stickY + dy / 30.0F, -15.0F, 15.0F);
         if (newX != this.stickX || newY != this.stickY) {
            this.stickX = newX;
            this.stickY = newY;
            this.setChanged();
         }

         this.speedX = Mth.clamp(sx, -15, 15);
         this.speedY = Mth.clamp(sy, -15, 15);
         if (this.moveSignature() != before) {
            this.onStateChanged();
         }
      }
   }

   public void padAxes(Player player, byte[] levels) {
      if (this.isUser(player) && levels.length == this.padLevels.length && this.accepts(1120)) {
         boolean changed = false;

         for (int i = 0; i < this.padLevels.length; i++) {
            int v = Mth.clamp(levels[i], 0, 15);
            if (this.padLevels[i] != v) {
               this.padLevels[i] = v;
               changed = true;
            }
         }

         if (changed) {
            this.onStateChanged();
         }
      }
   }

   private int moveSignature() {
      return this.level(1020) | this.level(1021) << 4 | this.level(1022) << 8 | this.level(1023) << 12;
   }

   private void toggleLatched(int key) {
      if (!this.latched.remove(key)) {
         this.latched.add(key);
      }

      this.setChanged();
   }

   private void click() {
      if (this.level != null) {
         this.level
            .playSound(null, this.worldPosition, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.25F, 1.7F + this.level.getRandom().nextFloat() * 0.3F);
      }
   }

   public void setMode(int key, boolean lever) {
      if (this.accepts(key) && !KeyNames.isPadAxis(key)) {
         boolean changed = lever ? this.levers.add(key) : this.levers.remove(key);
         if (changed) {
            this.latched.remove(key);
            if (key == 1020 || key == 1021) {
               this.stickX = 0.0F;
            } else if (key == 1022 || key == 1023) {
               this.stickY = 0.0F;
            }

            this.setChanged();
            this.onStateChanged();
         }
      }
   }

   void serverTick() {
      this.claimMovedSession();
      if (!this.pulseUntil.isEmpty() && this.level != null) {
         long now = this.level.getGameTime();
         IntArrayList expired = new IntArrayList();
         this.pulseUntil.forEach((keyx, until) -> {
            if (until <= now) {
               expired.add(keyx);
            }
         });
         if (!expired.isEmpty()) {
            IntListIterator var4 = expired.iterator();

            while (var4.hasNext()) {
               int key = (Integer)var4.next();
               this.pulseUntil.remove(key);
               this.pulsing.remove(key);
            }

            this.onStateChanged();
         }
      }

      if (this.user != null && this.validUser() == null && this.level instanceof ServerLevel serverLevel) {
         ServerPlayer var7 = serverLevel.getServer().getPlayerList().getPlayer(this.user);
         this.user = null;
         this.releaseAll();
         if (var7 != null) {
            PacketDistributor.sendToPlayer(var7, new WirePayloads.TypewriterKick(this.worldPosition), new CustomPacketPayload[0]);
         }
      }
   }

   @Nullable
   private ServerPlayer validUser() {
      if (this.user != null && this.level instanceof ServerLevel serverLevel) {
         ServerPlayer player = serverLevel.getServer().getPlayerList().getPlayer(this.user);
         return player != null && player.level() == this.level && player.isAlive() && player.canInteractWithBlock(this.worldPosition, 3.0) ? player : null;
      } else {
         return null;
      }
   }

   private void releaseAll() {
      boolean pad = false;

      for (int v : this.padLevels) {
         pad |= v != 0;
      }

      if (!this.pressed.isEmpty() || this.speedX != 0 || this.speedY != 0 || pad) {
         this.pressed.clear();
         this.speedX = 0;
         this.speedY = 0;
         Arrays.fill(this.padLevels, 0);
         this.onStateChanged();
      }
   }

   private boolean anyActive() {
      if (this.latched.isEmpty() && this.pulsing.isEmpty()) {
         IntIterator var1 = this.pressed.iterator();

         while (var1.hasNext()) {
            int key = (Integer)var1.next();
            if (!this.levers.contains(key)) {
               return true;
            }
         }

         for (int v : this.padLevels) {
            if (v > 0) {
               return true;
            }
         }

         return this.moveSignature() != 0;
      } else {
         return true;
      }
   }

   private void onStateChanged() {
      if (this.level instanceof ServerLevel serverLevel) {
         WireNetwork.pushConsole(serverLevel, this.worldPosition, this);
         BlockState var4 = this.getBlockState();
         boolean any = this.anyActive();
         if (var4.hasProperty(ConsoleBlock.POWERED) && (Boolean)var4.getValue(ConsoleBlock.POWERED) != any) {
            this.level.setBlock(this.worldPosition, (BlockState)var4.setValue(ConsoleBlock.POWERED, any), 2);
         } else {
            this.level.sendBlockUpdated(this.worldPosition, var4, var4, 2);
         }
      }
   }

   protected void saveAdditional(CompoundTag tag, Provider registries) {
      super.saveAdditional(tag, registries);
      tag.putIntArray("Levers", this.levers.toIntArray());
      tag.putIntArray("On", this.latched.toIntArray());
      tag.putFloat("StickX", this.stickX);
      tag.putFloat("StickY", this.stickY);
   }

   public CompoundTag getUpdateTag(Provider registries) {
      CompoundTag tag = new CompoundTag();
      tag.putIntArray("Keys", this.pressed.toIntArray());
      tag.putIntArray("Levers", this.levers.toIntArray());
      tag.putIntArray("On", this.latched.toIntArray());
      tag.putIntArray("Pulse", this.pulsing.toIntArray());
      tag.putInt("SpeedX", this.speedX);
      tag.putInt("SpeedY", this.speedY);
      tag.putFloat("StickX", this.stickX);
      tag.putFloat("StickY", this.stickY);
      byte[] pad = new byte[this.padLevels.length];

      for (int i = 0; i < pad.length; i++) {
         pad[i] = (byte)this.padLevels[i];
      }

      tag.putByteArray("Pad", pad);
      return tag;
   }

   public Packet<ClientGamePacketListener> getUpdatePacket() {
      return ClientboundBlockEntityDataPacket.create(this);
   }

   protected void loadAdditional(CompoundTag tag, Provider registries) {
      super.loadAdditional(tag, registries);
      readKeys(tag, "Keys", this.pressed);
      readKeys(tag, "Levers", this.levers);
      readKeys(tag, "On", this.latched);
      readKeys(tag, "Pulse", this.pulsing);
      if (tag.contains("SpeedX")) {
         this.speedX = Mth.clamp(tag.getInt("SpeedX"), -15, 15);
         this.speedY = Mth.clamp(tag.getInt("SpeedY"), -15, 15);
      }

      byte[] pad = tag.getByteArray("Pad");
      if (pad.length == this.padLevels.length) {
         for (int i = 0; i < pad.length; i++) {
            this.padLevels[i] = Mth.clamp(pad[i], 0, 15);
         }
      }

      if (tag.contains("StickX")) {
         this.stickX = finiteClamp(tag.getFloat("StickX"));
         this.stickY = finiteClamp(tag.getFloat("StickY"));
      }
   }

   private static float finiteClamp(float v) {
      return Float.isFinite(v) ? Mth.clamp(v, -15.0F, 15.0F) : 0.0F;
   }

   private static void readKeys(CompoundTag tag, String name, IntOpenHashSet into) {
      if (tag.contains(name)) {
         into.clear();

         for (int key : tag.getIntArray(name)) {
            if (KeyNames.isValid(key)) {
               into.add(key);
            }
         }
      }
   }

   public static record Session(UUID user, int[] pressed, int[] pad, long time) {
   }
}
