package dev.wiremod.client;

import dev.wiremod.WireMod;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;

public final class GamepadInput {
   private static final float STICK_DEADZONE = 0.12F;
   private static final float TRIGGER_DEADZONE = 0.04F;
   private static final String VIRTUAL = System.getProperty("wiremod.virtualGamepad");
   @Nullable
   private static GLFWGamepadState state;
   @Nullable
   private static GamepadInput.Snapshot virtualCache;
   private static long virtualStamp = Long.MIN_VALUE;

   private GamepadInput() {
   }

   @Nullable
   public static GamepadInput.Snapshot poll() {
      if (VIRTUAL != null) {
         return virtual();
      } else {
         if (state == null) {
            state = GLFWGamepadState.create();
         }

         for (int jid = 0; jid <= 15; jid++) {
            if (GLFW.glfwJoystickPresent(jid) && GLFW.glfwJoystickIsGamepad(jid) && GLFW.glfwGetGamepadState(jid, state)) {
               boolean[] buttons = new boolean[15];

               for (int i = 0; i < buttons.length; i++) {
                  buttons[i] = state.buttons(i) == 1;
               }

               float[] axes = new float[6];

               for (int i = 0; i < axes.length; i++) {
                  axes[i] = state.axes(i);
               }

               String name = GLFW.glfwGetGamepadName(jid);
               return new GamepadInput.Snapshot(buttons, axes, name != null ? name : "Gamepad");
            }
         }

         return null;
      }
   }

   public static void levels(GamepadInput.Snapshot s, int[] out) {
      stick(s.axes()[0], s.axes()[1], out, 0);
      stick(s.axes()[2], s.axes()[3], out, 4);
      out[8] = trigger(s.axes()[4]);
      out[9] = trigger(s.axes()[5]);
   }

   private static void stick(float x, float y, int[] out, int at) {
      out[at] = x < 0.0F ? deflection(-x, 0.12F) : 0;
      out[at + 1] = x > 0.0F ? deflection(x, 0.12F) : 0;
      out[at + 2] = y < 0.0F ? deflection(-y, 0.12F) : 0;
      out[at + 3] = y > 0.0F ? deflection(y, 0.12F) : 0;
   }

   private static int trigger(float v) {
      return deflection((v + 1.0F) / 2.0F, 0.04F);
   }

   private static int deflection(float v, float deadzone) {
      float t = Mth.clamp((v - deadzone) / (1.0F - deadzone), 0.0F, 1.0F);
      return Math.round(t * 15.0F);
   }

   @Nullable
   private static GamepadInput.Snapshot virtual() {
      try {
         Path path = Path.of(VIRTUAL);
         long stamp = Files.exists(path) ? Files.getLastModifiedTime(path).toMillis() ^ Files.size(path) : 0L;
         if (stamp != virtualStamp) {
            virtualStamp = stamp;
            virtualCache = null;
            if (stamp != 0L) {
               String[] parts = Files.readString(path).trim().split("\\s+");
               boolean[] buttons = new boolean[15];

               for (int i = 0; i < buttons.length && i < parts[0].length(); i++) {
                  buttons[i] = parts[0].charAt(i) == '1';
               }

               float[] axes = new float[]{0.0F, 0.0F, 0.0F, 0.0F, -1.0F, -1.0F};

               for (int i = 0; i < axes.length && i + 1 < parts.length; i++) {
                  axes[i] = Float.parseFloat(parts[i + 1]);
               }

               virtualCache = new GamepadInput.Snapshot(buttons, axes, "Virtual Gamepad");
            }
         }
      } catch (Exception var7) {
         WireMod.LOGGER.warn("wiremod.virtualGamepad: {}", var7.toString());
         virtualCache = null;
      }

      return virtualCache;
   }

   public static record Snapshot(boolean[] buttons, float[] axes, String name) {
   }
}
