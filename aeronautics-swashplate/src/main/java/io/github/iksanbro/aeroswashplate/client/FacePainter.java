package io.github.iksanbro.aeroswashplate.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/**
 * Draws pieces of a block texture flat on a face of a block, pixel for pixel, for what lights up with a signal.
 */
final class FacePainter {
    /**
     * Create's threshold switch with its gauge full: the red of all signal lights of this mod
     */
    static final ResourceLocation LIT = ResourceLocation.fromNamespaceAndPath("create", "block/threshold_switch/level_5");
    /**
     * The empty gauge is about this much of the red of the full one
     */
    private static final double DARK = 0.35;

    private final VertexConsumer consumer;
    private final PoseStack.Pose pose;
    private final Vector3f normal;
    private final Vector3f top;
    private final Vector3f right;
    private final int light;

    /**
     * @param side the face
     * @param top  the direction that is up on it, across {@code side}
     */
    FacePainter(final VertexConsumer consumer, final PoseStack.Pose pose, final Direction side, final Direction top, final int light) {
        this.consumer = consumer;
        this.pose = pose;
        this.normal = side.step();
        this.top = top.step();
        this.right = this.top.cross(this.normal, new Vector3f());
        this.light = light;
    }

    /**
     * @param level how strong the signal is, 0..1
     * @return the tint of {@link #LIT} for it, from the dark red of an empty gauge up to its full red
     */
    static int tint(final double level) {
        final int grey = (int) Math.round(255.0 * (DARK + (1.0 - DARK) * Math.max(0.0, Math.min(1.0, level))));
        return 0xFF000000 | grey << 16 | grey << 8 | grey;
    }

    /**
     * All in pixels: {@code along} from the bottom of the face, {@code across} from its left as seen from outside, {@code depth} out
     * of the face.
     *
     * @param u where the piece begins in the texture, its left
     * @param v where the piece begins in the texture, its upper edge
     */
    void paint(final TextureAtlasSprite sprite, final double along0, final double along1, final double across0, final double across1,
               final double depth, final double u, final double v, final int color) {
        final float u0 = sprite.getU((float) (u / 16.0));
        final float u1 = sprite.getU((float) ((u + across1 - across0) / 16.0));
        final float v0 = sprite.getV((float) (v / 16.0));
        final float v1 = sprite.getV((float) ((v + along1 - along0) / 16.0));
        this.vertex(along1, across0, depth, u0, v0, color);
        this.vertex(along0, across0, depth, u0, v1, color);
        this.vertex(along0, across1, depth, u1, v1, color);
        this.vertex(along1, across1, depth, u1, v0, color);
    }

    private void vertex(final double along, final double across, final double depth, final float u, final float v, final int color) {
        final Vector3f at = new Vector3f(0.5f, 0.5f, 0.5f)
                .fma((float) (0.5 + depth / 16.0), this.normal)
                .fma((float) ((along - 8.0) / 16.0), this.top)
                .fma((float) ((across - 8.0) / 16.0), this.right);
        this.consumer.addVertex(this.pose, at.x, at.y, at.z)
                .setColor(color)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(this.light)
                .setNormal(this.pose, this.normal.x, this.normal.y, this.normal.z);
    }
}
