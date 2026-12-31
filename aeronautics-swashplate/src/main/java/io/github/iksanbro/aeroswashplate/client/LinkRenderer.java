package io.github.iksanbro.aeroswashplate.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkEnd;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkItem;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkPoint;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkRegistry;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3d;

/**
 * Draws the pitch links (they are data of the connectors, not blocks) and the link being made.
 */
public final class LinkRenderer {
    private static final double ROD = 0.75 / 16.0;
    private static final double BALL = 1.5 / 16.0;

    private LinkRenderer() {
    }

    public static void onRenderLevel(final RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        final Minecraft minecraft = Minecraft.getInstance();
        final ClientLevel level = minecraft.level;
        if (level == null) {
            return;
        }
        final Vec3 camera = event.getCamera().getPosition();
        final PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        final PoseStack.Pose pose = poseStack.last();
        final MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        final VertexConsumer consumer = buffers.getBuffer(BoxDrawer.RENDER_TYPE);
        final TextureAtlasSprite iron = BoxDrawer.sprite(BoxDrawer.IRON);
        final TextureAtlasSprite brass = BoxDrawer.sprite(BoxDrawer.BRASS);

        for (final LinkConnectorBlockEntity connector : LinkRegistry.connectors(level)) {
            // The blocks of a world just entered are drawn a moment after they are known: no links in the empty air till then
            if (connector.getLinks().isEmpty() || connector.getLevel() != level
                    || !minecraft.levelRenderer.isSectionCompiled(connector.getBlockPos())) {
                continue;
            }
            final Vector3d a = LinkManager.connectorWorld(connector, true);
            if (a == null || !event.getFrustum().isVisible(AABB.ofSize(new Vec3(a.x, a.y, a.z), 0.0, 0.0, 0.0)
                    .inflate(LinkManager.reachAt(level, connector.getBlockPos()) + 2.0))) {
                continue;
            }
            for (final Link link : connector.getLinks()) {
                // connector-connector links are kept by both ends: draw the owner's record
                if (!link.owner() && link.other().kind() == LinkEnd.Kind.CONNECTOR
                        && connector.resolve(link) instanceof LinkConnectorBlockEntity) {
                    continue;
                }
                final Vector3d b = LinkManager.otherEndWorld(connector, link, true);
                if (b == null) {
                    continue;
                }
                final int light = LevelRenderer.getLightColor(level, BlockPos.containing((a.x + b.x) / 2, (a.y + b.y) / 2, (a.z + b.z) / 2));
                BoxDrawer.rod(consumer, pose, a, b, ROD, iron, 0xFFFFFFFF, light);
                if (link.other().kind() == LinkEnd.Kind.CONNECTOR) {
                    BoxDrawer.cube(consumer, pose, b, BALL * 0.6, brass, 0xFFFFFFFF, light);
                }
            }
        }

        drawPreview(minecraft, level, consumer, pose, iron);

        poseStack.popPose();
        buffers.endBatch(BoxDrawer.RENDER_TYPE);
    }

    /**
     * While a link is being made: a rod from the first point to where the player looks, red when too long.
     */
    private static void drawPreview(final Minecraft minecraft, final ClientLevel level, final VertexConsumer consumer,
                                    final PoseStack.Pose pose, final TextureAtlasSprite sprite) {
        final Player player = minecraft.player;
        if (player == null) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof LinkItem)) {
            stack = player.getOffhandItem();
        }
        if (!(stack.getItem() instanceof LinkItem)) {
            return;
        }
        final BlockPos startPos = LinkItem.getStartPos(stack);
        if (startPos == null || !level.isLoaded(startPos)) {
            return;
        }
        final BlockEntity start = level.getBlockEntity(startPos);
        if (!(start instanceof LinkPoint)) {
            return;
        }
        final HitResult hit = minecraft.hitResult;
        final Vec3 target = hit != null && hit.getType() != HitResult.Type.MISS ? hit.getLocation()
                : player.getEyePosition().add(player.getViewVector(1.0f).scale(LinkManager.MAX_LENGTH));
        final Vector3d end = new Vector3d(target.x, target.y, target.z);
        final Vector3d from;
        if (start instanceof final RingBlockEntity ring) {
            from = ring.ringPointWorld(ring.azimuthTowards(end), true);
        } else {
            from = LinkManager.pointWorld(start, 0.0, true);
        }
        if (from == null) {
            return;
        }
        final int color = from.distance(end) <= LinkManager.MAX_LENGTH ? 0xFF80FF80 : 0xFFFF6060;
        BoxDrawer.rod(consumer, pose, from, end, ROD * 0.8, sprite, color, LevelRenderer.getLightColor(level, BlockPos.containing(target)));
    }
}
