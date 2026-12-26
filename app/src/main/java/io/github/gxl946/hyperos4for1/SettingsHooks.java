package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;

import io.github.libxposed.api.XposedModule;

final class SettingsHooks {
    private static final String PREF_KEY = "hyperos4_soft_glass";

    private SettingsHooks() {}

    static void init(XposedModule mod, final ClassLoader cl) {
        try {
            Class<?> cls = Class.forName("com.android.settings.AodAndLockScreenSettings", false, cl);
            Xp.after(mod, cls, "onCreate", 1, "hos4-settings-aod", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    inject(thisObj, cl);
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "SettingsHooks init", t);
        }
    }

    private static void inject(Object fragment, ClassLoader cl) {
        try {
            Context ctx = null;
            Object act = Xp.call(fragment, "getActivity", null);
            if (act instanceof Context) ctx = (Context) act;
            if (ctx == null) {
                Object c = Xp.call(fragment, "getContext", null);
                if (c instanceof Context) ctx = (Context) c;
            }
            if (ctx == null) return;

            Object screen = Xp.call(fragment, "getPreferenceScreen", null);
            if (screen == null) return;

            Class<?> prefGroup = Class.forName("androidx.preference.PreferenceGroup", false, cl);
            Class<?> prefCls = Class.forName("androidx.preference.Preference", false, cl);
            Method find = prefGroup.getMethod("findPreference", CharSequence.class);
            if (find.invoke(screen, PREF_KEY) != null) return;

            Object category = find.invoke(screen, "aod_settings_category");
            Object target = category != null ? category : screen;

            Class<?> cbCls = Class.forName("androidx.preference.CheckBoxPreference", false, cl);
            Constructor<?> ctor = cbCls.getConstructor(Context.class);
            final Object pref = ctor.newInstance(ctx);

            prefCls.getMethod("setTitle", CharSequence.class).invoke(pref, "HyperOS 4 柔光玻璃");
            prefCls.getMethod("setSummary", CharSequence.class).invoke(pref,
                    "为控制中心、锁屏时钟、通知与息屏显示启用柔光玻璃效果");
            prefCls.getMethod("setKey", String.class).invoke(pref, PREF_KEY);
            prefCls.getMethod("setPersistent", boolean.class).invoke(pref, false);
            Xp.findMethod(cbCls, "setChecked", 1).invoke(pref, Config.getBool(ctx, Config.KEY_GLASS, true));

            final Context appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
            Class<?> listenerCls = Class.forName("androidx.preference.Preference$OnPreferenceChangeListener", false, cl);
            Object listener = Proxy.newProxyInstance(cl, new Class<?>[]{listenerCls}, new InvocationHandler() {
                @Override public Object invoke(Object proxy, Method method, Object[] args) {
                    String n = method.getName();
                    if ("onPreferenceChange".equals(n)) {
                        boolean value = args != null && args.length >= 2 && args[1] instanceof Boolean && (Boolean) args[1];
                        Config.setBool(appCtx, Config.KEY_GLASS, value);
                        Log.i(Xp.TAG, "settings master switch -> " + value);
                        return Boolean.TRUE;
                    }
                    if ("toString".equals(n)) return "HyperOS4GlassPreferenceListener";
                    if ("hashCode".equals(n)) return System.identityHashCode(proxy);
                    if ("equals".equals(n)) return proxy == (args == null ? null : args[0]);
                    return null;
                }
            });
            prefCls.getMethod("setOnPreferenceChangeListener",
                    Class.forName("androidx.preference.Preference$OnPreferenceChangeListener", false, cl)).invoke(pref, listener);

            Method add = prefGroup.getMethod("addPreference", prefCls);
            add.invoke(target, pref);
            Log.i(Xp.TAG, "injected HyperOS4 soft glass preference into " + target.getClass().getSimpleName());
        } catch (Throwable t) {
            Log.e(Xp.TAG, "SettingsHooks.inject failed", t);
        }
    }
}
