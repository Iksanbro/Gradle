package dev.wiremod.network;

import dev.wiremod.WireConfig;
import dev.wiremod.content.WireNodeEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class WireSignals {
   private static final Direction[] DIRECTIONS = Direction.values();
   private static boolean suppress;

   private WireSignals() {
   }

   public static int injected(BlockGetter getter, BlockPos pos, Direction direction, boolean direct) {
      if (!suppress && getter instanceof WireLevelAccess access) {
         WireIndex index = access.wiremod$peekIndex();
         if (index == null || index.activeOutputs == 0) {
            return 0;
         } else if (direct && !WireConfig.strongPower) {
            return 0;
         } else {
            long hostKey = BlockPos.asLong(pos.getX() - direction.getStepX(), pos.getY() - direction.getStepY(), pos.getZ() - direction.getStepZ());
            WireNodeEntity node = index.getRaw(hostKey, direction.get3DDataValue());
            return node == null ? 0 : node.getOutputPower();
         }
      } else {
         return 0;
      }
   }

   public static int readInput(Level level, BlockPos host) {
      BlockState state = level.getBlockState(host);
      int best = 0;
      suppress = true;

      try {
         for (Direction d : DIRECTIONS) {
            best = Math.max(best, state.getSignal(level, host, d));
            if (best >= 15) {
               return 15;
            }
         }

         return Math.max(best, level.getBestNeighborSignal(host));
      } finally {
         suppress = false;
      }
   }

   public static void notifyOutputChanged(ServerLevel level, BlockPos host, Direction face) {
      if (level.isLoaded(host)) {
         Block block = level.getBlockState(host).getBlock();
         level.neighborChanged(host, block, host.relative(face));
         if (WireConfig.strongPower) {
            level.updateNeighborsAt(host, block);
         }
      }
   }
}
