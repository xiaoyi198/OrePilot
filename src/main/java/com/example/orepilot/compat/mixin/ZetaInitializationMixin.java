package com.example.orepilot.compat.mixin;

import com.example.orepilot.compat.ZetaModuleInitializationAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collection;

@Mixin(targets = "org.violetmoon.zeta.Zeta", remap = false)
public abstract class ZetaInitializationMixin {
    @Inject(method = "loadModules", at = @At("TAIL"), require = 1)
    private void orepilot$finishModuleSubscriptions(CallbackInfo callback) {
        Object zeta = this;
        try {
            Field modulesField = zeta.getClass().getField("modules");
            Object moduleManager = modulesField.get(zeta);
            Method getModules = moduleManager.getClass().getMethod("getModules");
            Object result = getModules.invoke(moduleManager);
            if (!(result instanceof Collection<?> modules)) {
                throw new IllegalStateException("Legacy Zeta returned a non-collection module list");
            }
            for (Object module : modules) {
                ((ZetaModuleInitializationAccess) module).orepilot$finishInitialSubscriptions(zeta);
            }
        } catch (NoSuchFieldException | NoSuchMethodException | IllegalAccessException failure) {
            throw new IllegalStateException("OrePilot could not access the legacy Zeta module manager", failure);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause() == null ? failure : failure.getCause();
            throw new IllegalStateException(
                    "Legacy Zeta module finalization failed: " + cause.getClass().getSimpleName()
                            + ": " + cause.getMessage(),
                    cause
            );
        }
    }
}
