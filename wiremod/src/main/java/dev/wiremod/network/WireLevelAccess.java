package dev.wiremod.network;

import org.jetbrains.annotations.Nullable;

public interface WireLevelAccess {
   WireIndex wiremod$getIndex();

   @Nullable
   WireIndex wiremod$peekIndex();
}
