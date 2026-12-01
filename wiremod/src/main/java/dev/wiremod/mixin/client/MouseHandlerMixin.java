package dev.wiremod.mixin.client;

import dev.wiremod.client.ConsoleClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({MouseHandler.class})
public abstract class MouseHandlerMixin {
   @Shadow
   private double accumulatedDX;
   @Shadow
   private double accumulatedDY;

   @Inject(
      method = {"onPress"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void wiremod$press(long window, int button, int action, int modifiers, CallbackInfo ci) {
      if (window == Minecraft.getInstance().getWindow().getWindow() && ConsoleClient.onMouseButton(button, action)) {
         ci.cancel();
      }
   }

   @Inject(
      method = {"onScroll"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void wiremod$scroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
      if (window == Minecraft.getInstance().getWindow().getWindow() && ConsoleClient.onScroll(xOffset, yOffset)) {
         ci.cancel();
      }
   }

   @Inject(
      method = {"turnPlayer"},
      at = {@At("HEAD")}
   )
   private void wiremod$move(double movementTime, CallbackInfo ci) {
      int locked = ConsoleClient.onMouseMove(this.accumulatedDX, this.accumulatedDY);
      if ((locked & 1) != 0) {
         this.accumulatedDX = 0.0;
      }

      if ((locked & 2) != 0) {
         this.accumulatedDY = 0.0;
      }
   }
}
