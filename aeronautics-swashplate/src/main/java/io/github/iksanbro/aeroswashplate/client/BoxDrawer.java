package io.github.iksanbro.aeroswashplate.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Draws boxes of any shape (eight corners) with a block texture, for the swashplate ring and the pitch links.
 */
public final class BoxDrawer {
    public static final RenderType RENDER_TYPE = RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS);

    public static final ResourceLocation BRASS = ResourceLocation.fromNamespaceAndPath("create", "block/brass_block");
    public static final ResourceLocation IRON = ResourceLocation.fromNamespaceAndPath("create", "block/industrial_iron_block");

    // corner indices of the six faces: bottom 0-3, top 4-7, both counter-clockwise seen from the top
    private static final int[][] FACES = {
            {0, 1, 2, 3}, {7, 6, 5, 4}, {0, 4, 5, 1}, {1, 5, 6, 2}, {2, 6, 7, 3}, {3, 7, 4, 0}
    };

    /**
     * The faces that can be seen of a piece of a closed ring: all but the two where it touches the next pieces. (The first and the last two
     * corners are at one end of it.)
     */
    static final int[][] PIECE_OF_RING = {FACES[0], FACES[1], FACES[3], FACES[5]};

    private BoxDrawer() {
    }

    public static TextureAtlasSprite sprite(final ResourceLocation texture) {
        return Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(texture);
    }

    /**
     * @param corners bottom four, then top four, both in the same order around the box
     */
    public static void box(final VertexConsumer consumer, final PoseStack.Pose pose, final Vector3dc[] corners,
                           final TextureAtlasSprite sprite, final int color, final int light) {
        box(consumer, pose, corners, sprite, 0.0f, 0.0f, color, light);
    }

    /**
     * @param u where the piece of 4 x 4 pixels begins that every face shows, from the left of the texture [px]
     * @param v the same from its upper edge [px]
     */
    public static void box(final VertexConsumer consumer, final PoseStack.Pose pose, final Vector3dc[] corners,
                           final TextureAtlasSprite sprite, final float u, final float v, final int color, final int light) {
        faces(FACES, consumer, pose, corners, sprite, u, v, color, light);
    }

    /**
     * Some faces of a box, see {@link #box}
     */
    static void faces(final int[][] faces, final VertexConsumer consumer, final PoseStack.Pose pose, final Vector3dc[] corners,
                      final TextureAtlasSprite sprite, final float u, final float v, final int color, final int light) {
        final float u0 = sprite.getU(u / 16.0f);
        final float u1 = sprite.getU((u + 4.0f) / 16.0f);
        final float v0 = sprite.getV(v / 16.0f);
        final float v1 = sprite.getV((v + 4.0f) / 16.0f);
        final Vector3d normal = new Vector3d();
        final Vector3d middle = new Vector3d();
        for (final Vector3dc corner : corners) {
            middle.add(corner);
        }
        middle.div(corners.length);
        for (final int[] face : faces) {
            final Vector3dc a = corners[face[0]];
            final Vector3dc b = corners[face[1]];
            final Vector3dc c = corners[face[2]];
            final Vector3dc d = corners[face[3]];
            // square to both diagonals
            normal.set(c).sub(a).cross(d.x() - b.x(), d.y() - b.y(), d.z() - b.z());
            final double size = normal.length();
            if (size < 1.0e-6) {
                normal.set(0, 1, 0);
            } else {
                // outwards
                final double out = (0.25 * (a.x() + b.x() + c.x() + d.x()) - middle.x) * normal.x
                        + (0.25 * (a.y() + b.y() + c.y() + d.y()) - middle.y) * normal.y
                        + (0.25 * (a.z() + b.z() + c.z() + d.z()) - middle.z) * normal.z;
                normal.div(out < 0.0 ? -size : size);
            }
            vertex(consumer, pose, a, u0, v0, color, light, normal);
            vertex(consumer, pose, b, u0, v1, color, light, normal);
            vertex(consumer, pose, c, u1, v1, color, light, normal);
            vertex(consumer, pose, d, u1, v0, color, light, normal);
        }
    }

    /**
     * A square rod of half width {@code half} from {@code a} to {@code b}.
     */
    public static void rod(final VertexConsumer consumer, final PoseStack.Pose pose, final Vector3dc a, final Vector3dc b,
                           final double half, final TextureAtlasSprite sprite, final int color, final int light) {
        final Vector3d axis = new Vector3d(b).sub(a);
        if (axis.lengthSquared() < 1.0e-10) {
            return;
        }
        axis.normalize();
        final Vector3d side = Math.abs(axis.y) < 0.9 ? new Vector3d(0, 1, 0).cross(axis) : new Vector3d(1, 0, 0).cross(axis);
        side.normalize().mul(half);
        final Vector3d up = new Vector3d(axis).cross(side).normalize().mul(half);
        final Vector3d[] corners = new Vector3d[8];
        final double[][] signs = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (int i = 0; i < 4; i++) {
            corners[i] = new Vector3d(a).fma(signs[i][0], side).fma(signs[i][1], up);
            corners[i + 4] = new Vector3d(b).fma(signs[i][0], side).fma(signs[i][1], up);
        }
        box(consumer, pose, corners, sprite, color, light);
    }

    /**
     * An axis aligned cube of half size {@code half} around {@code center}.
     */
    public static void cube(final VertexConsumer consumer, final PoseStack.Pose pose, final Vector3dc center, final double half,
                            final TextureAtlasSprite sprite, final int color, final int light) {
        final Vector3d[] corners = new Vector3d[8];
        final double[][] xz = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (int i = 0; i < 4; i++) {
            corners[i] = new Vector3d(center).add(xz[i][0] * half, -half, xz[i][1] * half);
            corners[i + 4] = new Vector3d(center).add(xz[i][0] * half, half, xz[i][1] * half);
        }
        box(consumer, pose, corners, sprite, color, light);
    }

    private static void vertex(final VertexConsumer consumer, final PoseStack.Pose pose, final Vector3dc p, final float u, final float v,
                               final int color, final int light, final Vector3dc normal) {
        consumer.addVertex(pose, (float) p.x(), (float) p.y(), (float) p.z())
                .setColor(color)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, (float) normal.x(), (float) normal.y(), (float) normal.z());
    }
}
