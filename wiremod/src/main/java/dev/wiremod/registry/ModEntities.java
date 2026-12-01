package dev.wiremod.registry;

import dev.wiremod.content.WireNodeEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntityType.Builder;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities {
   public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, "wiremod");
   public static final DeferredHolder<EntityType<?>, EntityType<WireNodeEntity>> WIRE_NODE = ENTITIES.register(
      "wire_node",
      () -> Builder.of(WireNodeEntity::new, MobCategory.MISC).sized(0.125F, 0.02F).fireImmune().clientTrackingRange(10).updateInterval(20).build("wire_node")
   );

   private ModEntities() {
   }
}
