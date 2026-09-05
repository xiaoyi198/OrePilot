package com.example.orepilot.compat;

import com.example.orepilot.OrePilot;
import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.fml.loading.moddiscovery.ModInfo;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

public final class OrePilotMixinPlugin implements IMixinConfigPlugin {
    private static final String AFFECTED_ZETA_VERSION = "1.0-24";
    private static final String AFFECTED_QUARK_VERSION = "4.0-460";

    private Boolean enableLegacyZetaFix;

    @Override
    public void onLoad(String mixinPackage) {
        // Version detection is deferred to shouldApplyMixin: the loading list may not be ready before this callback.
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (enableLegacyZetaFix == null) {
            enableLegacyZetaFix = hasExactVersion("zeta", AFFECTED_ZETA_VERSION)
                    && hasExactVersion("quark", AFFECTED_QUARK_VERSION);
            if (enableLegacyZetaFix) {
                OrePilot.LOGGER.warn(
                        "Applying the legacy Zeta {} initialization compatibility fix for Quark {}",
                        AFFECTED_ZETA_VERSION,
                        AFFECTED_QUARK_VERSION
                );
            }
        }
        return enableLegacyZetaFix;
    }

    private static boolean hasExactVersion(String modId, String expectedVersion) {
        LoadingModList loadingModList = LoadingModList.get();
        if (loadingModList == null) {
            return false;
        }
        for (ModInfo mod : loadingModList.getMods()) {
            if (modId.equals(mod.getModId())) {
                return expectedVersion.equals(mod.getVersion().toString());
            }
        }
        return false;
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
