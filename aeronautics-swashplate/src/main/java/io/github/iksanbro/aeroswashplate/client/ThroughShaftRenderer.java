package io.github.iksanbro.aeroswashplate.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.ShaftRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws the shaft running through a block, always with this renderer. Create would leave it to a Flywheel visual,
 * which does not show up for blocks built on Simulated's swivel bearing.
 */
public class ThroughShaftRenderer<T extends KineticBlockEntity> extends ShaftRenderer<T> {

    public ThroughShaftRenderer(final BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(final T be, final float partialTicks, final PoseStack ms, final MultiBufferSource buffer,
                              final int light, final int overlay) {
        final BlockState state = this.getRenderedBlockState(be);
        renderRotatingBuffer(be, this.getRotatedModel(be, state), ms, buffer.getBuffer(this.getRenderType(be, state)), light);
    }
}
