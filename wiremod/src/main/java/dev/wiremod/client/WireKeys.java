package dev.wiremod.client;

import com.mojang.blaze3d.platform.InputConstants.Type;
import dev.wiremod.content.WireItem;
import dev.wiremod.network.ModePayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent.Post;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(
   modid = "wiremod",
   value = {Dist.CLIENT}
)
public final class WireKeys {
   public static final KeyMapping MODE = new KeyMapping("key.wiremod.mode", KeyConflictContext.IN_GAME, Type.KEYSYM, 82, "key.categories.wiremod");

   private WireKeys() {
   }

   @SubscribeEvent
   public static void onClientTick(Post event) {
      Minecraft mc = Minecraft.getInstance();

      while (MODE.consumeClick()) {
         LocalPlayer player = mc.player;
         if (player != null && mc.screen == null && !WireItem.heldWire(player).isEmpty()) {
            PacketDistributor.sendToServer(ModePayload.INSTANCE, new CustomPacketPayload[0]);
         }
      }
   }
}
