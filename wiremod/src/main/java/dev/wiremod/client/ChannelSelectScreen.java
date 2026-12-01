package dev.wiremod.client;

import dev.wiremod.content.GamepadReceiverBlock;
import dev.wiremod.content.KeyNames;
import dev.wiremod.network.WirePayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.PacketDistributor;

public class ChannelSelectScreen extends Screen {
   private static final int[] MOVES = new int[]{1020, 1021, 1022, 1023};
   private final BlockPos pos;
   private final Direction face;
   private int pending = -1;
   private final boolean gamepad;
   private boolean[] heldAtOpen;
   private boolean padFound;

   public ChannelSelectScreen(BlockPos pos, Direction face) {
      super(Component.translatable("screen.wiremod.select_key"));
      this.pos = pos;
      this.face = face;
      Minecraft mc = Minecraft.getInstance();
      this.gamepad = mc.level != null && mc.level.getBlockState(pos).getBlock() instanceof GamepadReceiverBlock;
   }

   protected void init() {
      if (!this.gamepad) {
         int w = 64;
         int gap = 4;
         int x = (this.width - (MOVES.length * w + (MOVES.length - 1) * gap)) / 2;
         int y = this.height / 2 + 34;

         for (int channel : MOVES) {
            this.addRenderableWidget(Button.builder(KeyNames.component(channel), b -> this.select(channel)).bounds(x, y, w, 20).build());
            x += w + gap;
         }
      }
   }

   private void select(int channel) {
      if (this.pending < 0) {
         this.pending = channel;
      }
   }

   public void tick() {
      if (this.gamepad && this.pending < 0) {
         this.pollGamepad();
      }

      if (this.pending >= 0) {
         PacketDistributor.sendToServer(new WirePayloads.SelectChannel(this.pos, this.face, this.pending), new CustomPacketPayload[0]);
         this.onClose();
      }
   }

   private void pollGamepad() {
      GamepadInput.Snapshot pad = GamepadInput.poll();
      this.padFound = pad != null;
      if (pad != null) {
         boolean[] buttons = pad.buttons();
         if (this.heldAtOpen == null) {
            this.heldAtOpen = (boolean[])buttons.clone();
         } else {
            for (int i = 0; i < buttons.length; i++) {
               if (buttons[i] && !this.heldAtOpen[i]) {
                  this.select(1100 + i);
                  return;
               }

               this.heldAtOpen[i] = this.heldAtOpen[i] & buttons[i];
            }

            int[] levels = new int[KeyNames.PAD_AXES.length];
            GamepadInput.levels(pad, levels);
            int best = -1;

            for (int i = 0; i < levels.length; i++) {
               if (levels[i] >= 9 && (best < 0 || levels[i] > levels[best])) {
                  best = i;
               }
            }

            if (best >= 0) {
               this.select(KeyNames.PAD_AXES[best]);
            }
         }
      }
   }

   public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
      if (keyCode == 256) {
         this.onClose();
         return true;
      } else {
         if (!this.gamepad && KeyNames.isValid(keyCode)) {
            this.select(keyCode);
         }

         return true;
      }
   }

   public boolean mouseClicked(double mouseX, double mouseY, int button) {
      if (!super.mouseClicked(mouseX, mouseY, button) && !this.gamepad) {
         if (button >= 0 && button < 8) {
            this.select(1000 + button);
         }

         return true;
      } else {
         return true;
      }
   }

   public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
      if (this.gamepad) {
         return true;
      } else {
         if (scrollY != 0.0) {
            this.select(scrollY > 0.0 ? 1010 : 1011);
         } else if (scrollX != 0.0) {
            this.select(scrollX > 0.0 ? 1012 : 1013);
         }

         return true;
      }
   }

   public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
      super.render(g, mouseX, mouseY, partialTick);
      int cx = this.width / 2;
      int cy = this.height / 2;
      g.fill(cx - 160, cy - 30, cx + 160, cy + 60, -1072689136);
      g.drawCenteredString(this.font, this.title, cx, cy - 22, 16766720);
      if (this.gamepad) {
         g.drawCenteredString(this.font, Component.translatable("screen.wiremod.select_pad_hint"), cx, cy - 8, 13421772);
         if (!this.padFound) {
            g.drawCenteredString(this.font, Component.translatable("hud.wiremod.gamepad_missing"), cx, cy + 3, 16744576);
         }
      } else {
         g.drawCenteredString(this.font, Component.translatable("screen.wiremod.select_key_hint"), cx, cy - 8, 13421772);
         g.drawCenteredString(this.font, Component.translatable("screen.wiremod.select_key_wheel"), cx, cy + 3, 13421772);
      }

      g.drawCenteredString(this.font, Component.translatable("screen.wiremod.select_key_cancel"), cx, cy + 16, 8947848);
   }

   public boolean isPauseScreen() {
      return false;
   }
}
