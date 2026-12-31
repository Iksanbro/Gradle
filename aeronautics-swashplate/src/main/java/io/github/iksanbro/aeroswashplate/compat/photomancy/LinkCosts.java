package io.github.iksanbro.aeroswashplate.compat.photomancy;

import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBlockCostContext;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBlockCostRule;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBuildBlockPayload;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostLine;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostQuote;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostTiming;
import dev.rew1nd.sableschematicapi.survival.BlueprintBlockCostRules;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * What the pitch links of a craft cost that is copied with the mod Sable Photomancy in survival.
 * <p>
 * It looks at what Create's schematics ask for ({@link LinkConnectorBlockEntity#getRequiredItems}), but before its version 1.0.3 it only did
 * so for the blocks of Create itself. Any other block was one item, and all the links between ours were free.
 */
public final class LinkCosts implements BlueprintBlockCostRule {
    public static final String MOD_ID = "sable_schematic_api";
    /**
     * The first version that can do without this
     */
    public static final String NOT_FROM = "1.0.3";
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(AeroSwashplate.MOD_ID, "links");

    private LinkCosts() {
    }

    public static void register() {
        BlueprintBlockCostRules.register(AeroRegistry.LINK_CONNECTOR.get(), new LinkCosts());
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public CostQuote quotePlacement(final BlueprintBuildBlockPayload payload, final BlueprintBlockCostContext context) {
        return BlueprintBlockCostRules.quoteDefaultPlacement(payload, context);
    }

    @Override
    public CostQuote quoteNbtLoad(final BlueprintBuildBlockPayload payload, final BlueprintBlockCostContext context) {
        final CompoundTag saved = payload.effectiveBlockEntityTag();
        final ItemStack links = saved != null ? LinkConnectorBlockEntity.linkItems(saved) : ItemStack.EMPTY;
        return links.isEmpty() ? CostQuote.empty(CostTiming.COMMIT) : CostQuote.of(new CostLine(ID, links, links.getHoverName()), CostTiming.COMMIT);
    }
}
