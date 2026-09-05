package com.example.orepilot.compat.mixin;

import com.example.orepilot.OrePilot;
import com.example.orepilot.compat.ZetaModuleInitializationAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

@Mixin(targets = "org.violetmoon.zeta.module.ZetaModule", remap = false)
public abstract class ZetaModuleInitializationMixin implements ZetaModuleInitializationAccess {
    @Shadow
    public boolean enabled;

    @Unique
    private boolean orepilot$initializing = true;

    @Inject(method = "setEnabledAndManageSubscriptions", at = @At("HEAD"), cancellable = true, require = 1)
    private void orepilot$delayInitialSubscriptions(@Coerce Object zeta, boolean nowEnabled, CallbackInfo callback) {
        if (orepilot$initializing) {
            enabled = nowEnabled;
            callback.cancel();
        }
    }

    @Override
    public void orepilot$finishInitialSubscriptions(Object zeta) {
        orepilot$initializing = false;
        if (!enabled) {
            return;
        }

        try {
            Field playBusField = zeta.getClass().getField("playBus");
            Object playBus = playBusField.get(zeta);
            Method subscribe = playBus.getClass().getMethod("subscribe", Object.class);
            Object subscription = subscribe.invoke(playBus, getClass());
            subscribe.invoke(subscription, this);
        } catch (NoSuchFieldException | NoSuchMethodException | IllegalAccessException failure) {
            throw new IllegalStateException("OrePilot could not finalize legacy Zeta module subscriptions", failure);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause() == null ? failure : failure.getCause();
            throw new IllegalStateException(
                    "Legacy Zeta module subscription failed: " + cause.getClass().getSimpleName()
                            + ": " + cause.getMessage(),
                    cause
            );
        }
    }
}
