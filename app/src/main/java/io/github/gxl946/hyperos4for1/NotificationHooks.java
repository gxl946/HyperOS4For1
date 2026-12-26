package io.github.gxl946.hyperos4for1;

import android.util.Log;
import android.view.View;

import java.util.List;

import io.github.libxposed.api.XposedModule;

final class NotificationHooks {
    private NotificationHooks() {}

    static void init(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> rowBase = Class.forName("com.android.systemui.statusbar.notification.row.MiuiAnimatedNotificationRowBase", false, cl);
            Xp.after(mod, rowBase, "onAttachedToWindow", 0, "hos4-notif-attach", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (thisObj instanceof View) NotificationGlass.attach((View) thisObj);
                }
            });
            Xp.before(mod, rowBase, "onDetachedFromWindow", 0, "hos4-notif-detach", new Xp.BeforeAction() {
                @Override public void run(Object thisObj, List<Object> args) {
                    if (thisObj instanceof View) NotificationGlass.detach((View) thisObj);
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "NotificationHooks init", t);
        }
    }
}
