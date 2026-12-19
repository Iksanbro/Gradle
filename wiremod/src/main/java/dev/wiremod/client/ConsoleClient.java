package dev.wiremod.client;

import dev.wiremod.content.ConsoleBlock;
import dev.wiremod.content.ConsoleBlockEntity;
import dev.wiremod.content.GamepadReceiverBlock;
import dev.wiremod.content.KeyNames;
import dev.wiremod.content.WireLink;
import dev.wiremod.content.WireNodeEntity;
import dev.wiremod.network.WireIndex;
import dev.wiremod.network.WirePayloads;
import it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import it.unimi.dsi.fastutil.ints.IntBidirectionalIterator;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSortedSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent.Post;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.client.event.RenderFrameEvent.Pre;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(
   modid = "wiremod",
   value = {Dist.CLIENT}
)
public final class ConsoleClient {
   private static final double SPEED_PX = 4.0;
   private static final long MOUSE_WINDOW_NS = 60000000L;
   private static final long MOUSE_LEVEL_SEND_NS = 10000000L;
   private static final long MOUSE_DELTA_SEND_NS = 25000000L;
   @Nullable
   private static BlockPos active;
   private static boolean gamepad;
   private static final IntOpenHashSet pressed = new IntOpenHashSet();
   private static IntSortedSet connected = new IntAVLTreeSet();
   private static double scrollX;
   private static double scrollY;
   private static final ArrayDeque<ConsoleClient.Sample> samples = new ArrayDeque<>();
   private static double pendingDX;
   private static double pendingDY;
   private static int speedX;
   private static int speedY;
   private static int sentSpeedX;
   private static int sentSpeedY;
   private static long lastMouseSend;
   private static final boolean[] padButtons = new boolean[15];
   private static final int[] padLevels = new int[KeyNames.PAD_AXES.length];
   private static final int[] sentPad = new int[KeyNames.PAD_AXES.length];
   @Nullable
   private static String padName;
   private static final int MOVE_GRACE_TICKS = 40;
   private static int moveGrace;
   private static final int COLOR_KEY = -1610612736;
   private static final int COLOR_KEY_PRESSED = -524277730;
   private static final int COLOR_LEVER_ON = -533030342;
   private static final int COLOR_LEVER_MARK = -2047936;

   private ConsoleClient() {
   }

   public static boolean isTyping() {
      return active != null;
   }

   static void start(BlockPos pos) {
      if (active != null && !active.equals(pos)) {
         stop(true);
      }

      active = pos.immutable();
      resetInput();
      Minecraft mc = Minecraft.getInstance();
      if (mc.level != null) {
         gamepad = mc.level.getBlockState(pos).getBlock() instanceof GamepadReceiverBlock;
         connected = connectedChannels(mc.level, active);
      }
   }

   static void moved(BlockPos from, BlockPos to) {
      if (from.equals(active)) {
         active = to.immutable();
         moveGrace = 40;
      }
   }

   static void kicked(BlockPos pos) {
      if (pos.equals(active)) {
         stop(false);
      }
   }

   private static void stop(boolean notifyServer) {
      if (active != null) {
         if (notifyServer) {
            PacketDistributor.sendToServer(new WirePayloads.TypewriterStop(active), new CustomPacketPayload[0]);
         }

         active = null;
         resetInput();
      }
   }

   private static void resetInput() {
      pressed.clear();
      scrollY = 0.0;
      scrollX = 0.0;
      samples.clear();
      pendingDY = 0.0;
      pendingDX = 0.0;
      sentSpeedY = 0;
      sentSpeedX = 0;
      speedY = 0;
      speedX = 0;
      Arrays.fill(padButtons, false);
      Arrays.fill(padLevels, 0);
      Arrays.fill(sentPad, 0);
      padName = null;
   }

   private static boolean capturing() {
      Minecraft mc = Minecraft.getInstance();
      return active != null && !gamepad && mc.screen == null && mc.player != null;
   }

   private static boolean moveConnected() {
      for (int ch = 1020; ch <= 1023; ch++) {
         if (connected.contains(ch)) {
            return true;
         }
      }

      return false;
   }

   private static int lockedAxes() {
      if (active != null && !gamepad) {
         int mask = 0;
         if (connected.contains(1020) || connected.contains(1021)) {
            mask |= 1;
         }

         if (connected.contains(1022) || connected.contains(1023)) {
            mask |= 2;
         }

         return mask;
      } else {
         return 0;
      }
   }

   private static void sendKey(int key, boolean down) {
      PacketDistributor.sendToServer(new WirePayloads.TypewriterKey(active, key, down), new CustomPacketPayload[0]);
   }

   private static void press(int channel, boolean down) {
      if (down ? pressed.add(channel) : pressed.remove(channel)) {
         sendKey(channel, down);
      }
   }

   public static boolean onKey(int key, int action) {
      if (!capturing()) {
         return false;
      } else if (key == 256) {
         if (action == 1) {
            stop(true);
         }

         return true;
      } else {
         return capture(key, action);
      }
   }

   private static boolean capture(int channel, int action) {
      if (action == 0) {
         if (pressed.contains(channel)) {
            press(channel, false);
            return true;
         } else {
            return false;
         }
      } else if (!connected.contains(channel)) {
         return false;
      } else {
         if (action == 1) {
            press(channel, true);
         }

         return true;
      }
   }

   public static boolean onMouseButton(int button, int action) {
      return capturing() && button >= 0 && button < 8 ? capture(1000 + button, action) : false;
   }

   public static boolean onScroll(double xOffset, double yOffset) {
      if (!capturing()) {
         return false;
      } else {
         boolean wiredY = yOffset != 0.0 && connected.contains(yOffset > 0.0 ? 1010 : 1011);
         boolean wiredX = xOffset != 0.0 && connected.contains(xOffset > 0.0 ? 1012 : 1013);
         if (!wiredY && !wiredX) {
            return false;
         } else {
            scrollY += wiredY ? yOffset : 0.0;
            scrollX += wiredX ? xOffset : 0.0;

            for (int i = 0; i < 10 && Math.abs(scrollY) >= 1.0; i++) {
               sendKey(scrollY > 0.0 ? 1010 : 1011, true);
               scrollY = scrollY - Math.signum(scrollY);
            }

            for (int i = 0; i < 10 && Math.abs(scrollX) >= 1.0; i++) {
               sendKey(scrollX > 0.0 ? 1012 : 1013, true);
               scrollX = scrollX - Math.signum(scrollX);
            }

            if (Math.abs(scrollY) >= 1.0) {
               scrollY = 0.0;
            }

            if (Math.abs(scrollX) >= 1.0) {
               scrollX = 0.0;
            }

            return true;
         }
      }
   }

   public static int onMouseMove(double dx, double dy) {
      if (!capturing()) {
         return 0;
      } else {
         if (moveConnected()) {
            double s = (Double)Minecraft.getInstance().options.sensitivity().get() * 0.6 + 0.2;
            double k = s * s * s * 8.0;
            long now = System.nanoTime();
            if (dx != 0.0 || dy != 0.0) {
               samples.addLast(new ConsoleClient.Sample(now, dx * k, dy * k));
               pendingDX += dx * k;
               pendingDY += dy * k;
            }

            updateMouse(now);
         }

         return lockedAxes();
      }
   }

   private static void updateMouse(long now) {
      while (!samples.isEmpty() && now - samples.peekFirst().time() > 60000000L) {
         samples.removeFirst();
      }

      double sx = 0.0;
      double sy = 0.0;

      for (ConsoleClient.Sample s : samples) {
         sx += s.dx();
         sy += s.dy();
      }

      double scale = 0.8333333333333334;
      speedX = Mth.clamp((int)Math.round(sx * scale / 4.0), -15, 15);
      speedY = Mth.clamp((int)Math.round(sy * scale / 4.0), -15, 15);
      boolean levelChanged = speedX != sentSpeedX || speedY != sentSpeedY;
      boolean hasDelta = pendingDX != 0.0 || pendingDY != 0.0;
      long since = now - lastMouseSend;
      if (levelChanged && since >= 10000000L || hasDelta && since >= 25000000L) {
         PacketDistributor.sendToServer(
            new WirePayloads.TypewriterMouse(active, (float)pendingDX, (float)pendingDY, speedX, speedY), new CustomPacketPayload[0]
         );
         pendingDY = 0.0;
         pendingDX = 0.0;
         sentSpeedX = speedX;
         sentSpeedY = speedY;
         lastMouseSend = now;
      }
   }

   @SubscribeEvent
   public static void onRenderFrame(Pre event) {
      Minecraft mc = Minecraft.getInstance();
      if (active != null && gamepad && mc.screen == null && mc.player != null && mc.isWindowActive()) {
         GamepadInput.Snapshot pad = GamepadInput.poll();
         padName = pad != null ? pad.name() : null;

         for (int i = 0; i < padButtons.length; i++) {
            boolean down = pad != null && pad.buttons()[i];
            if (down != padButtons[i]) {
               padButtons[i] = down;
               press(1100 + i, down);
            }
         }

         if (pad != null) {
            GamepadInput.levels(pad, padLevels);
         } else {
            Arrays.fill(padLevels, 0);
         }

         sendPadIfChanged();
      }
   }

   private static void sendPadIfChanged() {
      if (!Arrays.equals(padLevels, sentPad)) {
         byte[] levels = new byte[padLevels.length];

         for (int i = 0; i < levels.length; i++) {
            levels[i] = (byte)padLevels[i];
            sentPad[i] = padLevels[i];
         }

         PacketDistributor.sendToServer(new WirePayloads.GamepadAxes(active, levels), new CustomPacketPayload[0]);
      }
   }

   private static void releaseAll() {
      if (active != null) {
         IntIterator var0 = pressed.iterator();

         while (var0.hasNext()) {
            int key = (Integer)var0.next();
            sendKey(key, false);
         }

         pressed.clear();
         Arrays.fill(padButtons, false);
         samples.clear();
         pendingDY = 0.0;
         pendingDX = 0.0;
         speedY = 0;
         speedX = 0;
         if (sentSpeedX != 0 || sentSpeedY != 0) {
            PacketDistributor.sendToServer(new WirePayloads.TypewriterMouse(active, 0.0F, 0.0F, 0, 0), new CustomPacketPayload[0]);
            sentSpeedY = 0;
            sentSpeedX = 0;
         }

         Arrays.fill(padLevels, 0);
         sendPadIfChanged();
      }
   }

   /**
    * При закрытии экрана и при возврате фокуса окну игра заново читает физически зажатые клавиши
    * ({@code MouseHandler.grabMouse} → {@code KeyMapping.setAll}), минуя перехват машинки.
    * Пока идёт печать, клавиша с проводом не должна управлять игрой: снимаем её до тика игрока.
    */
   @SubscribeEvent
   public static void onClientTickPre(net.neoforged.neoforge.client.event.ClientTickEvent.Pre event) {
      if (capturing() && !connected.isEmpty()) {
         for (net.minecraft.client.KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
            com.mojang.blaze3d.platform.InputConstants.Key key = mapping.getKey();
            if (key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM && connected.contains(key.getValue())) {
               mapping.setDown(false);
            }
         }
      }
   }

   @SubscribeEvent
   public static void onClientTick(Post event) {
      if (active != null) {
         Minecraft mc = Minecraft.getInstance();
         LocalPlayer player = mc.player;
         if (player == null || mc.level == null) {
            active = null;
            resetInput();
         } else if (!player.isAlive()) {
            stop(true);
         } else if (mc.screen != null) {
            // Открыт экран (инвентарь, чат, экран другого мода — например, монитор камеры):
            // машинка не отключается, ввод только приостанавливается. Зажатые клавиши отпускаются,
            // чтобы сигналы не залипли; перехват клавиш и мыши выключен в capturing()
            // и продолжится сам, когда экран закроется.
            releaseAll();
         } else if (ConsoleBlock.is(mc.level, active) && player.canInteractWithBlock(active, 2.0)) {
            moveGrace = 0;
            connected = connectedChannels(mc.level, active);
            if (!mc.isWindowActive()) {
               releaseAll();
            } else if (!gamepad && moveConnected()) {
               updateMouse(System.nanoTime());
            }
         } else if (moveGrace > 0) {
            moveGrace--;
         } else {
            stop(true);
         }
      }
   }

   @SubscribeEvent
   public static void onInteraction(InteractionKeyMappingTriggered event) {
      if (active != null) {
         if (event.isUseItem() && lookingAtActive()) {
            event.setCanceled(true);
            event.setSwingHand(false);
            event.getKeyMapping().setDown(false);
            stop(true);
         }
      }
   }

   private static boolean lookingAtActive() {
      HitResult hit = Minecraft.getInstance().hitResult;
      if (hit instanceof BlockHitResult block && hit.getType() == Type.BLOCK) {
         return block.getBlockPos().equals(active);
      }

      if (hit instanceof EntityHitResult entity && entity.getEntity() instanceof WireNodeEntity node && node.getHost().equals(active)) {
         return true;
      }

      return false;
   }

   @SubscribeEvent
   public static void onRenderGui(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
      Minecraft mc = Minecraft.getInstance();
      if (active != null && mc.level != null && !mc.options.hideGui) {
         GuiGraphics g = event.getGuiGraphics();
         Font font = mc.font;
         int width = g.guiWidth();
         int y = 6;
         String title;
         if (gamepad) {
            title = "hud.wiremod.gamepad";
         } else {
            boolean rmbExits = !connected.contains(1001);
            title = rmbExits ? "hud.wiremod.typewriter_rmb" : "hud.wiremod.typewriter";
            g.drawCenteredString(font, Component.translatable(title), width / 2, y, 16777215);
            y += 12;
            title = "hud.wiremod.passthrough";
         }

         g.drawCenteredString(font, Component.translatable(title), width / 2, y, gamepad ? 16777215 : 11184810);
         y += 12;
         if (gamepad) {
            Component pad = padName != null
               ? Component.literal(padName).withStyle(ChatFormatting.GRAY)
               : Component.translatable("hud.wiremod.gamepad_missing").withStyle(ChatFormatting.RED);
            g.drawCenteredString(font, pad, width / 2, y, 16777215);
            y += 12;
         } else if (lockedAxes() != 0) {
            g.drawCenteredString(font, Component.translatable("hud.wiremod.camera_locked"), width / 2, y, 11184810);
            y += 12;
         }

         if (connected.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("hud.wiremod.typewriter_no_wires"), width / 2, y, 11184810);
         } else {
            ConsoleBlockEntity be = ConsoleBlockEntity.at(mc.level, active);
            List<List<int[]>> rows = new ArrayList<>();
            List<int[]> row = new ArrayList<>();
            int rowWidth = 0;
            int maxWidth = Math.min(width - 20, 360);
            IntBidirectionalIterator var12 = connected.iterator();

            while (var12.hasNext()) {
               int key = (Integer)var12.next();
               int w = font.width(KeyNames.component(key)) + 8;
               if (!row.isEmpty() && rowWidth + w > maxWidth) {
                  rows.add(row);
                  row = new ArrayList<>();
                  rowWidth = 0;
               }

               row.add(new int[]{key, w});
               rowWidth += w + 3;
            }

            rows.add(row);

            for (List<int[]> r : rows) {
               int total = -3;

               for (int[] k : r) {
                  total += k[1] + 3;
               }

               int x = (width - total) / 2;

               for (int[] k : r) {
                  int channel = k[0];
                  boolean lever = be != null && be.isLever(channel);
                  int level = localLevel(channel, lever, be);
                  boolean analog = KeyNames.isMove(channel) || KeyNames.isPadAxis(channel);
                  g.fill(x, y, x + k[1], y + 12, -1610612736);
                  if (level > 0) {
                     int fill = analog ? Math.max(1, k[1] * level / 15) : k[1];
                     g.fill(x, y, x + fill, y + 12, lever ? -533030342 : -524277730);
                  }

                  if (lever) {
                     g.fill(x, y + 11, x + k[1], y + 12, -2047936);
                  }

                  g.drawCenteredString(font, KeyNames.component(channel), x + k[1] / 2, y + 2, 16777215);
                  x += k[1] + 3;
               }

               y += 15;
            }
         }
      }
   }

   private static int localLevel(int channel, boolean lever, @Nullable ConsoleBlockEntity be) {
      int axis = KeyNames.padAxisIndex(channel);
      if (axis >= 0) {
         return padLevels[axis];
      } else if (KeyNames.isMove(channel) && !lever) {
         return switch (channel) {
            case 1020 -> Math.max(0, -speedX);
            case 1021 -> Math.max(0, speedX);
            case 1022 -> Math.max(0, -speedY);
            default -> Math.max(0, speedY);
         };
      } else if (!lever && !KeyNames.isWheel(channel) && !KeyNames.isMove(channel)) {
         return pressed.contains(channel) ? 15 : 0;
      } else {
         return be != null ? be.level(channel) : 0;
      }
   }

   static IntSortedSet connectedChannels(Level level, BlockPos pos) {
      IntSortedSet out = new IntAVLTreeSet();
      WireIndex index = WireIndex.peek(level);
      if (index == null) {
         return out;
      } else {
         for (WireNodeEntity node : index.all()) {
            if (!node.isRemoved() && node.getHost().equals(pos)) {
               for (WireLink link : node.links()) {
                  if (link.channel >= 0) {
                     out.add(link.channel);
                  }
               }
            }
         }

         return out;
      }
   }

   private static record Sample(long time, double dx, double dy) {
   }
}
