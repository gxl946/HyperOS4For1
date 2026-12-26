package io.github.gxl946.hyperos4for1;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.Tag;
import android.nfc.tech.IsoDep;
import android.nfc.tech.Ndef;
import android.net.Uri;
import android.util.Base64;
import android.util.Log;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.libxposed.api.XposedModule;

/**
 * Runs inside com.android.nfc. HyperOS 4 TapShare (贴贴分享) exposes an NDEF URI on
 * https://g.hyperconnect.mi.com/...; HyperOS 1 MiConnect does not understand it, so the
 * stock dispatcher falls through to com.miui.tsmclient (小米智能卡). Intercept those tags
 * and hand them to MiConnect's NfcRcvService instead.
 */
final class NfcDispatchHooks {
    private static final String HYPERCONNECT = "g.hyperconnect.mi.com";
    private static final String ACTION_IDM_TAG_HANDOFF = "com.miui.nfc.action.MITOUCH_IDM_TAG_HANDOFF";
    private static final String ACTION_TAP_STATE = "io.github.gxl946.hyperos4for1.action.TAP_STATE";
    /** T4T NDEF file id exposed by SN100 T4T NFCEE (CC lives in E103, NDEF data in E104). */
    private static final byte[] T4T_FILE_NDEF = new byte[]{(byte) 0xE1, 0x04};
    private static final ExecutorService T4T_IO = Executors.newSingleThreadExecutor();
    private static volatile ClassLoader sCl;
    private static volatile boolean sTapReceiverRegistered;
    private static volatile String sLastT4tUrl = "";
    private static volatile boolean sLastT4tActive;
    private static volatile long sTapShareGuardUntil;
    private static final String ACTION_MITOUCH_TRANSMIT_DONE = "com.miui.nfc.action.MITOUCH_TRANSMIT_DONE";
    private static final String TAP_HCE_PKG = "io.github.gxl946.hyperos4for1";
    private static final String TAP_HCE_CLS = "io.github.gxl946.hyperos4for1.TapPrivateHceService";
    private static final String MISHARE_PKG = "com.miui.mishare.connectivity";
    private static final Object T4T_LOCK = new Object();
    private static final Object DISC_LOCK = new Object();
    private static volatile boolean sListenOnly;
    private static volatile long sListenSetAt;
    private static volatile boolean sRemoteFieldActive;
    private static volatile int sListenGen = 0;
    private static volatile boolean sTapHceRouteOn;

    private NfcDispatchHooks() {}

    static void init(final XposedModule mod, ClassLoader cl) {
        sCl = cl;
        try { registerTapReceiver(mod); } catch (Throwable t) { Log.e(Xp.TAG, "NFC tap receiver init failed", t); }
        // K40's AidRoutingManager.configureRouting() skips every AID when the default
        // route is the eSE (GetDefaultRouteLoc()==1), except AIDs accepted by
        // isForcedHceAid(). That left our private tap AID (category "other") out of the
        // NFCC routing table, so K80's private-AID select went to the eSE and fell
        // through to MiPay transit card. Force our private AID onto the host route while
        // it is present in the route cache (i.e. while TapPrivateHceService is preferred).
        try {
            Class<?> arm = Class.forName("com.android.nfc.cardemulation.AidRoutingManager", false, cl);
            Xp.around(mod, arm, "isForcedHceAid", 1, "hos4-nfc-forced-hce", new Xp.AroundAction() {
                @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, java.util.List<Object> args) throws Throwable {
                    if (!TapShareGate.enabled(currentApplication())) return chain.proceed();
                    Object aid = args != null && !args.isEmpty() ? args.get(0) : null;
                    if (aid instanceof String && TapNdef.AID_PRIVATE_TAP_HEX.equalsIgnoreCase((String) aid)) {
                        Log.i(Xp.TAG, "NFC forced HCE AID override: " + aid);
                        return Boolean.TRUE;
                    }
                    return chain.proceed();
                }
            });
            Log.i(Xp.TAG, "NFC forced HCE AID hook ready");
        } catch (Throwable t) {
            Log.e(Xp.TAG, "NFC forced HCE AID hook failed", t);
        }
        try {
            Class<?> dispatcher = Class.forName("com.android.nfc.NfcDispatcher", false, cl);
            Xp.around(mod, dispatcher, "dispatchTag", 1, "hos4-nfc-dispatch-tag", new Xp.AroundAction() {
                @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, java.util.List<Object> args) throws Throwable {
                    if (!TapShareGate.enabled(currentApplication())) return chain.proceed();
                    Object tagObj = args != null && !args.isEmpty() ? args.get(0) : null;
                    if (!(tagObj instanceof Tag)) return chain.proceed();
                    Tag tag = (Tag) tagObj;
                    try {
                        if (hasTech(tag, "android.nfc.tech.IsoDep")) {
                            UnionTapReader.Info info = UnionTapReader.read(tag);
                            if (info != null && info.type == 3 && info.port > 0 && info.ip != null && !info.ip.isEmpty()) {
                                Context ctx = (Context) Xp.getField(thisObj, "mContext");
                                Log.i(Xp.TAG, "NFC union tap-share -> " + info.summary());
                                if (ctx != null) launchTapShare(ctx, info);
                                return 1;
                            }
                            if (info != null) {
                                Log.i(Xp.TAG, "NFC union tap-share non-LAN: " + info.summary());
                                Context ctx = (Context) Xp.getField(thisObj, "mContext");
                                if (ctx != null) launchTapShareP2p(ctx, info);
                                return 1;
                            }
                        }
                    } catch (Throwable t) {
                        Log.e(Xp.TAG, "NFC union read failed", t);
                    }
                    NdefMessage msg = null;
                    try {
                        msg = readNdef(tag);
                        ArrayList<String> urls = extractHyperconnectUrls(msg);
                        if (!urls.isEmpty()) {
                            Context ctx = (Context) Xp.getField(thisObj, "mContext");
                            Log.i(Xp.TAG, "NFC tap-share tag: tech=" + Arrays.toString(tag.getTechList())
                                    + " urls=" + urls);
                            // HyperOS 4's MiTouch T4T reader expects the reader phone to write its
                            // own OneHop URL back into the same NDEF file before the tag leaves the
                            // field. Read-only leaves K80 with "peer data is empty" and no connection.
                            sTapShareGuardUntil = System.currentTimeMillis() + 3000L;
                            String localUrl = writeBackLocalUrl(tag, msg, urls.get(0), ctx);
                            Log.i(Xp.TAG, "NFC tap-share writeback url=" + localUrl);
                            if (ctx != null) forwardToMiConnect(ctx, urls, tag);
                            return 1;
                        }
                        Log.d(Xp.TAG, "NFC tag not hyperconnect: tech=" + Arrays.toString(tag.getTechList())
                                + " ndef=" + describe(msg));
                    } catch (Throwable t) {
                        Log.e(Xp.TAG, "NFC dispatch inspect failed", t);
                    }
                    if (System.currentTimeMillis() < sTapShareGuardUntil) {
                        Log.i(Xp.TAG, "NFC tap-share guard swallow follow-up tag tech="
                                + Arrays.toString(tag.getTechList()));
                        return 1;
                    }
                    try {
                        if (msg != null && describe(msg).contains("tap_top")) {
                            Context ctx = (Context) Xp.getField(thisObj, "mContext");
                            if (ctx != null && Config.getBool(ctx, Config.KEY_TAP_ACTIVE, false)) {
                                Log.i(Xp.TAG, "NFC tap active: swallowed peer tap_top tag");
                                return 1;
                            }
                        }
                    } catch (Throwable t) {
                        Log.e(Xp.TAG, "NFC tap_top swallow failed", t);
                    }
                    return chain.proceed();
                }
            });
            Log.i(Xp.TAG, "NfcDispatchHooks installed (union t4t)");
        } catch (Throwable t) {
            Log.e(Xp.TAG, "NfcDispatchHooks init failed", t);
        }
        try {
            Class<?> nfcSvc = Class.forName("com.android.nfc.NfcService", false, cl);
            Xp.after(mod, nfcSvc, "onRemoteFieldActivated", 0, "hos4-nfc-field-on", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, java.util.List<Object> args) {
                    if (!TapShareGate.enabled(currentApplication())) return;
                    sRemoteFieldActive = true;
                    Log.i(Xp.TAG, "NFC remote field activated listenOnly=" + sListenOnly
                            + " tap=" + sLastT4tActive);
                }
            });
            Xp.after(mod, nfcSvc, "onRemoteFieldDeactivated", 0, "hos4-nfc-field-off", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, java.util.List<Object> args) {
                    if (!TapShareGate.enabled(currentApplication())) return;
                    sRemoteFieldActive = false;
                    boolean wasSender = sListenOnly && sLastT4tActive;
                    Log.i(Xp.TAG, "NFC remote field deactivated listenOnly=" + sListenOnly
                            + " tap=" + sLastT4tActive);
                    if (wasSender) schedulePeerCheck("field-off");
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "NFC remote field hooks failed", t);
        }
        // K40's MiNfcAdapterService auto-recovers discovery after 20s by calling
        // setDiscoveryTech(3, 3847) from a handler message. While we are acting as the
        // T4T sender card, swallow that single recovery call so the phone never falls
        // back to polling and reads K80's transit card in the middle of a tap.
        try {
            Class<?> miAdapter = Class.forName("com.android.nfc.NfcService$MiNfcAdapterService", false, cl);
            Xp.around(mod, miAdapter, "setDiscoveryTech", 2, "hos4-nfc-discovery-guard", new Xp.AroundAction() {
                @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, java.util.List<Object> args) throws Throwable {
                    if (!TapShareGate.enabled(currentApplication())) return chain.proceed();
                    try {
                        int mode = args != null && args.size() > 0 && args.get(0) instanceof Number
                                ? ((Number) args.get(0)).intValue() : 0;
                        int mask = args != null && args.size() > 1 && args.get(1) instanceof Number
                                ? ((Number) args.get(1)).intValue() : 0;
                        if (sListenOnly && sLastT4tActive && mode == 3 && mask == 3847) {
                            Log.i(Xp.TAG, "NFC auto-recovery swallowed while listen-only tap active");
                            return Boolean.TRUE;
                        }
                    } catch (Throwable ignored) {}
                    return chain.proceed();
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "NFC discovery guard hook failed", t);
        }
    }

    private static boolean hasTech(Tag tag, String tech) {
        String[] list = tag.getTechList();
        if (list == null) return false;
        for (String s : list) if (tech.equals(s)) return true;
        return false;
    }

    private static void launchTapShare(Context ctx, UnionTapReader.Info info) {
        try {
            Intent i = new Intent();
            i.setClassName("io.github.gxl946.hyperos4for1", "io.github.gxl946.hyperos4for1.TapShareActivity");
            i.putExtra("peer_ip", info.ip);
            i.putExtra("peer_port", info.port);
            i.putExtra("peer_name", info.name);
            i.putExtra("peer_id", info.deviceId);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            ctx.startActivity(i);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "launch TapShareActivity failed", t);
        }
    }

    private static void launchTapShareP2p(Context ctx, UnionTapReader.Info info) {
        try {
            Intent i = new Intent();
            i.setClassName("io.github.gxl946.hyperos4for1", "io.github.gxl946.hyperos4for1.TapShareActivity");
            i.putExtra("peer_name", info.name);
            i.putExtra("peer_p2p", true);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            ctx.startActivity(i);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "launch TapShareActivity(p2p) failed", t);
        }
    }

    private static NdefMessage readNdef(Tag tag) {
        Ndef ndef = Ndef.get(tag);
        if (ndef == null) return null;
        NdefMessage msg = ndef.getCachedNdefMessage();
        if (msg != null) return msg;
        try {
            ndef.connect();
            msg = ndef.getNdefMessage();
        } catch (Throwable t) {
            Log.w(Xp.TAG, "NFC NDEF read failed: " + t);
        } finally {
            try { ndef.close(); } catch (Throwable ignored) {}
        }
        return msg;
    }

    private static ArrayList<String> extractHyperconnectUrls(NdefMessage msg) {
        ArrayList<String> out = new ArrayList<>();
        if (msg == null) return out;
        NdefRecord[] records = msg.getRecords();
        if (records == null) return out;
        for (NdefRecord r : records) {
            if (r == null) continue;
            try {
                Uri uri = null;
                if (r.getTnf() == NdefRecord.TNF_WELL_KNOWN && Arrays.equals(r.getType(), NdefRecord.RTD_URI)) {
                    uri = r.toUri();
                } else if (r.getTnf() == NdefRecord.TNF_ABSOLUTE_URI) {
                    uri = Uri.parse(new String(r.getType(), StandardCharsets.UTF_8));
                } else if (r.getTnf() == NdefRecord.TNF_MIME_MEDIA) {
                    String mime = r.toMimeType();
                    if (mime != null && mime.contains("hyperconnect")) {
                        String s = new String(r.getPayload(), StandardCharsets.UTF_8).trim();
                        if (s.startsWith("http")) uri = Uri.parse(s);
                    }
                }
                if (uri != null && uri.toString().contains(HYPERCONNECT)) {
                    out.add(uri.toString());
                }
            } catch (Throwable ignored) {}
        }
        return out;
    }

    private static String describe(NdefMessage msg) {
        if (msg == null) return "null";
        StringBuilder sb = new StringBuilder();
        for (NdefRecord r : msg.getRecords()) {
            try {
                sb.append("[tnf=").append(r.getTnf()).append(" type=")
                        .append(new String(r.getType(), StandardCharsets.UTF_8)).append(" uri=");
                try { sb.append(r.toUri()); } catch (Throwable t) { sb.append("?"); }
                sb.append("]");
            } catch (Throwable ignored) {}
        }
        return sb.toString();
    }

    private static String writeBackLocalUrl(Tag tag, NdefMessage msg, String peerUrl, Context ctx) {
        try {
            String localUrl = Config.getString(ctx, Config.KEY_TAP_URL, "");
            if (localUrl == null || localUrl.isEmpty()) {
                String dev = Config.getString(ctx, Config.KEY_TAP_DEVICE_ID, "");
                String adv = Config.getString(ctx, Config.KEY_TAP_ADVDATA, "");
                if (!dev.isEmpty() && !adv.isEmpty()) {
                    localUrl = "https://g.hyperconnect.mi.com/oneHop/receive?deviceid=" + dev
                            + "&advdata=" + URLEncoder.encode(adv, "UTF-8");
                }
            }
            if (localUrl == null || localUrl.isEmpty()) {
                Log.w(Xp.TAG, "NFC tap-share writeback skipped: no captured K40 OneHop url");
                return "no-local-url";
            }
            byte[] localTapNdef = TapNdef.bytes(localUrl);
            Log.i(Xp.TAG, "NFC tap-share local TapNdef len=" + localTapNdef.length
                    + " head=" + hex(localTapNdef, 48));
            // HyperOS 4 (K80) reader no longer accepts a standard NDEF write. It selects the
            // private tap AID, writes its own NDEF, reads ours back and sends VERIFY. Do that
            // over IsoDep first; fall back to stock NDEF writeback for older readers.
            try {
                IsoDep iso = IsoDep.get(tag);
                if (iso != null && tryPrivateReaderWrite(iso, localTapNdef)) {
                    Log.i(Xp.TAG, "NFC tap-share private reader writeback ok localUrl=" + localUrl);
                    return localUrl;
                }
            } catch (Throwable t) {
                Log.w(Xp.TAG, "NFC tap-share private reader path failed: " + t);
            }
            Log.i(Xp.TAG, "NFC tap-share private path unavailable, trying standard NDEF writeback");
            NdefRecord[] old = msg.getRecords();
            ArrayList<NdefRecord> out = new ArrayList<>();
            boolean replaced = false;
            if (old != null) {
                for (NdefRecord r : old) {
                    String s = recordUri(r);
                    if (!replaced && s != null && s.contains(HYPERCONNECT)) {
                        out.add(NdefRecord.createUri(localUrl));
                        replaced = true;
                    } else {
                        out.add(r);
                    }
                }
            }
            if (!replaced) out.add(0, NdefRecord.createUri(localUrl));
            NdefMessage newMsg = new NdefMessage(out.toArray(new NdefRecord[0]));
            Ndef ndef = Ndef.get(tag);
            if (ndef == null) return "no-ndef:" + localUrl;
            if (!ndef.isWritable()) return "readonly:" + localUrl;
            ndef.connect();
            try {
                ndef.writeNdefMessage(newMsg);
            } finally {
                try { ndef.close(); } catch (Throwable ignored) {}
            }
            Log.i(Xp.TAG, "NFC tap-share writeback ok len=" + newMsg.toByteArray().length
                    + " localUrl=" + localUrl);
            return localUrl;
        } catch (Throwable t) {
            Log.e(Xp.TAG, "NFC tap-share writeback failed", t);
            return "ERR:" + t;
        }
    }

    /** K40 reader against a HyperOS 4 sender card: private write + verify, then read peer file. */
    private static boolean tryPrivateReaderWrite(IsoDep iso, byte[] localNdef) {
        boolean connected = false;
        try {
            iso.connect();
            connected = true;
            iso.setTimeout(1500);
            byte[] r = iso.transceive(TapNdef.AID_MITOUCH_T4T);
            Log.i(Xp.TAG, "TAP-RDR select T4T aid -> " + hex(r, 12));
            if (!isOk(r)) return false;
            r = iso.transceive(TapNdef.AID_PRIVATE_TAP);
            Log.i(Xp.TAG, "TAP-RDR select private aid -> " + hex(r, 12));
            if (!isOk(r)) return false;

            byte[] peerPrivate = readPrivateNdef(iso);
            if (peerPrivate != null) {
                Log.i(Xp.TAG, "TAP-RDR peer private ndef len=" + peerPrivate.length
                        + " url=" + parseHyperconnectUrl(peerPrivate));
            }

            int total = localNdef.length;
            r = iso.transceive(new byte[]{0x00, (byte) 0xD6, 0x00, 0x00, 0x02,
                    (byte) ((total >> 8) & 0xFF), (byte) (total & 0xFF)});
            Log.i(Xp.TAG, "TAP-RDR write length=" + total + " -> " + hex(r, 12));
            if (!isOk(r)) return false;

            int off = 2;
            int pos = 0;
            while (pos < total) {
                int chunk = Math.min(248, total - pos);
                byte[] cmd = new byte[5 + chunk];
                cmd[0] = 0x00;
                cmd[1] = (byte) 0xD6;
                cmd[2] = (byte) ((off >> 8) & 0xFF);
                cmd[3] = (byte) (off & 0xFF);
                cmd[4] = (byte) chunk;
                System.arraycopy(localNdef, pos, cmd, 5, chunk);
                r = iso.transceive(cmd);
                Log.i(Xp.TAG, "TAP-RDR write chunk pos=" + pos + " off=" + off
                        + " len=" + chunk + " -> " + hex(r, 12));
                if (!isOk(r)) return false;
                pos += chunk;
                off += chunk;
            }
            r = iso.transceive(new byte[]{0x00, 0x20, 0x00, 0x00, 0x01, 0x00});
            Log.i(Xp.TAG, "TAP-RDR verify -> " + hex(r, 12));
            return isOk(r);
        } catch (Throwable t) {
            Log.w(Xp.TAG, "TAP-RDR private transceive failed: " + t);
            return false;
        } finally {
            if (connected) {
                try { iso.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static byte[] readPrivateNdef(IsoDep iso) {
        try {
            byte[] r = iso.transceive(new byte[]{0x00, (byte) 0xB0, 0x00, 0x00, 0x02});
            if (!isOk(r) || r.length < 4) return null;
            int len = ((r[0] & 0xFF) << 8) | (r[1] & 0xFF);
            if (len <= 0 || len > 4096) return null;
            byte[] data = new byte[len];
            int off = 2;
            int pos = 0;
            while (pos < len) {
                int chunk = Math.min(250, len - pos);
                byte[] cmd = new byte[]{0x00, (byte) 0xB0, (byte) ((off >> 8) & 0xFF),
                        (byte) (off & 0xFF), (byte) chunk};
                r = iso.transceive(cmd);
                if (!isOk(r) || r.length < 2) return null;
                int n = Math.min(chunk, r.length - 2);
                if (n <= 0) return null;
                System.arraycopy(r, 0, data, pos, n);
                pos += n;
                off += n;
            }
            return data;
        } catch (Throwable t) {
            Log.w(Xp.TAG, "TAP-RDR read private ndef failed: " + t);
            return null;
        }
    }

    private static boolean isOk(byte[] r) {
        return r != null && r.length >= 2
                && r[r.length - 2] == (byte) 0x90 && r[r.length - 1] == 0x00;
    }

    private static Context currentApplication() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Context) return (Context) app;
        } catch (Throwable ignored) {}
        return null;
    }

    private static void registerTapReceiver(final XposedModule mod) {
        Context app = currentApplication();
        if (app != null) { registerTapReceiver(app); return; }
        try {
            Xp.after(mod, android.app.Application.class, "onCreate", 0,
                    "hos4-nfc-tap-app", new Xp.AfterAction() {
                        @Override public void run(Object thisObj, Object result, java.util.List<Object> args) {
                            if (thisObj instanceof Context) registerTapReceiver((Context) thisObj);
                        }
                    });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "NFC tap Application hook failed", t);
        }
    }

    private static void registerTapReceiver(Context ctx) {
        if (ctx == null || sTapReceiverRegistered) return;
        synchronized (NfcDispatchHooks.class) {
            if (sTapReceiverRegistered) return;
            try {
                Context app = ctx.getApplicationContext();
                if (app == null) app = ctx;
                BroadcastReceiver receiver = new BroadcastReceiver() {
                    @Override public void onReceive(Context context, Intent intent) {
                        if (intent != null && ACTION_TAP_STATE.equals(intent.getAction())) {
                            scheduleApplyTapState(context == null ? currentApplication() : context, "broadcast");
                        }
                    }
                };
                app.registerReceiver(receiver, new IntentFilter(ACTION_TAP_STATE), Context.RECEIVER_EXPORTED);
                sTapReceiverRegistered = true;
                Log.i(Xp.TAG, "NFC tap state receiver ready");
                scheduleApplyTapState(app, "init");
            } catch (Throwable t) {
                Log.e(Xp.TAG, "NFC tap receiver register failed", t);
            }
        }
    }

    private static void scheduleApplyTapState(final Context ctx, final String reason) {
        if (ctx == null) return;
        T4T_IO.execute(new Runnable() {
            @Override public void run() {
                try { applyTapState(ctx, reason); }
                catch (Throwable t) { Log.e(Xp.TAG, "NFC apply tap state failed", t); }
            }
        });
    }

    private static void applyTapState(Context ctx, String reason) {
        boolean tapEnabled = TapShareGate.enabled(ctx);
        boolean active = tapEnabled && Config.getBool(ctx, Config.KEY_TAP_ACTIVE, false);
        if (!tapEnabled && Config.getBool(ctx, Config.KEY_TAP_ACTIVE, false)) {
            Config.setBool(ctx, Config.KEY_TAP_ACTIVE, false);
        }
        String url = Config.getString(ctx, Config.KEY_TAP_URL, "");
        if (active) {
            String timeStr = Config.getString(ctx, Config.KEY_TAP_TIME, "");
            long ts = 0L;
            try { ts = Long.parseLong(timeStr); } catch (Throwable ignored) {}
            if (ts <= 0L || System.currentTimeMillis() - ts > 75000L) {
                Log.i(Xp.TAG, "NFC tap state stale (ts=" + ts + ", reason=" + reason + ") -> clear");
                Config.setBool(ctx, Config.KEY_TAP_ACTIVE, false);
                active = false;
            }
        }
        if (!active || url == null || url.isEmpty()) {
            if (sLastT4tActive || sTapHceRouteOn) {
                Object svc = waitNfcService();
                if (svc != null) {
                    if (sLastT4tActive) clearT4t(svc, reason);
                    setTapHceRoute(svc, false);
                }
                sLastT4tActive = false;
                sLastT4tUrl = "";
            }
            Log.i(Xp.TAG, "NFC tap state inactive (" + reason + ")");
            return;
        }
        if (sLastT4tActive && url.equals(sLastT4tUrl)) return;
        Object svc = waitNfcService();
        if (svc == null) {
            Log.w(Xp.TAG, "NFC tap state active but NfcService unavailable");
            return;
        }
        writeLocalUrlToT4t(svc, url);
    }

    private static Object waitNfcService() {
        for (int i = 0; i < 20; i++) {
            Object svc = getNfcService();
            if (svc != null) return svc;
            try { Thread.sleep(250); } catch (InterruptedException ignored) { break; }
        }
        return null;
    }

    private static Object getNfcService() {
        try {
            Class<?> c = Class.forName("com.android.nfc.NfcService", false, sCl);
            return c.getMethod("getInstance").invoke(null);
        } catch (Throwable ignored) { return null; }
    }

    /**
     * Route K40's private tap AID (F078...) to TapPrivateHceService while K40 is the sender.
     * PreferredServices.setDefaultForNextTap() has no foreground-UID check and immediately
     * pushes a host route; registerPreferredForegroundService() (with MiShare's foreground
     * UID) keeps the route across repeated RF activations until the share state ends.
     */
    private static void setTapHceRoute(Object svc, boolean enable) {
        try {
            Object cm = Xp.getField(svc, "mCardEmulationManager");
            Object ps = cm == null ? null : Xp.getField(cm, "mPreferredServices");
            if (ps == null) {
                Log.w(Xp.TAG, "NFC tap HCE route: no mPreferredServices");
                return;
            }
            if (enable == sTapHceRouteOn) return;
            ComponentName comp = new ComponentName(TAP_HCE_PKG, TAP_HCE_CLS);
            Class<?> pc = ps.getClass();
            java.lang.reflect.Method setNext = pc.getMethod(
                    "setDefaultForNextTap", int.class, ComponentName.class);
            if (enable) {
                Object r = setNext.invoke(ps, 0, comp);
                Log.i(Xp.TAG, "NFC tap HCE route: setDefaultForNextTap -> " + r);
                int uid = -1;
                Context app = currentApplication();
                if (app != null) {
                    try {
                        uid = app.getPackageManager().getApplicationInfo(MISHARE_PKG, 0).uid;
                    } catch (Throwable t) {
                        Log.w(Xp.TAG, "NFC tap HCE route: MiShare uid lookup failed: " + t);
                    }
                }
                if (uid > 0) {
                    try {
                        java.lang.reflect.Method reg = pc.getMethod(
                                "registerPreferredForegroundService", ComponentName.class, int.class);
                        Object ok = reg.invoke(ps, comp, uid);
                        Log.i(Xp.TAG, "NFC tap HCE route: registerPreferredForegroundService uid="
                                + uid + " -> " + ok);
                    } catch (Throwable t) {
                        Log.w(Xp.TAG, "NFC tap HCE route: registerPreferredForegroundService failed: " + t);
                    }
                }
                sTapHceRouteOn = true;
            } else {
                int uid = -1;
                Context app = currentApplication();
                if (app != null) {
                    try {
                        uid = app.getPackageManager().getApplicationInfo(MISHARE_PKG, 0).uid;
                    } catch (Throwable ignored) {}
                }
                if (uid > 0) {
                    try {
                        java.lang.reflect.Method unreg = pc.getMethod(
                                "unregisterForegroundService", int.class);
                        unreg.setAccessible(true);
                        Object r = unreg.invoke(ps, uid);
                        Log.i(Xp.TAG, "NFC tap HCE route: unregisterForegroundService uid="
                                + uid + " -> " + r);
                    } catch (Throwable t) {
                        Log.w(Xp.TAG, "NFC tap HCE route: unregisterForegroundService failed: " + t);
                    }
                }
                try {
                    setNext.invoke(ps, 0, null);
                    Log.i(Xp.TAG, "NFC tap HCE route: cleared next-tap default");
                } catch (Throwable t) {
                    Log.w(Xp.TAG, "NFC tap HCE route: clear next-tap failed: " + t);
                }
                sTapHceRouteOn = false;
            }
        } catch (Throwable t) {
            Log.w(Xp.TAG, "NFC tap HCE route failed enable=" + enable + ": " + t);
        }
    }

    private static Object deviceHost(Object svc) {
        return Xp.getField(svc, "mDeviceHost");
    }

    private static void writeLocalUrlToT4t(Object svc, String url) {
        try {
            Object host = deviceHost(svc);
            if (host == null) {
                Log.w(Xp.TAG, "NFC T4T no mDeviceHost");
                return;
            }
            try {
                Object locked = Xp.call(host, "isLockedT4tData", new Class<?>[0]);
                Log.i(Xp.TAG, "NFC T4T locked=" + locked);
                if (Boolean.TRUE.equals(locked)) {
                    Object un = Xp.call(host, "doLockT4tData", new Class<?>[]{boolean.class}, false);
                    Log.i(Xp.TAG, "NFC T4T unlock -> " + un);
                }
            } catch (Throwable t) {
                Log.w(Xp.TAG, "NFC T4T lock check failed: " + t);
            }
            byte[] ndef = TapNdef.bytes(url);
            Context app = currentApplication();
            if (app != null) Config.setString(app, Config.KEY_TAP_PRIVATE_NDEF, "");
            // T4T NFCEE doWriteT4tData() validates and stores the raw NDEF message itself
            // (it rejects a buffer that starts with a 2-byte NLEN prefix: NDEF_MsgValidate=3).
            java.lang.reflect.Method m = host.getClass().getMethod("doWriteT4tData",
                    byte[].class, byte[].class, int.class);
            m.setAccessible(true);
            Object status;
            synchronized (T4T_LOCK) {
                status = m.invoke(host, T4T_FILE_NDEF, ndef, ndef.length);
            }
            Log.i(Xp.TAG, "NFC T4T write status=" + status + " ndefLen=" + ndef.length
                    + " head=" + hex(ndef, 12) + " url=" + url);
            int ok = status instanceof Number ? ((Number) status).intValue() : -999;
            if (ok >= 0) {
                sLastT4tUrl = url;
                sLastT4tActive = true;
                // K40 sender: our private tap AID is category "other" and not routed to host
                // by default (Routing table only has eSE CCC), so K80's private AID select
                // fails and falls through to tsmclient. Make TapPrivateHceService the
                // preferred foreground HCE service while we act as the tap card.
                setTapHceRoute(svc, true);
                // Do not read the NFCEE file back here: doReadT4tData() restarts RF discovery.
                // K40 must stop polling while it acts as the T4T card, otherwise K40 reads
                // K80's always-on tap_top HCE card instead of letting K80 read K40.
                requestListenOnly(svc, "tap-active");
            } else {
                Log.w(Xp.TAG, "NFC T4T write rejected status=" + status);
            }
        } catch (Throwable t) {
            Log.e(Xp.TAG, "NFC T4T write failed", t);
        }
    }

    private static void clearT4t(Object svc, String reason) {
        restoreDiscovery(svc, reason);
        try {
            Object host = deviceHost(svc);
            if (host == null) return;
            Object r;
            synchronized (T4T_LOCK) {
                r = Xp.call(host, "doClearNdefT4tData", new Class<?>[0]);
            }
            Log.i(Xp.TAG, "NFC T4T clear (" + reason + ") -> " + r);
        } catch (Throwable t) {
            Log.w(Xp.TAG, "NFC T4T clear failed: " + t);
        }
    }

    private static boolean callSetDiscoveryTech(Object svc, int nfcMode, int techMask, String tag) {
        Object adapter = Xp.getField(svc, "mMiNfcAdapter");
        if (adapter == null) {
            Log.w(Xp.TAG, "NFC discovery no mMiNfcAdapter (" + tag + ")");
            return false;
        }
        try {
            java.lang.reflect.Method m = adapter.getClass().getDeclaredMethod(
                    "setDiscoveryTech", int.class, int.class);
            m.setAccessible(true);
            Object r = m.invoke(adapter, nfcMode, techMask);
            Log.i(Xp.TAG, "NFC " + tag + " setDiscoveryTech(" + nfcMode + "," + techMask + ") -> " + r);
            return !(r instanceof Boolean) || ((Boolean) r);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "NFC setDiscoveryTech failed (" + tag + ")", t);
            return false;
        }
    }

    /** K40 sender: listen/card only (poll=0, listen=all) so K80 can become the reader. */
    private static void requestListenOnly(Object svc, String reason) {
        synchronized (DISC_LOCK) {
            long now = System.currentTimeMillis();
            if (sListenOnly && now - sListenSetAt < 12000L) return;
            if (!callSetDiscoveryTech(svc, 3, 7, "listen-only/" + reason)) return;
            sListenOnly = true;
            sListenSetAt = now;
        }
    }

    private static void restoreDiscovery(Object svc, String reason) {
        synchronized (DISC_LOCK) {
            if (!sListenOnly) return;
            sListenOnly = false;
            sListenGen++;
            callSetDiscoveryTech(svc, 3, 3847, "restore/" + reason);
        }
    }

    private static void startListenKeeper(final Object svc) {
        final int gen = ++sListenGen;
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                long deadline = System.currentTimeMillis() + 70000L;
                Log.i(Xp.TAG, "NFC listen keeper started gen=" + gen);
                while (sListenGen == gen && sListenOnly && System.currentTimeMillis() < deadline) {
                    try { Thread.sleep(3000L); } catch (InterruptedException e) { break; }
                    if (sListenGen != gen || !sListenOnly) break;
                    // NfcService auto-recovers discovery after 20s; re-assert listen-only before
                    // that, but never touch RF discovery while a remote reader field is active.
                    if (!sRemoteFieldActive && System.currentTimeMillis() - sListenSetAt >= 12000L) {
                        requestListenOnly(svc, "keep");
                    }
                }
                Log.i(Xp.TAG, "NFC listen keeper ended gen=" + gen);
            }
        }, "hos4-listen-keeper");
        t.setDaemon(true);
        t.start();
    }

    private static void schedulePeerCheck(final String reason) {
        final Object svc = getNfcService();
        if (svc == null) return;
        final int gen = sListenGen;
        T4T_IO.execute(new Runnable() {
            @Override public void run() {
                try { Thread.sleep(250L); } catch (InterruptedException ignored) {}
                if (gen != sListenGen || !sLastT4tActive) return;
                checkPeerWriteback(svc, reason);
            }
        });
    }

    /**
     * K40 sender after remote field drops: read the local T4T file once (not in a loop,
     * which would restart RF discovery) to pick up K80's OneHop URL writeback.
     */
    private static void checkPeerWriteback(Object svc, String reason) {
        try {
            Object host = deviceHost(svc);
            if (host == null) return;
            byte[] data;
            synchronized (T4T_LOCK) {
                java.lang.reflect.Method rd = host.getClass().getMethod("doReadT4tData", byte[].class);
                rd.setAccessible(true);
                data = (byte[]) rd.invoke(host, (Object) T4T_FILE_NDEF);
            }
            Log.i(Xp.TAG, "NFC T4T field-off read (" + reason + ") len="
                    + (data == null ? -1 : data.length)
                    + " head=" + (data == null ? "null" : hex(data, 16)));
            if (data == null || data.length == 0) return;
            String peerUrl = parseHyperconnectUrl(data);
            String source = "t4t";
            if (peerUrl == null || peerUrl.equals(sLastT4tUrl)) {
                peerUrl = readPrivatePeerUrl();
                source = "private";
            }
            if (peerUrl == null || peerUrl.equals(sLastT4tUrl)) return;
            Context appCtx = currentApplication();
            String ownDeviceId = appCtx == null ? "" : Config.getString(appCtx, Config.KEY_TAP_DEVICE_ID, "");
            String peerDev = "";
            try { peerDev = Uri.parse(peerUrl).getQueryParameter("deviceid"); } catch (Throwable ignored) {}
            if (ownDeviceId != null && !ownDeviceId.isEmpty() && peerDev != null
                    && peerDev.equalsIgnoreCase(ownDeviceId)) {
                Log.i(Xp.TAG, "NFC T4T field-off read is own rotated url, ignore");
                return;
            }
            Log.i(Xp.TAG, "NFC T4T peer url detected(" + source + ") url=" + peerUrl);
            sTapShareGuardUntil = System.currentTimeMillis() + 3000L;
            forwardTransmitDone(appCtx, peerUrl);
            setTapHceRoute(svc, false);
            restoreDiscovery(svc, "peer-detected");
        } catch (Throwable t) {
            Log.w(Xp.TAG, "NFC T4T field-off read failed: " + t);
        }
    }

    /** NDEF that a HyperOS 4 reader wrote into K40's private HCE buffer. */
    private static String readPrivatePeerUrl() {
        try {
            Context appCtx = currentApplication();
            if (appCtx == null) return null;
            String b64 = Config.getString(appCtx, Config.KEY_TAP_PRIVATE_NDEF, "");
            if (b64 == null || b64.isEmpty()) return null;
            byte[] raw = Base64.decode(b64, Base64.DEFAULT);
            Log.i(Xp.TAG, "NFC T4T private peer ndef len=" + raw.length + " head=" + hex(raw, 32));
            return parseHyperconnectUrl(raw);
        } catch (Throwable t) {
            Log.w(Xp.TAG, "NFC T4T private peer decode failed: " + t);
            return null;
        }
    }

    private static String parseHyperconnectUrl(byte[] data) {
        try {
            NdefMessage msg = new NdefMessage(data);
            ArrayList<String> urls = extractHyperconnectUrls(msg);
            if (!urls.isEmpty()) return urls.get(0);
        } catch (Throwable ignored) {}
        try {
            String s = new String(data, StandardCharsets.UTF_8);
            int i = s.indexOf("https://" + HYPERCONNECT);
            if (i >= 0) {
                int j = i;
                while (j < s.length() && s.charAt(j) > 0x20 && s.charAt(j) < 0x7f) j++;
                return s.substring(i, j);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void forwardTransmitDone(Context ctx, String peerUrl) {
        try {
            Intent it = new Intent();
            it.setClassName("com.xiaomi.mi_connect_service", "com.wrapper.nfc.NfcRcvService");
            it.setAction(ACTION_MITOUCH_TRANSMIT_DONE);
            it.putExtra("PEER_URL", peerUrl);
            it.putExtra("PEER_TYPE", "mi");
            it.putExtra("NFC_MODE", "emulator");
            ctx.startService(it);
            Log.i(Xp.TAG, "NFC T4T forward MITOUCH_TRANSMIT_DONE ok");
        } catch (Throwable t) {
            Log.e(Xp.TAG, "NFC T4T forward transmit done failed", t);
        }
    }

    private static String hex(byte[] b, int max) {
        if (b == null) return "null";
        StringBuilder sb = new StringBuilder();
        int n = Math.min(b.length, max);
        for (int i = 0; i < n; i++) sb.append(String.format("%02x", b[i] & 0xFF));
        if (b.length > max) sb.append("...");
        return sb.toString();
    }

    private static String recordUri(NdefRecord r) {
        if (r == null) return null;
        try {
            if (r.getTnf() == NdefRecord.TNF_WELL_KNOWN && Arrays.equals(r.getType(), NdefRecord.RTD_URI)) {
                Uri uri = r.toUri();
                return uri != null ? uri.toString() : null;
            }
            if (r.getTnf() == NdefRecord.TNF_ABSOLUTE_URI) {
                return new String(r.getType(), StandardCharsets.UTF_8);
            }
            if (r.getTnf() == NdefRecord.TNF_MIME_MEDIA) {
                String mime = r.toMimeType();
                if (mime != null && mime.contains("hyperconnect")) {
                    return new String(r.getPayload(), StandardCharsets.UTF_8).trim();
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void forwardToMiConnect(Context ctx, ArrayList<String> urls, Tag tag) {
        try {
            Intent it = new Intent();
            it.setClassName("com.xiaomi.mi_connect_service", "com.wrapper.nfc.NfcRcvService");
            it.setAction(ACTION_IDM_TAG_HANDOFF);
            it.putStringArrayListExtra("PEER_URLS", urls);
            it.putExtra("PEER_TYPE", "mitag");
            it.putExtra("NFC_MODE", "reader");
            try { it.putExtra("CARD_ID", tag.getId()); } catch (Throwable ignored) {}
            ctx.startService(it);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "forwardToMiConnect failed", t);
        }
    }
}
