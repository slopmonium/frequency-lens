package net.blumonium.frequencylens.mixin;

import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Applies the hooks for an optional mod only when that mod is installed. Functional Storage is required,
 * so its hooks always apply. Every injection is optional ({@code defaultRequire: 0}): if a mod update
 * moves a hooked method, the lens no longer sees what it does instead of the game failing to start.
 */
public final class FrequencyLensMixinPlugin implements IMixinConfigPlugin {
    /** Hooks for Functional Storage are in here; those for other mods are in packages named after them. */
    private static final String REQUIRED_MOD = "fs";

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String group = mixinClassName.substring(FrequencyLensMixinPlugin.class.getPackageName().length() + 1);
        String mod = group.substring(0, group.indexOf('.'));
        return mod.equals(REQUIRED_MOD) || isLoaded(mod);
    }

    private static boolean isLoaded(String modId) {
        LoadingModList mods = FMLLoader.getLoadingModList();
        return mods != null && mods.getModFileById(modId) != null;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
