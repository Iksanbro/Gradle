package dev.wiremod.mixin.client;

import dev.wiremod.client.ConsoleClient;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({KeyboardHandler.class})
public abstract class KeyboardHandlerMixin {
   @Inject(
      method = {"keyPress"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void wiremod$typewriter(long window, int key, int scanCode, int action, int modifiers, CallbackInfo ci) {
      if (window == Minecraft.getInstance().getWindow().getWindow() && ConsoleClient.onKey(key, action)) {
         ci.cancel();
      }
   }
}
