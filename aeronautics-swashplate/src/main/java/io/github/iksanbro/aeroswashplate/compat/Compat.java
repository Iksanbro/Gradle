package io.github.iksanbro.aeroswashplate.compat;

import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.compat.computercraft.Peripherals;
import io.github.iksanbro.aeroswashplate.compat.flight.FlightControlBridge;
import io.github.iksanbro.aeroswashplate.compat.gadgets.GadgetsChannels;
import io.github.iksanbro.aeroswashplate.compat.gadgets.GadgetsDataAdapter;
import io.github.iksanbro.aeroswashplate.compat.gadgets.LinkerFaces;
import java.util.function.Supplier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * The bridges to other mods, whose controllers and computers can steer the blocks of this mod. None of these mods has to be
 * there. (What has to be added to our blocks for them is in mixins that are only applied with the mod they are for, see
 * neoforge.mods.toml.)
 */
public final class Compat {
    private static final String COMPUTERCRAFT = "computercraft";
    private static final String FLIGHT_CONTROL = "create_flight_control";

    private Compat() {
    }

    public static void register(final IEventBus modBus) {
        modBus.addListener((final FMLCommonSetupEvent event) ->
                event.enqueueWork(() -> with(GadgetsChannels.MOD_ID, () -> GadgetsDataAdapter::register)));
        with(FLIGHT_CONTROL, () -> FlightControlBridge::register);
        modBus.addListener((final RegisterCapabilitiesEvent event) -> with(COMPUTERCRAFT, () -> () -> Peripherals.register(event)));
        NeoForge.EVENT_BUS.addListener((final ServerStoppedEvent event) -> LinkerFaces.clear());
    }

    /**
     * @param bridge what to do if the mod is there, in a class that is not loaded without it
     */
    private static void with(final String modId, final Supplier<Runnable> bridge) {
        if (!ModList.get().isLoaded(modId)) {
            return;
        }
        try {
            bridge.get().run();
        } catch (final LinkageError e) {
            // another version of that mod: everything else still works
            AeroSwashplate.LOGGER.error("Could not connect to the mod {}", modId, e);
        }
    }
}
