package dev.wiremod.content;

import dev.wiremod.network.WireRouter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public record WireSelection(BlockPos host, Direction face, ResourceKey<Level> dimension, List<WireSelection.Waypoint> waypoints, int channel) {
   private static final String KEY = "WireSource";
   private static final String LAID_KEY = "WireLaid";
   public static final int MAX_WAYPOINTS = 32;

   public List<WireRouter.Anchor> anchors() {
      List<WireRouter.Anchor> list = new ArrayList<>(this.waypoints.size());

      for (WireSelection.Waypoint w : this.waypoints) {
         list.add(w.anchor());
      }

      return list;
   }

   @Nullable
   public static WireSelection get(ItemStack stack) {
      CustomData data = (CustomData)stack.get(DataComponents.CUSTOM_DATA);
      if (data == null) {
         return null;
      } else {
         CompoundTag root = data.copyTag();
         if (!root.contains("WireSource", 10)) {
            return null;
         } else {
            CompoundTag tag = root.getCompound("WireSource");
            int[] p = tag.getIntArray("Pos");
            ResourceLocation dim = ResourceLocation.tryParse(tag.getString("Dim"));
            if (p.length == 3 && dim != null) {
               List<WireSelection.Waypoint> waypoints = new ArrayList<>();
               ListTag list = tag.getList("Waypoints", 10);

               for (int i = 0; i < list.size(); i++) {
                  CompoundTag w = list.getCompound(i);
                  int[] h = w.getIntArray("P");
                  if (h.length == 3) {
                     double u = 32.0;
                     waypoints.add(
                        new WireSelection.Waypoint(new Vec3((double)h[0] / u, (double)h[1] / u, (double)h[2] / u), Direction.from3DDataValue(w.getByte("Face")))
                     );
                  }
               }

               return new WireSelection(
                  new BlockPos(p[0], p[1], p[2]),
                  Direction.from3DDataValue(tag.getByte("Face")),
                  ResourceKey.create(Registries.DIMENSION, dim),
                  List.copyOf(waypoints),
                  tag.contains("Key") ? tag.getInt("Key") : -1
               );
            } else {
               return null;
            }
         }
      }
   }

   public static boolean has(ItemStack stack) {
      return get(stack) != null;
   }

   public static void set(ItemStack stack, BlockPos host, Direction face, ResourceKey<Level> dimension) {
      set(stack, host, face, dimension, -1);
   }

   public static void set(ItemStack stack, BlockPos host, Direction face, ResourceKey<Level> dimension, int channel) {
      edit(stack, root -> {
         CompoundTag tag = new CompoundTag();
         tag.putIntArray("Pos", new int[]{host.getX(), host.getY(), host.getZ()});
         tag.putByte("Face", (byte)face.get3DDataValue());
         tag.putString("Dim", dimension.location().toString());
         if (channel >= 0) {
            tag.putInt("Key", channel);
         }

         root.put("WireSource", tag);
      });
   }

   public static int addWaypoint(ItemStack stack, Vec3 hit, Direction face) {
      int[] count = new int[]{0};
      edit(stack, root -> {
         if (root.contains("WireSource", 10)) {
            CompoundTag tag = root.getCompound("WireSource");
            ListTag list = tag.getList("Waypoints", 10);
            Vec3 s = WireRouter.snap(hit);
            double u = 32.0;
            CompoundTag w = new CompoundTag();
            w.putIntArray("P", new int[]{(int)Math.round(s.x * u), (int)Math.round(s.y * u), (int)Math.round(s.z * u)});
            w.putByte("Face", (byte)face.get3DDataValue());
            list.add(w);
            tag.put("Waypoints", list);
            count[0] = list.size();
         }
      });
      return count[0];
   }

   public static void clearWaypoints(ItemStack stack) {
      edit(stack, root -> {
         if (root.contains("WireSource", 10)) {
            root.getCompound("WireSource").remove("Waypoints");
         }
      });
   }

   public static void clear(ItemStack stack) {
      edit(stack, root -> root.remove("WireSource"));
   }

   public static boolean isLaid(ItemStack stack) {
      CustomData data = (CustomData)stack.get(DataComponents.CUSTOM_DATA);
      return data != null && data.copyTag().getBoolean("WireLaid");
   }

   public static boolean toggleLaid(ItemStack stack) {
      boolean laid = !isLaid(stack);
      edit(stack, root -> {
         if (laid) {
            root.putBoolean("WireLaid", true);
         } else {
            root.remove("WireLaid");
         }
      });
      return laid;
   }

   private static void edit(ItemStack stack, Consumer<CompoundTag> change) {
      CompoundTag root = ((CustomData)stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)).copyTag();
      change.accept(root);
      if (root.isEmpty()) {
         stack.remove(DataComponents.CUSTOM_DATA);
      } else {
         stack.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
      }
   }

   public static record Waypoint(Vec3 hit, Direction face) {
      public WireRouter.Anchor anchor() {
         return WireRouter.Anchor.ofClick(this.hit, this.face);
      }
   }
}
