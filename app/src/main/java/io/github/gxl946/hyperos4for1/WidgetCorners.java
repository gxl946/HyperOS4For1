package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.util.Log;
import android.view.View;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;

/**
 * HyperOS 4 launcher widget rounding: drop the 2x1 capsule special cases and use the
 * standard 20dp enforced radius for every widget.
 */
final class WidgetCorners {
    private WidgetCorners() {}

    private static volatile Method sEnforcedRadius;

    static void init(XposedModule mod, ClassLoader cl) {
        try {
            final Class<?> rce = Class.forName("com.miui.home.launcher.widget.RoundedCornerEnforcement", false, cl);
            sEnforcedRadius = Xp.findMethod(rce, "computeEnforcedRadius", 1);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "WidgetCorners RoundedCornerEnforcement", t);
        }

        hook(mod, cl, "com.miui.home.launcher.LauncherAppWidgetHostView", "hos4-widget-corners-host");
        hook(mod, cl, "com.miui.home.launcher.maml.MaMlHostView", "hos4-widget-corners-maml");
    }

    private static void hook(XposedModule mod, ClassLoader cl, String className, String id) {
        try {
            Class<?> c = Class.forName(className, false, cl);
            Xp.around(mod, c, "computeRoundedCornerRadius", 1, id, (chain, thisObj, args) -> {
                if (thisObj instanceof View) {
                    Context ctx = ((View) thisObj).getContext();
                    if (ctx != null && !Config.getBool(ctx, Config.KEY_WIDGET_CORNERS, true)) {
                        return chain.proceed();
                    }
                    float r = enforcedRadius(ctx);
                    if (r > 0f) return Float.valueOf(r);
                }
                return chain.proceed();
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "WidgetCorners hook " + className, t);
        }
    }

    private static float enforcedRadius(Context ctx) {
        Method m = sEnforcedRadius;
        if (m != null && ctx != null) {
            try {
                Object v = m.invoke(null, ctx);
                if (v instanceof Float) return ((Float) v).floatValue();
            } catch (Throwable t) {
                Log.e(Xp.TAG, "WidgetCorners enforcedRadius", t);
            }
        }
        if (ctx == null) return 0f;
        return 20f * ctx.getResources().getDisplayMetrics().density;
    }
}