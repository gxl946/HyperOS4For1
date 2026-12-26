package io.github.gxl946.hyperos4for1;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcelable;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Locale;

import java.util.List;

import io.github.libxposed.api.XposedInterface.Chain;
import io.github.libxposed.api.XposedModule;

/**
 * 让 K40 自带的小米互传（com.miui.mishare.connectivity 4.13.7）打开内置的碰一碰/TapShare 能力。
 *
 * 1) 支持判断：i2.s0.Q() 里写死了 Build.VERSION.SDK_INT > 35（Android 16）与机型特性，
 *    K40 是 Android 13，因此默认恒为 false。模块在互传进程内把该支持判断改为 true。
 * 2) 系统分享面板桥接：K40 的系统框架（miui-framework）里的 MiShareTransmissionView 是旧版，
 *    不会像澎湃 4 那样把系统分享绑定到 MiShare 内置的 TapShareService。模块在
 *    MiShareService.discoverWithIntent 收到分享 Intent 时，用相同的
 *    SYSTEM_SHARE_BIND_TAP_SHARE 协议绑定 TapShareService，并传入分享 Intent 的
 *    ClipData URI；分享面板关闭（stopDiscover / notifyCancelSend）时解绑退出分享态。
 */
final class MiShareHooks {
    private MiShareHooks() {}
    private static volatile ClassLoader sAppCl;

    private static final String TAP_SHARE_PKG = "com.miui.mishare.connectivity";
    private static final String TAP_SHARE_SVC = "com.miui.mishare.connectivity.TapShareService";
    private static final String ACTION_SYSTEM_SHARE_BIND_TAP_SHARE =
            "com.miui.mishare.action.SYSTEM_SHARE_BIND_TAP_SHARE";

    static void init(XposedModule mod, ClassLoader cl) {
        sAppCl = cl;
        try {
            Class<?> s0 = Class.forName("i2.s0", false, cl);
            Xp.around(mod, s0, "Q", 0, "hos4-mishare-tapshare-support", new Xp.AroundAction() {
                @Override public Object run(Chain chain, Object thisObj, List<Object> args) throws Throwable {
                    if (!TapShareGate.enabled(currentApp())) return chain.proceed();
                    return Boolean.TRUE;
                }
            });
        } catch (Throwable t) {
            Log.w(Xp.TAG, "MiShare Q hook unavailable: " + t);
        }
        try {
            Class<?> v0 = Class.forName("j3.v0", false, cl);
            Xp.around(mod, v0, "b", 0, "hos4-mishare-tapshare-feature", new Xp.AroundAction() {
                @Override public Object run(Chain chain, Object thisObj, List<Object> args) throws Throwable {
                    if (!TapShareGate.enabled(currentApp())) return chain.proceed();
                    return Boolean.TRUE;
                }
            });
            Log.i(Xp.TAG, "MiShareHooks installed");
        } catch (Throwable t) {
            Log.w(Xp.TAG, "MiShare feature hook unavailable: " + t);
        }
        installTapShareBridge(mod, cl);
        installLocalSenderGate(mod, cl);
        installOneHopReceiveTrigger(mod, cl);
        installOneHopAutoConfirm(mod, cl);
        installLegacyPcCompat(mod, cl);
    }

    /**
     * 贴贴发送成功后，K40 自己的 OneHopTransformActivity 会弹“确认发送”的箭头按钮，
     * 必须手动点一下才会真正开始传输。这里在发送确认按钮（bt_send_confirm）变为可用时
     * 自动触发一次它的点击事件，让发送端直接开始传，不再等用户点箭头。
     */
    private static WeakReference<View> sAutoConfirmedView;

    /**
     * K40 澎湃1 旧版系统分享面板（android 进程里的 MiShareTransmissionView）用的是旧
     * RemoteDevice.isPC()，只认 sgnt==2。同账号小米互联（Lyra）发现的电脑是 dt=4、
     * 只带 is_pc=true，不带 sgnt，旧面板就把电脑画成手机图标并显示“我的手机 /
     * 设备型号”。发回调给旧面板时临时补上 sgnt=2，让它按电脑展示；回调返回后还原，
     * 不改变 MiShare 服务内部/Wi-Fi 直连等其它逻辑看到的设备数据。
     */
    private static void installLegacyPcCompat(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> cb = Class.forName("h2.b$c", false, cl);
            Xp.around(mod, cb, "onDeviceUpdated", 1, "hos4-mishare-legacy-pc-flag",
                    new Xp.AroundAction() {
                @Override public Object run(Chain chain, Object thisObj, List<Object> args) throws Throwable {
                    if (!TapShareGate.enabled(currentApp())) return chain.proceed();
                    Object dev = (args == null || args.isEmpty()) ? null : args.get(0);
                    Bundle extras = null;
                    if (dev != null) {
                        Object ex = Xp.call(dev, "getExtras", null);
                        if (ex instanceof Bundle) extras = (Bundle) ex;
                    }
                    if (extras == null) return chain.proceed();
                    boolean pc = extras.getBoolean("is_pc", false);
                    int old = extras.getInt("sgnt", -1);
                    boolean patched = false;
                    if (pc && old != 2) {
                        extras.putInt("sgnt", 2);
                        patched = true;
                        Log.i(Xp.TAG, "legacy pc compat: device=" + Xp.call(dev, "getDeviceId", null)
                                + " nick=" + extras.getString("nickname")
                                + " model=" + extras.getString("model")
                                + " vendor=" + extras.getInt("verdor_id", -1)
                                + " sgnt " + old + "->2");
                    }
                    try {
                        return chain.proceed();
                    } finally {
                        if (patched) {
                            if (old == -1) extras.remove("sgnt");
                            else extras.putInt("sgnt", old);
                        }
                    }
                }
            });
            Log.i(Xp.TAG, "MiShare legacy PC compat installed");
        } catch (Throwable t) {
            Log.w(Xp.TAG, "MiShare legacy PC compat unavailable: " + t);
        }
    }

    private static void installOneHopAutoConfirm(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> btn = Class.forName("com.miui.mishare.view.widget.BlurBgButton", false, cl);
            Xp.after(mod, btn, "setEnabled", 1, "hos4-mishare-onehop-autoconfirm",
                    new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (!TapShareGate.enabled(currentApp())) return;
                    if (!(thisObj instanceof View) || args == null || args.isEmpty()) return;
                    Object flag = args.get(0);
                    if (!(flag instanceof Boolean) || !((Boolean) flag)) return;
                    final View view = (View) thisObj;
                    int target = view.getResources().getIdentifier(
                            "bt_send_confirm", "id", "com.miui.mishare.connectivity");
                    if (target == 0 || view.getId() != target) return;
                    Log.i(Xp.TAG, "TapShare auto-confirm button enabled");
                    view.post(new Runnable() {
                        @Override public void run() {
                            if (!view.isEnabled()) return;
                            WeakReference<View> ref = sAutoConfirmedView;
                            if (ref != null && ref.get() == view) return;
                            sAutoConfirmedView = new WeakReference<>(view);
                            Log.i(Xp.TAG, "TapShare auto-confirm performClick");
                            boolean ok = view.performClick();
                            Log.i(Xp.TAG, "TapShare auto-confirm click ok=" + ok);
                        }
                    });
                }
            });
            Log.i(Xp.TAG, "MiShare OneHop auto-confirm hook installed");
        } catch (Throwable t) {
            Log.w(Xp.TAG, "MiShare OneHop auto-confirm unavailable: " + t);
        }
    }

    private static void installTapShareBridge(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> svcBinder = Class.forName(
                    "com.miui.mishare.connectivity.MiShareService$a", false, cl);
            Xp.after(mod, svcBinder, "discoverWithIntent", 2,
                    "hos4-mishare-tapshare-bind", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (!TapShareGate.enabled(resolveContext(thisObj))) return;
                    if (args == null || args.size() < 2) return;
                    Object o = args.get(1);
                    Context ctx = resolveContext(thisObj);
                    if (!(o instanceof Intent)) {
                        int uid = -1;
                        try { uid = Binder.getCallingUid(); } catch (Throwable ignored) {}
                        Log.i(Xp.TAG, "discoverWithIntent hook ctx=" + (ctx != null)
                                + " intent=null callingUid=" + uid);
                        if (uid == 1000) {
                            // 文件管理/旧版系统分享面板（android:ui uid=1000）通过
                            // MiShareTransmissionView 调 discoverWithIntent(cb, null)，
                            // 文件 URI 不在这里，稍后在碰一碰时从 Config 取。
                            sLegacySharePanel = true;
                            sLegacyReleaseAt = 0L;
                            sHandler.removeCallbacks(sLegacyCleanup);
                            keepActiveForSharePanel();
                            refreshTapUrlForSharePanel(ctx, "legacySharePanel");
                            ensureTapWaitActive(ctx, "legacySharePanel");
                            Log.i(Xp.TAG, "legacy share panel active (null intent uid=1000)");
                        }
                        return;
                    }
                    Intent si = (Intent) o;
                    Log.i(Xp.TAG, "discoverWithIntent hook ctx=" + (ctx != null)
                            + " clip=" + TapShareBridge.countUris(si)
                            + " type=" + si.getType()
                            + " stream=" + (si.getParcelableArrayListExtra("android.intent.extra.STREAM") != null)
                            + " extraIntent=" + (si.getParcelableExtra("android.intent.extra.INTENT") != null));
                    if (TapShareBridge.countUris(si) == 0) {
                        sLegacySharePanel = false;
                        clearLegacyInjectedIntent();
                        keepActiveForSharePanel();
                        refreshTapUrlForSharePanel(ctx, "gallerySharePanel");
                        ensureTapWaitActive(ctx, "gallerySharePanel");
                    } else {
                        sLegacySharePanel = false;
                        clearLegacyInjectedIntent();
                        sSystemShareActive = true;
                        Log.i(Xp.TAG, "system share active clip=" + TapShareBridge.countUris(si));
                        if (ctx != null) TapShareBridge.bind(ctx, si);
                        else Log.w(Xp.TAG, "system share bind skipped: ctx null");
                    }
                }
            });
            Xp.after(mod, svcBinder, "stopDiscover", 1,
                    "hos4-mishare-tapshare-stop", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    releaseSharePanel();
                    Context ctx = resolveContext(thisObj);
                    if (ctx != null) TapShareBridge.unbind(ctx);
                }
            });
            Xp.after(mod, svcBinder, "notifyCancelSend", 0,
                    "hos4-mishare-tapshare-cancel", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    releaseSharePanel();
                    Context ctx = resolveContext(thisObj);
                    if (ctx != null) TapShareBridge.unbind(ctx);
                }
            });
            installTapShareCallbackKeepAlive(mod, cl);
            try {
                Class<?> taskCb = Class.forName("y2.p2", false, cl);
                Xp.after(mod, taskCb, "c", 2, "hos4-mishare-tapshare-sendreq",
                        new Xp.AfterAction() {
                    @Override public void run(Object thisObj, Object result, List<Object> args) {
                        if (!TapShareGate.enabled(currentApp())) return;
                        sTapSendAt = SystemClock.uptimeMillis();
                        Log.i(Xp.TAG, "TapShare send requested by MiShare");
                    }
                });
            } catch (Throwable t) {
                Log.w(Xp.TAG, "TapShare send-request hook unavailable: " + t);
            }
            Log.i(Xp.TAG, "MiShare TapShare bridge hooks installed");
        } catch (Throwable t) {
            Log.w(Xp.TAG, "MiShare TapShare bridge unavailable: " + t);
        }
    }

    private static void installTapShareCallbackKeepAlive(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> binder = Class.forName("com.miui.mishare.connectivity.TapShareBinder", false, cl);
            Xp.around(mod, binder, "unregisterTapShareSendCallback", 1,
                    "hos4-mishare-tapshare-defer-unregister", new Xp.AroundAction() {
                @Override public Object run(Chain chain, Object thisObj, List<Object> args) throws Throwable {
                    if (!TapShareGate.enabled(currentApp())) return chain.proceed();
                    if (args != null && !args.isEmpty()) deferUnregister(thisObj, args.get(0));
                    return null;
                }
            });
            Xp.after(mod, binder, "registerTapShareSendCallback", 2,
                    "hos4-mishare-tapshare-register", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (!TapShareGate.enabled(currentApp())) return;
                    if (args != null && !args.isEmpty() && args.get(0) != null) {
                        sHandler.removeCallbacks(sPendingUnregister);
                        sPendingBinder = null;
                        sPendingCallback = null;
                        sTapSendAt = 0L;
                        sLastBinder = thisObj;
                        sLastCallback = args.get(0);
                    }
                }
            });
            Xp.after(mod, binder, "registerTapShareSendCallbackV2", 3,
                    "hos4-mishare-tapshare-register-v2", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (!TapShareGate.enabled(currentApp())) return;
                    if (args != null && !args.isEmpty() && args.get(0) != null) {
                        sHandler.removeCallbacks(sPendingUnregister);
                        sPendingBinder = null;
                        sPendingCallback = null;
                        sTapSendAt = 0L;
                        sLastBinder = thisObj;
                        sLastCallback = args.get(0);
                    }
                }
            });
            Log.i(Xp.TAG, "MiShare TapShare callback keepalive installed");
        } catch (Throwable t) {
            Log.w(Xp.TAG, "MiShare TapShare callback keepalive unavailable: " + t);
        }
    }

    private static void installLocalSenderGate(final XposedModule mod, ClassLoader cl) {
        try {
            // K40 的旧版 MiShare：OneHopTask.isSendSide 直接取 k1.K(false)=!m2.k()，
            // 而相册在照片页会常驻 TapShare 回调，导致 K80 碰 K40 时 K40 仍被当成发送端。
            // 只有 K40 真的打开分享面板（相册/系统分享）时才允许本端当发送端。
            Class<?> m2 = Class.forName("y2.m2", false, cl);
            Xp.around(mod, m2, "k", 0, "hos4-mishare-local-sender-gate",
                    new Xp.AroundAction() {
                @Override public Object run(Chain chain, Object thisObj, List<Object> args) throws Throwable {
                    if (!TapShareGate.enabled(currentApp())) return chain.proceed();
                    if (Boolean.TRUE.equals(sForceReceiver.get()) || !isLocalShareActive()) {
                        return Boolean.TRUE;
                    }
                    // 混淆后的真实字段名是 b / c / e；jadx 的 f17727b 等只是重命名显示名。
                    boolean empty = Xp.getField(thisObj, "b") == null
                            && Xp.getField(thisObj, "c") == null
                            && Xp.getField(thisObj, "e") == null;
                    Log.i(Xp.TAG, "local sender gate empty=" + empty);
                    return empty;
                }
            });
            Class<?> k1 = Class.forName("com.miui.mishare.connectivity.k1", false, cl);
            Xp.around(mod, k1, "v", 4, "hos4-mishare-receiver-task",
                    new Xp.AroundAction() {
                @Override public Object run(Chain chain, Object thisObj, List<Object> args) throws Throwable {
                    if (!TapShareGate.enabled(currentApp())) return chain.proceed();
                    Object a0 = args != null && !args.isEmpty() ? args.get(0) : null;
                    boolean receiver = a0 instanceof Boolean && !((Boolean) a0);
                    if (receiver) sForceReceiver.set(Boolean.TRUE);
                    try {
                        return chain.proceed();
                    } finally {
                        if (receiver) sForceReceiver.remove();
                    }
                }
            });
            Log.i(Xp.TAG, "MiShare local sender gate installed");
        } catch (Throwable t) {
            Log.w(Xp.TAG, "MiShare local sender gate unavailable", t);
        }
    }

    private static Context resolveContext(Object binder) {
        if (binder instanceof Context) return (Context) binder;
        Object svc = Xp.getField(binder, "this$0");
        if (svc instanceof Context) return (Context) svc;
        // K40 MiShareService$a 的合成外部类字段被混淆成 a（不是 this$0）
        try {
            for (java.lang.reflect.Field f : binder.getClass().getDeclaredFields()) {
                if (Context.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Object v = f.get(binder);
                    if (v instanceof Context) return (Context) v;
                }
            }
        } catch (Throwable ignored) {}
        try {
            Class<?> app = Class.forName("com.miui.mishare.MiShareApplication", false, sAppCl);
            Object ctx = app.getMethod("j").invoke(null);
            if (ctx instanceof Context) return (Context) ctx;
        } catch (Throwable ignored) {}
        return currentApp();
    }

    /**
     * 相册（com.miui.gallery）在打开分享面板前会先注销自己的 TapShare 回调，
     * 导致 K40 上的碰一碰刚进入分享态就被关掉。这里把这次注销延后 1.2 秒：
     *  - 随后收到 discoverWithIntent（分享面板打开）就取消注销，让 TapShare 保持激活；
     *  - 分享面板关闭（stopDiscover / notifyCancelSend）再补上注销；
     *  - 没有打开分享面板则 1.2 秒后照常注销。
     */
    private static final Handler sHandler = new Handler(Looper.getMainLooper());
    private static boolean sSharePanelActive;
    private static boolean sSystemShareActive;
    private static volatile boolean sLegacySharePanel;
    private static volatile boolean sLegacyInjected;
    private static volatile long sLegacyInjectAt;
    private static final long LEGACY_URI_TTL_MS = 300000L;
    private static final ThreadLocal<Boolean> sForceReceiver = new ThreadLocal<>();
    private static long sTapSendAt;
    private static Object sPendingBinder;
    private static Object sPendingCallback;
    private static Object sLastCallback;
    private static Object sLastBinder;
    private static final Runnable sLegacyCleanup = new Runnable() {
        @Override public void run() {
            if (sLegacyReleaseAt > SystemClock.uptimeMillis()) return;
            sLegacyReleaseAt = 0L;
            sLegacySharePanel = false;
            clearLegacyInjectedIntent();
            Log.i(Xp.TAG, "legacy share panel released (delayed)");
        }
    };
    private static final Runnable sPendingUnregister = new Runnable() {
        @Override public void run() {
            if (isLocalShareActive()) return;
            runUnregister(sPendingBinder, sPendingCallback);
            sPendingBinder = null;
            sPendingCallback = null;
            sLastBinder = null;
            sLastCallback = null;
        }
    };

    private static void runUnregister(Object binder, Object callback) {
        if (binder == null || callback == null) return;
        try {
            // 不能直接调 TapShareBinder.unregisterTapShareSendCallback：它会检查
            // Binder.getCallingUid() 是否等于注册方相册的 uid，而这里是互传进程自己
            // 代调到点，uid 必然不一致。直接做它内部的清理：mData=null + k1.j0(cb)。
            Xp.setField(binder, "mData", null);
            Class<?> k1 = Class.forName("com.miui.mishare.connectivity.k1", false, sAppCl);
            Method x = k1.getMethod("x");
            Object mgr = x.invoke(null);
            Method j0 = Xp.findMethod(mgr.getClass(), "j0", 1);
            if (j0 != null) j0.invoke(mgr, callback);
            Log.i(Xp.TAG, "TapShare callback released");
        } catch (Throwable t) {
            Log.w(Xp.TAG, "TapShare release failed", t);
        }
    }

    private static boolean isLocalShareActive() {
        return sSharePanelActive || sSystemShareActive || sLegacySharePanel;
    }

    private static synchronized void deferUnregister(Object binder, Object callback) {
        sLastBinder = binder;
        sLastCallback = callback;
        if (isLocalShareActive()) {
            Log.i(Xp.TAG, "TapShare unregister ignored while share panel active");
            return;
        }
        sPendingBinder = binder;
        sPendingCallback = callback;
        sHandler.removeCallbacks(sPendingUnregister);
        sHandler.postDelayed(sPendingUnregister, 1200);
        Log.i(Xp.TAG, "TapShare unregister deferred");
    }

    private static synchronized void keepActiveForSharePanel() {
        if (sLastBinder == null || sLastCallback == null) return;
        sHandler.removeCallbacks(sPendingUnregister);
        sPendingBinder = null;
        sPendingCallback = null;
        if (!sSharePanelActive) {
            sSharePanelActive = true;
            Log.i(Xp.TAG, "TapShare kept active for share panel");
        }
    }

    private static synchronized void releaseSharePanel() {
        clearTapActiveOnPanelClose();
        handleLegacyPanelClose();
        boolean hadSystem = sSystemShareActive;
        sSystemShareActive = false;
        if (!sSharePanelActive) {
            if (hadSystem) Log.i(Xp.TAG, "system share released");
            return;
        }
        sSharePanelActive = false;
        long sinceSend = sTapSendAt > 0 ? SystemClock.uptimeMillis() - sTapSendAt : -1L;
        if (sLastCallback != null && sinceSend >= 0 && sinceSend < 8000L) {
            // 相册碰一碰后会自动关掉分享面板，这时发送任务刚起步/正在进行，
            // 不能马上注销 TapShare 回调；等新一轮注册（相册返回照片页会重新注册）
            // 或 8 秒后再释放。
            Log.i(Xp.TAG, "share panel closed during tap send, release delayed");
            sPendingBinder = sLastBinder;
            sPendingCallback = sLastCallback;
            sHandler.removeCallbacks(sPendingUnregister);
            sHandler.postDelayed(sPendingUnregister, 8000L);
            return;
        }
        Log.i(Xp.TAG, "share panel closed, release TapShare");
        if (sLastCallback != null) {
            // 调用最近一次注册回调所属的 TapShareBinder；findMethod 在 binder 上
            // 之前保存在 sPendingBinder；这里用记录的值。
            runUnregister(sLastBinder, sLastCallback);
        }
        sPendingBinder = null;
        sPendingCallback = null;
        sLastBinder = null;
        sLastCallback = null;
    }

    /**
     * 分享面板关闭后必须同步清掉 tap_active。否则下一次 K80 碰 K40（反向接收）时，
     * 模块仍会按“K40 是本端发送”构造 ext[0]=0，加上相册在照片页会重新注册
     * TapShare 回调，OneHopShareService 会把 K40 判成发送端，把 K40 的照片反向发回 K80。
     */
    private static final String ACTION_TAP_STATE = "io.github.gxl946.hyperos4for1.action.TAP_STATE";
    private static final String NFC_URL_RCV =
            "https://g.hyperconnect.mi.com/oneHop/receive?deviceid=%s&advdata=%s";

    /**
     * 相册/文件管理分享面板打开前，旧版互传的本地广告已经用旧的 ext[0]=0 生成并被缓存。
     * 但 K80 正是靠 K40 tag URL 里 advdata 的 ext[0] 判断 K40 是否处于分享态：
     * ext[0]=0 时 K80 不会按接收端确认连接，K40 的 tryBasicConnect/tryAdvanceConnect
     * 会一直等不到对端，15 秒后失败。这里把缓存 advdata 的 ext 改成 [1,1,2,2]
     * （与澎湃 4 系统分享面板下 K40 真实生成的字节一致），并刷新 T4T。
     */
    private static void refreshTapUrlForSharePanel(Context ctx, String reason) {
        if (ctx == null || !TapShareGate.enabled(ctx)) return;
        String adv = Config.getString(ctx, Config.KEY_TAP_ADVDATA, "");
        String dev = Config.getString(ctx, Config.KEY_TAP_DEVICE_ID, "");
        if (adv == null || adv.isEmpty() || dev == null || dev.isEmpty()) {
            Log.i(Xp.TAG, "tap url refresh skipped for " + reason + ": no cached adv");
            return;
        }
        try {
            byte[] raw = Base64.decode(adv, Base64.DEFAULT);
            boolean patched = false;
            for (int i = raw.length - 4; i >= 0; i--) {
                if ((raw[i] & 0xff) == 0x2e && raw[i + 1] == 0 && (raw[i + 2] & 0xff) == 0x2e) {
                    int len = raw[i + 3] & 0xff;
                    if (len >= 4 && i + 4 + len <= raw.length) {
                        raw[i + 4] = 1;
                        raw[i + 5] = 1;
                        raw[i + 6] = 2;
                        raw[i + 7] = 2;
                        patched = true;
                        break;
                    }
                }
            }
            if (!patched) {
                Log.i(Xp.TAG, "tap url refresh skipped for " + reason + ": no ext tlv");
                return;
            }
            String adv2 = Base64.encodeToString(raw, Base64.NO_WRAP);
            String url = String.format(Locale.US, NFC_URL_RCV, dev, URLEncoder.encode(adv2, "UTF-8"));
            Config.setString(ctx, Config.KEY_TAP_ADVDATA, adv2);
            Config.setString(ctx, Config.KEY_TAP_URL, url);
            Config.setString(ctx, Config.KEY_TAP_TIME, String.valueOf(System.currentTimeMillis()));
            Config.setBool(ctx, Config.KEY_TAP_ACTIVE, true);
            Intent i = new Intent(ACTION_TAP_STATE);
            i.setPackage("com.android.nfc");
            i.putExtra("active", true);
            ctx.sendBroadcast(i);
            Log.i(Xp.TAG, "tap url refreshed for " + reason + " ext=01010202 url=" + url);
        } catch (Throwable t) {
            Log.w(Xp.TAG, "tap url refresh failed for " + reason, t);
        }
    }

    private static void ensureTapWaitActive(Context ctx, String reason) {
        if (ctx == null || !TapShareGate.enabled(ctx)) return;
        if (Config.getBool(ctx, Config.KEY_TAP_ACTIVE, false)) return;
        String url = Config.getString(ctx, Config.KEY_TAP_URL, "");
        if (url == null || url.isEmpty()) {
            Log.i(Xp.TAG, "tap wait not started for " + reason + ": no cached local url");
            return;
        }
        String ts = Config.getString(ctx, Config.KEY_TAP_TIME, "");
        long tsVal = 0L;
        try { tsVal = Long.parseLong(ts); } catch (Throwable ignored) {}
        if (tsVal <= 0L || System.currentTimeMillis() - tsVal > 75000L) {
            Log.i(Xp.TAG, "tap wait not started for " + reason + ": cached url stale");
            return;
        }
        sendTapState(ctx, true, "tap wait forced active for " + reason);
    }

    private static void sendTapState(Context ctx, boolean active, String log) {
        Config.setString(ctx, Config.KEY_TAP_TIME,
                active ? String.valueOf(System.currentTimeMillis()) : "");
        Config.setBool(ctx, Config.KEY_TAP_ACTIVE, active);
        try {
            Intent i = new Intent("io.github.gxl946.hyperos4for1.action.TAP_STATE");
            i.setPackage("com.android.nfc");
            i.putExtra("active", active);
            ctx.sendBroadcast(i);
        } catch (Throwable ignored) {}
        Log.i(Xp.TAG, log);
    }

    private static void clearTapActiveOnPanelClose() {
        Context ctx = currentApp();
        if (ctx == null) return;
        if (!Config.getBool(ctx, Config.KEY_TAP_ACTIVE, false)) return;
        sendTapState(ctx, false, "tap active cleared on share panel close");
    }

    private static volatile long sLegacyReleaseAt;

    private static synchronized void handleLegacyPanelClose() {
        if (!sLegacySharePanel) {
            if (sLegacyInjected) clearLegacyInjectedIntent();
            return;
        }
        long now = SystemClock.uptimeMillis();
        long sinceInject = sLegacyInjected && sLegacyInjectAt > 0 ? now - sLegacyInjectAt : -1L;
        long sinceSend = sTapSendAt > 0 ? now - sTapSendAt : -1L;
        if ((sinceInject >= 0 && sinceInject < 10000L) || (sinceSend >= 0 && sinceSend < 10000L)) {
            sHandler.removeCallbacks(sLegacyCleanup);
            sLegacyReleaseAt = now + 8000L;
            sHandler.postDelayed(sLegacyCleanup, 8000L);
            Log.i(Xp.TAG, "legacy share panel close deferred sinceInject=" + sinceInject
                    + " sinceSend=" + sinceSend);
            return;
        }
        sLegacySharePanel = false;
        sLegacyReleaseAt = 0L;
        clearLegacyInjectedIntent();
        Log.i(Xp.TAG, "legacy share panel released");
    }

    private static synchronized void clearLegacyInjectedIntent() {
        if (!sLegacyInjected) return;
        sLegacyInjected = false;
        try {
            Object mgr = oneHopManager();
            Object m2 = findFieldByType(mgr, "y2.m2");
            if (m2 != null) {
                m2.getClass().getMethod("w").invoke(m2);
                Log.i(Xp.TAG, "legacy injected intent cleared");
            }
        } catch (Throwable t) {
            Log.w(Xp.TAG, "clear legacy injected intent failed", t);
        }
    }

    private static Object oneHopManager() throws Throwable {
        Class<?> k1 = Class.forName("com.miui.mishare.connectivity.k1", false, sAppCl);
        return k1.getMethod("x").invoke(null);
    }

    private static Object findFieldByType(Object obj, String typeName) {
        if (obj == null) return null;
        for (Class<?> k = obj.getClass(); k != null && k != Object.class; k = k.getSuperclass()) {
            try {
                for (Field f : k.getDeclaredFields()) {
                    if (typeName.equals(f.getType().getName())) {
                        f.setAccessible(true);
                        return f.get(obj);
                    }
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static List<Uri> readFreshLegacyUris(Context ctx) {
        List<Uri> out = new ArrayList<>();
        if (ctx == null) return out;
        String raw = Config.getString(ctx, Config.KEY_LEGACY_SHARE_URIS, "");
        String tsStr = Config.getString(ctx, Config.KEY_LEGACY_SHARE_TIME, "");
        String src = Config.getString(ctx, Config.KEY_LEGACY_SHARE_SRC, "");
        long ts = 0L;
        try { ts = Long.parseLong(tsStr); } catch (Throwable ignored) {}
        long age = ts > 0 ? System.currentTimeMillis() - ts : -1L;
        int count = raw == null || raw.isEmpty() ? 0 : raw.split("\n").length;
        Log.i(Xp.TAG, "legacy share config src=" + src + " count=" + count + " age=" + age);
        if (raw == null || raw.isEmpty()) return out;
        if (ts <= 0 || age < 0 || age > LEGACY_URI_TTL_MS) return out;
        for (String line : raw.split("\n")) {
            if (line == null || line.isEmpty()) continue;
            try {
                Uri u = Uri.parse(line);
                String scheme = u.getScheme();
                if ("content".equals(scheme) || "file".equals(scheme)) out.add(u);
            } catch (Throwable ignored) {}
        }
        return out;
    }

    private static void injectLegacyShareIntent(Context ctx, List<Uri> uris) {
        if (ctx == null || uris == null || uris.isEmpty()) return;
        try {
            Intent inner = new Intent(Intent.ACTION_SEND);
            inner.setType("*/*");
            ClipData clip = new ClipData("hos4-share",
                    new String[]{"text/uri-list"}, new ClipData.Item(uris.get(0)));
            for (int i = 1; i < uris.size(); i++) {
                clip.addItem(new ClipData.Item(uris.get(i)));
            }
            inner.setClipData(clip);
            inner.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<>(uris));
            inner.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            Intent outer = new Intent();
            outer.putExtra("android.intent.extra.INTENT", (Parcelable) inner);
            outer.putExtra("sourcePackageName", "com.android.fileexplorer");

            Object mgr = oneHopManager();
            Object m2 = findFieldByType(mgr, "y2.m2");
            if (m2 == null) {
                Log.w(Xp.TAG, "legacy share inject: m2 not found");
                return;
            }
            try { m2.getClass().getMethod("w").invoke(m2); } catch (Throwable ignored) {}
            m2.getClass().getMethod("p", Intent.class).invoke(m2, outer);
            try { m2.getClass().getMethod("h").invoke(m2); } catch (Throwable ignored) {}
            sLegacyInjected = true;
            sLegacyInjectAt = SystemClock.uptimeMillis();
            sHandler.removeCallbacks(sLegacyCleanup);
            sLegacyReleaseAt = 0L;
            Log.i(Xp.TAG, "legacy share injected into m2 n=" + uris.size()
                    + " first=" + uris.get(0));
        } catch (Throwable t) {
            Log.e(Xp.TAG, "legacy share inject failed", t);
        }
    }

    /**
     * 上一次碰一碰残留的 OneHop 任务（比如错误创建的接收任务）会让 k2/b 把所有新的
     * NETBUS_DISC_DEVICE_FOUND 当成 last task ongoing 丢掉。这里先把旧任务的回调字段
     * 清空（防止它稍后超时回调把新任务清掉），再取消并强制 k1.u() 释放任务槽。
     */
    private static void clearStaleOneHopTaskIfBusy() {
        try {
            Object mgr = oneHopManager();
            Method e = mgr.getClass().getMethod("E");
            Object busy = e.invoke(mgr);
            if (!Boolean.TRUE.equals(busy)) return;
            Object oldTask = findFieldByType(mgr, "y2.j2");
            Log.i(Xp.TAG, "onehop stale task busy, clearing old=" + (oldTask != null));
            if (oldTask != null) {
                for (Class<?> k = oldTask.getClass(); k != null && k != Object.class; k = k.getSuperclass()) {
                    try {
                        for (Field f : k.getDeclaredFields()) {
                            String tn = f.getType().getName();
                            if ("y2.b".equals(tn) || "y2.p2".equals(tn)) {
                                f.setAccessible(true);
                                try { f.set(oldTask, null); } catch (Throwable ignored) {}
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            }
            try { mgr.getClass().getMethod("m").invoke(mgr); } catch (Throwable t) {
                Log.w(Xp.TAG, "stale task cancel m failed: " + t);
            }
            try { mgr.getClass().getMethod("u").invoke(mgr); } catch (Throwable t) {
                Log.w(Xp.TAG, "stale task clear u failed: " + t);
            }
            Log.i(Xp.TAG, "onehop stale task cleared, E=" + e.invoke(mgr));
        } catch (Throwable t) {
            Log.w(Xp.TAG, "clear stale task failed", t);
        }
    }

    /**
     * K40 作为旧版互传（4.13.7）的接收端时，MiConnect 不会像澎湃 4 那样把 NFC 发现事件
     * 发给 MiShare；这里在 MiShare 进程启动/收到 OneHopShare 连接请求时，主动用 NFC 对端
     * URL 里的 DeviceInfo / DiscoveryData 拉起内置的 OneHopShareService，让它注册
     * miOneHopShareBasic / miOneHopShare 的服务端监听并完成一碰传确认。
     */
    private static final String ACTION_DISC_FOUND =
            "com.xiaomi.continuity.action.NETBUS_DISC_DEVICE_FOUND";
    private static final String EXTRA_DISC_SERVICE_ID =
            "com.xiaomi.continuity.NETBUS_DISC_SERVICE_ID";
    private static final String EXTRA_DISC_DEVICE_INFO =
            "com.xiaomi.continuity.NETBUS_DISC_DEVICE_INFO";
    private static final String ONEHOP_SERVICE =
            "com.miui.mishare.nfcshare.service.OneHopShareService";
    private static final String ONEHOP_SERVICE_ID = "00370E2E";
    private static final String ACTION_TAP_PEER_READY = "io.github.gxl946.hyperos4for1.action.TAP_PEER_READY";
    private static boolean sPeerReceiverRegistered;
    private static final long PEER_URL_TTL_MS = 12000L;
    private static boolean sOneHopTriggerScheduled;

    private static void installOneHopReceiveTrigger(final XposedModule mod, ClassLoader cl) {
        try {
            final Class<?> listener = Class.forName(
                    "com.miui.mishare.connectivity.refactor.lyra.LyraShareListenerService", false, cl);
            Xp.after(mod, listener, "onNotify", 1, "hos4-mishare-onehop-fallback",
                    new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (!TapShareGate.enabled(currentApp())) return;
                    if (args == null || args.isEmpty() || !(args.get(0) instanceof Intent)) return;
                    Intent intent = (Intent) args.get(0);
                    if (!"com.xiaomi.continuity.action.REQUEST_CONNECTION".equals(intent.getAction())) return;
                    Object sn = intent.getParcelableExtra("com.xiaomi.continuity.EXTRA_SERVICE_NAME");
                    String name = "";
                    try {
                        if (sn != null) name = String.valueOf(sn.getClass().getMethod("getName").invoke(sn));
                    } catch (Throwable ignored) {}
                    if (name.contains("OneHopShare")) {
                        Context ctx = thisObj instanceof Context ? (Context) thisObj : currentApp();
                        Log.i(Xp.TAG, "LyraShareListenerService OneHop request -> trigger name=" + name);
                        maybeTriggerK40OneHop(ctx, "onNotify:" + name);
                    }
                }
            });
            Log.i(Xp.TAG, "MiShare OneHop fallback hook installed");
        } catch (Throwable t) {
            Log.w(Xp.TAG, "MiShare OneHop fallback hook unavailable: " + t);
        }
        if (!sOneHopTriggerScheduled) {
            sOneHopTriggerScheduled = true;
            final Handler handler = new Handler(Looper.getMainLooper());
            final Runnable[] task = new Runnable[1];
            task[0] = new Runnable() {
                private int tries;
                @Override public void run() {
                    String proc = null;
                    try { proc = Application.getProcessName(); } catch (Throwable ignored) {}
                    if (proc != null && !"com.miui.mishare.connectivity".equals(proc)) return;
                    Context ctx = currentApp();
                    if (ctx == null) {
                        if (++tries < 30) handler.postDelayed(task[0], 100L);
                        return;
                    }
                    if (!sPeerReceiverRegistered) {
                        try {
                            BroadcastReceiver br = new BroadcastReceiver() {
                                @Override public void onReceive(Context c, Intent in) {
                                    maybeTriggerK40OneHop(c, "peerReadyBroadcast");
                                }
                            };
                            ctx.registerReceiver(br, new IntentFilter(ACTION_TAP_PEER_READY),
                                    Context.RECEIVER_EXPORTED);
                            sPeerReceiverRegistered = true;
                            Log.i(Xp.TAG, "MiShare peer-ready receiver registered");
                        } catch (Throwable t) {
                            Log.w(Xp.TAG, "MiShare peer-ready receiver register failed", t);
                        }
                    }
                    maybeTriggerK40OneHop(ctx, "miShareInit");
                }
            };
            handler.postDelayed(task[0], 80L);
            Log.i(Xp.TAG, "MiShare OneHop init trigger scheduled");
        }
    }

    private static Context currentApp() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Context) return (Context) app;
        } catch (Throwable ignored) {}
        return null;
    }

    private static synchronized void maybeTriggerK40OneHop(Context ctx, String reason) {
        if (ctx == null) { Log.w(Xp.TAG, "onehop trigger no ctx reason=" + reason); return; }
        if (!TapShareGate.enabled(ctx)) return;
        String url = Config.getString(ctx, Config.KEY_TAP_PEER_URL, "");
        String tsStr = Config.getString(ctx, Config.KEY_TAP_PEER_TIME, "");
        if (url == null || url.isEmpty() || tsStr == null || tsStr.isEmpty()) return;
        long ts;
        try { ts = Long.parseLong(tsStr); } catch (Throwable t) { return; }
        long age = System.currentTimeMillis() - ts;
        if (age < 0 || age > PEER_URL_TTL_MS) {
            Log.i(Xp.TAG, "onehop trigger skip stale age=" + age + " reason=" + reason);
            return;
        }
        String marker = tsStr + "|" + url;
        if (marker.equals(Config.getString(ctx, Config.KEY_TAP_PEER_HANDLED, ""))) {
            Log.i(Xp.TAG, "onehop trigger already handled reason=" + reason);
            return;
        }
        Config.setString(ctx, Config.KEY_TAP_PEER_HANDLED, marker);
        Log.i(Xp.TAG, "onehop trigger START reason=" + reason + " age=" + age + " url=" + url);
        try {
            startK40OneHopFromPeer(ctx, url);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "onehop trigger failed", t);
        }
    }

    private static void startK40OneHopFromPeer(Context ctx, String peerUrl) throws Throwable {
        if (!TapShareGate.enabled(ctx)) return;
        String deviceId = "";
        try { deviceId = Uri.parse(peerUrl).getQueryParameter("deviceid"); } catch (Throwable ignored) {}
        if (deviceId == null) deviceId = "";
        byte[] adv = decodeAdv(peerUrl);
        String deviceName = "";
        String uidHash = "";
        byte[] ext = null;
        int deviceType = 1;
        if (adv != null && adv.length >= 9) {
            deviceName = parseAdvName(adv);
            uidHash = String.format(Locale.US, "%02x%02x", adv[7] & 0xff, adv[8] & 0xff);
            ext = parseAdvExtendData(adv);
            int dt = adv[2] & 0xff;
            if (dt > 0 && dt < 32) deviceType = dt;
        }
        if (deviceName == null || deviceName.isEmpty()) deviceName = "REDMI K80 Pro";
        if (uidHash == null || uidHash.isEmpty()) uidHash = "6089";
        if (ext == null || ext.length < 4) ext = new byte[]{1, 1, 2, 2, 0, 0};
        boolean galleryPanel = sSharePanelActive;
        boolean systemShare = sSystemShareActive;
        boolean legacyPanel = sLegacySharePanel;
        List<Uri> legacyUris = legacyPanel ? readFreshLegacyUris(ctx) : null;
        boolean legacyShare = legacyUris != null && !legacyUris.isEmpty();
        if (legacyPanel && !legacyShare) {
            Log.w(Xp.TAG, "onehop legacy share panel active but no fresh uris, abort");
            clearStaleOneHopTaskIfBusy();
            return;
        }
        boolean localSharing = galleryPanel || systemShare || legacyShare;
        byte[] extUse = new byte[ext.length];
        System.arraycopy(ext, 0, extUse, 0, ext.length);
        // K40 本地处于分享态时是本端发送：ext[0]=0 让 OneHopShareService 走 zK 分支且 isOwner=true；
        // 本地接收时 ext[0]=1 让它走 zC 分支且 isOwner=false。
        extUse[0] = localSharing ? (byte) 0 : (byte) 1;
        if (extUse.length >= 4) { extUse[1] = 1; extUse[2] = 2; extUse[3] = 2; }
        ext = extUse;
        Log.i(Xp.TAG, "onehop role galleryPanel=" + galleryPanel + " systemShare=" + systemShare
                + " legacyPanel=" + legacyPanel + " legacyShare=" + legacyShare
                + " legacyN=" + (legacyUris == null ? 0 : legacyUris.size())
                + " tapActive=" + Config.getBool(ctx, Config.KEY_TAP_ACTIVE, false)
                + " localSharing=" + localSharing + " owner=" + localSharing);

        Class<?> diCls = Class.forName("com.xiaomi.continuity.netbus.DeviceInfo", true, sAppCl);
        Class<?> diBuilderCls = Class.forName("com.xiaomi.continuity.netbus.DeviceInfo$Builder", true, sAppCl);
        Object dib = diBuilderCls.getConstructor().newInstance();
        diBuilderCls.getMethod("setDeviceId", String.class).invoke(dib, deviceId);
        diBuilderCls.getMethod("setDeviceName", String.class).invoke(dib, deviceName);
        diBuilderCls.getMethod("setDeviceType", int.class).invoke(dib, deviceType);
        diBuilderCls.getMethod("setUidHash", String.class).invoke(dib, uidHash);
        diBuilderCls.getMethod("setDiscoveryMediumTypes", int.class).invoke(dib, 8);
        diBuilderCls.getMethod("setConnectMediumTypes", int.class).invoke(dib, 0x410a3);
        diBuilderCls.getMethod("setIsCutOff", boolean.class).invoke(dib, false);
        diBuilderCls.getMethod("setGroupId", int.class).invoke(dib, 0);
        diBuilderCls.getMethod("setNoGroupId", long.class).invoke(dib, 0L);
        diBuilderCls.getMethod("setCapability", int.class).invoke(dib, 0);
        diBuilderCls.getMethod("setCapabilityV2", int.class).invoke(dib, 0);
        Object deviceInfo = diBuilderCls.getMethod("build").invoke(dib);

        Class<?> ddBuilderCls = Class.forName("com.xiaomi.continuity.netbus.DiscoveryData$Builder", true, sAppCl);
        Object ddb = ddBuilderCls.getConstructor().newInstance();
        ddBuilderCls.getMethod("setMediumType", int.class).invoke(ddb, 8);
        ddBuilderCls.getMethod("setDataType", int.class).invoke(ddb, 1);
        ddBuilderCls.getMethod("setData", byte[].class).invoke(ddb, (Object) new byte[0]);
        ddBuilderCls.getMethod("setExtendData", byte[].class).invoke(ddb, (Object) ext);
        Object discoveryData = ddBuilderCls.getMethod("build").invoke(ddb);

        StringBuilder hex = new StringBuilder();
        for (byte b : ext) hex.append(String.format(Locale.US, "%02x", b & 0xff));
        Log.i(Xp.TAG, "onehop peer parsed id=" + deviceId + " name=" + deviceName
                + " type=" + deviceType + " uidHash=" + uidHash
                + " advLen=" + (adv == null ? -1 : adv.length) + " ext=" + hex);

        clearStaleOneHopTaskIfBusy();
        if (legacyShare) {
            injectLegacyShareIntent(ctx, legacyUris);
            Log.i(Xp.TAG, "legacy share intent ready n=" + legacyUris.size());
        }

        Intent i = new Intent(ACTION_DISC_FOUND);
        i.setClassName(TAP_SHARE_PKG, ONEHOP_SERVICE);
        i.putExtra("need_foreground", true);
        i.putExtra(EXTRA_DISC_SERVICE_ID, ONEHOP_SERVICE_ID);
        i.putExtra(EXTRA_DISC_DEVICE_INFO, (Parcelable) deviceInfo);
        i.putExtra("remote_discovery_data", (Parcelable) discoveryData);
        boolean started = false;
        try {
            ctx.startForegroundService(i);
            started = true;
            Log.i(Xp.TAG, "onehop startForegroundService sent");
        } catch (Throwable t) {
            Log.w(Xp.TAG, "onehop startForegroundService failed: " + t);
        }
        if (!started) {
            try {
                ctx.startService(i);
                Log.i(Xp.TAG, "onehop startService sent");
            } catch (Throwable t) {
                Log.e(Xp.TAG, "onehop startService failed", t);
            }
        }
    }

    private static byte[] decodeAdv(String peerUrl) {
        try {
            Uri u = Uri.parse(peerUrl);
            String adv = u.getQueryParameter("advdata");
            if (adv == null || adv.isEmpty()) adv = u.getQueryParameter("adv");
            if (adv == null || adv.isEmpty()) return null;
            return Base64.decode(adv, Base64.DEFAULT);
        } catch (Throwable t) {
            Log.w(Xp.TAG, "onehop decode adv failed", t);
            return null;
        }
    }

    private static String parseAdvName(byte[] b) {
        try {
            for (int i = 0; i + 2 < b.length; i++) {
                if ((b[i] & 0xff) != 2) continue;
                int len = b[i + 1] & 0xff;
                if (len < 4 || len > 40 || i + 2 + len > b.length) continue;
                boolean ascii = true;
                for (int j = 0; j < len; j++) {
                    int c = b[i + 2 + j] & 0xff;
                    if (c < 0x20 || c > 0x7e) { ascii = false; break; }
                }
                if (ascii) return new String(b, i + 2, len, java.nio.charset.StandardCharsets.UTF_8);
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static byte[] parseAdvExtendData(byte[] b) {
        try {
            for (int i = b.length - 4; i >= 0; i--) {
                if ((b[i] & 0xff) == 0x2e && b[i + 1] == 0 && (b[i + 2] & 0xff) == 0x2e) {
                    int len = b[i + 3] & 0xff;
                    if (len > 0 && len <= 16 && i + 4 + len <= b.length) {
                        byte[] out = new byte[len];
                        System.arraycopy(b, i + 4, out, 0, len);
                        return out;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** 把系统分享面板的分享 Intent 通过 TapShareService 绑定进 MiShare 的碰一碰分享态。 */
    private static final class TapShareBridge {
        private static boolean sBound;

        private static final ServiceConnection CONN = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder service) {
                Log.i(Xp.TAG, "TapShareService connected: " + name);
            }
            @Override public void onServiceDisconnected(ComponentName name) {
                sBound = false;
                Log.i(Xp.TAG, "TapShareService disconnected: " + name);
            }
        };

        static synchronized void bind(Context ctx, Intent shareIntent) {
            if (ctx == null || shareIntent == null) return;
            if (!hasShareUris(shareIntent)) return;
            try {
                if (sBound) {
                    try { ctx.unbindService(CONN); } catch (Throwable ignored) {}
                    sBound = false;
                }
                Intent svc = new Intent();
                svc.setClassName(TAP_SHARE_PKG, TAP_SHARE_SVC);
                svc.setAction(ACTION_SYSTEM_SHARE_BIND_TAP_SHARE);
                Bundle extras = new Bundle();
                extras.putParcelable("android.intent.extra.INTENT", shareIntent);
                svc.putExtras(extras);
                boolean ok = ctx.bindService(svc, CONN, Context.BIND_AUTO_CREATE);
                sBound = ok;
                Log.i(Xp.TAG, "TapShareService bind=" + ok + " uris=" + countUris(shareIntent));
            } catch (Throwable t) {
                Log.w(Xp.TAG, "TapShareService bind failed", t);
            }
        }

        static synchronized void unbind(Context ctx) {
            if (!sBound || ctx == null) return;
            try { ctx.unbindService(CONN); } catch (Throwable ignored) {}
            sBound = false;
            Log.i(Xp.TAG, "TapShareService unbound");
        }

        private static boolean hasShareUris(Intent intent) {
            return countUris(intent) > 0;
        }

        static int countUris(Intent intent) {
            int count = 0;
            try {
                android.content.ClipData clip = intent.getClipData();
                if (clip != null) {
                    for (int i = 0; i < clip.getItemCount(); i++) {
                        if (clip.getItemAt(i).getUri() != null) count++;
                    }
                }
                if (count == 0 && intent.getData() != null) count = 1;
            } catch (Throwable ignored) {}
            return count;
        }

        private TapShareBridge() {}
    }
}
