package dev.wiremod;

import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent.Loading;
import net.neoforged.fml.event.config.ModConfigEvent.Reloading;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

public final class WireConfig {
   public static final ModConfigSpec COMMON_SPEC;
   public static final ModConfigSpec CLIENT_SPEC;
   private static final IntValue MAX_LENGTH;
   private static final BooleanValue STRONG_POWER;
   private static final BooleanValue CONSUME_WIRE;
   private static final IntValue SEGMENTS;
   private static final DoubleValue SAG;
   private static final DoubleValue THICKNESS;
   public static volatile int maxLength = 64;
   public static volatile boolean strongPower = true;
   public static volatile boolean consumeWire = true;
   public static volatile int segments = 24;
   public static volatile double sagFactor = 0.06;
   public static volatile double thickness = 0.0625;

   private WireConfig() {
   }

   public static void onLoad(Loading event) {
      bake(event.getConfig());
   }

   public static void onReload(Reloading event) {
      bake(event.getConfig());
   }

   private static void bake(ModConfig config) {
      if (config.getSpec() == COMMON_SPEC) {
         maxLength = (Integer)MAX_LENGTH.get();
         strongPower = (Boolean)STRONG_POWER.get();
         consumeWire = (Boolean)CONSUME_WIRE.get();
      } else if (config.getSpec() == CLIENT_SPEC) {
         segments = (Integer)SEGMENTS.get();
         sagFactor = (Double)SAG.get();
         thickness = (Double)THICKNESS.get();
      }
   }

   static {
      Builder common = new Builder();
      MAX_LENGTH = common.comment("Максимальная длина провода в блоках (проверяется при подключении, в глобальных координатах — с учётом Sable).")
         .defineInRange("maxWireLength", 64, 2, 1024);
      STRONG_POWER = common.comment(
            new String[]{
               "Если true — выход провода сильно запитывает блок, к грани которого он подключён",
               "(как факел под блоком): соседние механизмы тоже получат сигнал.",
               "Если false — сигнал получает только сам блок."
            }
         )
         .define("strongPower", true);
      CONSUME_WIRE = common.comment("Тратить 1 провод на каждое соединение (в выживании). Также влияет на требования Schematicannon.")
         .define("consumeWire", true);
      COMMON_SPEC = common.build();
      Builder client = new Builder();
      SEGMENTS = client.comment("Максимальное число сегментов при отрисовке одного провода.").defineInRange("wireSegments", 24, 4, 64);
      SAG = client.comment("Насколько сильно провисает провод (доля от горизонтальной длины).").defineInRange("sagFactor", 0.06, 0.0, 0.5);
      THICKNESS = client.comment("Толщина провода в блоках (1/16 = один пиксель).").defineInRange("wireThickness", 0.0625, 0.01, 0.25);
      CLIENT_SPEC = client.build();
   }
}
