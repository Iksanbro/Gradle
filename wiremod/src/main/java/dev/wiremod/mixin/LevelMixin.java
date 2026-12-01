package dev.wiremod.mixin;

import dev.wiremod.network.WireIndex;
import dev.wiremod.network.WireLevelAccess;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin({Level.class})
public abstract class LevelMixin implements WireLevelAccess {
   @Unique
   @Nullable
   private WireIndex wiremod$index;

   @Override
   public WireIndex wiremod$getIndex() {
      WireIndex index = this.wiremod$index;
      if (index == null) {
         index = new WireIndex(!((Level) (Object) this).isClientSide());
         this.wiremod$index = index;
      }

      return index;
   }

   @Nullable
   @Override
   public WireIndex wiremod$peekIndex() {
      return this.wiremod$index;
   }
}
