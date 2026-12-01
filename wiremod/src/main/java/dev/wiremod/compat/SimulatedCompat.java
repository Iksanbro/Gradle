package dev.wiremod.compat;

import dev.wiremod.WireMod;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

public final class SimulatedCompat {
   public static final String MODID = "simulated";
   private static final boolean LOADED = ModList.get() != null && ModList.get().isLoaded("simulated");
   private static boolean broken;

   private SimulatedCompat() {
   }

   public static boolean available() {
      return LOADED && !broken;
   }

   public static boolean isHolder(Level level, BlockPos pos) {
      if (!available()) {
         return false;
      } else {
         try {
            return SimulatedImpl.isHolder(level, pos);
         } catch (LinkageError var3) {
            disable(var3);
            return false;
         }
      }
   }

   @Nullable
   public static SimulatedCompat.Endpoint endpointOf(Level level, BlockPos holder) {
      if (!available()) {
         return null;
      } else {
         try {
            return SimulatedImpl.endpointOf(level, holder);
         } catch (LinkageError var3) {
            disable(var3);
            return null;
         }
      }
   }

   @Nullable
   public static BlockPos holderAt(Level level, BlockPos host, Direction face) {
      if (!available()) {
         return null;
      } else {
         try {
            return SimulatedImpl.holderAt(level, host, face);
         } catch (LinkageError var4) {
            disable(var4);
            return null;
         }
      }
   }

   public static boolean connectorOnFace(Level level, BlockPos host, Direction face) {
      if (!available()) {
         return false;
      } else {
         try {
            return SimulatedImpl.connectorOnFace(level, host, face);
         } catch (LinkageError var4) {
            disable(var4);
            return false;
         }
      }
   }

   @Nullable
   public static Boolean ropeBetween(ServerLevel level, BlockPos a, BlockPos b) {
      if (!available()) {
         return Boolean.FALSE;
      } else {
         try {
            return SimulatedImpl.ropeBetween(level, a, b);
         } catch (LinkageError var4) {
            disable(var4);
            return Boolean.FALSE;
         }
      }
   }

   public static boolean ownsRope(Level level, BlockPos holder) {
      if (!available()) {
         return false;
      } else {
         try {
            return SimulatedImpl.ownsRope(level, holder);
         } catch (LinkageError var3) {
            disable(var3);
            return false;
         }
      }
   }

   @Nullable
   public static List<Vec3> ropePoints(Level level, BlockPos a, BlockPos b, float partialTick) {
      if (!available()) {
         return null;
      } else {
         try {
            return SimulatedImpl.ropePoints(level, a, b, partialTick);
         } catch (LinkageError var5) {
            disable(var5);
            return null;
         }
      }
   }

   private static void disable(LinkageError e) {
      if (!broken) {
         broken = true;
         WireMod.LOGGER.error("Create: Simulated API mismatch — сигнальная верёвка Wire Mod отключена", e);
      }
   }

   public static record Endpoint(BlockPos host, Direction face) {
   }
}
