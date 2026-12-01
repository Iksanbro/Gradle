package dev.wiremod.registry;

import dev.wiremod.content.SignalCableItem;
import dev.wiremod.content.WireItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item.Properties;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredRegister.Items;

public final class ModItems {
   public static final Items ITEMS = DeferredRegister.createItems("wiremod");
   public static final DeferredItem<WireItem> SIGNAL_WIRE = ITEMS.register("signal_wire", () -> new WireItem(new Properties()));
   public static final DeferredItem<SignalCableItem> SIGNAL_CABLE = ITEMS.register("signal_cable", () -> new SignalCableItem(new Properties()));
   public static final DeferredItem<BlockItem> TYPEWRITER = ITEMS.registerSimpleBlockItem("typewriter", ModBlocks.TYPEWRITER);
   public static final DeferredItem<BlockItem> GAMEPAD_RECEIVER = ITEMS.registerSimpleBlockItem("gamepad_receiver", ModBlocks.GAMEPAD_RECEIVER);

   private ModItems() {
   }
}
