package io.github.gxl946.hyperos4for1;

import android.util.Log;

import android.view.View;

import java.util.List;

import io.github.libxposed.api.XposedModule;

final class KeyguardHooks {
    private KeyguardHooks() {}

    static void init(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> clockSwitch = Class.forName("com.android.keyguard.KeyguardClockSwitch", false, cl);
            Xp.after(mod, clockSwitch, "onFinishInflate", 0, "hos4-clock-glass", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (thisObj instanceof View) ClockGlass.attach((View) thisObj);
                }
            });
        } catch (Throwable t) { Log.e(Xp.TAG, "KeyguardHooks clockSwitch init", t); }

        try {
            Class<?> clockView = Class.forName("com.android.keyguard.AnimatableClockView", false, cl);
            Xp.before(mod, clockView, "onDraw", 1, "hos4-clock-text-glow", new Xp.BeforeAction() {
                @Override public void run(Object thisObj, List<Object> args) {
                    ClockGlass.applyTextGlow(thisObj);
                }
            });
        } catch (Throwable t) { Log.e(Xp.TAG, "KeyguardHooks clockView init", t); }
    }
}
