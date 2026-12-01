package dev.wiremod.content;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.TooltipContext;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class TypewriterBlock extends ConsoleBlock {
   public static final MapCodec<TypewriterBlock> CODEC = simpleCodec(TypewriterBlock::new);
   private static final double[][] BOXES = new double[][]{
      {1.0, 0.0, 1.0, 15.0, 3.0, 15.0},
      {2.0, 3.0, 2.0, 14.0, 4.0, 8.0},
      {1.0, 3.0, 8.0, 15.0, 8.0, 14.0},
      {0.0, 8.0, 10.0, 16.0, 10.0, 13.0},
      {3.0, 10.0, 11.0, 13.0, 15.0, 12.0}
   };

   public TypewriterBlock(Properties properties) {
      super(properties, BOXES);
   }

   @Override
   public boolean accepts(int channel) {
      return KeyNames.isValid(channel) && !KeyNames.isGamepad(channel);
   }

   @Override
   protected String messagePrefix() {
      return "typewriter";
   }

   protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
      return CODEC;
   }

   public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
      tooltip.add(Component.translatable("tooltip.wiremod.typewriter1").withStyle(ChatFormatting.GRAY));
      tooltip.add(Component.translatable("tooltip.wiremod.typewriter2").withStyle(ChatFormatting.GRAY));
      tooltip.add(Component.translatable("tooltip.wiremod.typewriter3").withStyle(ChatFormatting.GRAY));
      tooltip.add(Component.translatable("tooltip.wiremod.typewriter4").withStyle(ChatFormatting.GRAY));
   }
}
