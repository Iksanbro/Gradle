package io.github.iksanbro.aeroswashplate.gametest;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.client.LinkRenderer;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkRegistry;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Development only, a part of {@link VisualCheck}: how long the rings and the links of a helicopter take to draw. The numbers depend on the
 * computer: they are printed, to compare two versions of the mod with each other.
 */
@EventBusSubscriber(modid = AeroSwashplate.MOD_ID, value = Dist.CLIENT)
public final class RenderCost {
    static final int END = 200;
    /**
     * Everything is done over and over for this long to get it going, and as long again to measure it [ns]
     */
    private static final long TIME = 1_500_000_000L;

    private static @Nullable Helicopter heli;
    private static volatile @Nullable String wanted;

    private RenderCost() {
    }

    static void tick(final ServerLevel level, final ServerPlayer player, final int t) {
        if (t == 0) {
            final BlockPos ground = new BlockPos(60, 100, 600);
            for (final BlockPos pos : BlockPos.betweenClosed(ground.offset(-12, -1, -12), ground.offset(12, -1, 12))) {
                level.setBlock(pos, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
            }
            heli = new Helicopter(level, ground, 4, true).build();
        } else if (t == 26) {
            heli.assemble();
        } else if (t == 32) {
            heli.find().motor(32);
        }
        if (t <= 32) {
            VisualCheck.watch(level, player, new Vector3d(60.5, 104.5, 601.5), 9.0, 1.0, 3.0);
        } else if (t < 130) {
            VisualCheck.watch(level, player, heli.position().add(0.0, 1.0, 0.0), 9.0, 1.0, 3.0);
        } else {
            // from the same place the other way
            VisualCheck.watch(level, player, heli.position().add(18.0, 3.0, 6.0), -9.0, -1.0, -3.0);
        }
        if (t == 110) {
            wanted = "in view";
        } else if (t == 170) {
            wanted = "behind the camera";
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(final RenderLevelStageEvent event) {
        final String view = wanted;
        final Minecraft minecraft = Minecraft.getInstance();
        if (view == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || minecraft.level == null) {
            return;
        }
        wanted = null;
        if (view.equals("in view")) {
            for (final RingBlockEntity ring : LinkRegistry.rings(minecraft.level)) {
                AeroSwashplate.LOGGER.info("[visual] drawing, a {} with {} links: {}", ring.getBlockState().getBlock().getName().getString(), ring.countLinks(), ring(minecraft, ring));
            }
        }
        int links = 0;
        for (final LinkConnectorBlockEntity connector : LinkRegistry.connectors(minecraft.level)) {
            links += connector.getLinks().size();
        }
        AeroSwashplate.LOGGER.info("[visual] drawing, {} links {}: {}", links, view, time(() -> LinkRenderer.onRenderLevel(event)));
    }

    private static String ring(final Minecraft minecraft, final RingBlockEntity ring) {
        final BlockEntityRenderer<RingBlockEntity> renderer = minecraft.getBlockEntityRenderDispatcher().getRenderer(ring);
        final Map<RenderType, ByteBufferBuilder> memory = new HashMap<>();
        final Map<RenderType, BufferBuilder> builders = new HashMap<>();
        final MultiBufferSource buffers = type -> builders.computeIfAbsent(type,
                key -> new BufferBuilder(memory.computeIfAbsent(key, any -> new ByteBufferBuilder(1 << 20)), key.mode(), key.format()));
        final int[] vertices = new int[1];
        final String time = time(() -> {
            renderer.render(ring, 0.5f, new PoseStack(), buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            vertices[0] = 0;
            for (final BufferBuilder builder : builders.values()) {
                try (MeshData mesh = builder.build()) {
                    vertices[0] += mesh != null ? mesh.drawState().vertexCount() : 0;
                }
            }
            builders.clear();
        });
        memory.values().forEach(ByteBufferBuilder::close);
        return time + ", " + vertices[0] + " vertices";
    }

    private static String time(final Runnable what) {
        long rounds = 0;
        long began = System.nanoTime();
        while (System.nanoTime() - began < TIME) {
            what.run();
        }
        began = System.nanoTime();
        while (System.nanoTime() - began < TIME) {
            what.run();
            rounds++;
        }
        return String.format(Locale.ROOT, "%.1f µs", (System.nanoTime() - began) / 1.0e3 / rounds);
    }
}
