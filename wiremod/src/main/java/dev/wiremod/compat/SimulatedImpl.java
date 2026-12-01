package dev.wiremod.compat;

import dev.simulated_team.simulated.content.blocks.rope.RopeStrandHolderBehavior;
import dev.simulated_team.simulated.content.blocks.rope.rope_connector.RopeConnectorBlock;
import dev.simulated_team.simulated.content.blocks.rope.strand.client.ClientRopePoint;
import dev.simulated_team.simulated.content.blocks.rope.strand.client.ClientRopeStrand;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.RopeAttachment;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.RopeAttachmentPoint;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeStrand;
import dev.simulated_team.simulated.content.items.rope.RopeItem.RopeItem;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

final class SimulatedImpl {
   private SimulatedImpl() {
   }

   @Nullable
   private static RopeStrandHolderBehavior holder(Level level, BlockPos pos) {
      return level.isLoaded(pos) ? RopeItem.getRopeHolder(level, pos) : null;
   }

   static boolean isHolder(Level level, BlockPos pos) {
      return holder(level, pos) != null;
   }

   @Nullable
   static SimulatedCompat.Endpoint endpointOf(Level level, BlockPos pos) {
      if (holder(level, pos) == null) {
         return null;
      } else {
         BlockState state = level.getBlockState(pos);
         if (state.getBlock() instanceof RopeConnectorBlock) {
            Direction facing = (Direction)state.getValue(RopeConnectorBlock.FACING);
            return new SimulatedCompat.Endpoint(pos.relative(facing.getOpposite()), facing);
         } else {
            Direction facing = state.hasProperty(BlockStateProperties.FACING) ? (Direction)state.getValue(BlockStateProperties.FACING) : Direction.UP;
            return new SimulatedCompat.Endpoint(pos, facing);
         }
      }
   }

   @Nullable
   static BlockPos holderAt(Level level, BlockPos host, Direction face) {
      if (connectorOnFace(level, host, face)) {
         return host.relative(face);
      } else {
         return level.isLoaded(host) && !(level.getBlockState(host).getBlock() instanceof RopeConnectorBlock) && holder(level, host) != null ? host : null;
      }
   }

   static boolean connectorOnFace(Level level, BlockPos host, Direction face) {
      BlockPos p = host.relative(face);
      if (!level.isLoaded(p)) {
         return false;
      } else {
         BlockState state = level.getBlockState(p);
         return state.getBlock() instanceof RopeConnectorBlock && state.getValue(RopeConnectorBlock.FACING) == face;
      }
   }

   @Nullable
   static Boolean ropeBetween(ServerLevel level, BlockPos a, BlockPos b) {
      if (level.isLoaded(a) && level.isLoaded(b)) {
         RopeStrandHolderBehavior ha = holder(level, a);
         RopeStrandHolderBehavior hb = holder(level, b);
         if (ha != null && hb != null && ha.isAttached() && hb.isAttached()) {
            ServerRopeStrand strand = ha.getAttachedStrand();
            if (strand == null) {
               return null;
            } else {
               RopeAttachment start = strand.getAttachment(RopeAttachmentPoint.START);
               RopeAttachment end = strand.getAttachment(RopeAttachmentPoint.END);
               if (start != null && end != null) {
                  boolean ab = start.blockAttachment().equals(a) && end.blockAttachment().equals(b);
                  boolean ba = start.blockAttachment().equals(b) && end.blockAttachment().equals(a);
                  return ab || ba;
               } else {
                  return null;
               }
            }
         } else {
            return Boolean.FALSE;
         }
      } else {
         return null;
      }
   }

   static boolean ownsRope(Level level, BlockPos pos) {
      RopeStrandHolderBehavior h = holder(level, pos);
      return h != null && h.ownsRope();
   }

   @Nullable
   static List<Vec3> ropePoints(Level level, BlockPos a, BlockPos b, float partialTick) {
      for (BlockPos pos : new BlockPos[]{a, b}) {
         RopeStrandHolderBehavior h = holder(level, pos);
         if (h != null && h.ownsRope()) {
            ClientRopeStrand strand = h.getClientStrand();
            if (strand != null && strand.getPoints().size() >= 2) {
               List<Vec3> out = new ArrayList<>(strand.getPoints().size());
               Vector3d tmp = new Vector3d();
               ObjectListIterator var12 = strand.getPoints().iterator();

               while (var12.hasNext()) {
                  ClientRopePoint p = (ClientRopePoint)var12.next();
                  p.renderPos(partialTick, tmp);
                  out.add(new Vec3(tmp.x, tmp.y, tmp.z));
               }

               return out;
            }
         }
      }

      return null;
   }
}
