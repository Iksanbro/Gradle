package dev.wiremod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import dev.wiremod.WireConfig;
import dev.wiremod.WireMod;
import dev.wiremod.compat.SableCompat;
import dev.wiremod.compat.SimulatedCompat;
import dev.wiremod.content.ConsoleBlockEntity;
import dev.wiremod.content.WireItem;
import dev.wiremod.content.WireLink;
import dev.wiremod.content.WireNodeEntity;
import dev.wiremod.content.WireSelection;
import dev.wiremod.network.WireIndex;
import dev.wiremod.network.WireNetwork;
import dev.wiremod.network.WireRouter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(
   modid = "wiremod",
   value = {Dist.CLIENT}
)
public final class WireRenderer {
   public static final ResourceLocation TEXTURE = WireMod.id("textures/entity/wire.png");
   /** Штекер разъёма: квадрат 2/16 блока, выступает на 0,75/16 (в 1.2 уменьшен с 5/16 и 1,5/16). */
   private static final double PLUG_HALF = 0.0625;
   private static final double PIN_HALF = 0.03125;
   private static final double PLUG_DEPTH = WireRouter.PLUG_DEPTH;
   private static final double HOOK_HALF = 0.0625;
   private static final int COLOR_SOURCE = 13137466;
   private static final int COLOR_TARGET = 3903440;
   private static final int COLOR_BOTH = 10181046;
   private static final int COLOR_PREVIEW = 15911244;
   private static final Vec3 UP = new Vec3(0.0, 1.0, 0.0);
   private static final double HELIX_RADIUS = 0.15;
   private static final double HELIX_PITCH = 0.6;
   @Nullable
   private static WireRenderer.PreviewKey previewKey;
   private static List<Vec3> previewPoints = List.of();

   private WireRenderer() {
   }

   @SubscribeEvent
   public static void onRenderLevel(RenderLevelStageEvent event) {
      if (event.getStage() == Stage.AFTER_ENTITIES) {
         Minecraft mc = Minecraft.getInstance();
         ClientLevel level = mc.level;
         LocalPlayer player = mc.player;
         if (level != null && player != null) {
            WireIndex index = WireIndex.peek(level);
            WireSelection selection = heldSelection(player, level);
            if (index != null && !index.isEmpty() || selection != null) {
               float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
               Vec3 cam = event.getCamera().getPosition();
               Frustum frustum = event.getFrustum();
               BufferSource buffers = mc.renderBuffers().bufferSource();
               RenderType type = RenderType.entityCutoutNoCull(TEXTURE);
               VertexConsumer vc = buffers.getBuffer(type);
               Pose pose = new PoseStack().last();
               if (index != null) {
                  Map<WireNodeEntity, WireRenderer.Frame> frames = new IdentityHashMap<>();

                  for (WireNodeEntity node : index.all()) {
                     if (!node.isRemoved()) {
                        WireRenderer.Frame frame = frames.computeIfAbsent(node, n -> frameOf(level, n.getHost(), n.getFace(), partialTick));
                        if (frustum.isVisible(new AABB(frame.center(), frame.tip()).inflate(0.25))
                           && !SimulatedCompat.connectorOnFace(level, node.getHost(), node.getFace())) {
                           drawPlug(vc, pose, cam, frame, plugColor(node));
                        }

                        boolean powered = node.getInputPower() > 0;
                        ConsoleBlockEntity typewriter = null;
                        boolean typewriterLooked = false;

                        for (WireLink link : node.links()) {
                           WireNodeEntity target = WireNetwork.resolve(level, node, link);
                           if (target != null) {
                              boolean linkPowered = powered;
                              if (link.channel >= 0) {
                                 if (!typewriterLooked) {
                                    typewriter = ConsoleBlockEntity.at(level, node.getHost());
                                    typewriterLooked = true;
                                 }

                                 linkPowered = typewriter != null && typewriter.isActive(link.channel);
                              }

                              WireRenderer.Frame targetFrame = frames.computeIfAbsent(target, n -> frameOf(level, n.getHost(), n.getFace(), partialTick));
                              drawLink(vc, pose, cam, frustum, level, node, link, target, frame, targetFrame, shade(link.color, linkPowered), partialTick);
                           }
                        }
                     }
                  }
               }

               if (selection != null) {
                  drawPreview(mc, level, player, selection, heldLaid(player), vc, pose, cam, partialTick);
               }

               buffers.endBatch(type);
            }
         }
      }
   }

   @Nullable
   private static WireSelection heldSelection(LocalPlayer player, Level level) {
      for (InteractionHand hand : InteractionHand.values()) {
         ItemStack stack = player.getItemInHand(hand);
         if (stack.getItem() instanceof WireItem) {
            WireSelection sel = WireSelection.get(stack);
            if (sel != null && sel.dimension().equals(level.dimension())) {
               return sel;
            }
         }
      }

      return null;
   }

   private static boolean heldLaid(LocalPlayer player) {
      for (InteractionHand hand : InteractionHand.values()) {
         ItemStack stack = player.getItemInHand(hand);
         if (stack.getItem() instanceof WireItem && WireSelection.has(stack)) {
            return WireSelection.isLaid(stack);
         }
      }

      return false;
   }

   private static void drawLink(
      VertexConsumer vc,
      Pose pose,
      Vec3 cam,
      Frustum frustum,
      Level level,
      WireNodeEntity node,
      WireLink link,
      WireNodeEntity target,
      WireRenderer.Frame frame,
      WireRenderer.Frame targetFrame,
      int rgb,
      float partialTick
   ) {
      Vec3 a = frame.tip();
      Vec3 b = targetFrame.tip();
      int n = link.pointCount();
      BlockPos host = node.getHost();
      if (link.rope) {
         BlockPos ha = SimulatedCompat.holderAt(level, host, node.getFace());
         BlockPos hb = SimulatedCompat.holderAt(level, target.getHost(), target.getFace());
         List<Vec3> rope = ha != null && hb != null ? SimulatedCompat.ropePoints(level, ha, hb, partialTick) : null;
         if (rope != null) {
            AABB box = new AABB(rope.get(0), rope.get(0));

            for (Vec3 p : rope) {
               box = box.minmax(new AABB(p, p));
            }

            if (frustum.isVisible(box.inflate(0.5))) {
               double phase = SimulatedCompat.ownsRope(level, ha) ? 0.0 : Math.PI;
               drawHelix(vc, pose, cam, level, rope, rgb, phase);
            }

            return;
         }

         n = 0;
      }

      if (n != 0 && SableCompat.sameSpace(level, host, target.getHost())) {
         SableCompat.Transform t = SableCompat.render(level, host, partialTick);
         Vec3[] pts = new Vec3[n + 2];
         int[] lights = new int[n + 2];
         pts[0] = a;
         lights[0] = frame.light();
         AABB box = new AABB(a, b);

         for (int i = 0; i < n; i++) {
            Vec3 local = link.point(host, i);
            pts[i + 1] = t.apply(local);
            lights[i + 1] = LevelRenderer.getLightColor(level, BlockPos.containing(local));
            box = box.minmax(new AABB(pts[i + 1], pts[i + 1]));
         }

         pts[n + 1] = b;
         lights[n + 1] = targetFrame.light();
         if (frustum.isVisible(box.expandTowards(0.0, link.laid ? 0.0 : -2.0, 0.0).inflate(0.2))) {
            drawPolyline(vc, pose, cam, pts, lights, link.laid, rgb);
         }
      } else {
         double sag = sagFor(a, b);
         AABB box = new AABB(a, b).expandTowards(0.0, -sag, 0.0).inflate(0.1);
         if (frustum.isVisible(box)) {
            drawWire(vc, pose, cam, a, b, sag, rgb, frame.light(), targetFrame.light());
         }
      }
   }

   private static void drawPolyline(VertexConsumer vc, Pose pose, Vec3 cam, Vec3[] pts, int[] lights, boolean laid, int rgb) {
      for (int i = 0; i + 1 < pts.length; i++) {
         if (laid) {
            drawStraight(vc, pose, cam, pts[i], pts[i + 1], rgb, lights[i], lights[i + 1]);
         } else {
            drawWire(vc, pose, cam, pts[i], pts[i + 1], sagFor(pts[i], pts[i + 1]), rgb, lights[i], lights[i + 1]);
         }
      }

      if (!laid) {
         for (int ix = 1; ix + 1 < pts.length; ix++) {
            cube(vc, pose, cam, pts[ix], 0.0625, darken(rgb), lights[ix]);
         }
      }
   }

   private static WireRenderer.Frame frameOf(Level level, BlockPos host, Direction face, float partialTick) {
      SableCompat.Transform t = SableCompat.render(level, host, partialTick);
      Vec3 local = WireNodeEntity.faceCenter(host, face);
      Vec3 n = WireNodeEntity.normalOf(face);
      Vec3 uLocal = face.getAxis() == Axis.Y ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
      Vec3 vLocal = n.cross(uLocal);
      Vec3 c = t.apply(local);
      Vec3 gn = t.apply(local.add(n)).subtract(c).normalize();
      Vec3 gu = t.apply(local.add(uLocal)).subtract(c).normalize();
      Vec3 gv = t.apply(local.add(vLocal)).subtract(c).normalize();
      int light = LevelRenderer.getLightColor(level, host.relative(face));
      return new WireRenderer.Frame(c, gn, gu, gv, light);
   }

   private static int plugColor(WireNodeEntity node) {
      int base;
      boolean lit;
      if (node.isSource() && node.isTarget()) {
         base = 10181046;
         lit = node.getInputPower() > 0 || node.getOutputPower() > 0;
      } else if (node.isSource()) {
         base = 13137466;
         lit = node.getInputPower() > 0;
      } else {
         base = 3903440;
         lit = node.getOutputPower() > 0;
      }

      return shade(base, lit);
   }

   private static int shade(int rgb, boolean powered) {
      float k = powered ? 1.0F : 0.6F;
      int r = Math.min(255, (int)((float)(rgb >> 16 & 0xFF) * k + (float)(powered ? 25 : 0)));
      int g = Math.min(255, (int)((float)(rgb >> 8 & 0xFF) * k + (float)(powered ? 25 : 0)));
      int b = Math.min(255, (int)((float)(rgb & 0xFF) * k + (float)(powered ? 25 : 0)));
      return r << 16 | g << 8 | b;
   }

   private static double sagFor(Vec3 a, Vec3 b) {
      double dx = b.x - a.x;
      double dz = b.z - a.z;
      double horizontal = Math.sqrt(dx * dx + dz * dz);
      return Math.min(4.0, horizontal * WireConfig.sagFactor + a.distanceTo(b) * 0.01);
   }

   private static void drawPlug(VertexConsumer vc, Pose pose, Vec3 cam, WireRenderer.Frame f, int rgb) {
      Vec3 base = f.center().add(f.normal().scale(0.002));
      Vec3 top = f.tip();
      box(vc, pose, cam, base, top, f.u().scale(PLUG_HALF), f.v().scale(PLUG_HALF), f, rgb);
      Vec3 pinTop = top.add(f.normal().scale(0.004));
      box(vc, pose, cam, top, pinTop, f.u().scale(PIN_HALF), f.v().scale(PIN_HALF), f, darken(rgb));
   }

   private static int darken(int rgb) {
      return (rgb >> 16 & 0xFF) / 3 << 16 | (rgb >> 8 & 0xFF) / 3 << 8 | (rgb & 0xFF) / 3;
   }

   private static void box(VertexConsumer vc, Pose pose, Vec3 cam, Vec3 base, Vec3 top, Vec3 du, Vec3 dv, WireRenderer.Frame f, int rgb) {
      Vec3 b00 = base.subtract(du).subtract(dv);
      Vec3 b10 = base.add(du).subtract(dv);
      Vec3 b11 = base.add(du).add(dv);
      Vec3 b01 = base.subtract(du).add(dv);
      Vec3 t00 = top.subtract(du).subtract(dv);
      Vec3 t10 = top.add(du).subtract(dv);
      Vec3 t11 = top.add(du).add(dv);
      Vec3 t01 = top.subtract(du).add(dv);
      int light = f.light();
      quad(vc, pose, cam, t00, t10, t11, t01, f.normal(), rgb, light);
      quad(vc, pose, cam, b00, b10, t10, t00, f.v().reverse(), rgb, light);
      quad(vc, pose, cam, b10, b11, t11, t10, f.u(), rgb, light);
      quad(vc, pose, cam, b11, b01, t01, t11, f.v(), rgb, light);
      quad(vc, pose, cam, b01, b00, t00, t01, f.u().reverse(), rgb, light);
   }

   private static void drawWire(VertexConsumer vc, Pose pose, Vec3 cam, Vec3 a, Vec3 b, double sag, int rgb, int lightA, int lightB) {
      Vec3 d = b.subtract(a);
      double len = d.length();
      if (!(len < 0.001)) {
         int segments = Mth.clamp((int)Math.ceil(len * 2.0), 2, WireConfig.segments);
         double r = WireConfig.thickness / 2.0;
         Vec3 chord = d.scale(1.0 / len);
         Vec3 side = chord.cross(UP);
         side = side.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : side.normalize();
         Vec3[] pts = new Vec3[segments + 1];

         for (int i = 0; i <= segments; i++) {
            double t = (double)i / (double)segments;
            pts[i] = a.add(d.scale(t)).add(0.0, -sag * 4.0 * t * (1.0 - t), 0.0);
         }

         Vec3[] ups = new Vec3[segments + 1];

         for (int i = 0; i <= segments; i++) {
            Vec3 tangent = pts[Math.min(i + 1, segments)].subtract(pts[Math.max(i - 1, 0)]);
            Vec3 up = side.cross(tangent);
            ups[i] = up.lengthSqr() < 1.0E-12 ? UP : up.normalize();
         }

         int blockA = LightTexture.block(lightA);
         int skyA = LightTexture.sky(lightA);
         int blockB = LightTexture.block(lightB);
         int skyB = LightTexture.sky(lightB);

         for (int i = 0; i < segments; i++) {
            double t0 = (double)i / (double)segments;
            double t1 = (double)(i + 1) / (double)segments;
            int l0 = LightTexture.pack(lerpInt(blockA, blockB, t0), lerpInt(skyA, skyB, t0));
            int l1 = LightTexture.pack(lerpInt(blockA, blockB, t1), lerpInt(skyA, skyB, t1));

            for (int k = 0; k < 4; k++) {
               Vec3 n0 = faceNormal(k, side, ups[i]);
               Vec3 n1 = faceNormal(k, side, ups[i + 1]);
               Vec3 e0 = faceEdge(k, side, ups[i]);
               Vec3 e1 = faceEdge(k, side, ups[i + 1]);
               Vec3 c0 = pts[i].add(n0.scale(r));
               Vec3 c1 = pts[i + 1].add(n1.scale(r));
               vertex(vc, pose, cam, c0.subtract(e0.scale(r)), rgb, l0, 0.0F, 0.0F, n0);
               vertex(vc, pose, cam, c0.add(e0.scale(r)), rgb, l0, 0.0F, 1.0F, n0);
               vertex(vc, pose, cam, c1.add(e1.scale(r)), rgb, l1, 1.0F, 1.0F, n1);
               vertex(vc, pose, cam, c1.subtract(e1.scale(r)), rgb, l1, 1.0F, 0.0F, n1);
            }
         }
      }
   }

   private static void drawStraight(VertexConsumer vc, Pose pose, Vec3 cam, Vec3 a, Vec3 b, int rgb, int lightA, int lightB) {
      drawStraight(vc, pose, cam, a, b, rgb, lightA, lightB, WireConfig.thickness / 2.0);
   }

   private static void drawStraight(VertexConsumer vc, Pose pose, Vec3 cam, Vec3 a, Vec3 b, int rgb, int lightA, int lightB, double r) {
      Vec3 d = b.subtract(a);
      double len = d.length();
      if (!(len < 1.0E-4)) {
         Vec3 dir = d.scale(1.0 / len);
         Vec3 side = dir.cross(UP);
         side = side.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : side.normalize();
         Vec3 up = side.cross(dir).normalize();
         Vec3 p0 = a.subtract(dir.scale(r));
         Vec3 p1 = b.add(dir.scale(r));

         for (int k = 0; k < 4; k++) {
            Vec3 nk = faceNormal(k, side, up);
            Vec3 ek = faceEdge(k, side, up);
            Vec3 c0 = p0.add(nk.scale(r));
            Vec3 c1 = p1.add(nk.scale(r));
            vertex(vc, pose, cam, c0.subtract(ek.scale(r)), rgb, lightA, 0.0F, 0.0F, nk);
            vertex(vc, pose, cam, c0.add(ek.scale(r)), rgb, lightA, 0.0F, 1.0F, nk);
            vertex(vc, pose, cam, c1.add(ek.scale(r)), rgb, lightB, 1.0F, 1.0F, nk);
            vertex(vc, pose, cam, c1.subtract(ek.scale(r)), rgb, lightB, 1.0F, 0.0F, nk);
         }
      }
   }

   private static void drawHelix(VertexConsumer vc, Pose pose, Vec3 cam, Level level, List<Vec3> rope, int rgb, double phase) {
      List<Vec3> pts = new ArrayList<>();
      List<Integer> lights = new ArrayList<>();
      Vec3 normal = null;
      double s = 0.0;

      for (int i = 0; i + 1 < rope.size(); i++) {
         Vec3 a = rope.get(i);
         Vec3 d = rope.get(i + 1).subtract(a);
         double len = d.length();
         if (!(len < 1.0E-6)) {
            Vec3 t = d.scale(1.0 / len);
            if (normal != null) {
               normal = normal.subtract(t.scale(normal.dot(t)));
            }

            if (normal == null || normal.lengthSqr() < 1.0E-8) {
               normal = t.cross(UP);
               if (normal.lengthSqr() < 1.0E-8) {
                  normal = t.cross(new Vec3(1.0, 0.0, 0.0));
               }
            }

            normal = normal.normalize();
            Vec3 bin = t.cross(normal);
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(a));
            int steps = Math.max(1, (int)Math.ceil(len * 8.0));

            for (int k = pts.isEmpty() ? 0 : 1; k <= steps; k++) {
               double f = (double)k / (double)steps;
               double angle = phase + (Math.PI * 2) * (s + len * f) / 0.6;
               Vec3 c = a.add(d.scale(f));
               pts.add(c.add(normal.scale(Math.cos(angle) * 0.15)).add(bin.scale(Math.sin(angle) * 0.15)));
               lights.add(light);
            }

            s += len;
         }
      }

      double r = WireConfig.thickness * 0.35;

      for (int ix = 0; ix + 1 < pts.size(); ix++) {
         drawStraight(vc, pose, cam, pts.get(ix), pts.get(ix + 1), rgb, lights.get(ix), lights.get(ix + 1), r);
      }
   }

   private static void cube(VertexConsumer vc, Pose pose, Vec3 cam, Vec3 c, double half, int rgb, int light) {
      Vec3 x = new Vec3(half, 0.0, 0.0);
      Vec3 y = new Vec3(0.0, half, 0.0);
      Vec3 z = new Vec3(0.0, 0.0, half);
      WireRenderer.Frame f = new WireRenderer.Frame(c.subtract(y), new Vec3(0.0, 1.0, 0.0), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 0.0, 1.0), light);
      box(vc, pose, cam, c.subtract(y), c.add(y), x, z, f, rgb);
      quad(
         vc,
         pose,
         cam,
         c.subtract(y).subtract(x).add(z),
         c.subtract(y).add(x).add(z),
         c.subtract(y).add(x).subtract(z),
         c.subtract(y).subtract(x).subtract(z),
         new Vec3(0.0, -1.0, 0.0),
         rgb,
         light
      );
   }

   private static Vec3 faceNormal(int k, Vec3 side, Vec3 up) {
      return switch (k) {
         case 0 -> up;
         case 1 -> side;
         case 2 -> up.reverse();
         default -> side.reverse();
      };
   }

   private static Vec3 faceEdge(int k, Vec3 side, Vec3 up) {
      return (k & 1) == 0 ? side : up;
   }

   private static int lerpInt(int a, int b, double t) {
      return (int)Math.round((double)a + (double)(b - a) * t);
   }

   private static void drawPreview(
      Minecraft mc, ClientLevel level, LocalPlayer player, WireSelection sel, boolean laid, VertexConsumer vc, Pose pose, Vec3 cam, float partialTick
   ) {
      WireRenderer.Frame src;
      SableCompat.Transform t;
      List<Vec3> points;
      Vec3 end;
      label49: {
         src = frameOf(level, sel.host(), sel.face(), partialTick).fullBright();
         drawPlug(vc, pose, cam, src, 15911244);
         t = SableCompat.render(level, sel.host(), partialTick);
         List<WireRouter.Anchor> anchors = sel.anchors();
         points = new ArrayList<>();
         HitResult hit = mc.hitResult;
         if (hit instanceof BlockHitResult blockHit && hit.getType() == Type.BLOCK) {
            BlockPos pos = blockHit.getBlockPos();
            Direction dir = blockHit.getDirection();
            boolean asWaypoint = player.isShiftKeyDown();
            WireRouter.Anchor endAnchor;
            if (asWaypoint) {
               endAnchor = WireRouter.Anchor.ofClick(blockHit.getLocation(), dir);
               end = t.apply(endAnchor.point());
               cube(vc, pose, cam, end, 0.0625, 15911244, 15728880);
            } else {
               endAnchor = WireRouter.Anchor.ofFace(pos, dir);
               WireRenderer.Frame dst = frameOf(level, pos, dir, partialTick).fullBright();
               drawPlug(vc, pose, cam, dst, 15911244);
               end = dst.tip();
            }

            WireRenderer.PreviewKey key = new WireRenderer.PreviewKey(sel, pos, dir, asWaypoint);
            if (!key.equals(previewKey)) {
               previewKey = key;
               previewPoints = WireRouter.build(level, WireRouter.Anchor.ofFace(sel.host(), sel.face()), anchors, endAnchor, laid, 3000);
            }

            points.addAll(previewPoints);
            break label49;
         }

         for (WireRouter.Anchor anchor : anchors) {
            points.add(anchor.point());
         }

         if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof WireNodeEntity node) {
            end = frameOf(level, node.getHost(), node.getFace(), partialTick).tip();
            break label49;
         }

         end = player.getEyePosition(partialTick).add(player.getViewVector(partialTick).scale(2.5));
      }

      Vec3[] pts = new Vec3[points.size() + 2];
      int[] lights = new int[pts.length];
      pts[0] = src.tip();

      for (int i = 0; i < points.size(); i++) {
         pts[i + 1] = t.apply(points.get(i));
      }

      pts[pts.length - 1] = end;
      Arrays.fill(lights, 15728880);
      drawPolyline(vc, pose, cam, pts, lights, laid, 15911244);
   }

   private static void quad(VertexConsumer vc, Pose pose, Vec3 cam, Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 normal, int rgb, int light) {
      vertex(vc, pose, cam, a, rgb, light, 0.0F, 0.0F, normal);
      vertex(vc, pose, cam, b, rgb, light, 1.0F, 0.0F, normal);
      vertex(vc, pose, cam, c, rgb, light, 1.0F, 1.0F, normal);
      vertex(vc, pose, cam, d, rgb, light, 0.0F, 1.0F, normal);
   }

   private static void vertex(VertexConsumer vc, Pose pose, Vec3 cam, Vec3 p, int rgb, int light, float u, float v, Vec3 normal) {
      vc.addVertex(pose, (float)(p.x - cam.x), (float)(p.y - cam.y), (float)(p.z - cam.z))
         .setColor(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, 255)
         .setUv(u, v)
         .setOverlay(OverlayTexture.NO_OVERLAY)
         .setLight(light)
         .setNormal(pose, (float)normal.x, (float)normal.y, (float)normal.z);
   }

   private static record Frame(Vec3 center, Vec3 normal, Vec3 u, Vec3 v, int light) {
      Vec3 tip() {
         return this.center.add(this.normal.scale(PLUG_DEPTH));
      }

      WireRenderer.Frame fullBright() {
         return new WireRenderer.Frame(this.center, this.normal, this.u, this.v, 15728880);
      }
   }

   private static record PreviewKey(WireSelection sel, BlockPos endHost, Direction endFace, boolean waypoint) {
   }
}
