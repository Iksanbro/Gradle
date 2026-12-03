package io.github.iksanbro.aeroswashplate;

import com.simibubi.create.content.kinetics.base.ShaftRenderer;
import com.simibubi.create.content.kinetics.base.SingleAxisRotatingVisual;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingRenderer;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingVisual;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@Mod(value = AeroSwashplate.MOD_ID, dist = Dist.CLIENT)
public final class AeroSwashplateClient {

    public AeroSwashplateClient(final IEventBus modBus) {
        modBus.addListener(AeroSwashplateClient::registerRenderers);
        modBus.addListener(AeroSwashplateClient::clientSetup);
    }

    private static void registerRenderers(final EntityRenderersEvent.RegisterRenderers event) {
        // the bearings look and animate like Simulated's swivel bearing
        event.registerBlockEntityRenderer(AeroRegistry.SWIVEL_PROPELLER_BEARING_BE.get(), SwivelBearingRenderer::new);
        event.registerBlockEntityRenderer(AeroRegistry.BLADE_PITCH_BEARING_BE.get(), SwivelBearingRenderer::new);
        event.registerBlockEntityRenderer(AeroRegistry.SWASHPLATE_BE.get(), ShaftRenderer::new);
        // the compact bearing shows its through shaft, the rotating hub is the link plate in the rotor
        event.registerBlockEntityRenderer(AeroRegistry.COMPACT_ROTOR_BEARING_BE.get(), ShaftRenderer::new);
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
            SimpleBlockEntityVisualizer.builder(AeroRegistry.SWASHPLATE_BE.get())
                    .factory(SingleAxisRotatingVisual::shaft)
                    .skipVanillaRender(be -> false)
                    .apply();

            SimpleBlockEntityVisualizer.builder(AeroRegistry.COMPACT_ROTOR_BEARING_BE.get())
                    .factory(SingleAxisRotatingVisual::shaft)
                    .skipVanillaRender(be -> false)
                    .apply();

            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.SWIVEL_PROPELLER_BEARING.get(), RenderType.cutoutMipped());
            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.COMPACT_ROTOR_BEARING.get(), RenderType.cutoutMipped());
            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.BLADE_PITCH_BEARING.get(), RenderType.cutoutMipped());
            ItemBlockRenderTypes.setRenderLayer(AeroRegistry.SWASHPLATE.get(), RenderType.cutoutMipped());
        });
    }
}
