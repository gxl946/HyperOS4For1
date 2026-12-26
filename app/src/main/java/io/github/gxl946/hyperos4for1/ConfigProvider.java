package io.github.gxl946.hyperos4for1;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;

/** Small exported provider so SystemUI / Launcher / Settings / AOD can read and write module switches. */
public final class ConfigProvider extends ContentProvider {
    private static final String COL_KEY = "key";
    private static final String COL_VALUE = "value";
    private android.content.SharedPreferences prefs;

    @Override
    public boolean onCreate() {
        if (getContext() == null) return false;
        prefs = getContext().getSharedPreferences("hyperos4", 0);
        return true;
    }

    private boolean read(String key) {
        if (prefs == null) return Config.defaultFor(key);
        return prefs.getBoolean(key, Config.defaultFor(key));
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        String key = uri == null ? null : uri.getLastPathSegment();
        if (key == null || key.length() == 0) key = Config.KEY_STATUS_STYLE;
        MatrixCursor c = new MatrixCursor(new String[]{COL_KEY, COL_VALUE});
        c.addRow(new Object[]{key, read(key) ? "1" : "0"});
        return c;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Bundle out = new Bundle();
        if ("set".equals(method) && arg != null) {
            boolean value = extras != null && extras.getBoolean("value", true);
            if (prefs != null) prefs.edit().putBoolean(arg, value).apply();
            out.putBoolean("value", value);
            out.putBoolean("ok", true);
            return out;
        }
        if ("setString".equals(method) && arg != null) {
            String value = extras != null ? extras.getString("value", "") : "";
            if (value == null) value = "";
            if (prefs != null) prefs.edit().putString(arg, value).apply();
            out.putString("value", value);
            out.putBoolean("ok", true);
            return out;
        }
        if ("getString".equals(method) && arg != null) {
            String value = prefs != null ? prefs.getString(arg, "") : "";
            out.putString("value", value == null ? "" : value);
            out.putBoolean("ok", true);
            return out;
        }
        String key = arg == null ? Config.KEY_GLASS : arg;
        out.putBoolean("value", read(key));
        return out;
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.item/vnd." + Config.AUTHORITY + ".pref";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) { return null; }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
