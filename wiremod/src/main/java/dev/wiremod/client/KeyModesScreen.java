package dev.wiremod.client;

import dev.wiremod.content.ConsoleBlock;
import dev.wiremod.content.ConsoleBlockEntity;
import dev.wiremod.content.KeyNames;
import dev.wiremod.network.WirePayloads;
import it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import it.unimi.dsi.fastutil.ints.IntBidirectionalIterator;
import it.unimi.dsi.fastutil.ints.IntSortedSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.PacketDistributor;

public class KeyModesScreen extends Screen {
   private static final int CELL_W = 140;
   private static final int CELL_H = 24;
   private static final int LABEL_W = 52;
   private final BlockPos pos;
   private final List<KeyModesScreen.Row> rows = new ArrayList<>();
   private IntSortedSet shown = new IntAVLTreeSet();
   private int top;

   public KeyModesScreen(BlockPos pos) {
      super(Component.translatable("screen.wiremod.key_modes"));
      this.pos = pos;
   }

   protected void init() {
      this.rows.clear();
      this.top = 61;
      IntSortedSet keys = this.minecraft != null && this.minecraft.level != null ? ConsoleClient.connectedChannels(this.minecraft.level, this.pos) : null;
      this.shown = (IntSortedSet)(keys != null ? keys : new IntAVLTreeSet());
      int count = keys == null ? 0 : keys.size();
      int cols = Math.max(1, Math.min(4, Math.min(count, (this.width - 20) / 140)));
      int perCol = Math.max(1, (count + cols - 1) / cols);
      int left = (this.width - cols * 140) / 2;
      int i = 0;
      if (keys != null) {
         for (IntBidirectionalIterator bottom = keys.iterator(); bottom.hasNext(); i++) {
            int key = (Integer)bottom.next();
            int col = i / perCol;
            int row = i % perCol;
            int x = left + col * 140;
            int y = this.top + row * 24;
            Button button = (Button)this.addRenderableWidget(Button.builder(this.modeLabel(key), b -> this.toggle(key)).bounds(x + 52, y, 80, 20).build());
            button.active = !KeyNames.isPadAxis(key);
            this.rows.add(new KeyModesScreen.Row(key, button, x + 26, y + 6));
         }
      }

      int bottom = this.top + perCol * 24 + 8;
      this.addRenderableWidget(
         Button.builder(CommonComponents.GUI_DONE, b -> this.onClose()).bounds(this.width / 2 - 60, Math.min(bottom, this.height - 28), 120, 20).build()
      );
   }

   private void toggle(int key) {
      ConsoleBlockEntity be = this.typewriter();
      if (be != null) {
         PacketDistributor.sendToServer(new WirePayloads.SetKeyMode(this.pos, key, !be.isLever(key)), new CustomPacketPayload[0]);
      }
   }

   private Component modeLabel(int key) {
      ConsoleBlockEntity be = this.typewriter();
      boolean lever = be != null && be.isLever(key);
      if (KeyNames.isPadAxis(key)) {
         return Component.translatable("screen.wiremod.mode_deflection");
      } else {
         String name;
         if (KeyNames.isMove(key)) {
            name = lever ? "screen.wiremod.mode_stick" : "screen.wiremod.mode_speed";
         } else {
            name = lever ? "screen.wiremod.mode_lever" : "screen.wiremod.mode_button";
         }

         return Component.translatable(name).withStyle(lever ? ChatFormatting.GREEN : ChatFormatting.WHITE);
      }
   }

   private ConsoleBlockEntity typewriter() {
      return this.minecraft != null && this.minecraft.level != null ? ConsoleBlockEntity.at(this.minecraft.level, this.pos) : null;
   }

   public void tick() {
      if (this.minecraft != null
         && this.minecraft.level != null
         && this.minecraft.player != null
         && ConsoleBlock.is(this.minecraft.level, this.pos)
         && this.minecraft.player.canInteractWithBlock(this.pos, 2.0)) {
         if (!ConsoleClient.connectedChannels(this.minecraft.level, this.pos).equals(this.shown)) {
            this.rebuildWidgets();
         } else {
            for (KeyModesScreen.Row row : this.rows) {
               row.button().setMessage(this.modeLabel(row.key()));
            }
         }
      } else {
         this.onClose();
      }
   }

   public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
      super.render(g, mouseX, mouseY, partialTick);
      g.drawCenteredString(this.font, this.title, this.width / 2, 10, 16766720);
      g.drawCenteredString(this.font, Component.translatable("screen.wiremod.key_modes_button"), this.width / 2, 24, 11184810);
      g.drawCenteredString(this.font, Component.translatable("screen.wiremod.key_modes_lever"), this.width / 2, 35, 11184810);
      g.drawCenteredString(this.font, Component.translatable("screen.wiremod.key_modes_move"), this.width / 2, 46, 11184810);
      if (this.rows.isEmpty()) {
         g.drawCenteredString(this.font, Component.translatable("screen.wiremod.key_modes_empty"), this.width / 2, this.top + 6, 16744576);
      }

      for (KeyModesScreen.Row row : this.rows) {
         g.drawCenteredString(this.font, KeyNames.component(row.key()), row.labelX(), row.labelY(), 16777215);
      }
   }

   public boolean isPauseScreen() {
      return false;
   }

   private static record Row(int key, Button button, int labelX, int labelY) {
   }
}
