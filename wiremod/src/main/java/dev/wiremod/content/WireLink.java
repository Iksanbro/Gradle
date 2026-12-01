package dev.wiremod.content;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class WireLink {
   public static final int DEFAULT_COLOR = 12593182;
   public static final int UNIT = 32;
   private static final int[] NO_PATH = new int[0];
   public BlockPos offset;
   public Direction targetFace;
   public final long pairId;
   public int color;
   private int[] path = NO_PATH;
   public boolean laid;
   public boolean rope;
   public int channel = -1;
   public int ropeMissingChecks;
   public boolean ropeSeen;
   @Nullable
   public WireNodeEntity cachedTarget;

   public WireLink(BlockPos offset, Direction targetFace, long pairId, int color) {
      this.offset = offset;
      this.targetFace = targetFace;
      this.pairId = pairId;
      this.color = color;
   }

   public int pointCount() {
      return this.path.length / 3;
   }

   public Vec3 point(BlockPos host, int i) {
      return new Vec3(
         (double)host.getX() + (double)this.path[i * 3] / 32.0,
         (double)host.getY() + (double)this.path[i * 3 + 1] / 32.0,
         (double)host.getZ() + (double)this.path[i * 3 + 2] / 32.0
      );
   }

   public void setPath(BlockPos host, List<Vec3> points, boolean laid) {
      int[] p = new int[points.size() * 3];

      for (int i = 0; i < points.size(); i++) {
         Vec3 v = points.get(i);
         p[i * 3] = (int)Math.round((v.x - (double)host.getX()) * 32.0);
         p[i * 3 + 1] = (int)Math.round((v.y - (double)host.getY()) * 32.0);
         p[i * 3 + 2] = (int)Math.round((v.z - (double)host.getZ()) * 32.0);
      }

      this.path = p.length == 0 ? NO_PATH : p;
      this.laid = laid;
   }

   public void clearPath() {
      this.path = NO_PATH;
      this.laid = false;
   }

   public void transformPath(Mirror mirror, Rotation rotation) {
      for (int i = 0; i < this.path.length; i += 3) {
         int x = this.path[i];
         int z = this.path[i + 2];
         switch (mirror) {
            case LEFT_RIGHT:
               z = 32 - z;
               break;
            case FRONT_BACK:
               x = 32 - x;
         }

         int rx = x;
         int rz = z;
         switch (rotation) {
            case CLOCKWISE_90:
               rx = 32 - z;
               rz = x;
               break;
            case CLOCKWISE_180:
               rx = 32 - x;
               rz = 32 - z;
               break;
            case COUNTERCLOCKWISE_90:
               rx = z;
               rz = 32 - x;
         }

         this.path[i] = rx;
         this.path[i + 2] = rz;
      }
   }

   public CompoundTag save() {
      CompoundTag tag = new CompoundTag();
      tag.putIntArray("Off", new int[]{this.offset.getX(), this.offset.getY(), this.offset.getZ()});
      tag.putByte("Face", (byte)this.targetFace.get3DDataValue());
      tag.putLong("Pair", this.pairId);
      tag.putInt("Color", this.color);
      if (this.path.length > 0) {
         tag.putIntArray("Path", this.path);
      }

      if (this.laid) {
         tag.putBoolean("Laid", true);
      }

      if (this.rope) {
         tag.putBoolean("Rope", true);
      }

      if (this.channel >= 0) {
         tag.putInt("Key", this.channel);
      }

      return tag;
   }

   @Nullable
   public static WireLink load(CompoundTag tag) {
      int[] off = tag.getIntArray("Off");
      if (off.length == 3 && tag.contains("Pair")) {
         int color = tag.contains("Color") ? tag.getInt("Color") : 12593182;
         WireLink link = new WireLink(new BlockPos(off[0], off[1], off[2]), Direction.from3DDataValue(tag.getByte("Face")), tag.getLong("Pair"), color);
         int[] p = tag.getIntArray("Path");
         if (p.length > 0 && p.length % 3 == 0) {
            link.path = p;
         }

         link.laid = tag.getBoolean("Laid");
         link.rope = tag.getBoolean("Rope");
         link.channel = tag.contains("Key") ? tag.getInt("Key") : -1;
         return link;
      } else {
         return null;
      }
   }

   public boolean sameAs(WireLink other) {
      return this.pairId == other.pairId && this.targetFace == other.targetFace && this.offset.equals(other.offset);
   }
}
