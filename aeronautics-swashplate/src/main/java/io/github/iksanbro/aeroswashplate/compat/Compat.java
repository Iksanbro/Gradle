package io.github.iksanbro.aeroswashplate.compat;

import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.compat.computercraft.Peripherals;
import io.github.iksanbro.aeroswashplate.compat.flight.FlightControlBridge;
import io.github.iksanbro.aeroswashplate.compat.gadgets.GadgetsDataAdapter;
import io.github.iksanbro.aeroswashplate.compat.gadgets.LinkerFaces;
import io.github.iksanbro.aeroswashplate.compat.photomancy.LinkCosts;
import io.github.iksanbro.aeroswashplate.requirements.OtherMod;
import io.github.iksanbro.aeroswashplate.requirements.Requirements;
import java.util.function.Supplier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

/**
 * The bridges to other mods, whose controllers and computers can steer the blocks of this mod. None of these mods has to be
 * there. (What has to be added to our blocks for them is in mixins that are only applied with the mod they are for, see
 * neoforge.mods.toml and MixinGate.)
 */
public final class Compat {
    private Compat() {
    }

    public static void register(final IEventBus modBus) {
        modBus.addListener((final FMLCommonSetupEvent event) -> event.enqueueWork(() -> {
            with(OtherMod.GADGETS, () -> GadgetsDataAdapter::register);
            if (isOlder(LinkCosts.MOD_ID, LinkCosts.NOT_FROM)) {
                connect("Sable Photomancy", () -> LinkCosts::register);
            }
        }));
        with(OtherMod.FLIGHT_CONTROL, () -> FlightControlBridge::register);
        modBus.addListener((final RegisterCapabilitiesEvent event) -> with(OtherMod.COMPUTERCRAFT, () -> () -> Peripherals.register(event)));
        NeoForge.EVENT_BUS.addListener((final ServerStoppedEvent event) -> LinkerFaces.clear());
    }

    /**
     * @param bridge what to do if the mod is there in a version that fits, in a class that is not loaded without it
     */
    private static void with(final OtherMod mod, final Supplier<Runnable> bridge) {
        if (Requirements.get().fits(mod)) {
            connect(mod.title(), bridge);
        }
    }

    private static void connect(final String title, final Supplier<Runnable> bridge) {
        try {
            bridge.get().run();
        } catch (final LinkageError e) {
            // another version of that mod: everything else still works
            AeroSwashplate.LOGGER.error("Could not connect to the mod {}", title, e);
        }
    }

    /**
     * @return whether a mod is there, in a version before this one
     */
    private static boolean isOlder(final String id, final String version) {
        return ModList.get().getModContainerById(id)
                .filter(mod -> mod.getModInfo().getVersion().compareTo(new DefaultArtifactVersion(version)) < 0).isPresent();
    }
}
