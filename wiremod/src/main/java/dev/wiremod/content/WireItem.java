package dev.wiremod.content;

import dev.wiremod.WireConfig;
import dev.wiremod.client.ClientHooks;
import dev.wiremod.compat.SableCompat;
import dev.wiremod.network.WireNetwork;
import dev.wiremod.network.WireRouter;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.Item.TooltipContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public class WireItem extends Item {
   public static final String MODE_KEY = "key.wiremod.mode";

   public WireItem(Properties properties) {
      super(properties);
   }

   public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
      Player player = context.getPlayer();
      if (player == null) {
         return InteractionResult.PASS;
      } else if (!player.isShiftKeyDown() && ConsoleBlock.is(context.getLevel(), context.getClickedPos())) {
         if (context.getLevel().isClientSide()) {
            ClientHooks.openChannelSelect(context.getClickedPos(), context.getClickedFace());
         }

         return InteractionResult.sidedSuccess(context.getLevel().isClientSide());
      } else {
         if (context.getLevel() instanceof ServerLevel level) {
            handleFaceClick(level, player, stack, context.getClickedPos(), context.getClickedFace(), context.getClickLocation());
         }

         return InteractionResult.sidedSuccess(context.getLevel().isClientSide());
      }
   }

   public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
      ItemStack stack = player.getItemInHand(hand);
      if (player.isShiftKeyDown()) {
         if (!level.isClientSide()) {
            if (WireSelection.has(stack)) {
               WireSelection.clear(stack);
               message(player, "reset", ChatFormatting.GRAY);
            } else {
               message(player, "nothing_to_reset", ChatFormatting.GRAY);
            }
         }

         return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
      } else if (WireSelection.has(stack)) {
         if (!level.isClientSide()) {
            WireSelection.clear(stack);
            message(player, "cancelled", ChatFormatting.GRAY);
         }

         return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
      } else {
         return InteractionResultHolder.pass(stack);
      }
   }

   public boolean isFoil(ItemStack stack) {
      return WireSelection.has(stack) || super.isFoil(stack);
   }

   public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
      tooltip.add(
         Component.translatable(WireSelection.isLaid(stack) ? "tooltip.wiremod.mode_laid" : "tooltip.wiremod.mode_hanging").withStyle(ChatFormatting.AQUA)
      );
      WireSelection sel = WireSelection.get(stack);
      if (sel != null) {
         if (!sel.waypoints().isEmpty()) {
            tooltip.add(Component.translatable("tooltip.wiremod.waypoints", new Object[]{sel.waypoints().size()}).withStyle(ChatFormatting.GOLD));
         }

         if (sel.channel() >= 0) {
            tooltip.add(Component.translatable("tooltip.wiremod.channel", new Object[]{KeyNames.component(sel.channel())}).withStyle(ChatFormatting.GOLD));
         }

         tooltip.add(
            Component.translatable(
                  "tooltip.wiremod.source",
                  new Object[]{
                     sel.host().getX(), sel.host().getY(), sel.host().getZ(), Component.translatable("tooltip.wiremod.face." + sel.face().getSerializedName())
                  }
               )
               .withStyle(ChatFormatting.GOLD)
         );
      }

      tooltip.add(Component.translatable("tooltip.wiremod.usage1").withStyle(ChatFormatting.GRAY));
      tooltip.add(Component.translatable("tooltip.wiremod.usage2").withStyle(ChatFormatting.GRAY));
      tooltip.add(Component.translatable("tooltip.wiremod.usage_reset").withStyle(ChatFormatting.GRAY));
      tooltip.add(Component.translatable("tooltip.wiremod.usage_mode", new Object[]{Component.keybind("key.wiremod.mode")}).withStyle(ChatFormatting.GRAY));
      tooltip.add(Component.translatable("tooltip.wiremod.usage_remove").withStyle(ChatFormatting.GRAY));
      tooltip.add(Component.translatable("tooltip.wiremod.usage3").withStyle(ChatFormatting.GRAY));
      tooltip.add(Component.translatable("tooltip.wiremod.usage5").withStyle(ChatFormatting.GRAY));
   }

   public static void handleFaceClick(ServerLevel level, Player player, ItemStack stack, BlockPos host, Direction face, @Nullable Vec3 hit) {
      if (player.isShiftKeyDown()) {
         addWaypoint(level, player, stack, host, face, hit);
      } else {
         BlockState state = level.getBlockState(host);
         if (!state.isAir() && !(state.getBlock() instanceof ConsoleBlock)) {
            WireSelection sel = WireSelection.get(stack);
            if (sel == null || !sel.dimension().equals(level.dimension())) {
               WireSelection.set(stack, host, face, level.dimension());
               message(player, "source_selected", ChatFormatting.GOLD);
            } else if (sel.host().equals(host) && sel.face() == face) {
               WireSelection.clear(stack);
               message(player, "cancelled", ChatFormatting.GRAY);
            } else if (!level.getBlockState(sel.host()).isAir() && (sel.channel() < 0 || ConsoleBlock.is(level, sel.host()))) {
               if (!SableCompat.sameSpace(level, sel.host(), host)) {
                  message(player, "needs_rope", ChatFormatting.RED);
               } else {
                  boolean laid = WireSelection.isLaid(stack);
                  List<Vec3> path = WireRouter.build(level, sel.host(), sel.face(), sel.anchors(), host, face, laid, 12000);
                  double length = WireRouter.length(
                     WireRouter.Anchor.ofFace(sel.host(), sel.face()).point(), path, WireRouter.Anchor.ofFace(host, face).point()
                  );
                  int max = WireConfig.maxLength;
                  if (length > (double)max) {
                     message(player, "too_far", ChatFormatting.RED, max);
                  } else {
                     boolean survival = !player.getAbilities().instabuild;
                     if (!survival || !WireConfig.consumeWire || !stack.isEmpty()) {
                        WireNetwork.ConnectResult result = WireNetwork.connect(
                           level, sel.host(), sel.face(), host, face, 12593182, path, laid, false, sel.channel()
                        );
                        switch (result) {
                           case OK:
                              if (survival && WireConfig.consumeWire) {
                                 stack.shrink(1);
                              }

                              WireSelection.clearWaypoints(stack);
                              message(player, "connected", ChatFormatting.GREEN);
                              break;
                           case ALREADY:
                              message(player, "already_connected", ChatFormatting.YELLOW);
                              break;
                           case INVALID:
                              message(player, "invalid", ChatFormatting.RED);
                        }
                     }
                  }
               }
            } else {
               WireSelection.clear(stack);
               message(player, "source_missing", ChatFormatting.RED);
            }
         }
      }
   }

   public static void selectConsoleChannel(ServerLevel level, Player player, BlockPos pos, Direction face, int key) {
      ItemStack stack = heldWire(player);
      ConsoleBlock console = ConsoleBlock.at(level, pos);
      if (!stack.isEmpty() && console != null && console.accepts(key)) {
         WireSelection.set(stack, pos, face, level.dimension(), key);
         message(player, "source_console", ChatFormatting.GOLD, KeyNames.component(key));
      }
   }

   public static ItemStack heldWire(Player player) {
      for (InteractionHand hand : InteractionHand.values()) {
         ItemStack stack = player.getItemInHand(hand);
         if (stack.getItem() instanceof WireItem) {
            return stack;
         }
      }

      return ItemStack.EMPTY;
   }

   public static void toggleMode(Player player, ItemStack stack) {
      boolean laid = WireSelection.toggleLaid(stack);
      message(player, laid ? "mode_laid" : "mode_hanging", ChatFormatting.AQUA);
   }

   private static void addWaypoint(ServerLevel level, Player player, ItemStack stack, BlockPos host, Direction face, @Nullable Vec3 hit) {
      WireSelection sel = WireSelection.get(stack);
      if (sel == null || !sel.dimension().equals(level.dimension())) {
         message(player, "waypoint_no_source", ChatFormatting.GRAY);
      } else if (sel.waypoints().size() >= 32) {
         message(player, "waypoint_limit", ChatFormatting.RED, 32);
      } else {
         Vec3 at = hit != null ? hit : WireNodeEntity.faceCenter(host, face);
         if (!SableCompat.sameSpace(level, sel.host(), host)) {
            message(player, "waypoint_other_space", ChatFormatting.RED);
         } else {
            int count = WireSelection.addWaypoint(stack, at, face);
            message(player, "waypoint_added", ChatFormatting.GOLD, count);
         }
      }
   }

   private static void message(Player player, String key, ChatFormatting color, Object... args) {
      player.displayClientMessage(Component.translatable("message.wiremod." + key, args).withStyle(color), true);
   }
}
