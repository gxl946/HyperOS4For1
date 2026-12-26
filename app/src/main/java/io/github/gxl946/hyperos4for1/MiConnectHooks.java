package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.libxposed.api.XposedModule;

/**
 * Runs inside com.xiaomi.mi_connect_service (小米互联服务).
 * K40's HyperOS 1 build lacks HyperOS 4's MiNfcAdapter tap-share bridge methods, and its
 * NfcRcvService does not know MITOUCH_IDM_TAG_HANDOFF. Fake the NfcHelper support checks
 * and translate the HyperOS 4 handoff intent into K40's native onNfcTransmit(advData,...).
 */
final class MiConnectHooks {
    private static final String ACTION_IDM_TAG_HANDOFF = "com.miui.nfc.action.MITOUCH_IDM_TAG_HANDOFF";
    private static final String ACTION_TRANSMIT_DONE = "com.miui.nfc.action.MITOUCH_TRANSMIT_DONE";
    private static final String ACTION_TAP_PEER_READY = "io.github.gxl946.hyperos4for1.action.TAP_PEER_READY";
    private static final String WRAPPER = "com.wrapper.nfc.";
    private static final String ACTION_TAP_STATE = "io.github.gxl946.hyperos4for1.action.TAP_STATE";
    private static final String NFC_URL_RCV = "https://g.hyperconnect.mi.com/oneHop/receive?deviceid=%s&advdata=%s";
    private static final ExecutorService TAP_IO = Executors.newSingleThreadExecutor();
    private static volatile ClassLoader sCl;
    private static volatile long sWaitStartAt;

    private MiConnectHooks() {}

    static void init(final XposedModule mod, ClassLoader cl) {
        sCl = cl;
        Class<?> helper = null;
        try {
            helper = Class.forName(WRAPPER + "NfcHelper", false, cl);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "NfcHelper class missing", t);
        }
        if (helper != null) hookNfcHelper(mod, helper);

        try {
            Class<?> rcv = Class.forName(WRAPPER + "NfcRcvService", false, cl);
            Xp.around(mod, rcv, "onStartCommand", 3, "hos4-miconnect-handoff", new Xp.AroundAction() {
                @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, java.util.List<Object> args) throws Throwable {
                    if (!TapShareGate.enabled(currentContext(null))) return chain.proceed();
                    Object intentObj = args != null && !args.isEmpty() ? args.get(0) : null;
                    if (intentObj instanceof Intent) {
                        Intent intent = (Intent) intentObj;
                        if (ACTION_IDM_TAG_HANDOFF.equals(intent.getAction())) {
                            handleHandoff(intent);
                            return 2; // START_NOT_STICKY, skip stock handler
                        }
                        if (ACTION_TRANSMIT_DONE.equals(intent.getAction())) {
                            String peerUrl = intent.getStringExtra("PEER_URL");
                            if (peerUrl != null && peerUrl.contains("g.hyperconnect.mi.com")) {
                                savePeerUrlAndNotify(currentContext(null), peerUrl, "transmitDone");
                            }
                        }
                    }
                    return chain.proceed();
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "NfcRcvService hook failed", t);
        }
    }

    private static void hookNfcHelper(final XposedModule mod, Class<?> helper) {
        Xp.around(mod, helper, "isDeviceSupportedTapShare", 0, "hos4-nfchelper-tapshare", new Xp.AroundAction() {
            @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, java.util.List<Object> args) throws Throwable {
                if (!TapShareGate.enabled(currentContext(thisObj))) return chain.proceed();
                Log.i(Xp.TAG, "NfcHelper.isDeviceSupportedTapShare -> true");
                return Boolean.TRUE;
            }
        });
        Xp.around(mod, helper, "isMiTouchSupported", 0, "hos4-nfchelper-mitouch", new Xp.AroundAction() {
            @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, java.util.List<Object> args) throws Throwable {
                if (!TapShareGate.enabled(currentContext(thisObj))) return chain.proceed();
                return Boolean.TRUE;
            }
        });
        Xp.around(mod, helper, "isSupportMiNfc", 1, "hos4-nfchelper-support", new Xp.AroundAction() {
            @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, java.util.List<Object> args) throws Throwable {
                if (!TapShareGate.enabled(currentContext(thisObj))) return chain.proceed();
                return Boolean.TRUE;
            }
        });
        Xp.around(mod, helper, "initMiNfcAdapter", 0, "hos4-nfchelper-initadapter", new Xp.AroundAction() {
            @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, java.util.List<Object> args) throws Throwable {
                if (!TapShareGate.enabled(currentContext(thisObj))) return chain.proceed();
                // Keep the real support flag at "supported" (1) as well. At cold boot the
                // native lyra JNI wrapper has been seen calling into NfcHelper before/around
                // hook installation; the original isSupportMiNfc() returns
                // (mIsSupportSpecialNfc == 1), so leaving it 0 made NFC tap advertising
                // report support=0 until MiConnect was force-stopped. Setting it here also
                // lets the following notifySupportChange() fire with the right value.
                try {
                    Field f = helper.getDeclaredField("mIsSupportSpecialNfc");
                    f.setAccessible(true);
                    Object v = f.get(null);
                    if (v instanceof AtomicInteger) {
                        ((AtomicInteger) v).set(1);
                    }
                } catch (Throwable t) {
                    Log.w(Xp.TAG, "force tap support flag failed", t);
                }
                Log.i(Xp.TAG, "NfcHelper.initMiNfcAdapter faked ok");
                return 0;
            }
        });
        Xp.around(mod, helper, "startWaitTransmit", 4, "hos4-nfchelper-wait", new Xp.AroundAction() {
            @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, java.util.List<Object> args) throws Throwable {
                if (!TapShareGate.enabled(currentContext(thisObj))) return chain.proceed();
                Log.i(Xp.TAG, "NfcHelper.startWaitTransmit faked: " + args);
                String dev = argStr(args, 0);
                String adv = argStr(args, 1);
                sWaitStartAt = System.currentTimeMillis();
                persistTapState(thisObj, dev, adv, true);
                return Boolean.TRUE;
            }
        });
        Xp.around(mod, helper, "saveLocalUrl", 2, "hos4-nfchelper-saveurl", new Xp.AroundAction() {
            @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, java.util.List<Object> args) throws Throwable {
                if (!TapShareGate.enabled(currentContext(thisObj))) return chain.proceed();
                Log.i(Xp.TAG, "NfcHelper.saveLocalUrl faked: " + args);
                // K40 4.13.7: saveLocalUrl(deviceId, advdata) - confirmed by runtime log.
                // This is a background URL refresh (every ~10s), NOT the "waiting to tap"
                // trigger. Only startWaitTransmit() should switch K40 into sender/T4T mode.
                String dev = argStr(args, 0);
                String adv = argStr(args, 1);
                persistLocalUrl(thisObj, dev, adv);
                return Boolean.TRUE;
            }
        });
        Xp.around(mod, helper, "cancelWaitTransmit", 0, "hos4-nfchelper-cancel0", new Xp.AroundAction() {
            @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, java.util.List<Object> args) throws Throwable {
                if (!TapShareGate.enabled(currentContext(thisObj))) return chain.proceed();
                handleCancel(thisObj);
                return 0;
            }
        });
        Xp.around(mod, helper, "cancelWaitTransmit", 1, "hos4-nfchelper-cancel1", new Xp.AroundAction() {
            @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, java.util.List<Object> args) throws Throwable {
                if (!TapShareGate.enabled(currentContext(thisObj))) return chain.proceed();
                handleCancel(thisObj);
                return 0;
            }
        });
        Xp.around(mod, helper, "deleteLocalUrl", 0, "hos4-nfchelper-deleteurl", new Xp.AroundAction() {
            @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, java.util.List<Object> args) throws Throwable {
                if (!TapShareGate.enabled(currentContext(thisObj))) return chain.proceed();
                handleCancel(thisObj);
                return 0;
            }
        });
    }

    /** Ignore a stale cancel/delete that races in right after a fresh startWaitTransmit(). */
    private static void handleCancel(Object helper) {
        try {
            Context ctx = currentContext(helper);
            boolean active = ctx != null && Config.getBool(ctx, Config.KEY_TAP_ACTIVE, false);
            long elapsed = System.currentTimeMillis() - sWaitStartAt;
            if (active && sWaitStartAt > 0 && elapsed >= 0 && elapsed < 2500L) {
                Log.i(Xp.TAG, "cancel ignored right after startWaitTransmit elapsed=" + elapsed + "ms");
                return;
            }
        } catch (Throwable ignored) {}
        persistTapState(helper, null, null, false);
    }

    private static String argStr(java.util.List<Object> args, int i) {
        if (args == null || i < 0 || i >= args.size()) return "";
        Object o = args.get(i);
        return o instanceof String ? (String) o : "";
    }

    private static Context currentContext(Object helper) {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Context) return (Context) app;
        } catch (Throwable ignored) {}
        if (helper != null) {
            for (String name : new String[]{"mContext", "context", "mAppContext"}) {
                Object v = Xp.getField(helper, name);
                if (v instanceof Context) return (Context) v;
            }
        }
        return null;
    }

    private static String buildLocalUrl(String deviceId, String advdata) {
        if (deviceId == null || deviceId.isEmpty() || advdata == null || advdata.isEmpty()) return "";
        try {
            return String.format(Locale.US, NFC_URL_RCV, deviceId,
                    URLEncoder.encode(advdata, "UTF-8"));
        } catch (Throwable t) {
            return "";
        }
    }

    /** Cache K40's background-refreshed OneHop advert without activating tap-share. */
    private static void persistLocalUrl(final Object helper, final String deviceId,
                                        final String advdata) {
        final Context ctxNow = currentContext(helper);
        TAP_IO.execute(new Runnable() {
            @Override public void run() {
                try {
                    Context ctx = ctxNow != null ? ctxNow : currentContext(null);
                    if (ctx == null) return;
                    if (!TapShareGate.enabled(ctx)) return;
                    if (Config.getBool(ctx, Config.KEY_TAP_ACTIVE, false)) {
                        // Keep the URL that startWaitTransmit() exposed in T4T stable during
                        // the active wait window; background refreshes must not rewrite it.
                        Log.i(Xp.TAG, "saveLocalUrl ignored while tap active");
                        return;
                    }
                    String url = buildLocalUrl(deviceId, advdata);
                    if (url.isEmpty()) return;
                    Config.setString(ctx, Config.KEY_TAP_DEVICE_ID, deviceId);
                    Config.setString(ctx, Config.KEY_TAP_ADVDATA, advdata);
                    Config.setString(ctx, Config.KEY_TAP_URL, url);
                    Config.setString(ctx, Config.KEY_TAP_TIME, String.valueOf(System.currentTimeMillis()));
                    Log.i(Xp.TAG, "local url cached (inactive) url=" + url);
                } catch (Throwable t) {
                    Log.e(Xp.TAG, "cache local url failed", t);
                }
            }
        });
    }

    /** Capture K40's real OneHop advert and tell com.android.nfc to expose it via T4T NFCEE. */
    private static void persistTapState(final Object helper, final String deviceId,
                                        final String advdata, final boolean active) {
        final Context ctxNow = currentContext(helper);
        TAP_IO.execute(new Runnable() {
            @Override public void run() {
                try {
                    Context ctx = ctxNow != null ? ctxNow : currentContext(null);
                    if (ctx == null) {
                        Log.w(Xp.TAG, "tap state no context active=" + active);
                        return;
                    }
                    if (active && !TapShareGate.enabled(ctx)) {
                        Log.i(Xp.TAG, "tap state active skipped: tap share disabled");
                        return;
                    }
                    if (active) {
                        String url = buildLocalUrl(deviceId, advdata);
                        if (url.isEmpty()) {
                            Log.w(Xp.TAG, "tap state empty adv/dev: " + deviceId);
                            return;
                        }
                        Config.setString(ctx, Config.KEY_TAP_DEVICE_ID, deviceId);
                        Config.setString(ctx, Config.KEY_TAP_ADVDATA, advdata);
                        Config.setString(ctx, Config.KEY_TAP_URL, url);
                        Config.setString(ctx, Config.KEY_TAP_TIME, String.valueOf(System.currentTimeMillis()));
                        Config.setBool(ctx, Config.KEY_TAP_ACTIVE, true);
                        Log.i(Xp.TAG, "tap state saved url=" + url);
                    } else {
                        Config.setString(ctx, Config.KEY_TAP_TIME, "");
                        Config.setBool(ctx, Config.KEY_TAP_ACTIVE, false);
                        Log.i(Xp.TAG, "tap state cleared");
                    }
                    Intent i = new Intent(ACTION_TAP_STATE);
                    i.setPackage("com.android.nfc");
                    i.putExtra("active", active);
                    ctx.sendBroadcast(i);
                } catch (Throwable t) {
                    Log.e(Xp.TAG, "persist tap state failed", t);
                }
            }
        });
    }

    private static void savePeerUrlAndNotify(Context ctx, String url, String source) {
        try {
            if (ctx == null) ctx = currentContext(null);
            if (ctx == null) {
                Log.w(Xp.TAG, "save peer url no ctx source=" + source);
                return;
            }
            if (!TapShareGate.enabled(ctx)) return;
            Config.setString(ctx, Config.KEY_TAP_PEER_URL, url);
            Config.setString(ctx, Config.KEY_TAP_PEER_TIME, String.valueOf(System.currentTimeMillis()));
            Config.setString(ctx, Config.KEY_TAP_PEER_HANDLED, "");
            Log.i(Xp.TAG, "peer url saved source=" + source + " url=" + url);
            Intent b = new Intent(ACTION_TAP_PEER_READY);
            b.setPackage("com.miui.mishare.connectivity");
            b.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            ctx.sendBroadcast(b);
            Log.i(Xp.TAG, "peer ready broadcast sent source=" + source);
        } catch (Throwable t) {
            Log.w(Xp.TAG, "save peer url failed source=" + source, t);
        }
    }

    private static void handleHandoff(Intent intent) {
        if (!TapShareGate.enabled(currentContext(null))) return;
        ArrayList<String> urls = intent.getStringArrayListExtra("PEER_URLS");
        if (urls == null || urls.isEmpty()) {
            Log.w(Xp.TAG, "handoff without urls");
            return;
        }
        for (String url : urls) {
            if (url == null || !url.contains("g.hyperconnect.mi.com")) continue;
            String adv = null;
            try {
                Uri u = Uri.parse(url);
                adv = u.getQueryParameter("advdata");
                if (adv == null || adv.isEmpty()) adv = u.getQueryParameter("adv");
            } catch (Throwable ignored) {}
            if (adv == null || adv.isEmpty()) {
                int q = url.indexOf('?');
                if (q >= 0) adv = url.substring(q + 1);
            }
            if (adv == null || adv.isEmpty()) continue;
            Log.i(Xp.TAG, "handoff -> onNfcTransmit type=1 advlen=" + adv.length() + " url=" + url);
            savePeerUrlAndNotify(currentContext(null), url, "handoff");
            try {
                Class<?> w = Class.forName(WRAPPER + "NfcSysWrapper", true, sCl);
                Method m = w.getDeclaredMethod("onNfcTransmit", String.class, int.class, int.class);
                m.setAccessible(true);
                m.invoke(null, adv, 1, 1); // K40 NfcReaderType.NFC_READER_MI(1), NFC_WORK_MODE_READER(1)
            } catch (Throwable t) {
                Log.e(Xp.TAG, "onNfcTransmit call failed", t);
            }
        }
    }
}
