package io.github.iksanbro.aeroswashplate;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.foundation.data.SharedProperties;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlock;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.compact.CompactRotorBearingBlock;
import io.github.iksanbro.aeroswashplate.content.compact.CompactRotorBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.compact.CompactRotorHubBlock;
import io.github.iksanbro.aeroswashplate.content.compact.CompactRotorHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlock;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkItem;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlock;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlock;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.pitch.BladePitchBearingBlock;
import io.github.iksanbro.aeroswashplate.content.pitch.BladePitchBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.rotor.SwivelPropellerBearingBlock;
import io.github.iksanbro.aeroswashplate.content.rotor.SwivelPropellerBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlock;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlock;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlock;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import io.github.iksanbro.aeroswashplate.loot.AeroPlateLootModifier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class AeroRegistry {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(AeroSwashplate.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AeroSwashplate.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, AeroSwashplate.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, AeroSwashplate.MOD_ID);
    private static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> LOOT_MODIFIERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, AeroSwashplate.MOD_ID);

    // blocks

    public static final DeferredBlock<SwivelPropellerBearingBlock> SWIVEL_PROPELLER_BEARING =
            BLOCKS.register("swivel_propeller_bearing", () -> new SwivelPropellerBearingBlock(bearingProperties()));

    public static final DeferredBlock<CompactRotorBearingBlock> COMPACT_ROTOR_BEARING =
            BLOCKS.register("compact_rotor_bearing", () -> new CompactRotorBearingBlock(bearingProperties()));

    /**
     * The turning hub of an assembled compact rotor bearing, only exists inside rotors (no item)
     */
    public static final DeferredBlock<CompactRotorHubBlock> COMPACT_ROTOR_HUB =
            BLOCKS.register("compact_rotor_hub", () -> new CompactRotorHubBlock(bearingProperties().noLootTable()));

    public static final DeferredBlock<RotorMountBlock> ROTOR_MOUNT =
            BLOCKS.register("rotor_mount", () -> new RotorMountBlock(bearingProperties()));

    /**
     * The turning hub of an assembled rotor mount, only exists inside rotors (no item)
     */
    public static final DeferredBlock<RotorMountHubBlock> ROTOR_MOUNT_HUB =
            BLOCKS.register("rotor_mount_hub", () -> new RotorMountHubBlock(bearingProperties().noLootTable()));

    public static final DeferredBlock<LinkConnectorBlock> LINK_CONNECTOR =
            BLOCKS.register("link_connector", () -> new LinkConnectorBlock(BlockBehaviour.Properties.ofFullCopy(SharedProperties.softMetal())
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.CHAIN)
                    .strength(1.0f, 3.0f)
                    .noOcclusion()
                    .forceSolidOn()));

    public static final DeferredBlock<BladePitchBearingBlock> BLADE_PITCH_BEARING =
            BLOCKS.register("blade_pitch_bearing", () -> new BladePitchBearingBlock(bearingProperties()));

    /**
     * (not a redstone conductor: a lever on one of its faces would power the wire on the opposite one through the block)
     */
    public static final DeferredBlock<AnalogBearingBlock> COMPACT_ANALOG_BEARING =
            BLOCKS.register("compact_analog_bearing", () -> new AnalogBearingBlock(bearingProperties()
                    .isRedstoneConductor((state, level, pos) -> false)));

    public static final DeferredBlock<SwashplateBlock> SWASHPLATE =
            BLOCKS.register("swashplate", () -> new SwashplateBlock(BlockBehaviour.Properties.ofFullCopy(SharedProperties.softMetal())
                    .mapColor(MapColor.TERRACOTTA_YELLOW)
                    .sound(SoundType.NETHERITE_BLOCK)
                    .strength(3.0f, 6.0f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()));

    public static final DeferredBlock<UpperRingBlock> UPPER_RING =
            BLOCKS.register("swashplate_upper_ring", () -> new UpperRingBlock(BlockBehaviour.Properties.ofFullCopy(SharedProperties.softMetal())
                    .mapColor(MapColor.TERRACOTTA_YELLOW)
                    .sound(SoundType.NETHERITE_BLOCK)
                    .strength(3.0f, 6.0f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()));

    public static final DeferredBlock<RepeaterRingBlock> REPEATER_RING =
            BLOCKS.register("swashplate_repeater_ring", () -> new RepeaterRingBlock(BlockBehaviour.Properties.ofFullCopy(SharedProperties.softMetal())
                    .mapColor(MapColor.COLOR_GRAY)
                    .sound(SoundType.NETHERITE_BLOCK)
                    .strength(3.0f, 6.0f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()));

    // items

    public static final DeferredItem<BlockItem> SWIVEL_PROPELLER_BEARING_ITEM = ITEMS.registerSimpleBlockItem(SWIVEL_PROPELLER_BEARING);
    public static final DeferredItem<BlockItem> COMPACT_ROTOR_BEARING_ITEM = ITEMS.registerSimpleBlockItem(COMPACT_ROTOR_BEARING);
    public static final DeferredItem<BlockItem> ROTOR_MOUNT_ITEM = ITEMS.registerSimpleBlockItem(ROTOR_MOUNT);
    public static final DeferredItem<BlockItem> LINK_CONNECTOR_ITEM = ITEMS.registerSimpleBlockItem(LINK_CONNECTOR);
    public static final DeferredItem<LinkItem> LINK_ITEM = ITEMS.register("link", () -> new LinkItem(new Item.Properties()));
    public static final DeferredItem<BlockItem> BLADE_PITCH_BEARING_ITEM = ITEMS.registerSimpleBlockItem(BLADE_PITCH_BEARING);
    public static final DeferredItem<BlockItem> COMPACT_ANALOG_BEARING_ITEM = ITEMS.registerSimpleBlockItem(COMPACT_ANALOG_BEARING);
    public static final DeferredItem<BlockItem> SWASHPLATE_ITEM = ITEMS.registerSimpleBlockItem(SWASHPLATE);
    public static final DeferredItem<BlockItem> UPPER_RING_ITEM = ITEMS.registerSimpleBlockItem(UPPER_RING);
    public static final DeferredItem<BlockItem> REPEATER_RING_ITEM = ITEMS.registerSimpleBlockItem(REPEATER_RING);

    // block entities

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SwivelPropellerBearingBlockEntity>> SWIVEL_PROPELLER_BEARING_BE =
            BLOCK_ENTITIES.register("swivel_propeller_bearing", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new SwivelPropellerBearingBlockEntity(AeroRegistry.SWIVEL_PROPELLER_BEARING_BE.get(), pos, state),
                    SWIVEL_PROPELLER_BEARING.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CompactRotorBearingBlockEntity>> COMPACT_ROTOR_BEARING_BE =
            BLOCK_ENTITIES.register("compact_rotor_bearing", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CompactRotorBearingBlockEntity(AeroRegistry.COMPACT_ROTOR_BEARING_BE.get(), pos, state),
                    COMPACT_ROTOR_BEARING.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CompactRotorHubBlockEntity>> COMPACT_ROTOR_HUB_BE =
            BLOCK_ENTITIES.register("compact_rotor_hub", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new CompactRotorHubBlockEntity(AeroRegistry.COMPACT_ROTOR_HUB_BE.get(), pos, state),
                    COMPACT_ROTOR_HUB.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RotorMountBlockEntity>> ROTOR_MOUNT_BE =
            BLOCK_ENTITIES.register("rotor_mount", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new RotorMountBlockEntity(AeroRegistry.ROTOR_MOUNT_BE.get(), pos, state),
                    ROTOR_MOUNT.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RotorMountHubBlockEntity>> ROTOR_MOUNT_HUB_BE =
            BLOCK_ENTITIES.register("rotor_mount_hub", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new RotorMountHubBlockEntity(AeroRegistry.ROTOR_MOUNT_HUB_BE.get(), pos, state),
                    ROTOR_MOUNT_HUB.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LinkConnectorBlockEntity>> LINK_CONNECTOR_BE =
            BLOCK_ENTITIES.register("link_connector", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new LinkConnectorBlockEntity(AeroRegistry.LINK_CONNECTOR_BE.get(), pos, state),
                    LINK_CONNECTOR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BladePitchBearingBlockEntity>> BLADE_PITCH_BEARING_BE =
            BLOCK_ENTITIES.register("blade_pitch_bearing", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new BladePitchBearingBlockEntity(AeroRegistry.BLADE_PITCH_BEARING_BE.get(), pos, state),
                    BLADE_PITCH_BEARING.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AnalogBearingBlockEntity>> COMPACT_ANALOG_BEARING_BE =
            BLOCK_ENTITIES.register("compact_analog_bearing", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new AnalogBearingBlockEntity(AeroRegistry.COMPACT_ANALOG_BEARING_BE.get(), pos, state),
                    COMPACT_ANALOG_BEARING.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SwashplateBlockEntity>> SWASHPLATE_BE =
            BLOCK_ENTITIES.register("swashplate", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new SwashplateBlockEntity(AeroRegistry.SWASHPLATE_BE.get(), pos, state),
                    SWASHPLATE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<UpperRingBlockEntity>> UPPER_RING_BE =
            BLOCK_ENTITIES.register("swashplate_upper_ring", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new UpperRingBlockEntity(AeroRegistry.UPPER_RING_BE.get(), pos, state),
                    UPPER_RING.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RepeaterRingBlockEntity>> REPEATER_RING_BE =
            BLOCK_ENTITIES.register("swashplate_repeater_ring", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new RepeaterRingBlockEntity(AeroRegistry.REPEATER_RING_BE.get(), pos, state),
                    REPEATER_RING.get()).build(null));

    // creative tab

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> CREATIVE_TAB =
            CREATIVE_TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + AeroSwashplate.MOD_ID))
                    .icon(() -> new ItemStack(SWIVEL_PROPELLER_BEARING_ITEM.get()))
                    .displayItems((parameters, output) -> {
                        output.accept(SWIVEL_PROPELLER_BEARING_ITEM.get());
                        output.accept(COMPACT_ROTOR_BEARING_ITEM.get());
                        output.accept(ROTOR_MOUNT_ITEM.get());
                        output.accept(SWASHPLATE_ITEM.get());
                        output.accept(UPPER_RING_ITEM.get());
                        output.accept(REPEATER_RING_ITEM.get());
                        output.accept(LINK_CONNECTOR_ITEM.get());
                        output.accept(LINK_ITEM.get());
                        output.accept(BLADE_PITCH_BEARING_ITEM.get());
                        output.accept(COMPACT_ANALOG_BEARING_ITEM.get());
                    })
                    .build());

    // loot

    public static final DeferredHolder<MapCodec<? extends IGlobalLootModifier>, MapCodec<AeroPlateLootModifier>> PLATE_LOOT_MODIFIER =
            LOOT_MODIFIERS.register("aero_bearing_plate", () -> AeroPlateLootModifier.CODEC);

    private AeroRegistry() {
    }

    private static BlockBehaviour.Properties bearingProperties() {
        // same as Simulated's swivel bearing
        return BlockBehaviour.Properties.ofFullCopy(SharedProperties.netheriteMetal())
                .destroyTime(5f)
                .noOcclusion();
    }

    static void register(final IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        CREATIVE_TABS.register(modBus);
        LOOT_MODIFIERS.register(modBus);
    }
}
