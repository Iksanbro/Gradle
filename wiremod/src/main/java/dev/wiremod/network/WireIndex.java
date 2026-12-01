package dev.wiremod.network;

import dev.wiremod.content.WireNodeEntity;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public final class WireIndex {
   private static final long[] NO_PAIRS = new long[0];
   private final boolean server;
   private final ObjectLinkedOpenHashSet<WireNodeEntity> nodes = new ObjectLinkedOpenHashSet();
   private final Long2ObjectOpenHashMap<WireNodeEntity[]> byHost = new Long2ObjectOpenHashMap();
   private final Long2ObjectOpenHashMap<List<WireNodeEntity>> byPair = new Long2ObjectOpenHashMap();
   int activeOutputs;

   public WireIndex(boolean server) {
      this.server = server;
   }

   public static WireIndex of(Level level) {
      return ((WireLevelAccess)level).wiremod$getIndex();
   }

   @Nullable
   public static WireIndex peek(Object level) {
      return level instanceof WireLevelAccess access ? access.wiremod$peekIndex() : null;
   }

   public Collection<WireNodeEntity> all() {
      return Collections.unmodifiableCollection(this.nodes);
   }

   public boolean isEmpty() {
      return this.nodes.isEmpty();
   }

   public boolean contains(WireNodeEntity node) {
      return this.nodes.contains(node);
   }

   public void add(WireNodeEntity node) {
      if (this.nodes.add(node)) {
         this.index(node);
         this.updateActive(node);
      }
   }

   public void remove(WireNodeEntity node) {
      if (this.nodes.remove(node)) {
         this.unindex(node);
         this.updateActive(node);
      }
   }

   public void reindex(WireNodeEntity node) {
      if (this.nodes.contains(node)) {
         this.unindex(node);
         this.index(node);
      }
   }

   public void updateActive(WireNodeEntity node) {
      boolean want = this.server && this.nodes.contains(node) && node.getOutputPower() > 0;
      if (want != node.countedActive) {
         node.countedActive = want;
         this.activeOutputs += want ? 1 : -1;
      }
   }

   @Nullable
   public WireNodeEntity get(BlockPos host, Direction face) {
      return this.getRaw(host.asLong(), face.get3DDataValue());
   }

   @Nullable
   public WireNodeEntity getRaw(long hostKey, int faceIndex) {
      WireNodeEntity[] arr = (WireNodeEntity[])this.byHost.get(hostKey);
      return arr == null ? null : arr[faceIndex];
   }

   public List<WireNodeEntity> withIncoming(long pairId) {
      List<WireNodeEntity> list = (List<WireNodeEntity>)this.byPair.get(pairId);
      return list == null ? List.of() : list;
   }

   private void index(WireNodeEntity node) {
      BlockPos host = node.getHost();
      Direction face = node.getFace();
      long key = host.asLong();
      WireNodeEntity[] arr = (WireNodeEntity[])this.byHost.get(key);
      if (arr == null) {
         arr = new WireNodeEntity[6];
         this.byHost.put(key, arr);
      }

      int i = face.get3DDataValue();
      if (arr[i] == null || arr[i].isRemoved()) {
         arr[i] = node;
      }

      node.indexedHostKey = key;
      node.indexedFace = face;
      long[] pairs = node.incomingArray();
      node.indexedPairs = pairs.length == 0 ? NO_PAIRS : pairs;

      for (long id : pairs) {
         List<WireNodeEntity> list = (List<WireNodeEntity>)this.byPair.get(id);
         if (list == null) {
            list = new ArrayList<>(2);
            this.byPair.put(id, list);
         }

         list.add(node);
      }
   }

   private void unindex(WireNodeEntity node) {
      if (node.indexedFace != null) {
         WireNodeEntity[] arr = (WireNodeEntity[])this.byHost.get(node.indexedHostKey);
         if (arr != null) {
            int i = node.indexedFace.get3DDataValue();
            if (arr[i] == node) {
               arr[i] = null;
            }

            boolean empty = true;

            for (WireNodeEntity n : arr) {
               if (n != null) {
                  empty = false;
                  break;
               }
            }

            if (empty) {
               this.byHost.remove(node.indexedHostKey);
            }
         }
      }

      for (long id : node.indexedPairs) {
         List<WireNodeEntity> list = (List<WireNodeEntity>)this.byPair.get(id);
         if (list != null) {
            list.remove(node);
            if (list.isEmpty()) {
               this.byPair.remove(id);
            }
         }
      }

      node.indexedFace = null;
      node.indexedHostKey = Long.MIN_VALUE;
      node.indexedPairs = NO_PAIRS;
   }
}
