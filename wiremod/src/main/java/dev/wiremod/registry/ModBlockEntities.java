package dev.wiremod.registry;

import dev.wiremod.content.ConsoleBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityType.Builder;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
   public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "wiremod");
   public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ConsoleBlockEntity>> CONSOLE = BLOCK_ENTITIES.register(
      "typewriter",
      () -> Builder.of(ConsoleBlockEntity::new, new Block[]{(Block)ModBlocks.TYPEWRITER.get(), (Block)ModBlocks.GAMEPAD_RECEIVER.get()}).build(null)
   );

   private ModBlockEntities() {
   }
}
