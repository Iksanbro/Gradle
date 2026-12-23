package io.github.iksanbro.aeroswashplate;

import com.simibubi.create.content.kinetics.base.SingleAxisRotatingVisual;
import com.simibubi.create.content.kinetics.transmission.SplitShaftVisual;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingRenderer;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingVisual;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import io.github.iksanbro.aeroswashplate.client.AnalogBearingRenderer;
import io.github.iksanbro.aeroswashplate.client.AnalogBearingVisual;
import io.github.iksanbro.aeroswashplate.client.FrequencySlotHover;
import io.github.iksanbro.aeroswashplate.client.LinkRenderer;
import io.github.iksanbro.aeroswashplate.client.ponder.AeroPonderPlugin;
import net.createmod.ponder.foundation.PonderIndex;
import io.github.iksanbro.aeroswashplate.client.SwashplateRenderer;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = AeroSwashplate.MOD_ID, dist = Dist.CLIENT)
public final class AeroSwashplateClient {

    public AeroSwashplateClient(final IEventBus modBus) {
        modBus.addListener(AeroSwashplateClient::registerRenderers);
        modBus.addListener(AeroSwashplateClient::clientSetup);
        NeoForge.EVENT_BUS.addListener(LinkRenderer::onRenderLevel);
        NeoForge.EVENT_BUS.addListener(FrequencySlotHover::onClientTick);
        PonderIndex.addPlugin(new AeroPonderPlugin());
    }

    private static void registerRenderers(final EntityRenderersEvent.RegisterRenderers event) {
        // the bearings look and animate like Simulated's swivel bearing
        event.registerBlockEntityRenderer(AeroRegistry.SWIVEL_PROPELLER_BEARING_BE.get(), SwivelBearingRenderer::new);
        event.registerBlockEntityRenderer(AeroRegistry.BLADE_PITCH_BEARING_BE.get(), SwivelBearingRenderer::new);
        event.registerBlockEntityRenderer(AeroRegistry.COMPACT_ANALOG_BEARING_BE.get(), AnalogBearingRenderer::new);
        event.registerBlockEntityRenderer(AeroRegistry.SWASHPLATE_BE.get(), SwashplateRenderer::new);
        event.registerBlockEntityRenderer(AeroRegistry.UPPER_RING_BE.get(), SwashplateRenderer::new);
        event.registerBlockEntityRenderer(AeroRegistry.REPEATER_RING_BE.get(), SwashplateRenderer::new);
    }

    @SuppressWarnings("deprecation")
    private static void clientSetup(final FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            SimpleBlockEntityVisualizer.builder(AeroRegistry.SWIVEL_PROPELLER_BEARING_BE.get())
                    .factory(SwivelBearingVisual::new)
                    .skipVanillaRender(be -> false)
                    .apply();
            SimpleBlockEntityVisualizer.builder(AeroRegistry.BLADE_PITCH_BEARING_BE.get())
                    .factory(SwivelBearingVisual::new)
                    .skipVanillaRender(be -> false)
                    .apply();
            SimpleBlockEntityVisualizer.builder(AeroRegistry.COMPACT_ANALOG_BEARING_BE.get())
                    .factory(AnalogBearingVisual::new)
                    .skipVanillaRender(be -> false)
                    .apply();
            SimpleBlockEntityVisualizer.builder(AeroRegistry.SWASHPLATE_BE.get())
                    .factory(SingleAxisRotatingVisual::shaft)
                    .skipVanillaRender(be -> false)
                    .apply();
            SimpleBlockEntityVisualizer.builder(AeroRegistry.UPPER_RING_BE.get())
                    .factory(SingleAxisRotatingVisual::shaft)
                    .skipVanillaRender(be -> false)
                    .apply();
            SimpleBlockEntityVisualizer.builder(AeroRegistry.REPEATER_RING_BE.get())
                    .factory(SplitShaftVisual::new)
                    .skipVanillaRender(be -> false)
                    .apply();

            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.SWIVEL_PROPELLER_BEARING.get(), RenderType.cutoutMipped());
            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.COMPACT_ROTOR_BEARING.get(), RenderType.cutoutMipped());
            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.COMPACT_ANALOG_BEARING.get(), RenderType.cutoutMipped());
            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.BLADE_PITCH_BEARING.get(), RenderType.cutoutMipped());
            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.SWASHPLATE.get(), RenderType.cutoutMipped());
            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.UPPER_RING.get(), RenderType.cutoutMipped());
            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.REPEATER_RING.get(), RenderType.cutoutMipped());
            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.ROTOR_MOUNT.get(), RenderType.cutoutMipped());
            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.ROTOR_MOUNT_HUB.get(), RenderType.cutoutMipped());
            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.LINK_CONNECTOR.get(), RenderType.cutoutMipped());
        });
    }
}
