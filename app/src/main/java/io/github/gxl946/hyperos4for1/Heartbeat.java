package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.os.SystemClock;

/** Detects whether the module is actually running inside at least one scoped process. */
final class Heartbeat {
    private static final long WRITE_INTERVAL_MS = 30_000L;
    private static final long FRESH_MS = 180_000L;
    private static final long BOOT_TOLERANCE_MS = 120_000L;
    private static long sLastWrite = Long.MIN_VALUE / 4;

    private Heartbeat() {}

    /** Called from hook code running inside a scoped process. */
    static void note(Context ctx) {
        if (ctx == null) return;
        long elapsed = SystemClock.elapsedRealtime();
        if (elapsed - sLastWrite < WRITE_INTERVAL_MS) return;
        write(ctx, elapsed);
    }

    /** Called when a scoped process answers an active probe. */
    static void forceNote(Context ctx) {
        if (ctx == null) return;
        write(ctx, SystemClock.elapsedRealtime());
    }

    private static void write(Context ctx, long elapsed) {
        sLastWrite = elapsed;
        long wall = System.currentTimeMillis();
        long bootWall = wall - elapsed;
        try {
            Config.setString(ctx, Config.KEY_HOOK_ALIVE, wall + ":" + bootWall + ":" + BuildConfig.VERSION_CODE);
        } catch (Throwable ignored) {
        }
    }

    /** Called from the module app process. */
    static boolean isActive(Context ctx) {
        if (ctx == null) return false;
        String raw = Config.getString(ctx, Config.KEY_HOOK_ALIVE, "");
        if (raw == null || raw.isEmpty()) return false;
        String[] parts = raw.split(":");
        if (parts.length < 3) return false;
        try {
            long wall = Long.parseLong(parts[0]);
            long bootWall = Long.parseLong(parts[1]);
            int loadedVersion = Integer.parseInt(parts[2]);
            if (loadedVersion != BuildConfig.VERSION_CODE) return false;
            long nowWall = System.currentTimeMillis();
            long nowElapsed = SystemClock.elapsedRealtime();
            if (nowWall < wall || nowWall - wall > FRESH_MS) return false;
            long currentBootWall = nowWall - nowElapsed;
            return Math.abs(currentBootWall - bootWall) <= BOOT_TOLERANCE_MS;
        } catch (Throwable t) {
            return false;
        }
    }
}