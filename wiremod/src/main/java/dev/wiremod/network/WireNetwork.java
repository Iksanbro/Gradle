package dev.wiremod.network;

import dev.wiremod.WireConfig;
import dev.wiremod.compat.SableCompat;
import dev.wiremod.compat.SimulatedCompat;
import dev.wiremod.content.ConsoleBlockEntity;
import dev.wiremod.content.WireLink;
import dev.wiremod.content.WireNodeEntity;
import dev.wiremod.registry.ModEntities;
import dev.wiremod.registry.ModItems;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

public final class WireNetwork {
   private static final int HOST_GRACE_TICKS = 40;
   private static final int ROPE_GRACE_CHECKS = 4;

   private WireNetwork() {
   }

   @Nullable
   public static WireNodeEntity resolve(Level level, WireNodeEntity source, WireLink link) {
      WireNodeEntity cached = link.cachedTarget;
      if (cached != null && cached != source && !cached.isRemoved() && cached.level() == level && cached.hasIncoming(link.pairId)) {
         return cached;
      } else {
         link.cachedTarget = null;
         WireIndex index = WireIndex.of(level);
         BlockPos sourceHost = source.getHost();
         WireNodeEntity direct = index.get(sourceHost.offset(link.offset), link.targetFace);
         if (direct != null && direct != source && direct.hasIncoming(link.pairId)) {
            link.cachedTarget = direct;
            return direct;
         } else {
            List<WireNodeEntity> candidates = index.withIncoming(link.pairId);
            if (candidates.isEmpty()) {
               return null;
            } else {
               Vec3 from = SableCompat.toGlobal(level, sourceHost, source.faceCenter());
               WireNodeEntity best = null;
               double bestDist = Double.MAX_VALUE;

               for (WireNodeEntity candidate : candidates) {
                  if (candidate != source && !candidate.isRemoved() && !claimedByOther(index, candidate, source, link.pairId)) {
                     Vec3 to = SableCompat.toGlobal(level, candidate.getHost(), candidate.faceCenter());
                     double d = to.distanceToSqr(from);
                     if (d < bestDist) {
                        bestDist = d;
                        best = candidate;
                     }
                  }
               }

               if (best != null) {
                  link.cachedTarget = best;
                  if (!level.isClientSide() && SableCompat.sameSpace(level, sourceHost, best.getHost())) {
                     source.rebaseLink(link, best.getHost().subtract(sourceHost));
                  }
               }

               return best;
            }
         }
      }
   }

   private static boolean claimedByOther(WireIndex index, WireNodeEntity candidate, WireNodeEntity source, long pairId) {
      BlockPos candidateHost = candidate.getHost();
      Direction candidateFace = candidate.getFace();

      for (WireNodeEntity other : index.all()) {
         if (other != source && !other.isRemoved() && other.isSource()) {
            for (WireLink l : other.links()) {
               if (l.pairId == pairId && l.targetFace == candidateFace && other.getHost().offset(l.offset).equals(candidateHost)) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   public static void moveWithBlocks(ServerLevel level, Iterable<BlockPos> blocks, UnaryOperator<BlockPos> transform, Rotation rotation) {
      moveConsoleSessions(level, blocks, transform);
      WireIndex index = WireIndex.peek(level);
      if (index != null && !index.isEmpty()) {
         LongOpenHashSet moved = new LongOpenHashSet();

         for (BlockPos pos : blocks) {
            moved.add(pos.asLong());
         }

         List<WireNodeEntity> nodes = new ArrayList<>();

         for (WireNodeEntity node : index.all()) {
            if (!node.isRemoved() && moved.contains(node.getHost().asLong())) {
               nodes.add(node);
            }
         }

         for (WireNodeEntity nodex : nodes) {
            nodex.moveWithBlocks(transform.apply(nodex.getHost()), rotation, moved);
         }
      }
   }

   private static void moveConsoleSessions(ServerLevel level, Iterable<BlockPos> blocks, UnaryOperator<BlockPos> transform) {
      for (BlockPos pos : blocks) {
         BlockEntity session = level.getBlockEntity(pos);
         if (session instanceof ConsoleBlockEntity) {
            ConsoleBlockEntity console = (ConsoleBlockEntity)session;
            ConsoleBlockEntity.Session sessionx = console.takeSession();
            if (sessionx != null) {
               BlockPos newPos = transform.apply(pos).immutable();
               ConsoleBlockEntity.carrySession(level, newPos, sessionx);
               ServerPlayer player = level.getServer().getPlayerList().getPlayer(sessionx.user());
               if (player != null) {
                  PacketDistributor.sendToPlayer(player, new WirePayloads.ConsoleMoved(pos.immutable(), newPos), new CustomPacketPayload[0]);
               }
            }
         }
      }
   }

   public static void tick(ServerLevel level) {
      WireIndex index = WireIndex.peek(level);
      if (index != null && !index.isEmpty()) {
         List<WireNodeEntity> nodes = new ArrayList<>(index.all());
         long time = level.getGameTime();

         for (WireNodeEntity node : nodes) {
            if (!node.isRemoved()) {
               maintain(level, index, node, time);
            }
         }

         for (WireNodeEntity nodex : nodes) {
            nodex.accumulated = 0;
         }

         for (WireNodeEntity nodex : nodes) {
            if (!nodex.isRemoved() && nodex.isSource()) {
               BlockPos host = nodex.getHost();
               boolean loaded = level.hasChunksAt(host.offset(-1, -1, -1), host.offset(1, 1, 1));
               int hostPower = -1;
               int shown = 0;
               ConsoleBlockEntity typewriter = null;
               boolean typewriterLooked = false;

               for (WireLink link : nodex.links()) {
                  int power;
                  if (link.channel >= 0) {
                     if (!typewriterLooked) {
                        typewriter = loaded ? ConsoleBlockEntity.at(level, host) : null;
                        typewriterLooked = true;
                     }

                     power = typewriter != null ? typewriter.level(link.channel) : 0;
                  } else {
                     if (hostPower < 0) {
                        hostPower = loaded ? WireSignals.readInput(level, host) : nodex.getInputPower();
                     }

                     power = hostPower;
                  }

                  shown = Math.max(shown, power);
                  WireNodeEntity target = resolve(level, nodex, link);
                  if (target != null && target.accumulated < power) {
                     target.accumulated = power;
                  }
               }

               if (loaded) {
                  nodex.setInputPower(shown);
               }
            }
         }

         for (WireNodeEntity nodexx : nodes) {
            if (!nodexx.isRemoved()) {
               setOutput(level, index, nodexx, nodexx.accumulated);
            }
         }
      }
   }

   private static void maintain(ServerLevel level, WireIndex index, WireNodeEntity node, long time) {
      BlockPos host = node.getHost();
      if (host.asLong() != node.indexedHostKey || node.getFace() != node.indexedFace) {
         BlockPos oldHost = node.indexedHostKey == Long.MIN_VALUE ? null : BlockPos.of(node.indexedHostKey);
         Direction oldFace = node.indexedFace;
         index.reindex(node);
         if (node.getOutputPower() > 0) {
            if (oldHost != null && oldFace != null) {
               WireSignals.notifyOutputChanged(level, oldHost, oldFace);
            }

            WireSignals.notifyOutputChanged(level, host, node.getFace());
         }
      }

      if ((time + (long)node.getId()) % 10L == 0L && level.isLoaded(host)) {
         BlockState state = level.getBlockState(host);
         if (!state.isAir() && !state.liquid()) {
            node.missingHostTicks = 0;
         } else {
            node.missingHostTicks += 10;
            if (node.missingHostTicks >= 40) {
               breakNode(level, node, null);
               return;
            }
         }

         if (node.isSource()) {
            validateLinks(level, index, node);
         }
      }
   }

   private static void validateLinks(ServerLevel level, WireIndex index, WireNodeEntity node) {
      List<WireLink> broken = null;
      int wires = 0;
      int cables = 0;

      for (WireLink link : node.links()) {
         WireNodeEntity target = resolve(level, node, link);
         if (target != null) {
            boolean remove = false;
            if (link.rope) {
               Boolean ok = ropeAlive(level, node, target);
               if (ok == null) {
                  continue;
               }

               if (ok) {
                  link.ropeMissingChecks = 0;
                  link.ropeSeen = true;
               } else if (++link.ropeMissingChecks >= 4) {
                  remove = true;
                  if (link.ropeSeen) {
                     cables++;
                  }
               }
            } else if (!SableCompat.sameSpace(level, node.getHost(), target.getHost())) {
               remove = true;
               wires++;
            }

            if (remove) {
               if (broken == null) {
                  broken = new ArrayList<>();
               }

               broken.add(link);
               target.removeIncoming(link.pairId);
               if (target.isEmptyNode()) {
                  discardNode(level, index, target);
               }
            }
         }
      }

      if (broken != null) {
         node.removeLinksIf(broken::contains);
         Vec3 dropPos = SableCompat.toGlobal(level, node.getHost(), node.faceCenter());
         if (node.isEmptyNode()) {
            discardNode(level, index, node);
         }

         refund(level, null, wires, dropPos, (Item)ModItems.SIGNAL_WIRE.get());
         refund(level, null, cables, dropPos, (Item)ModItems.SIGNAL_CABLE.get());
      }
   }

   @Nullable
   private static Boolean ropeAlive(ServerLevel level, WireNodeEntity src, WireNodeEntity dst) {
      if (!SimulatedCompat.available()) {
         return Boolean.FALSE;
      } else {
         BlockPos a = SimulatedCompat.holderAt(level, src.getHost(), src.getFace());
         BlockPos b = SimulatedCompat.holderAt(level, dst.getHost(), dst.getFace());
         if (a != null && b != null) {
            return SimulatedCompat.ropeBetween(level, a, b);
         } else {
            boolean loaded = level.isLoaded(src.getHost().relative(src.getFace())) && level.isLoaded(dst.getHost().relative(dst.getFace()));
            return loaded ? Boolean.FALSE : null;
         }
      }
   }

   public static void pushConsole(ServerLevel level, BlockPos host, ConsoleBlockEntity console) {
      WireIndex index = WireIndex.peek(level);
      if (index != null && !index.isEmpty()) {
         Map<WireNodeEntity, int[]> targets = new IdentityHashMap<>();

         for (Direction face : Direction.values()) {
            WireNodeEntity node = index.get(host, face);
            if (node != null && !node.isRemoved()) {
               for (WireLink link : node.links()) {
                  if (link.channel >= 0) {
                     WireNodeEntity target = resolve(level, node, link);
                     if (target != null && !target.isRemoved()) {
                        int[] acc = targets.computeIfAbsent(target, t -> new int[2]);
                        acc[0] = Math.max(acc[0], console.level(link.channel));
                        acc[1]++;
                     }
                  }
               }
            }
         }

         targets.forEach((targetx, accx) -> {
            int out = targetx.getOutputPower();
            if (accx[0] > out || accx[0] < out && accx[1] >= targetx.incomingCount()) {
               setOutput(level, index, targetx, accx[0]);
            }
         });
      }
   }

   private static void setOutput(ServerLevel level, WireIndex index, WireNodeEntity node, int value) {
      if (node.getOutputPower() != value) {
         node.setOutputPowerRaw(value);
         index.updateActive(node);
         WireSignals.notifyOutputChanged(level, node.getHost(), node.getFace());
      }
   }

   public static WireNetwork.ConnectResult connect(
      ServerLevel level,
      BlockPos srcHost,
      Direction srcFace,
      BlockPos dstHost,
      Direction dstFace,
      int color,
      List<Vec3> path,
      boolean laid,
      boolean rope,
      int channel
   ) {
      if (srcHost.equals(dstHost) && srcFace == dstFace) {
         return WireNetwork.ConnectResult.INVALID;
      } else {
         WireIndex index = WireIndex.of(level);
         WireNodeEntity src = index.get(srcHost, srcFace);
         WireNodeEntity dst = index.get(dstHost, dstFace);
         if (src != null && dst != null) {
            for (WireLink link : src.links()) {
               if (link.channel == channel && resolve(level, src, link) == dst) {
                  return WireNetwork.ConnectResult.ALREADY;
               }
            }
         }

         boolean createdSrc = false;
         if (src == null) {
            src = spawnNode(level, srcHost, srcFace);
            createdSrc = src != null;
         }

         if (dst == null) {
            dst = spawnNode(level, dstHost, dstFace);
         }

         if (src != null && dst != null) {
            long pairId;
            do {
               pairId = level.getRandom().nextLong();
            } while (pairId == 0L);

            dst.addIncoming(pairId);
            WireLink linkx = new WireLink(dstHost.subtract(srcHost), dstFace, pairId, color);
            linkx.setPath(srcHost, path, laid);
            linkx.rope = rope;
            linkx.ropeSeen = rope;
            linkx.channel = channel;
            linkx.cachedTarget = dst;
            src.addLink(linkx);
            return WireNetwork.ConnectResult.OK;
         } else {
            if (createdSrc && src.isEmptyNode()) {
               src.discard();
            }

            return WireNetwork.ConnectResult.INVALID;
         }
      }
   }

   @Nullable
   private static WireNodeEntity spawnNode(ServerLevel level, BlockPos host, Direction face) {
      WireNodeEntity node = new WireNodeEntity((EntityType<? extends WireNodeEntity>)ModEntities.WIRE_NODE.get(), level);
      node.placeOn(host, face);
      return level.addFreshEntity(node) ? node : null;
   }

   public static void onHostBroken(ServerLevel level, BlockPos host, @Nullable Player player) {
      WireIndex index = WireIndex.peek(level);
      if (index != null && !index.isEmpty()) {
         for (Direction face : Direction.values()) {
            WireNodeEntity node = index.get(host, face);
            if (node != null && !node.isRemoved()) {
               breakNode(level, node, player);
            }
         }
      }
   }

   public static int breakNode(ServerLevel level, WireNodeEntity node, @Nullable Player player) {
      if (node.isRemoved()) {
         return 0;
      } else {
         WireIndex index = WireIndex.of(level);
         int count = 0;
         int cables = 0;
         if (node.hasAnyIncoming()) {
            for (WireNodeEntity other : new ArrayList<>(index.all())) {
               if (other != node && !other.isRemoved() && other.isSource()) {
                  List<WireLink> toRemove = new ArrayList<>();

                  for (WireLink link : other.links()) {
                     if (node.hasIncoming(link.pairId) && resolve(level, other, link) == node) {
                        toRemove.add(link);
                        if (link.rope) {
                           cables += link.ropeSeen ? 1 : 0;
                        } else {
                           count++;
                        }
                     }
                  }

                  if (!toRemove.isEmpty()) {
                     other.removeLinksIf(toRemove::contains);
                     if (other.isEmptyNode()) {
                        discardNode(level, index, other);
                     }
                  }
               }
            }
         }

         for (WireLink linkx : new ArrayList<>(node.links())) {
            if (linkx.rope) {
               cables += linkx.ropeSeen ? 1 : 0;
            } else {
               count++;
            }

            WireNodeEntity target = resolve(level, node, linkx);
            if (target != null) {
               target.removeIncoming(linkx.pairId);
               if (target.isEmptyNode()) {
                  discardNode(level, index, target);
               }
            }
         }

         Vec3 dropPos = SableCompat.toGlobal(level, node.getHost(), node.faceCenter());
         discardNode(level, index, node);
         refund(level, player, count, dropPos, (Item)ModItems.SIGNAL_WIRE.get());
         refund(level, player, cables, dropPos, (Item)ModItems.SIGNAL_CABLE.get());
         return count + cables;
      }
   }

   private static void discardNode(ServerLevel level, WireIndex index, WireNodeEntity node) {
      if (node.getOutputPower() > 0) {
         node.setOutputPowerRaw(0);
         index.updateActive(node);
         WireSignals.notifyOutputChanged(level, node.getHost(), node.getFace());
      }

      node.discard();
   }

   private static void refund(ServerLevel level, @Nullable Player player, int count, Vec3 pos, Item item) {
      if (count > 0 && WireConfig.consumeWire) {
         if (player == null || !player.getAbilities().instabuild) {
            ItemStack stack = new ItemStack(item, count);
            if (player != null) {
               player.getInventory().placeItemBackInInventory(stack);
            } else {
               ItemEntity drop = new ItemEntity(level, pos.x, pos.y, pos.z, stack);
               drop.setDefaultPickUpDelay();
               level.addFreshEntity(drop);
            }
         }
      }
   }

   public static enum ConnectResult {
      OK,
      ALREADY,
      INVALID;
   }
}
