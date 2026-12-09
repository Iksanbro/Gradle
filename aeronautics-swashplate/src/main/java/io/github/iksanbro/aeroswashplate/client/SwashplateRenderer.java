package io.github.iksanbro.aeroswashplate.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.content.kinetics.transmission.SplitShaftRenderer;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxRenderer;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkEnd;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkRegistry;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.RingFaceSlot;
import io.github.iksanbro.aeroswashplate.foundation.RingLinkBehaviour;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * The rings of the swashplate, drawn between the two casing caps of the block:
 * <ul>
 *     <li>lower ring: a ring that tilts but does not turn, with a servo rod per side; without an upper ring on it, also
 *     its turning half with the ball joints of the links;</li>
 *     <li>upper ring: a race that follows the tilt of the lower ring and moves up and down with the collective, its
 *     guide rods, and the turning ring with the ball joints.</li>
 * </ul>
 * Also the shaft and the items in the frequency slots.
 */
public class SwashplateRenderer<T extends RingBlockEntity> implements BlockEntityRenderer<T> {
    private static final int SEGMENTS = 24;
    private static final double PX = 1.0 / 16.0;
    /**
     * the casing caps end this far from the middle of the block
     */
    private static final double GAP = 4 * PX;
    private static final int WHITE = 0xFFFFFFFF;
    /**
     * the tie rods of a repeater ring run just outside the corners of the blocks, between the roots of the blades
     */
    private static final double TIE_ROD_RADIUS = 12.0 * PX;

    // two half shafts: a reversing repeater ring turns one of them the other way
    private final SplitShaftRenderer shaft;

    public SwashplateRenderer(final BlockEntityRendererProvider.Context context) {
        this.shaft = new SplitShaftRenderer(context);
    }

    @Override
    public void render(final T ring, final float partialTicks, final PoseStack poseStack,
                       final MultiBufferSource buffers, final int light, final int overlay) {
        this.shaft.render(ring, partialTicks, poseStack, buffers, light, overlay);
        if (ring.getLevel() == null) {
            return;
        }
        final VertexConsumer consumer = buffers.getBuffer(BoxDrawer.RENDER_TYPE);
        final PoseStack.Pose pose = poseStack.last();
        final TextureAtlasSprite brass = BoxDrawer.sprite(BoxDrawer.BRASS);
        final TextureAtlasSprite iron = BoxDrawer.sprite(BoxDrawer.IRON);

        final Direction towards = ring.towardsRotor();
        final Vector3d t = new Vector3d(towards.getStepX(), towards.getStepY(), towards.getStepZ());
        final double twist = turningAngle(ring);

        final boolean turning;
        final RingBlockEntity source = ring instanceof final RepeaterRingBlockEntity repeater ? repeater.findSource() : null;
        if (source != null) {
            // as in a coaxial head: the inner ring turns with the other rotor, tied by three rods parallel to the shaft
            // to the turning ring of the other rotor's swashplate, and stays parallel to it
            final double sourceTwist = turningAngle(source);
            this.ring(consumer, pose, ring, t, sourceTwist, 6.5 * PX, 8.5 * PX, -2.5 * PX, -1.25 * PX, brass, light);
            this.tieRods(consumer, pose, ring, source, t, sourceTwist, iron, brass, light);
            turning = true;
        } else if (ring instanceof final SwashplateBlockEntity lower) {
            // the ring that tilts, pushed by a servo rod on every side
            this.ring(consumer, pose, ring, t, 0.0, 7.5 * PX, 10 * PX, -2.75 * PX, -1.25 * PX, brass, light);
            this.rods(consumer, pose, ring, t, -2.75 * PX, iron, light);
            turning = lower.getUpperRing() == null || ring.countLinks() > 0;
        } else {
            // the race under the turning ring, held by guide rods
            this.ring(consumer, pose, ring, t, 0.0, 6.5 * PX, 8.5 * PX, -2.5 * PX, -1.25 * PX, brass, light);
            this.rods(consumer, pose, ring, t, -2.5 * PX, brass, light);
            turning = true;
        }
        if (turning) {
            this.ring(consumer, pose, ring, t, twist, 7.5 * PX, 9.5 * PX, -1.0 * PX, 0.5 * PX, iron, light);
            this.balls(consumer, pose, ring, t, twist, brass, light);
        }

        this.frequencies(ring, poseStack, buffers, light, overlay);
    }

    /**
     * @return how far the turning ring is turned: with an assembled rotor it turns with it, otherwise with its shaft
     */
    private static double turningAngle(final RingBlockEntity ring) {
        final var bearing = ring.findBearing();
        return bearing != null && bearing.isAssembled() ? ring.rotorTwist(true)
                : KineticBlockEntityRenderer.getAngleForBe(ring, ring.getBlockPos(), ring.getAxis());
    }

    /**
     * The tie rods from the turning ring of {@code source} (further down the shaft) to the inner ring of the repeater,
     * turning with the source's rotor: one in every corner between the blades of a rotor mount (a real coaxial head
     * has one between every two blades), each on a lug of the rings.
     */
    private void tieRods(final VertexConsumer consumer, final PoseStack.Pose pose, final RingBlockEntity repeater,
                         final RingBlockEntity source, final Vector3d t, final double sourceTwist,
                         final TextureAtlasSprite sprite, final TextureAtlasSprite lug, final int light) {
        final BlockPos offset = source.getBlockPos().subtract(repeater.getBlockPos());
        final Direction sourceTowards = source.towardsRotor();
        final Vector3d ts = new Vector3d(sourceTowards.getStepX(), sourceTowards.getStepY(), sourceTowards.getStepZ());
        for (int i = 0; i < 4; i++) {
            final Vector3d direction = repeater.ringDirection(sourceTwist + Math.PI / 4.0 + i * Math.PI / 2.0);
            final double topHeight = repeater.ringLift(direction) - 1.9 * PX;
            final double bottomHeight = source.ringLift(direction) - 0.25 * PX;
            final Vector3d top = point(direction, TIE_ROD_RADIUS, t, topHeight);
            final Vector3d bottom = point(direction, TIE_ROD_RADIUS, ts, bottomHeight).add(offset.getX(), offset.getY(), offset.getZ());
            BoxDrawer.rod(consumer, pose, bottom, top, 0.6 * PX, sprite, WHITE, light);
            // the lugs: out from the inner ring of the repeater and from the turning ring of the source
            BoxDrawer.rod(consumer, pose, point(direction, 8.0 * PX, t, topHeight), top, 0.5 * PX, lug, WHITE, light);
            BoxDrawer.rod(consumer, pose, point(direction, 9.0 * PX, ts, bottomHeight).add(offset.getX(), offset.getY(), offset.getZ()),
                    bottom, 0.5 * PX, lug, WHITE, light);
        }
    }

    private void rods(final VertexConsumer consumer, final PoseStack.Pose pose, final RingBlockEntity ring, final Vector3d t,
                      final double low, final TextureAtlasSprite sprite, final int light) {
        for (int i = 0; i < 4; i++) {
            final Vector3d direction = ring.ringDirection(i * Math.PI / 2.0);
            final double lift = ring.ringLift(direction);
            final Vector3d from = point(direction, 9 * PX, t, -GAP);
            final Vector3d to = point(direction, 9 * PX, t, lift + low);
            BoxDrawer.rod(consumer, pose, from, to, 0.75 * PX, sprite, WHITE, light);
        }
    }

    private void balls(final VertexConsumer consumer, final PoseStack.Pose pose, final RingBlockEntity ring, final Vector3d t,
                       final double twist, final TextureAtlasSprite sprite, final int light) {
        for (final LinkConnectorBlockEntity connector : LinkRegistry.connectors(ring.getLevel())) {
            for (final Link link : connector.getLinks()) {
                final LinkEnd end = link.other();
                if (end.kind() != LinkEnd.Kind.RING || !end.id().equals(ring.linkPointId()) || Float.isNaN(end.azimuth())) {
                    continue;
                }
                final Vector3d direction = ring.ringDirection(end.azimuth() + twist);
                final Vector3d ball = point(direction, RingBlockEntity.RING_RADIUS, t, ring.ringLift(direction));
                BoxDrawer.cube(consumer, pose, ball, 1.25 * PX, sprite, WHITE, light);
            }
        }
    }

    private void frequencies(final T ring, final PoseStack poseStack, final MultiBufferSource buffers, final int light, final int overlay) {
        final List<Direction> sides = new ArrayList<>(ring.sides());
        for (final RingLinkBehaviour link : ring.frequencyInputs()) {
            for (final boolean first : new boolean[]{true, false}) {
                final ItemStack stack = link.frequency(first);
                if (stack.isEmpty()) {
                    continue;
                }
                final RingFaceSlot slot = link.slot(first);
                for (final Direction side : sides) {
                    if (slot.fixedSide() != null && slot.fixedSide() != side) {
                        continue;
                    }
                    slot.fromSide(side);
                    poseStack.pushPose();
                    slot.transform(ring.getLevel(), ring.getBlockPos(), ring.getBlockState(), poseStack);
                    ValueBoxRenderer.renderItemIntoValueBox(stack, poseStack, buffers, light, overlay);
                    poseStack.popPose();
                }
            }
        }
    }

    private void ring(final VertexConsumer consumer, final PoseStack.Pose pose, final RingBlockEntity ring, final Vector3d t,
                      final double twist, final double inner, final double outer, final double low, final double high,
                      final TextureAtlasSprite sprite, final int light) {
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
            BoxDrawer.box(consumer, pose, corners, sprite, WHITE, light);
        }
    }

    private static Vector3d point(final Vector3d direction, final double radius, final Vector3d towards, final double height) {
        return new Vector3d(0.5, 0.5, 0.5).fma(radius, direction).fma(height, towards);
    }

    @Override
    public AABB getRenderBoundingBox(final T blockEntity) {
        final AABB box = new AABB(blockEntity.getBlockPos()).inflate(1.0);
        // the tie rods of a repeater reach down to its source
        if (blockEntity instanceof final RepeaterRingBlockEntity repeater && repeater.findSource() instanceof final RingBlockEntity source) {
            return box.minmax(new AABB(source.getBlockPos()));
        }
        return box;
    }
}
