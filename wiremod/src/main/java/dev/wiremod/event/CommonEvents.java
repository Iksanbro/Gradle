package dev.wiremod.event;

import dev.wiremod.content.WireNodeEntity;
import dev.wiremod.network.WireIndex;
import dev.wiremod.network.WireNetwork;
import dev.wiremod.network.WireSignals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent.BreakEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent.Post;

@EventBusSubscriber(
   modid = "wiremod"
)
public final class CommonEvents {
   private CommonEvents() {
   }

   @SubscribeEvent
   public static void onJoin(EntityJoinLevelEvent event) {
      if (event.getEntity() instanceof WireNodeEntity node) {
         Level level = event.getLevel();
         WireIndex index = WireIndex.of(level);
         if (!level.isClientSide()) {
            WireNodeEntity existing = index.get(node.getHost(), node.getFace());
            if (existing != null && existing != node && !existing.isRemoved()) {
               existing.mergeFrom(node);
               event.setCanceled(true);
               return;
            }
         }

         index.add(node);
      }
   }

   @SubscribeEvent
   public static void onLeave(EntityLeaveLevelEvent event) {
      if (event.getEntity() instanceof WireNodeEntity node) {
         Level level = event.getLevel();
         WireIndex index = WireIndex.peek(level);
         if (index != null) {
            boolean wasActive = node.getOutputPower() > 0;
            BlockPos host = node.getHost();
            Direction face = node.getFace();
            index.remove(node);
            RemovalReason reason = node.getRemovalReason();
            if (wasActive && reason != null && reason.shouldDestroy() && level instanceof ServerLevel serverLevel) {
               WireSignals.notifyOutputChanged(serverLevel, host, face);
            }
         }
      }
   }

   @SubscribeEvent
   public static void onLevelTick(Post event) {
      if (event.getLevel() instanceof ServerLevel serverLevel) {
         WireNetwork.tick(serverLevel);
      }
   }

   @SubscribeEvent(
      priority = EventPriority.LOWEST
   )
   public static void onBlockBreak(BreakEvent event) {
      if (event.getLevel() instanceof ServerLevel serverLevel) {
         WireNetwork.onHostBroken(serverLevel, event.getPos(), event.getPlayer());
      }
   }
}
