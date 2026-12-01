package dev.wiremod.content;

import dev.wiremod.client.ClientHooks;
import dev.wiremod.network.WirePayloads;
import dev.wiremod.registry.ModBlockEntities;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Plane;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

public abstract class ConsoleBlock extends HorizontalDirectionalBlock implements EntityBlock {
   public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
   private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

   protected ConsoleBlock(Properties properties, double[][] boxes) {
      super(properties);
      this.registerDefaultState((BlockState)((BlockState)((BlockState)this.stateDefinition.any()).setValue(FACING, Direction.NORTH)).setValue(POWERED, false));

      for (Direction facing : Plane.HORIZONTAL) {
         VoxelShape shape = Shapes.empty();

         for (double[] b : boxes) {
            double[] r = rotate(b, facing);
            shape = Shapes.or(shape, Block.box(r[0], r[1], r[2], r[3], r[4], r[5]));
         }

         this.shapes.put(facing, shape.optimize());
      }
   }

   private static double[] rotate(double[] b, Direction facing) {
      double x1 = b[0];
      double z1 = b[2];
      double x2 = b[3];
      double z2 = b[5];

      return switch (facing) {
         case EAST -> new double[]{16.0 - z2, b[1], x1, 16.0 - z1, b[4], x2};
         case SOUTH -> new double[]{16.0 - x2, b[1], 16.0 - z2, 16.0 - x1, b[4], 16.0 - z1};
         case WEST -> new double[]{z1, b[1], 16.0 - x2, z2, b[4], 16.0 - x1};
         default -> b;
      };
   }

   public abstract boolean accepts(int var1);

   protected abstract String messagePrefix();

   @Nullable
   public static ConsoleBlock at(BlockGetter level, BlockPos pos) {
      return level.getBlockState(pos).getBlock() instanceof ConsoleBlock console ? console : null;
   }

   public static boolean is(BlockGetter level, BlockPos pos) {
      return at(level, pos) != null;
   }

   protected void createBlockStateDefinition(Builder<Block, BlockState> builder) {
      builder.add(new Property[]{FACING, POWERED});
   }

   public BlockState getStateForPlacement(BlockPlaceContext context) {
      return (BlockState)this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
   }

   protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
      return this.shapes.get(state.getValue(FACING));
   }

   protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
      return !player.getMainHandItem().isEmpty() ? InteractionResult.PASS : useEmptyHand(level, pos, player);
   }

   public static InteractionResult useEmptyHand(Level level, BlockPos pos, Player player) {
      if (player.isShiftKeyDown()) {
         if (level.isClientSide()) {
            ClientHooks.openKeyModes(pos);
         }

         return InteractionResult.sidedSuccess(level.isClientSide());
      } else {
         return start(level, pos, player);
      }
   }

   private static InteractionResult start(Level level, BlockPos pos, Player player) {
      if (level.isClientSide()) {
         ClientHooks.startTyping(pos);
         return InteractionResult.SUCCESS;
      } else {
         ConsoleBlock block = at(level, pos);
         if (block != null && player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof ConsoleBlockEntity be) {
            ServerPlayer other = be.tryOccupy(serverPlayer);
            if (other != null) {
               player.displayClientMessage(
                  Component.translatable("message.wiremod." + block.messagePrefix() + "_busy", new Object[]{other.getDisplayName()})
                     .withStyle(ChatFormatting.RED),
                  true
               );
               PacketDistributor.sendToPlayer(serverPlayer, new WirePayloads.TypewriterKick(pos), new CustomPacketPayload[0]);
            } else {
               player.displayClientMessage(Component.translatable("message.wiremod." + block.messagePrefix() + "_start").withStyle(ChatFormatting.AQUA), true);
            }
         }

         return InteractionResult.CONSUME;
      }
   }

   @Nullable
   public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
      return new ConsoleBlockEntity(pos, state);
   }

   @Nullable
   @SuppressWarnings("unchecked")
   public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
      if (level.isClientSide() || type != ModBlockEntities.CONSOLE.get()) {
         return null;
      }
      return (BlockEntityTicker<T>) (BlockEntityTicker<ConsoleBlockEntity>) (l, p, s, be) -> be.serverTick();
   }
}
