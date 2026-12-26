package io.github.gxl946.hyperos4for1;

import android.util.Log;

import java.util.List;

import io.github.libxposed.api.XposedModule;

final class AodHooks {
    private AodHooks() {}

    static void init(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> aodView = Class.forName("com.miui.aod.AODView", false, cl);
            Xp.after(mod, aodView, "makeNormalPanel", 0, "hos4-aod-panel", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    AodGlow.install(thisObj);
                }
            });
            Xp.after(mod, aodView, "onAttachedToWindow", 0, "hos4-aod-attach", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    AodGlow.install(thisObj);
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "AodHooks init", t);
        }
    }
}
