package dev.wiremod.network;

import dev.wiremod.WireMod;
import dev.wiremod.content.WireItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public enum ModePayload implements CustomPacketPayload {
   INSTANCE;

   public static final Type<ModePayload> TYPE = new Type(WireMod.id("toggle_mode"));
   public static final StreamCodec<FriendlyByteBuf, ModePayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

   public Type<ModePayload> type() {
      return TYPE;
   }

   static void handle(ModePayload payload, IPayloadContext context) {
      Player player = context.player();
      ItemStack stack = WireItem.heldWire(player);
      if (!stack.isEmpty()) {
         WireItem.toggleMode(player, stack);
      }
   }
}
