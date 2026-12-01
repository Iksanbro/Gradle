package dev.wiremod.content;

import dev.wiremod.compat.SimulatedCompat;
import dev.wiremod.network.WireNetwork;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.Item.TooltipContext;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class SignalCableItem extends Item {
   private static final String KEY = "CableSource";

   public SignalCableItem(Properties properties) {
      super(properties);
   }

   public InteractionResult useOn(UseOnContext context) {
      Player player = context.getPlayer();
      Level level = context.getLevel();
      BlockPos pos = context.getClickedPos();
      if (player == null) {
         return InteractionResult.PASS;
      } else if (!player.isShiftKeyDown() && !SimulatedCompat.isHolder(level, pos)) {
         if (!level.isClientSide()) {
            message(player, SimulatedCompat.available() ? "cable_not_holder" : "cable_needs_simulated", ChatFormatting.RED);
         }

         return InteractionResult.sidedSuccess(level.isClientSide());
      } else {
         if (level instanceof ServerLevel serverLevel) {
            handle(serverLevel, player, context.getItemInHand(), pos);
         }

         return InteractionResult.sidedSuccess(level.isClientSide());
      }
   }

   private static void handle(ServerLevel level, Player player, ItemStack stack, BlockPos pos) {
      if (player.isShiftKeyDown()) {
         clear(stack);
         message(player, "cancelled", ChatFormatting.GRAY);
      } else {
         BlockPos first = getFirst(stack, level);
         if (first == null) {
            setFirst(stack, pos, level.dimension());
            message(player, "cable_first", ChatFormatting.GOLD);
         } else {
            clear(stack);
            if (first.equals(pos)) {
               message(player, "cancelled", ChatFormatting.GRAY);
            } else if (!Boolean.TRUE.equals(SimulatedCompat.ropeBetween(level, first, pos))) {
               message(player, "cable_no_rope", ChatFormatting.RED);
            } else {
               SimulatedCompat.Endpoint a = SimulatedCompat.endpointOf(level, first);
               SimulatedCompat.Endpoint b = SimulatedCompat.endpointOf(level, pos);
               if (a != null && b != null) {
                  WireNetwork.ConnectResult result = WireNetwork.connect(level, a.host(), a.face(), b.host(), b.face(), 12593182, List.of(), false, true, -1);
                  switch (result) {
                     case OK:
                        if (!player.getAbilities().instabuild) {
                           stack.shrink(1);
                        }

                        message(player, "cable_connected", ChatFormatting.GREEN);
                        break;
                     case ALREADY:
                        message(player, "already_connected", ChatFormatting.YELLOW);
                        break;
                     case INVALID:
                        message(player, "invalid", ChatFormatting.RED);
                  }
               } else {
                  message(player, "invalid", ChatFormatting.RED);
               }
            }
         }
      }
   }

   public boolean isFoil(ItemStack stack) {
      return hasFirst(stack) || super.isFoil(stack);
   }

   public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
      if (!SimulatedCompat.available()) {
         tooltip.add(Component.translatable("tooltip.wiremod.cable_needs_simulated").withStyle(ChatFormatting.RED));
      }

      tooltip.add(Component.translatable("tooltip.wiremod.cable_usage1").withStyle(ChatFormatting.GRAY));
      tooltip.add(Component.translatable("tooltip.wiremod.cable_usage2").withStyle(ChatFormatting.GRAY));
      tooltip.add(Component.translatable("tooltip.wiremod.cable_usage3").withStyle(ChatFormatting.GRAY));
   }

   private static boolean hasFirst(ItemStack stack) {
      CustomData data = (CustomData)stack.get(DataComponents.CUSTOM_DATA);
      return data != null && data.copyTag().contains("CableSource", 10);
   }

   @Nullable
   private static BlockPos getFirst(ItemStack stack, Level level) {
      CustomData data = (CustomData)stack.get(DataComponents.CUSTOM_DATA);
      if (data == null) {
         return null;
      } else {
         CompoundTag root = data.copyTag();
         if (!root.contains("CableSource", 10)) {
            return null;
         } else {
            CompoundTag tag = root.getCompound("CableSource");
            int[] p = tag.getIntArray("Pos");
            ResourceLocation dim = ResourceLocation.tryParse(tag.getString("Dim"));
            return p.length == 3 && dim != null && ResourceKey.create(Registries.DIMENSION, dim).equals(level.dimension())
               ? new BlockPos(p[0], p[1], p[2])
               : null;
         }
      }
   }

   private static void setFirst(ItemStack stack, BlockPos pos, ResourceKey<Level> dimension) {
      CompoundTag root = ((CustomData)stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)).copyTag();
      CompoundTag tag = new CompoundTag();
      tag.putIntArray("Pos", new int[]{pos.getX(), pos.getY(), pos.getZ()});
      tag.putString("Dim", dimension.location().toString());
      root.put("CableSource", tag);
      stack.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
   }

   private static void clear(ItemStack stack) {
      CustomData data = (CustomData)stack.get(DataComponents.CUSTOM_DATA);
      if (data != null) {
         CompoundTag root = data.copyTag();
         root.remove("CableSource");
         if (root.isEmpty()) {
            stack.remove(DataComponents.CUSTOM_DATA);
         } else {
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
         }
      }
   }

   private static void message(Player player, String key, ChatFormatting color) {
      player.displayClientMessage(Component.translatable("message.wiremod." + key).withStyle(color), true);
   }
}
