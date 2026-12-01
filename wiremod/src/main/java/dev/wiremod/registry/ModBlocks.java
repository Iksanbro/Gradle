package dev.wiremod.registry;

import dev.wiremod.content.GamepadReceiverBlock;
import dev.wiremod.content.TypewriterBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredRegister.Blocks;

public final class ModBlocks {
   public static final Blocks BLOCKS = DeferredRegister.createBlocks("wiremod");
   public static final DeferredBlock<TypewriterBlock> TYPEWRITER = BLOCKS.register(
      "typewriter", () -> new TypewriterBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.5F, 6.0F).sound(SoundType.METAL).noOcclusion())
   );
   public static final DeferredBlock<GamepadReceiverBlock> GAMEPAD_RECEIVER = BLOCKS.register(
      "gamepad_receiver",
      () -> new GamepadReceiverBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.5F, 6.0F).sound(SoundType.METAL).noOcclusion())
   );

   private ModBlocks() {
   }
}
