package dev.wiremod.compat;

import dev.ryanhcode.sable.companion.ClientSubLevelAccess;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.wiremod.WireMod;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class SableCompat {
   private static boolean broken;

   private SableCompat() {
   }

   @Nullable
   private static SubLevelAccess containing(Level level, BlockPos pos) {
      if (broken) {
         return null;
      } else {
         try {
            return SableCompanion.INSTANCE.getContaining(level, pos);
         } catch (LinkageError var3) {
            disable(var3);
            return null;
         }
      }
   }

   public static SableCompat.Transform logical(Level level, BlockPos anchor) {
      SubLevelAccess sub = containing(level, anchor);
      if (sub == null) {
         return SableCompat.Transform.IDENTITY;
      } else {
         try {
            Pose3dc pose = sub.logicalPose();
            return pose::transformPosition;
         } catch (LinkageError var4) {
            disable(var4);
            return SableCompat.Transform.IDENTITY;
         }
      }
   }

   public static SableCompat.Transform render(Level level, BlockPos anchor, float partialTick) {
      SubLevelAccess sub = containing(level, anchor);
      if (sub == null) {
         return SableCompat.Transform.IDENTITY;
      } else {
         try {
            Pose3dc pose = sub instanceof ClientSubLevelAccess client ? client.renderPose(partialTick) : sub.logicalPose();
            return pose::transformPosition;
         } catch (LinkageError var6) {
            disable(var6);
            return SableCompat.Transform.IDENTITY;
         }
      }
   }

   public static Vec3 toGlobal(Level level, BlockPos anchor, Vec3 local) {
      return logical(level, anchor).apply(local);
   }

   @Nullable
   public static UUID spaceOf(Level level, BlockPos pos) {
      SubLevelAccess sub = containing(level, pos);
      if (sub == null) {
         return null;
      } else {
         try {
            return sub.getUniqueId();
         } catch (LinkageError var4) {
            disable(var4);
            return null;
         }
      }
   }

   public static boolean sameSpace(Level level, BlockPos a, BlockPos b) {
      return Objects.equals(spaceOf(level, a), spaceOf(level, b));
   }

   private static void disable(LinkageError e) {
      if (!broken) {
         broken = true;
         WireMod.LOGGER.error("Sable Companion API mismatch — Sable-интеграция Wire Mod отключена", e);
      }
   }

   @FunctionalInterface
   public interface Transform {
      SableCompat.Transform IDENTITY = v -> v;

      Vec3 apply(Vec3 var1);
   }
}
