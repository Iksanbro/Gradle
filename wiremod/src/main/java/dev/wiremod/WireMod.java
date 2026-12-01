package dev.wiremod;

import com.mojang.logging.LogUtils;
import dev.wiremod.network.WirePayloads;
import dev.wiremod.registry.ModBlockEntities;
import dev.wiremod.registry.ModBlocks;
import dev.wiremod.registry.ModEntities;
import dev.wiremod.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig.Type;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import org.slf4j.Logger;

@Mod("wiremod")
public final class WireMod {
   public static final String MODID = "wiremod";
   public static final Logger LOGGER = LogUtils.getLogger();

   public WireMod(IEventBus modBus, ModContainer container) {
      ModBlocks.BLOCKS.register(modBus);
      ModBlockEntities.BLOCK_ENTITIES.register(modBus);
      ModItems.ITEMS.register(modBus);
      ModEntities.ENTITIES.register(modBus);
      container.registerConfig(Type.COMMON, WireConfig.COMMON_SPEC);
      container.registerConfig(Type.CLIENT, WireConfig.CLIENT_SPEC);
      modBus.addListener(WireConfig::onLoad);
      modBus.addListener(WireConfig::onReload);
      modBus.addListener(WireMod::buildCreativeTabs);
      modBus.addListener(WirePayloads::register);
   }

   private static void buildCreativeTabs(BuildCreativeModeTabContentsEvent event) {
      if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) {
         event.accept((ItemLike)ModItems.SIGNAL_WIRE.get());
         event.accept((ItemLike)ModItems.SIGNAL_CABLE.get());
         event.accept((ItemLike)ModItems.TYPEWRITER.get());
         event.accept((ItemLike)ModItems.GAMEPAD_RECEIVER.get());
      }
   }

   public static ResourceLocation id(String path) {
      return ResourceLocation.fromNamespaceAndPath("wiremod", path);
   }
}
