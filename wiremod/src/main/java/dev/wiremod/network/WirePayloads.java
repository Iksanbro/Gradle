package dev.wiremod.network;

import dev.wiremod.WireMod;
import dev.wiremod.client.ClientHooks;
import dev.wiremod.content.ConsoleBlockEntity;
import dev.wiremod.content.WireItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.jetbrains.annotations.Nullable;

public final class WirePayloads {
   private WirePayloads() {
   }

   public static void register(RegisterPayloadHandlersEvent event) {
      PayloadRegistrar registrar = event.registrar("1");
      registrar.playToServer(ModePayload.TYPE, ModePayload.STREAM_CODEC, ModePayload::handle);
      registrar.playToServer(WirePayloads.TypewriterKey.TYPE, WirePayloads.TypewriterKey.STREAM_CODEC, (p, ctx) -> {
         ConsoleBlockEntity be = typewriter(ctx, p.pos());
         if (be != null) {
            be.setKey(ctx.player(), p.key(), p.down());
         }
      });
      registrar.playToServer(WirePayloads.TypewriterMouse.TYPE, WirePayloads.TypewriterMouse.STREAM_CODEC, (p, ctx) -> {
         ConsoleBlockEntity be = typewriter(ctx, p.pos());
         if (be != null) {
            be.mouseMove(ctx.player(), p.dx(), p.dy(), p.speedX(), p.speedY());
         }
      });
      registrar.playToServer(WirePayloads.GamepadAxes.TYPE, WirePayloads.GamepadAxes.STREAM_CODEC, (p, ctx) -> {
         ConsoleBlockEntity be = typewriter(ctx, p.pos());
         if (be != null) {
            be.padAxes(ctx.player(), p.levels());
         }
      });
      registrar.playToServer(WirePayloads.TypewriterStop.TYPE, WirePayloads.TypewriterStop.STREAM_CODEC, (p, ctx) -> {
         ConsoleBlockEntity be = typewriter(ctx, p.pos());
         if (be != null) {
            be.stopUsing(ctx.player());
         }
      });
      registrar.playToServer(WirePayloads.SelectChannel.TYPE, WirePayloads.SelectChannel.STREAM_CODEC, (p, ctx) -> {
         Player player = ctx.player();
         if (player.level() instanceof ServerLevel level && level.isLoaded(p.pos()) && player.canInteractWithBlock(p.pos(), 1.0)) {
            WireItem.selectConsoleChannel(level, player, p.pos(), p.face(), p.key());
         }
      });
      registrar.playToServer(WirePayloads.SetKeyMode.TYPE, WirePayloads.SetKeyMode.STREAM_CODEC, (p, ctx) -> {
         ConsoleBlockEntity be = typewriter(ctx, p.pos());
         if (be != null && ctx.player().canInteractWithBlock(p.pos(), 1.0)) {
            be.setMode(p.key(), p.lever());
         }
      });
      registrar.playToClient(WirePayloads.ConsoleMoved.TYPE, WirePayloads.ConsoleMoved.STREAM_CODEC, (p, ctx) -> ClientHooks.consoleMoved(p.from(), p.to()));
      registrar.playToClient(WirePayloads.TypewriterKick.TYPE, WirePayloads.TypewriterKick.STREAM_CODEC, (p, ctx) -> ClientHooks.typewriterKicked(p.pos()));
   }

   @Nullable
   private static ConsoleBlockEntity typewriter(IPayloadContext ctx, BlockPos pos) {
      Player player = ctx.player();
      return player.level().isLoaded(pos) ? ConsoleBlockEntity.at(player.level(), pos) : null;
   }

   public static record ConsoleMoved(BlockPos from, BlockPos to) implements CustomPacketPayload {
      public static final Type<WirePayloads.ConsoleMoved> TYPE = new Type(WireMod.id("console_moved"));
      public static final StreamCodec<ByteBuf, WirePayloads.ConsoleMoved> STREAM_CODEC = StreamCodec.composite(
         BlockPos.STREAM_CODEC, WirePayloads.ConsoleMoved::from, BlockPos.STREAM_CODEC, WirePayloads.ConsoleMoved::to, WirePayloads.ConsoleMoved::new
      );

      public Type<WirePayloads.ConsoleMoved> type() {
         return TYPE;
      }
   }

   public static record GamepadAxes(BlockPos pos, byte[] levels) implements CustomPacketPayload {
      public static final Type<WirePayloads.GamepadAxes> TYPE = new Type(WireMod.id("gamepad_axes"));
      public static final StreamCodec<ByteBuf, WirePayloads.GamepadAxes> STREAM_CODEC = StreamCodec.composite(
         BlockPos.STREAM_CODEC, WirePayloads.GamepadAxes::pos, ByteBufCodecs.BYTE_ARRAY, WirePayloads.GamepadAxes::levels, WirePayloads.GamepadAxes::new
      );

      public Type<WirePayloads.GamepadAxes> type() {
         return TYPE;
      }
   }

   public static record SelectChannel(BlockPos pos, Direction face, int key) implements CustomPacketPayload {
      public static final Type<WirePayloads.SelectChannel> TYPE = new Type(WireMod.id("select_channel"));
      public static final StreamCodec<ByteBuf, WirePayloads.SelectChannel> STREAM_CODEC = StreamCodec.composite(
         BlockPos.STREAM_CODEC,
         WirePayloads.SelectChannel::pos,
         Direction.STREAM_CODEC,
         WirePayloads.SelectChannel::face,
         ByteBufCodecs.VAR_INT,
         WirePayloads.SelectChannel::key,
         WirePayloads.SelectChannel::new
      );

      public Type<WirePayloads.SelectChannel> type() {
         return TYPE;
      }
   }

   public static record SetKeyMode(BlockPos pos, int key, boolean lever) implements CustomPacketPayload {
      public static final Type<WirePayloads.SetKeyMode> TYPE = new Type(WireMod.id("set_key_mode"));
      public static final StreamCodec<ByteBuf, WirePayloads.SetKeyMode> STREAM_CODEC = StreamCodec.composite(
         BlockPos.STREAM_CODEC,
         WirePayloads.SetKeyMode::pos,
         ByteBufCodecs.VAR_INT,
         WirePayloads.SetKeyMode::key,
         ByteBufCodecs.BOOL,
         WirePayloads.SetKeyMode::lever,
         WirePayloads.SetKeyMode::new
      );

      public Type<WirePayloads.SetKeyMode> type() {
         return TYPE;
      }
   }

   public static record TypewriterKey(BlockPos pos, int key, boolean down) implements CustomPacketPayload {
      public static final Type<WirePayloads.TypewriterKey> TYPE = new Type(WireMod.id("typewriter_key"));
      public static final StreamCodec<ByteBuf, WirePayloads.TypewriterKey> STREAM_CODEC = StreamCodec.composite(
         BlockPos.STREAM_CODEC,
         WirePayloads.TypewriterKey::pos,
         ByteBufCodecs.VAR_INT,
         WirePayloads.TypewriterKey::key,
         ByteBufCodecs.BOOL,
         WirePayloads.TypewriterKey::down,
         WirePayloads.TypewriterKey::new
      );

      public Type<WirePayloads.TypewriterKey> type() {
         return TYPE;
      }
   }

   public static record TypewriterKick(BlockPos pos) implements CustomPacketPayload {
      public static final Type<WirePayloads.TypewriterKick> TYPE = new Type(WireMod.id("typewriter_kick"));
      public static final StreamCodec<ByteBuf, WirePayloads.TypewriterKick> STREAM_CODEC = BlockPos.STREAM_CODEC
         .map(WirePayloads.TypewriterKick::new, WirePayloads.TypewriterKick::pos);

      public Type<WirePayloads.TypewriterKick> type() {
         return TYPE;
      }
   }

   public static record TypewriterMouse(BlockPos pos, float dx, float dy, int speedX, int speedY) implements CustomPacketPayload {
      public static final Type<WirePayloads.TypewriterMouse> TYPE = new Type(WireMod.id("typewriter_mouse"));
      public static final StreamCodec<ByteBuf, WirePayloads.TypewriterMouse> STREAM_CODEC = StreamCodec.composite(
         BlockPos.STREAM_CODEC,
         WirePayloads.TypewriterMouse::pos,
         ByteBufCodecs.FLOAT,
         WirePayloads.TypewriterMouse::dx,
         ByteBufCodecs.FLOAT,
         WirePayloads.TypewriterMouse::dy,
         ByteBufCodecs.VAR_INT,
         WirePayloads.TypewriterMouse::speedX,
         ByteBufCodecs.VAR_INT,
         WirePayloads.TypewriterMouse::speedY,
         WirePayloads.TypewriterMouse::new
      );

      public Type<WirePayloads.TypewriterMouse> type() {
         return TYPE;
      }
   }

   public static record TypewriterStop(BlockPos pos) implements CustomPacketPayload {
      public static final Type<WirePayloads.TypewriterStop> TYPE = new Type(WireMod.id("typewriter_stop"));
      public static final StreamCodec<ByteBuf, WirePayloads.TypewriterStop> STREAM_CODEC = BlockPos.STREAM_CODEC
         .map(WirePayloads.TypewriterStop::new, WirePayloads.TypewriterStop::pos);

      public Type<WirePayloads.TypewriterStop> type() {
         return TYPE;
      }
   }
}
