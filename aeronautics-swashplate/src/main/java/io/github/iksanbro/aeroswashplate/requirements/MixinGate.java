package io.github.iksanbro.aeroswashplate.requirements;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Leaves out the mixins of this mod if the mods they are for do not fit: the game would crash with them, before it can say why.
 */
public final class MixinGate implements IMixinConfigPlugin {
    private boolean open;

    @Override
    public void onLoad(final String mixinPackage) {
        final Requirements requirements = Requirements.get();
        this.open = mixinPackage.endsWith(".flight") ? requirements.fits(OtherMod.FLIGHT_CONTROL)
                : mixinPackage.endsWith(".gadgets") || mixinPackage.endsWith(".controllers") ? requirements.fits(OtherMod.GADGETS)
                : requirements.areMet();
    }

    @Override
    public boolean shouldApplyMixin(final String targetClassName, final String mixinClassName) {
        return this.open;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public void acceptTargets(final Set<String> myTargets, final Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(final String targetClassName, final ClassNode targetClass, final String mixinClassName, final IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(final String targetClassName, final ClassNode targetClass, final String mixinClassName, final IMixinInfo mixinInfo) {
    }
}
