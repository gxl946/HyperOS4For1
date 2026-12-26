package io.github.gxl946.hyperos4for1;

import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedInterface.Chain;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedModule;

/** Small reflection + libxposed helpers. */
public final class Xp {
    public static final String TAG = "HyperOS4For1";

    public interface AfterAction {
        void run(Object thisObj, Object result, List<Object> args) throws Throwable;
    }

    public interface BeforeAction {
        void run(Object thisObj, List<Object> args) throws Throwable;
    }

    public interface ReplaceAction {
        Object run(Object thisObj, List<Object> args) throws Throwable;
    }

    public interface AroundAction {
        Object run(Chain chain, Object thisObj, List<Object> args) throws Throwable;
    }

    private Xp() {}

    public static Method findMethod(Class<?> clazz, String name, int paramCount) {
        if (clazz == null) return null;
        for (Class<?> k = clazz; k != null && k != Object.class; k = k.getSuperclass()) {
            Method[] methods;
            try { methods = k.getDeclaredMethods(); } catch (Throwable t) { continue; }
            for (Method m : methods) {
                if (m.getName().equals(name) && m.getParameterCount() == paramCount) {
                    try { m.setAccessible(true); } catch (Throwable ignored) {}
                    return m;
                }
            }
        }
        return null;
    }

    public static Field findField(Class<?> clazz, String name) {
        if (clazz == null) return null;
        for (Class<?> k = clazz; k != null && k != Object.class; k = k.getSuperclass()) {
            try {
                Field f = k.getDeclaredField(name);
                try { f.setAccessible(true); } catch (Throwable ignored) {}
                return f;
            } catch (NoSuchFieldException ignored) {}
        }
        return null;
    }

    public static Object getField(Object obj, String name) {
        if (obj == null) return null;
        Field f = findField(obj.getClass(), name);
        if (f == null) return null;
        try { return f.get(obj); } catch (Throwable ignored) { return null; }
    }

    public static boolean setField(Object obj, String name, Object value) {
        if (obj == null) return false;
        Field f = findField(obj.getClass(), name);
        if (f == null) return false;
        try { f.set(obj, value); return true; } catch (Throwable ignored) { return false; }
    }

    public static boolean setIntField(Object obj, String name, int value) {
        if (obj == null) return false;
        Field f = findField(obj.getClass(), name);
        if (f == null) return false;
        try { f.setInt(obj, value); return true; } catch (Throwable ignored) { return false; }
    }

    public static Object call(Object obj, String name, Class<?>[] types, Object... args) {
        if (obj == null) return null;
        Class<?>[] pts = types == null ? new Class<?>[0] : types;
        Method m = null;
        for (Class<?> k = obj.getClass(); k != null && k != Object.class && m == null; k = k.getSuperclass()) {
            try { m = k.getMethod(name, pts); } catch (Throwable ignored) {}
            if (m == null) {
                try { m = k.getDeclaredMethod(name, pts); } catch (Throwable ignored) {}
            }
        }
        if (m == null) return null;
        try { m.setAccessible(true); } catch (Throwable ignored) {}
        try { return m.invoke(obj, args); } catch (Throwable ignored) { return null; }
    }

    public static void after(XposedModule module, Class<?> clazz, String methodName, int paramCount, String id, AfterAction action) {
        Method m = findMethod(clazz, methodName, paramCount);
        if (m == null) {
            Log.w(TAG, "missing hook target: " + clazz.getName() + "." + methodName + "/" + paramCount);
            return;
        }
        try {
            module.hook(m).setId(id).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                try { action.run(chain.getThisObject(), result, chain.getArgs()); }
                catch (Throwable t) { Log.e(TAG, "after " + id + " failed", t); }
                return result;
            });
            Log.i(TAG, "hooked " + id);
        } catch (Throwable t) {
            Log.e(TAG, "hook failed: " + id, t);
        }
    }

    public static void replace(XposedModule module, Class<?> clazz, String methodName, int paramCount, String id, ReplaceAction action) {
        Method m = findMethod(clazz, methodName, paramCount);
        if (m == null) {
            Log.w(TAG, "missing hook target: " + clazz.getName() + "." + methodName + "/" + paramCount);
            return;
        }
        try {
            module.hook(m).setId(id).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                try { return action.run(chain.getThisObject(), chain.getArgs()); }
                catch (Throwable t) {
                    Log.e(TAG, "replace " + id + " failed", t);
                    return null;
                }
            });
            Log.i(TAG, "hooked " + id);
        } catch (Throwable t) {
            Log.e(TAG, "hook failed: " + id, t);
        }
    }

    public static void around(XposedModule module, Class<?> clazz, String methodName, int paramCount, String id, AroundAction action) {
        Method m = findMethod(clazz, methodName, paramCount);
        if (m == null) {
            Log.w(TAG, "missing hook target: " + clazz.getName() + "." + methodName + "/" + paramCount);
            return;
        }
        try {
            module.hook(m).setId(id).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                try { return action.run(chain, chain.getThisObject(), chain.getArgs()); }
                catch (Throwable t) {
                    Log.e(TAG, "around " + id + " failed", t);
                    return chain.proceed();
                }
            });
            Log.i(TAG, "hooked " + id);
        } catch (Throwable t) {
            Log.e(TAG, "hook failed: " + id, t);
        }
    }

    public static void before(XposedModule module, Class<?> clazz, String methodName, int paramCount, String id, BeforeAction action) {
        Method m = findMethod(clazz, methodName, paramCount);
        if (m == null) {
            Log.w(TAG, "missing hook target: " + clazz.getName() + "." + methodName + "/" + paramCount);
            return;
        }
        try {
            module.hook(m).setId(id).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                try { action.run(chain.getThisObject(), chain.getArgs()); }
                catch (Throwable t) { Log.e(TAG, "before " + id + " failed", t); }
                return chain.proceed();
            });
            Log.i(TAG, "hooked " + id);
        } catch (Throwable t) {
            Log.e(TAG, "hook failed: " + id, t);
        }
    }
}
