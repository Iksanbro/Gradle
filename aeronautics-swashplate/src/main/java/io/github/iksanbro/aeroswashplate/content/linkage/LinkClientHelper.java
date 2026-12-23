package io.github.iksanbro.aeroswashplate.content.linkage;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.UUID;

/**
 * Client side only: smooth render poses of sub-levels.
 */
public final class LinkClientHelper {
    private LinkClientHelper() {
    }

    /**
     * @return how far the frame being drawn is between the last tick and this one, 0..1
     */
    public static float partialTicks() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
    }

    public static Vector3d toWorld(final BlockPos blockPos, final Vector3dc local) {
        final ClientSubLevel subLevel = Sable.HELPER.getContainingClient(blockPos);
        return subLevel != null ? subLevel.renderPose().transformPosition(local, new Vector3d()) : new Vector3d(local);
    }

    public static Quaterniondc orientationAt(final BlockPos blockPos) {
        final ClientSubLevel subLevel = Sable.HELPER.getContainingClient(blockPos);
        return subLevel != null ? subLevel.renderPose().orientation() : new Quaterniond();
    }

    /**
     * @return render orientations of the frame {@code bodyPos} is in and of the sub-level {@code rotor}, or
     * {@code null} if the rotor is not there
     */
    public static Quaterniondc @Nullable [] orientations(final BlockPos bodyPos, final UUID rotor) {
        final SubLevelContainer container = Minecraft.getInstance().level != null
                ? SubLevelContainer.getContainer(Minecraft.getInstance().level) : null;
        final SubLevel rotorSubLevel = container != null ? container.getSubLevel(rotor) : null;
        if (!(rotorSubLevel instanceof final ClientSubLevel clientRotor)) {
            return null;
        }
        return new Quaterniondc[]{orientationAt(bodyPos), clientRotor.renderPose().orientation()};
    }
}
