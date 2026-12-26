package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;

import java.util.HashMap;
import java.util.Map;

/** Cross-process configuration backed by ConfigProvider. */
public final class Config {
    public static final String AUTHORITY = "io.github.gxl946.hyperos4for1.prefs";
    public static final Uri URI = Uri.parse("content://" + AUTHORITY);

    public static final String KEY_GLASS = "glass";
    public static final String KEY_CC_GLASS = "cc_glass";
    public static final String KEY_QS_TILE_GLOW = "qs_tile_glow";
    public static final String KEY_LAUNCHER_GLOW = "launcher_glow";
    public static final String KEY_LOCK_CLOCK_GLASS = "lock_clock_glass";
    public static final String KEY_AOD_GLOW = "aod_glow";
    public static final String KEY_NOTIF_GLASS = "notif_glass";
    public static final String KEY_STATUS_BAR_GLASS = "status_bar_glass";
    public static final String KEY_LAUNCHER_ICONS = "launcher_icons";
    public static final String KEY_STATUS_STYLE = "status_style";
    public static final String KEY_SIGNAL_STACK = "signal_stack";
    public static final String KEY_LAUNCHER_STYLE = "launcher_style";
    public static final String KEY_CLOCK_SECONDS = "clock_seconds";
    public static final String KEY_SHARE_APP = "share_app";
    public static final String KEY_WIDGET_CORNERS = "widget_corners";
    public static final String KEY_IME_FULLSCREEN = "ime_fullscreen";
    public static final String KEY_TAP_SHARE = "tap_share";
    public static final String KEY_TAP_ACTIVE = "tap_active";
    /** Wall-clock timestamp + boot wall-clock written by hooks in scoped processes. */
    public static final String KEY_HOOK_ALIVE = "hook_alive";
    public static final String KEY_PROBE_ACK = "hook_probe_ack";
    public static final String KEY_TAP_URL = "tap_url";
    public static final String KEY_TAP_DEVICE_ID = "tap_device_id";
    public static final String KEY_TAP_ADVDATA = "tap_advdata";
    public static final String KEY_TAP_TIME = "tap_time";
    public static final String KEY_TAP_PRIVATE_NDEF = "tap_private_ndef";
    public static final String KEY_TAP_PEER_URL = "tap_peer_url";
    public static final String KEY_TAP_PEER_TIME = "tap_peer_time";
    public static final String KEY_TAP_PEER_HANDLED = "tap_peer_handled";
    public static final String KEY_LEGACY_SHARE_URIS = "legacy_share_uris";
    public static final String KEY_LEGACY_SHARE_TIME = "legacy_share_time";
    public static final String KEY_LEGACY_SHARE_SRC = "legacy_share_src";

    private static final long CACHE_TTL_MS = 600L;

    private static final class Entry {
        final boolean value;
        final long at;
        Entry(boolean value, long at) { this.value = value; this.at = at; }
    }

    private static final Map<String, Entry> CACHE = new HashMap<>();

    private Config() {}

    public static void clearCache() {
        synchronized (CACHE) { CACHE.clear(); }
    }

    public static boolean getBool(Context ctx, String key, boolean def) {
        if (ctx == null) return def;
        boolean cacheable = !KEY_TAP_ACTIVE.equals(key);
        long now = SystemClock.uptimeMillis();
        if (cacheable) {
            synchronized (CACHE) {
                Entry e = CACHE.get(key);
                if (e != null && now - e.at < CACHE_TTL_MS) return e.value;
            }
        }
        boolean value = def;
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(Uri.withAppendedPath(URI, key), null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex("value");
                if (idx >= 0) {
                    String s = c.getString(idx);
                    value = "1".equals(s) || "true".equalsIgnoreCase(s);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) {
                try { c.close(); } catch (Throwable ignored) {}
            }
        }
        if (cacheable) {
            synchronized (CACHE) { CACHE.put(key, new Entry(value, now)); }
        }
        return value;
    }

    /** Default value for a key; older glass switches are off, HyperOS 4 style switches are on. */
    public static boolean defaultFor(String key) {
        if (KEY_GLASS.equals(key) || KEY_CC_GLASS.equals(key) || KEY_QS_TILE_GLOW.equals(key)
                || KEY_LOCK_CLOCK_GLASS.equals(key) || KEY_AOD_GLOW.equals(key)
                || KEY_NOTIF_GLASS.equals(key) || KEY_STATUS_BAR_GLASS.equals(key)
                || KEY_LAUNCHER_ICONS.equals(key) || KEY_LAUNCHER_GLOW.equals(key)
                || KEY_TAP_ACTIVE.equals(key)) {
            return false;
        }
        return true;
    }

    /** Old soft-glass switch was retired in 1.0.2 (the HyperOS 4 style is not glass). */
    public static boolean glass(Context ctx, String subKey) {
        return false;
    }

    public static String getString(Context ctx, String key, String def) {
        if (ctx == null) return def;
        Bundle out = null;
        try {
            out = ctx.getContentResolver().call(URI, "getString", key, null);
        } catch (Throwable ignored) {}
        if (out == null) return def;
        try {
            String v = out.getString("value");
            return v == null ? def : v;
        } catch (Throwable ignored) { return def; }
    }

    public static void setString(Context ctx, String key, String value) {
        if (ctx == null) return;
        try {
            Bundle b = new Bundle();
            b.putString("value", value == null ? "" : value);
            ctx.getContentResolver().call(URI, "setString", key, b);
        } catch (Throwable ignored) {}
    }

    public static void setBool(Context ctx, String key, boolean value) {
        if (ctx == null) return;
        try {
            Bundle b = new Bundle();
            b.putBoolean("value", value);
            ctx.getContentResolver().call(URI, "set", key, b);
        } catch (Throwable ignored) {}
        synchronized (CACHE) { CACHE.put(key, new Entry(value, SystemClock.uptimeMillis())); }
    }
}
