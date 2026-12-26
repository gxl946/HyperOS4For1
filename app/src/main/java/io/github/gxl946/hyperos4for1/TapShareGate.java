package io.github.gxl946.hyperos4for1;

import android.content.Context;

/** Runtime gate for the HyperOS 4 tap-share / 碰一碰 feature toggle. */
final class TapShareGate {
    private TapShareGate() {}

    static boolean enabled(Context ctx) {
        if (ctx == null) ctx = appContext();
        return Config.getBool(ctx, Config.KEY_TAP_SHARE, true);
    }

    static Context appContext() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Context) return (Context) app;
        } catch (Throwable ignored) {}
        return null;
    }
}