package io.github.iksanbro.aeroswashplate.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.content.kinetics.transmission.SplitShaftRenderer;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkEnd;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkRegistry;
import io.github.iksanbro.aeroswashplate.content.swashplate.AbstractRingBlock;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;

/**
 * The rings of the swashplate:
 * <ul>
 *     <li>tilt ring: the still ring at the end facing the rotor, with a servo rod per side from the casing; alone it
 *     also carries a turning ring;</li>
 *     <li>thrust ring: the turning ring at the other end, turned by scissor links from the casing; on a tilt ring the
 *     two meet at the joint of the blocks with a bearing between them, alone it rides on a race of its own;</li>
 *     <li>repeater ring: two rings on each other, the lower one tied by rods to the swashplate of the other rotor.</li>
 * </ul>
 * All rings of one swashplate have the same height and tilt. Also the shaft, the ball joints of the links and the
 * items in the frequency slots.
 */
public class SwashplateRenderer<T extends RingBlockEntity> implements BlockEntityRenderer<T> {
    private static final int SEGMENTS = 24;
    private static final double PX = 1.0 / 16.0;
    private static final int WHITE = 0xFFFFFFFF;
    /**
     * where the casing of a tilt ring ends, from the middle of the block towards the rotor: the rings above it can
     * travel from there across the joint well into the thrust ring
     */
    private static final double TILT_CASING = -2.0 * PX;
    /**
     * where the casing of a thrust ring begins
     */
    private static final double THRUST_CASING = 2.0 * PX;
    /**
     * the tie rods of a repeater ring run just outside the corners of the blocks, between the roots of the blades
     */
    private static final double TIE_ROD_RADIUS = 12.0 * PX;

    /**
     * just in front of the signs of the block model [px]
     */
    private static final double SIGN_DEPTH = 0.38;

    // two half shafts: a reversing repeater ring turns one of them the other way
    private final SplitShaftRenderer shaft;
    // of the frame being drawn
    private float partialTicks = 1.0f;

    public SwashplateRenderer(final BlockEntityRendererProvider.Context context) {
        this.shaft = new SplitShaftRenderer(context);
    }

    @Override
    public void render(final T ring, final float partialTicks, final PoseStack poseStack,
                       final MultiBufferSource buffers, final int light, final int overlay) {
        this.shaft.render(ring, partialTicks, poseStack, buffers, light, overlay);
        this.partialTicks = partialTicks;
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

        // Heights are from the middle of the block towards the rotor [px]. A tilt ring has its casing at the far end
        // and its ring at the end facing the rotor; a thrust ring the other way round: on top of each other the two
        // rings meet at the joint of the blocks (J), the turning ring riding on the still one, like one swashplate.
        if (ring instanceof final RepeaterRingBlockEntity repeater) {
            // two rings, one on the other: the lower one turns with the other rotor, tied to its swashplate by rods
            // parallel to the shaft; the upper one turns with this ring's rotor and carries its links
            final RingBlockEntity source = repeater.findSource();
            final double sourceTwist = source != null ? turningAngle(source) : 0.0;
            this.ring(consumer, pose, ring, t, sourceTwist, 7.5 * PX, 9.5 * PX, -3.0 * PX, -0.5 * PX, brass, light);
            this.bearing(consumer, pose, ring, t, twist, 0.0, iron, light);
            this.ring(consumer, pose, ring, t, twist, 7.5 * PX, 9.5 * PX, 0.5 * PX, 3.0 * PX, iron, light);
            if (source != null) {
                this.tieRods(consumer, pose, ring, source, t, sourceTwist, iron, brass, light);
            }
        } else if (ring instanceof final SwashplateBlockEntity tilt) {
            // the still ring at the top, pushed by a servo rod on every side from the casing
            if (tilt.getUpperRing() != null) {
                this.ring(consumer, pose, ring, t, 0.0, 7.5 * PX, 10 * PX, 5.0 * PX, 7.5 * PX, brass, light);
                this.rods(consumer, pose, ring, t, TILT_CASING, 5.0 * PX, 0.0, iron, light);
            } else {
                // alone it carries its own turning ring
                this.ring(consumer, pose, ring, t, 0.0, 7.5 * PX, 10 * PX, 2.0 * PX, 4.5 * PX, brass, light);
                this.rods(consumer, pose, ring, t, TILT_CASING, 2.0 * PX, 0.0, iron, light);
                this.bearing(consumer, pose, ring, t, twist, 4.75 * PX, iron, light);
                this.ring(consumer, pose, ring, t, twist, 7.5 * PX, 9.5 * PX, 5.0 * PX, 7.5 * PX, iron, light);
            }
        } else if (ring instanceof final UpperRingBlockEntity thrust) {
            // the turning ring at the bottom, driven from the casing by two scissor links
            this.ring(consumer, pose, ring, t, twist, 7.5 * PX, 9.5 * PX, -7.5 * PX, -5.0 * PX, iron, light);
            this.scissors(consumer, pose, ring, t, twist, brass, light);
            if (thrust.getLowerRing() != null) {
                // the bearing on the ring of the tilt ring under it
                this.bearing(consumer, pose, ring, t, twist, -8.0 * PX, brass, light);
            } else {
                // alone it rides on a race of its own, held by guide rods from the casing
                this.bearing(consumer, pose, ring, t, twist, -4.75 * PX, brass, light);
                this.ring(consumer, pose, ring, t, 0.0, 6.5 * PX, 8.5 * PX, -4.5 * PX, -2.0 * PX, brass, light);
                this.rods(consumer, pose, ring, t, THRUST_CASING, -2.0 * PX, Math.PI / 4.0, brass, light);
            }
        }
        this.balls(consumer, pose, ring, t, twist, brass, light);
        if (ring instanceof final InputRingBlockEntity inputs) {
            signs(consumer, pose, inputs, light);
        }

        FrequencyItems.render(ring, poseStack, buffers, light, overlay);
    }

    /**
     * The "+" and the "−" on the faces that take a signal light up with it (their plates and the dark signs are part of the
     * block model, see {@code tools/ring_models.py}).
     */
    private static void signs(final VertexConsumer consumer, final PoseStack.Pose pose, final InputRingBlockEntity ring, final int light) {
        final TextureAtlasSprite lit = BoxDrawer.sprite(FacePainter.LIT);
        final Direction top = AbstractRingBlock.rotorSide(ring.getBlockState());
        for (final boolean plus : new boolean[]{true, false}) {
            final double level = ring.levelOf(plus ? InputRingBlockEntity.PLUS : InputRingBlockEntity.MINUS);
            if (level <= 0.0) {
                continue;
            }
            final FacePainter face = new FacePainter(consumer, pose, ring.inputSide(plus), top, light);
            final int tint = FacePainter.tint(level);
            if (ring instanceof RepeaterRingBlockEntity) {
                sign(face, lit, plus, plus ? 14.5 : 1.5, 3.5, tint);
                sign(face, lit, plus, plus ? 14.5 : 1.5, 12.5, tint);
            } else {
                sign(face, lit, plus, 13.0, 8.0, tint);
            }
        }
    }

    private static void sign(final FacePainter face, final TextureAtlasSprite lit, final boolean plus, final double along, final double across,
                             final int tint) {
        face.paint(lit, along - 0.5, along + 0.5, across - 1.5, across + 1.5, SIGN_DEPTH, 6, 5, tint);
        if (plus) {
            face.paint(lit, along + 0.5, along + 1.5, across - 0.5, across + 0.5, SIGN_DEPTH, 7, 4, tint);
            face.paint(lit, along - 1.5, along - 0.5, across - 0.5, across + 0.5, SIGN_DEPTH, 7, 6, tint);
        }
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
            final double topHeight = repeater.ringLift(direction, this.partialTicks) - 1.75 * PX;
            final double bottomHeight = source.ringLift(direction, this.partialTicks) + source.restOffset();
            final Vector3d top = point(direction, TIE_ROD_RADIUS, t, topHeight);
            final Vector3d bottom = point(direction, TIE_ROD_RADIUS, ts, bottomHeight).add(offset.getX(), offset.getY(), offset.getZ());
            BoxDrawer.rod(consumer, pose, bottom, top, 0.6 * PX, sprite, WHITE, light);
            // the lugs: out from the inner ring of the repeater and from the turning ring of the source
            BoxDrawer.rod(consumer, pose, point(direction, 9.0 * PX, t, topHeight), top, 0.5 * PX, lug, WHITE, light);
            BoxDrawer.rod(consumer, pose, point(direction, 9.0 * PX, ts, bottomHeight).add(offset.getX(), offset.getY(), offset.getZ()),
                    bottom, 0.5 * PX, lug, WHITE, light);
        }
    }

    /**
     * Four rods on the sides, from {@code from} on the casing to the ring at {@code to} (above its lift) [blocks]
     */
    private void rods(final VertexConsumer consumer, final PoseStack.Pose pose, final RingBlockEntity ring, final Vector3d t,
                      final double from, final double to, final double angle, final TextureAtlasSprite sprite, final int light) {
        for (int i = 0; i < 4; i++) {
            final Vector3d direction = ring.ringDirection(angle + i * Math.PI / 2.0);
            final double lift = ring.ringLift(direction, this.partialTicks);
            BoxDrawer.rod(consumer, pose, point(direction, 9 * PX, t, from), point(direction, 9 * PX, t, lift + to), 0.75 * PX, sprite, WHITE, light);
        }
    }

    /**
     * The balls of the bearing between two rings, at {@code height} above the lift [blocks]
     */
    private void bearing(final VertexConsumer consumer, final PoseStack.Pose pose, final RingBlockEntity ring, final Vector3d t,
                         final double twist, final double height, final TextureAtlasSprite sprite, final int light) {
        for (int i = 0; i < 16; i++) {
            final Vector3d direction = ring.ringDirection(twist / 2.0 + i * Math.PI / 8.0);
            BoxDrawer.cube(consumer, pose, point(direction, 8.5 * PX, t, ring.ringLift(direction, this.partialTicks) + height), 0.55 * PX, sprite, WHITE, light);
        }
    }

    /**
     * Two scissor links that turn the ring with the rotor: from the casing near the shaft, out to a knee and down to
     * the ring.
     */
    private void scissors(final VertexConsumer consumer, final PoseStack.Pose pose, final RingBlockEntity ring, final Vector3d t,
                          final double twist, final TextureAtlasSprite sprite, final int light) {
        for (int i = 0; i < 2; i++) {
            final Vector3d direction = ring.ringDirection(twist + Math.PI / 4.0 + i * Math.PI);
            final double lift = ring.ringLift(direction, this.partialTicks);
            final Vector3d top = point(direction, 4.0 * PX, t, THRUST_CASING);
            final Vector3d knee = point(direction, 10.0 * PX, t, (THRUST_CASING + lift - 5.0 * PX) / 2.0);
            final Vector3d bottom = point(direction, 8.5 * PX, t, lift - 5.0 * PX);
            BoxDrawer.rod(consumer, pose, top, knee, 0.5 * PX, sprite, WHITE, light);
            BoxDrawer.rod(consumer, pose, knee, bottom, 0.5 * PX, sprite, WHITE, light);
            BoxDrawer.cube(consumer, pose, knee, 0.7 * PX, sprite, WHITE, light);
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
                final Vector3d direction = ring.ringDirection(ring.angleOf(end.azimuth(), twist));
                final Vector3d ball = point(direction, RingBlockEntity.RING_RADIUS, t, ring.ringLift(direction, this.partialTicks) + ring.restOffset());
                BoxDrawer.cube(consumer, pose, ball, 1.25 * PX, sprite, WHITE, light);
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
            final double lift0 = ring.ringLift(d0, this.partialTicks);
            final double lift1 = ring.ringLift(d1, this.partialTicks);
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
