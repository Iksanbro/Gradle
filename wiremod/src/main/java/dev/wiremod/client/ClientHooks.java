package dev.wiremod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public final class ClientHooks {
   private ClientHooks() {
   }

   public static void startTyping(BlockPos pos) {
      ConsoleClient.start(pos);
   }

   public static void consoleMoved(BlockPos from, BlockPos to) {
      ConsoleClient.moved(from, to);
   }

   public static void typewriterKicked(BlockPos pos) {
      ConsoleClient.kicked(pos);
   }

   public static void openKeyModes(BlockPos pos) {
      Minecraft.getInstance().setScreen(new KeyModesScreen(pos));
   }

   public static void openChannelSelect(BlockPos pos, Direction face) {
      Minecraft.getInstance().setScreen(new ChannelSelectScreen(pos, face));
   }
}
