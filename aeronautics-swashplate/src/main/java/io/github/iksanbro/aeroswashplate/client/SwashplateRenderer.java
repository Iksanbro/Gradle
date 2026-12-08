package io.github.iksanbro.aeroswashplate.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.kinetics.base.ShaftRenderer;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkEnd;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkRegistry;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;

/**
 * The swashplate: its shaft, the tilting lower ring with its four servo rods, and the upper ring that turns with the
 * rotor, with a ball joint for every pitch link on it.
 */
public class SwashplateRenderer implements BlockEntityRenderer<SwashplateBlockEntity> {
    private static final int SEGMENTS = 24;
    private static final double PX = 1.0 / 16.0;
    /**
     * the casing caps end this far from the middle of the block
     */
    private static final double GAP = 5 * PX;

    private final ShaftRenderer<SwashplateBlockEntity> shaft;

    public SwashplateRenderer(final BlockEntityRendererProvider.Context context) {
        this.shaft = new ShaftRenderer<>(context);
    }

    @Override
    public void render(final SwashplateBlockEntity ring, final float partialTicks, final PoseStack poseStack,
                       final MultiBufferSource buffers, final int light, final int overlay) {
        this.shaft.render(ring, partialTicks, poseStack, buffers, light, overlay);
        if (ring.getLevel() == null) {
            return;
        }
        final VertexConsumer consumer = buffers.getBuffer(BoxDrawer.RENDER_TYPE);
        final PoseStack.Pose pose = poseStack.last();
        final TextureAtlasSprite brass = BoxDrawer.sprite(BoxDrawer.BRASS);
        final TextureAtlasSprite iron = BoxDrawer.sprite(BoxDrawer.IRON);
        final int white = 0xFFFFFFFF;

        final Direction towards = ring.towardsRotor();
        final Vector3d t = new Vector3d(towards.getStepX(), towards.getStepY(), towards.getStepZ());
        final double twist = ring.rotorTwist(true);

        // lower ring: tilts, does not turn
        this.ring(consumer, pose, ring, t, 0.0, 7.5 * PX, 10 * PX, -2.75 * PX, -1.25 * PX, brass, white, light);
        // upper ring: tilts and turns with the rotor
        this.ring(consumer, pose, ring, t, twist, 7.5 * PX, 9.5 * PX, -1.0 * PX, 0.5 * PX, iron, white, light);

        // servo rods from the far casing cap to the lower ring, one per side
        for (int i = 0; i < 4; i++) {
            final double angle = i * Math.PI / 2.0;
            final Vector3d direction = ring.ringDirection(angle);
            final double lift = ring.ringLift(direction);
            final Vector3d from = point(direction, 9 * PX, t, -GAP);
            final Vector3d to = point(direction, 9 * PX, t, lift - 2.75 * PX);
            BoxDrawer.rod(consumer, pose, from, to, 0.75 * PX, iron, white, light);
        }

        // ball joints of the links on the upper ring
        for (final LinkConnectorBlockEntity connector : LinkRegistry.connectors(ring.getLevel())) {
            for (final Link link : connector.getLinks()) {
                final LinkEnd end = link.other();
                if (end.kind() != LinkEnd.Kind.RING || !end.id().equals(ring.linkPointId()) || Float.isNaN(end.azimuth())) {
                    continue;
                }
                final Vector3d direction = ring.ringDirection(end.azimuth() + twist);
                final Vector3d ball = point(direction, SwashplateBlockEntity.RING_RADIUS, t, ring.ringLift(direction));
                BoxDrawer.cube(consumer, pose, ball, 1.25 * PX, brass, white, light);
            }
        }
    }

    private void ring(final VertexConsumer consumer, final PoseStack.Pose pose, final SwashplateBlockEntity ring, final Vector3d t,
                      final double twist, final double inner, final double outer, final double low, final double high,
                      final TextureAtlasSprite sprite, final int color, final int light) {
        for (int i = 0; i < SEGMENTS; i++) {
            final double a0 = twist + 2.0 * Math.PI * i / SEGMENTS;
            final double a1 = twist + 2.0 * Math.PI * (i + 1) / SEGMENTS;
            final Vector3d d0 = ring.ringDirection(a0);
            final Vector3d d1 = ring.ringDirection(a1);
            final double lift0 = ring.ringLift(d0);
            final double lift1 = ring.ringLift(d1);
            final Vector3d[] corners = {
                    point(d0, inner, t, lift0 + low), point(d0, outer, t, lift0 + low),
                    point(d1, outer, t, lift1 + low), point(d1, inner, t, lift1 + low),
                    point(d0, inner, t, lift0 + high), point(d0, outer, t, lift0 + high),
                    point(d1, outer, t, lift1 + high), point(d1, inner, t, lift1 + high),
            };
            BoxDrawer.box(consumer, pose, corners, sprite, color, light);
        }
    }

    private static Vector3d point(final Vector3d direction, final double radius, final Vector3d towards, final double height) {
        return new Vector3d(0.5, 0.5, 0.5).fma(radius, direction).fma(height, towards);
    }

    @Override
    public AABB getRenderBoundingBox(final SwashplateBlockEntity blockEntity) {
        return new AABB(blockEntity.getBlockPos()).inflate(1.0);
    }
}
