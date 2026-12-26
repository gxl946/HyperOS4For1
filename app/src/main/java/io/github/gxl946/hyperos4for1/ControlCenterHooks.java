package io.github.gxl946.hyperos4for1;

import android.util.Log;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedModule;

final class ControlCenterHooks {
    private static final WeakHashMap<ClassLoader, Boolean> PLUGIN_HOOKED = new WeakHashMap<>();

    private ControlCenterHooks() {}

    static void init(XposedModule mod, ClassLoader cl) {
        // Legacy QS path (used when the old quick settings panel is active).
        try {
            Class<?> container = Class.forName("com.android.systemui.qs.MiuiQSContainer", false, cl);
            Xp.after(mod, container, "addQSContent", 0, "hos4-qs-content", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    ControlCenterGlass.install(thisObj);
                }
            });
        } catch (Throwable t) { Log.e(Xp.TAG, "ControlCenterHooks container init", t); }

        try {
            Class<?> tileBase = Class.forName("com.android.systemui.qs.tileimpl.MiuiQSTileBaseView", false, cl);
            Xp.after(mod, tileBase, "handleStateChanged", 1, "hos4-qs-tile-glow", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (thisObj instanceof View) TileGlow.pulse((View) thisObj);
                }
            });
        } catch (Throwable t) { Log.e(Xp.TAG, "ControlCenterHooks tileBase init", t); }

        try {
            Class<?> tileImpl = Class.forName("com.android.systemui.qs.tileimpl.QSTileViewImpl", false, cl);
            Xp.after(mod, tileImpl, "handleStateChanged", 1, "hos4-qs-tile-glow2", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (thisObj instanceof View) TileGlow.pulse((View) thisObj);
                }
            });
        } catch (Throwable t) { Log.e(Xp.TAG, "ControlCenterHooks tileImpl init", t); }

        // HyperOS 1's real control center is loaded as a plugin (miui.systemui.plugin).
        try {
            Class<?> manager = Class.forName("com.android.systemui.ControlCenterPluginManager", false, cl);
            Xp.after(mod, manager, "onPluginConnected", 2, "hos4-cc-plugin-connect", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (args == null || args.isEmpty()) return;
                    Object plugin = args.get(0);
                    if (plugin == null) return;
                    hookPlugin(mod, plugin.getClass().getClassLoader());
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ControlCenterHooks plugin manager init", t);
        }
    }

    private static synchronized void hookPlugin(final XposedModule mod, ClassLoader pcl) {
        if (pcl == null || PLUGIN_HOOKED.containsKey(pcl)) return;
        PLUGIN_HOOKED.put(pcl, Boolean.TRUE);
        Log.i(Xp.TAG, "hooking control center plugin classloader");

        try {
            Class<?> windowView = Class.forName("miui.systemui.controlcenter.windowview.ControlCenterWindowViewImpl", false, pcl);
            Xp.AfterAction installWindow = new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    ControlCenterGlass.installWindow(thisObj);
                }
            };
            Xp.after(mod, windowView, "onFinishInflate", 0, "hos4-cc-plugin-window-inflate", installWindow);
            Xp.after(mod, windowView, "onAttachedToWindow", 0, "hos4-cc-plugin-window-attach", installWindow);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ControlCenterHooks plugin window init", t);
        }

        hookTileClass(mod, pcl, "miui.systemui.controlcenter.qs.tileview.QSTileItemView", "qs-tile");
        hookTileClass(mod, pcl, "miui.systemui.controlcenter.qs.tileview.QSCardItemView", "qs-card");
    }

    private static void hookTileClass(XposedModule mod, ClassLoader pcl, String className, final String tag) {
        try {
            Class<?> cls = Class.forName(className, false, pcl);
            Xp.after(mod, cls, "onFinishInflate", 0, "hos4-cc-" + tag + "-inflate", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    ControlCenterGlass.decorateTile(thisObj);
                }
            });
            Xp.before(mod, cls, "onTouchEvent", 1, "hos4-cc-" + tag + "-touch", new Xp.BeforeAction() {
                @Override public void run(Object thisObj, List<Object> args) {
                    if (args == null || args.isEmpty() || !(args.get(0) instanceof MotionEvent)) return;
                    MotionEvent ev = (MotionEvent) args.get(0);
                    if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        ControlCenterGlass.pulseTile(thisObj);
                    }
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ControlCenterHooks plugin tile init " + className, t);
        }
    }
}
