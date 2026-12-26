package io.github.gxl946.hyperos4for1;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ComponentCallbacks;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.List;

import io.github.libxposed.api.XposedModule;

/**
 * K40 相册（com.miui.gallery）在打开分享面板时会调用 TapShareManager.unregisterSendCallback，
 * 把 mTapShareSendCallback 置空。这样互传在碰一碰时回调 onTapShareSendV2 后，TapShareManager
 * 主线程 Runnable 发现 mTapShareSendCallback == null 直接什么都不做，互传只能等文件信息超时
 * （fileCount 0 / 一碰传文件准备超时）。
 *
 * 这里把 TapShareManager.unregisterSendCallback 延后：打开分享面板时只摘掉 Activity 生命周期
 * 回调，保留 mTapShareSendCallback 和 TapShareConnectivity 的绑定，等分享面板关闭重新注册
 * （doRegisterSendCallback）时取消延后；若一直没重新注册，3 分钟后按原逻辑清理。
 */
final class GalleryTapHooks {
    private GalleryTapHooks() {}

    private static final long DEFER_CLEANUP_MS = 180000L;
    private static Handler sHandler;
    private static Object sPendingMgr;
    private static Object sPendingCallback;

    private static final Runnable sCleanup = new Runnable() {
        @Override public void run() {
            runDeferredUnregister();
        }
    };

    static void init(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> mgr = Class.forName("com.miui.mishare.tapshare.TapShareManager", false, cl);
            Xp.around(mod, mgr, "unregisterSendCallback", 2,
                    "hos4-gallery-tapshare-unregister", new Xp.AroundAction() {
                @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, List<Object> args) throws Throwable {
                    Context ctx = args != null && !args.isEmpty() && args.get(0) instanceof Activity
                            ? ((Activity) args.get(0)).getApplicationContext()
                            : TapShareGate.appContext();
                    if (!TapShareGate.enabled(ctx)) return chain.proceed();
                    return deferUnregister(thisObj, args);
                }
            });
            Xp.after(mod, mgr, "doRegisterSendCallback", 4,
                    "hos4-gallery-tapshare-register", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (sPendingMgr == thisObj) {
                        cancelPending();
                        Log.i(Xp.TAG, "Gallery TapShare re-registered, deferred unregister cancelled");
                    }
                }
            });
            Log.i(Xp.TAG, "Gallery TapShare hooks installed");
        } catch (Throwable t) {
            Log.w(Xp.TAG, "Gallery TapShare hooks unavailable: " + t);
        }
    }

    private static Object deferUnregister(Object mgr, List<Object> args) {
        if (args == null || args.size() < 2) return 2;
        Object cb = args.get(1);
        Object cur = Xp.getField(mgr, "mTapShareSendCallback");
        if (cur == null || cb == null || cur != cb) {
            Log.i(Xp.TAG, "Gallery TapShare unregister ignored (callback mismatch)");
            return 2;
        }
        Activity activity = args.get(0) instanceof Activity ? (Activity) args.get(0) : null;
        // 与 TapShareManager.unregisterSendCallback 一致：先摘掉 Activity 回调（避免重复注册），
        // 但保留 mTapShareSendCallback 和 TapShareConnectivity，让碰一碰回调还能进相册。
        if (activity != null) {
            try {
                Object cc = Xp.getField(mgr, "mConfigurationChangeCallback");
                if (cc instanceof ComponentCallbacks) {
                    activity.unregisterComponentCallbacks((ComponentCallbacks) cc);
                }
                Object alc = Xp.getField(mgr, "mActivityLifecycleCallbacks");
                if (alc instanceof Application.ActivityLifecycleCallbacks) {
                    activity.unregisterActivityLifecycleCallbacks(
                            (Application.ActivityLifecycleCallbacks) alc);
                }
            } catch (Throwable t) {
                Log.w(Xp.TAG, "Gallery TapShare detach callbacks failed", t);
            }
        }
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        sHandler.removeCallbacks(sCleanup);
        sPendingMgr = mgr;
        sPendingCallback = cb;
        sHandler.postDelayed(sCleanup, DEFER_CLEANUP_MS);
        Log.i(Xp.TAG, "Gallery TapShare unregister deferred (callback kept)");
        return 0;
    }

    private static synchronized void cancelPending() {
        if (sHandler != null) sHandler.removeCallbacks(sCleanup);
        sPendingMgr = null;
        sPendingCallback = null;
    }

    private static void runDeferredUnregister() {
        Object mgr = sPendingMgr;
        Object cb = sPendingCallback;
        cancelPending();
        if (mgr == null || cb == null) return;
        if (Xp.getField(mgr, "mTapShareSendCallback") != cb) {
            Log.i(Xp.TAG, "Gallery TapShare cleanup skipped (already re-registered)");
            return;
        }
        try {
            Xp.setField(mgr, "mTapShareSendCallback", null);
            Object conn = Xp.getField(mgr, "mTapShareConnectivity");
            if (conn != null) {
                Xp.call(conn, "unregisterTapShareSendCallback", new Class<?>[0]);
            }
            Log.i(Xp.TAG, "Gallery TapShare deferred cleanup done");
        } catch (Throwable t) {
            Log.w(Xp.TAG, "Gallery TapShare deferred cleanup failed", t);
        }
    }
}