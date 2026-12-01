package dev.wiremod.content;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.network.chat.Component;

public final class KeyNames {
   public static final int MOUSE_BUTTON = 1000;
   public static final int MOUSE_BUTTONS = 8;
   public static final int WHEEL_UP = 1010;
   public static final int WHEEL_DOWN = 1011;
   public static final int WHEEL_LEFT = 1012;
   public static final int WHEEL_RIGHT = 1013;
   public static final int MOVE_LEFT = 1020;
   public static final int MOVE_RIGHT = 1021;
   public static final int MOVE_UP = 1022;
   public static final int MOVE_DOWN = 1023;
   public static final int PAD_BUTTON = 1100;
   public static final int PAD_BUTTONS = 15;
   public static final int LS_LEFT = 1120;
   public static final int LS_RIGHT = 1121;
   public static final int LS_UP = 1122;
   public static final int LS_DOWN = 1123;
   public static final int RS_LEFT = 1124;
   public static final int RS_RIGHT = 1125;
   public static final int RS_UP = 1126;
   public static final int RS_DOWN = 1127;
   public static final int LT = 1130;
   public static final int RT = 1131;
   public static final int[] PAD_AXES = new int[]{1120, 1121, 1122, 1123, 1124, 1125, 1126, 1127, 1130, 1131};
   private static final Int2ObjectMap<String> NAMES = new Int2ObjectOpenHashMap();

   private KeyNames() {
   }

   private static void put(int code, String name) {
      NAMES.put(code, "key.keyboard." + name);
   }

   public static boolean isValid(int code) {
      return NAMES.containsKey(code) || isMouseButton(code) || isWheel(code) || isMove(code) || isGamepad(code);
   }

   public static boolean isPadButton(int code) {
      return code >= 1100 && code < 1115;
   }

   public static int padAxisIndex(int code) {
      for (int i = 0; i < PAD_AXES.length; i++) {
         if (PAD_AXES[i] == code) {
            return i;
         }
      }

      return -1;
   }

   public static boolean isPadAxis(int code) {
      return padAxisIndex(code) >= 0;
   }

   public static boolean isGamepad(int code) {
      return isPadButton(code) || isPadAxis(code);
   }

   public static boolean isMouseButton(int code) {
      return code >= 1000 && code < 1008;
   }

   public static boolean isWheel(int code) {
      return code >= 1010 && code <= 1013;
   }

   public static boolean isMove(int code) {
      return code >= 1020 && code <= 1023;
   }

   public static Component component(int code) {
      if (isPadButton(code)) {
         return Component.translatable("channel.wiremod.pad." + (code - 1100));
      } else if (isPadAxis(code)) {
         String[] axes = new String[]{"ls_left", "ls_right", "ls_up", "ls_down", "rs_left", "rs_right", "rs_up", "rs_down", "lt", "rt"};
         return Component.translatable("channel.wiremod." + axes[padAxisIndex(code)]);
      } else if (isMouseButton(code)) {
         int button = code - 1000;

         return switch (button) {
            case 0 -> Component.translatable("channel.wiremod.mouse_left");
            case 1 -> Component.translatable("channel.wiremod.mouse_right");
            case 2 -> Component.translatable("channel.wiremod.mouse_middle");
            default -> Component.translatable("channel.wiremod.mouse_button", new Object[]{button + 1});
         };
      } else if (!isWheel(code) && !isMove(code)) {
         if ((code < 65 || code > 90) && (code < 48 || code > 57)) {
            String name = (String)NAMES.get(code);
            return name != null ? Component.translatable(name) : Component.literal("#" + code);
         } else {
            return Component.literal(String.valueOf((char)code));
         }
      } else {
         String[] names = new String[]{"wheel_up", "wheel_down", "wheel_left", "wheel_right"};
         String[] moves = new String[]{"move_left", "move_right", "move_up", "move_down"};
         return Component.translatable("channel.wiremod." + (isWheel(code) ? names[code - 1010] : moves[code - 1020]));
      }
   }

   static {
      put(32, "space");
      put(39, "apostrophe");
      put(44, "comma");
      put(45, "minus");
      put(46, "period");
      put(47, "slash");
      put(48, "0");
      put(49, "1");
      put(50, "2");
      put(51, "3");
      put(52, "4");
      put(53, "5");
      put(54, "6");
      put(55, "7");
      put(56, "8");
      put(57, "9");
      put(59, "semicolon");
      put(61, "equal");
      put(65, "a");
      put(66, "b");
      put(67, "c");
      put(68, "d");
      put(69, "e");
      put(70, "f");
      put(71, "g");
      put(72, "h");
      put(73, "i");
      put(74, "j");
      put(75, "k");
      put(76, "l");
      put(77, "m");
      put(78, "n");
      put(79, "o");
      put(80, "p");
      put(81, "q");
      put(82, "r");
      put(83, "s");
      put(84, "t");
      put(85, "u");
      put(86, "v");
      put(87, "w");
      put(88, "x");
      put(89, "y");
      put(90, "z");
      put(91, "left.bracket");
      put(92, "backslash");
      put(93, "right.bracket");
      put(96, "grave.accent");
      put(161, "world.1");
      put(162, "world.2");
      put(257, "enter");
      put(258, "tab");
      put(259, "backspace");
      put(260, "insert");
      put(261, "delete");
      put(262, "right");
      put(263, "left");
      put(264, "down");
      put(265, "up");
      put(266, "page.up");
      put(267, "page.down");
      put(268, "home");
      put(269, "end");
      put(280, "caps.lock");
      put(281, "scroll.lock");
      put(282, "num.lock");
      put(283, "print.screen");
      put(284, "pause");
      put(290, "f1");
      put(291, "f2");
      put(292, "f3");
      put(293, "f4");
      put(294, "f5");
      put(295, "f6");
      put(296, "f7");
      put(297, "f8");
      put(298, "f9");
      put(299, "f10");
      put(300, "f11");
      put(301, "f12");
      put(302, "f13");
      put(303, "f14");
      put(304, "f15");
      put(305, "f16");
      put(306, "f17");
      put(307, "f18");
      put(308, "f19");
      put(309, "f20");
      put(310, "f21");
      put(311, "f22");
      put(312, "f23");
      put(313, "f24");
      put(314, "f25");
      put(320, "keypad.0");
      put(321, "keypad.1");
      put(322, "keypad.2");
      put(323, "keypad.3");
      put(324, "keypad.4");
      put(325, "keypad.5");
      put(326, "keypad.6");
      put(327, "keypad.7");
      put(328, "keypad.8");
      put(329, "keypad.9");
      put(330, "keypad.decimal");
      put(331, "keypad.divide");
      put(332, "keypad.multiply");
      put(333, "keypad.subtract");
      put(334, "keypad.add");
      put(335, "keypad.enter");
      put(336, "keypad.equal");
      put(340, "left.shift");
      put(341, "left.control");
      put(342, "left.alt");
      put(343, "left.win");
      put(344, "right.shift");
      put(345, "right.control");
      put(346, "right.alt");
      put(347, "right.win");
      put(348, "menu");
   }
}
