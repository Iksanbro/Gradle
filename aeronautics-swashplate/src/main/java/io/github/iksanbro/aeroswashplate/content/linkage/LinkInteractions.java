package io.github.iksanbro.aeroswashplate.content.linkage;

import com.simibubi.create.AllItems;
import com.simibubi.create.api.contraption.BlockMovementChecks;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * Removing pitch links with the wrench (sneak + use while looking at the link), and keeping connectors on the block
 * they sit on when Create moves blocks.
 */
public final class LinkInteractions {
    /**
     * How close the look ray has to pass to a link [blocks]
     */
    private static final double PICK_RADIUS = 0.2;
    /**
     * Near its ends the link is not picked: there the connector block itself is meant (the wrench takes it off)
     */
    private static final double END_MARGIN = 0.3;

    private LinkInteractions() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(LinkInteractions::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(LinkInteractions::onRightClickItem);
        NeoForge.EVENT_BUS.addListener(LinkInteractions::onLevelUnload);
        BlockMovementChecks.registerAttachedCheck((state, level, pos, direction) -> {
            // a connector hangs on its block and on nothing else
            if (state.getBlock() instanceof LinkConnectorBlock) {
                return direction == state.getValue(LinkConnectorBlock.FACING).getOpposite()
                        ? BlockMovementChecks.CheckResult.SUCCESS : BlockMovementChecks.CheckResult.FAIL;
            }
            // and nothing hangs on a connector it is only next to (sails attach to everything around them)
            return ConnectorAttachment.mayJoin(level, pos, pos.relative(direction))
                    ? BlockMovementChecks.CheckResult.PASS : BlockMovementChecks.CheckResult.FAIL;
        });
        // like a torch: it needs its block, so the schematicannon places it after that block
        BlockMovementChecks.registerBrittleCheck(state -> state.getBlock() instanceof LinkConnectorBlock
                ? BlockMovementChecks.CheckResult.SUCCESS : BlockMovementChecks.CheckResult.PASS);
    }

    private static void onLevelUnload(final LevelEvent.Unload event) {
        if (event.getLevel() instanceof final Level level) {
            LinkRegistry.clear(level);
        }
    }

    private static void onRightClickBlock(final PlayerInteractEvent.RightClickBlock event) {
        final Player player = event.getEntity();
        if (!isWrenching(player)) {
            return;
        }
        final double blockDistance = player.getEyePosition().distanceTo(event.getHitVec().getLocation());
        if (removeLookedAt(player.level(), player, blockDistance)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    private static void onRightClickItem(final PlayerInteractEvent.RightClickItem event) {
        final Player player = event.getEntity();
        if (!isWrenching(player)) {
            return;
        }
        if (removeLookedAt(player.level(), player, player.blockInteractionRange())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    private static boolean isWrenching(final Player player) {
        return player.isShiftKeyDown() && player.mayBuild() && !player.isSpectator() && AllItems.WRENCH.isIn(player.getMainHandItem());
    }

    /**
     * @return whether a link was looked at (and, on the server, removed)
     */
    private static boolean removeLookedAt(final Level level, final Player player, final double maxDistance) {
        final Vec3 eye = player.getEyePosition();
        final Vec3 look = player.getViewVector(1.0f);
        final Hit hit = pick(level, new Vector3d(eye.x, eye.y, eye.z), new Vector3d(look.x, look.y, look.z), maxDistance);
        if (hit == null) {
            return false;
        }
        if (!level.isClientSide) {
            LinkManager.disconnect(hit.connector, hit.link, !player.getAbilities().instabuild);
            final BlockPos pos = hit.connector.getBlockPos();
            level.playSound(null, pos, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1.0f, 1.0f);
            player.displayClientMessage(Component.translatable(AeroSwashplate.MOD_ID + ".link.removed"), true);
        }
        return true;
    }

    public record Hit(LinkConnectorBlockEntity connector, Link link, double distance) {
    }

    /**
     * Finds the link the ray from {@code eye} along {@code look} hits first, within {@code maxDistance}.
     */
    public static @Nullable Hit pick(final Level level, final Vector3d eye, final Vector3d look, final double maxDistance) {
        Hit best = null;
        final boolean render = level.isClientSide;
        for (final LinkConnectorBlockEntity connector : LinkRegistry.connectors(level)) {
            if (connector.getLevel() != level) {
                continue;
            }
            for (final Link link : connector.getLinks()) {
                // connector-connector links are kept by both ends: pick the owner's record
                if (!link.owner() && link.other().kind() == LinkEnd.Kind.CONNECTOR
                        && connector.resolve(link) instanceof LinkConnectorBlockEntity) {
                    continue;
                }
                final Vector3d a = LinkManager.connectorWorld(connector, render);
                final Vector3d b = LinkManager.otherEndWorld(connector, link, render);
                if (a == null || b == null) {
                    continue;
                }
                final double[] params = closest(eye, look, a, b);
                if (params == null) {
                    continue;
                }
                final double along = params[0];
                final double onLink = params[1];
                final double length = a.distance(b);
                final double fromEnd = Math.min(onLink, 1.0 - onLink) * length;
                if (along < 0.0 || along > maxDistance || params[2] > PICK_RADIUS || fromEnd < END_MARGIN) {
                    continue;
                }
                if (best == null || along < best.distance) {
                    best = new Hit(connector, link, along);
                }
            }
        }
        return best;
    }

    /**
     * Closest points of a ray (origin, unit direction) and a segment a-b.
     *
     * @return {distance along the ray, fraction along the segment, distance between the points}
     */
    static double @Nullable [] closest(final Vector3d origin, final Vector3d direction, final Vector3d a, final Vector3d b) {
        final Vector3d segment = new Vector3d(b).sub(a);
        final Vector3d w = new Vector3d(origin).sub(a);
        final double aa = direction.dot(direction);
        final double bb = direction.dot(segment);
        final double cc = segment.dot(segment);
        final double dd = direction.dot(w);
        final double ee = segment.dot(w);
        final double denominator = aa * cc - bb * bb;
        if (cc < 1.0e-9) {
            return null;
        }
        double s;
        double t;
        if (denominator < 1.0e-9) {
            s = 0.0;
            t = ee / cc;
        } else {
            s = (bb * ee - cc * dd) / denominator;
            t = (aa * ee - bb * dd) / denominator;
        }
        t = Math.max(0.0, Math.min(1.0, t));
        // the ray point closest to the clamped segment point
        final Vector3d onSegment = new Vector3d(segment).mul(t).add(a);
        s = new Vector3d(onSegment).sub(origin).dot(direction) / aa;
        final Vector3d onRay = new Vector3d(direction).mul(s).add(origin);
        return new double[]{s, t, onRay.distance(onSegment)};
    }
}
