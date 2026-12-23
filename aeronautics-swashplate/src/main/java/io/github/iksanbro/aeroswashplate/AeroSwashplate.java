package io.github.iksanbro.aeroswashplate;

import com.mojang.logging.LogUtils;
import com.simibubi.create.api.stress.BlockStressValues;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkInteractions;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorAerodynamics;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorColliders;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorRegistry;
import io.github.iksanbro.aeroswashplate.foundation.FrequencySlots;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.slf4j.Logger;

/**
 * Create Aeronautics: Swashplate.
 * <p>
 * Adds a propeller bearing built on Simulated's swivel bearing (a physically simulated rotor), a swashplate and blade
 * pitch bearings, so helicopters and drones can be steered with collective and cyclic blade pitch.
 */
@Mod(AeroSwashplate.MOD_ID)
public final class AeroSwashplate {
    public static final String MOD_ID = "aeroswashplate";
    public static final Logger LOGGER = LogUtils.getLogger();

    public AeroSwashplate(final IEventBus modBus, final ModContainer container) {
        AeroRegistry.register(modBus);
        container.registerConfig(ModConfig.Type.SERVER, AeroConfig.SPEC);

        modBus.addListener(AeroSwashplate::commonSetup);
        NeoForge.EVENT_BUS.addListener(AeroSwashplate::onLevelUnload);
        LinkInteractions.register();
        NeoForge.EVENT_BUS.addListener(FrequencySlots::onRightClickBlock);

        SableEventPlatform.INSTANCE.onSubLevelContainerReady(RotorColliders::watch);
        SableEventPlatform.INSTANCE.onPhysicsTick(RotorAerodynamics::prePhysicsTick);
        SableEventPlatform.INSTANCE.onPostPhysicsTick(RotorAerodynamics::postPhysicsTick);
    }

    private static void commonSetup(final FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            BlockStressValues.IMPACTS.register(AeroRegistry.SWIVEL_PROPELLER_BEARING.get(),
                    () -> AeroConfig.stress(AeroConfig.PROPELLER_BEARING_STRESS, 8.0));
            BlockStressValues.IMPACTS.register(AeroRegistry.COMPACT_ROTOR_BEARING.get(),
                    () -> AeroConfig.stress(AeroConfig.COMPACT_BEARING_STRESS, 8.0));
            BlockStressValues.IMPACTS.register(AeroRegistry.ROTOR_MOUNT.get(),
                    () -> AeroConfig.stress(AeroConfig.COMPACT_BEARING_STRESS, 8.0));
            BlockStressValues.IMPACTS.register(AeroRegistry.UPPER_RING.get(),
                    () -> AeroConfig.stress(AeroConfig.UPPER_RING_STRESS, 2.0));
            BlockStressValues.IMPACTS.register(AeroRegistry.REPEATER_RING.get(),
                    () -> AeroConfig.stress(AeroConfig.UPPER_RING_STRESS, 2.0));
            BlockStressValues.IMPACTS.register(AeroRegistry.BLADE_PITCH_BEARING.get(),
                    () -> AeroConfig.stress(AeroConfig.PITCH_BEARING_STRESS, 2.0));
        });
    }

    private static void onLevelUnload(final LevelEvent.Unload event) {
        if (event.getLevel() instanceof final Level level) {
            RotorRegistry.clear(level);
            if (level instanceof final ServerLevel serverLevel) {
                RotorColliders.clear(serverLevel);
            }
        }
    }
}
