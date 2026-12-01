package dev.wiremod.client;

import dev.wiremod.content.WireNodeEntity;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.resources.ResourceLocation;

public class WireNodeRenderer extends EntityRenderer<WireNodeEntity> {
   public WireNodeRenderer(Context context) {
      super(context);
      this.shadowRadius = 0.0F;
   }

   public boolean shouldRender(WireNodeEntity entity, Frustum frustum, double camX, double camY, double camZ) {
      return false;
   }

   public ResourceLocation getTextureLocation(WireNodeEntity entity) {
      return WireRenderer.TEXTURE;
   }
}
