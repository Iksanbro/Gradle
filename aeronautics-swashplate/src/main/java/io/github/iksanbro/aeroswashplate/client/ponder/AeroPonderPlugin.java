package io.github.iksanbro.aeroswashplate.client.ponder;

import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

/**
 * Ponder scenes of the swashplate parts (hold W over an item).
 */
public class AeroPonderPlugin implements PonderPlugin {

    @Override
    public String getModId() {
        return AeroSwashplate.MOD_ID;
    }

    @Override
    public void registerScenes(final PonderSceneRegistrationHelper<ResourceLocation> helper) {
        final PonderSceneRegistrationHelper<DeferredItem<?>> items = helper.withKeyFunction(DeferredHolder::getId);
        items.forComponents(AeroRegistry.ROTOR_MOUNT_ITEM, AeroRegistry.LINK_CONNECTOR_ITEM, AeroRegistry.LINK_ITEM)
                .addStoryBoard("rotor_mount", AeroPonderScenes::rotorMount);
        items.forComponents(AeroRegistry.SWASHPLATE_ITEM, AeroRegistry.UPPER_RING_ITEM)
                .addStoryBoard("swashplate_rings", AeroPonderScenes::rings);
        items.forComponents(AeroRegistry.REPEATER_RING_ITEM, AeroRegistry.UPPER_RING_ITEM, AeroRegistry.ROTOR_MOUNT_ITEM)
                .addStoryBoard("coaxial", AeroPonderScenes::coaxial);
        items.forComponents(AeroRegistry.COMPACT_ANALOG_BEARING_ITEM)
                .addStoryBoard("analog_bearing", AeroPonderScenes::analogBearing);
    }
}
