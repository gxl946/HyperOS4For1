package io.github.gxl946.hyperos4for1;

import android.util.Log;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

public final class Hook extends XposedModule {
    @Override
    public void onPackageReady(PackageReadyParam param) {
        String pkg = param.getPackageName();
        ClassLoader cl = param.getClassLoader();
        try {
            ScopeRestart.register(this, pkg);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ScopeRestart init failed for " + pkg, t);
        }
        try {
            if ("com.android.systemui".equals(pkg)) {
                StatusBarHooks.init(this, cl);
            } else if ("com.miui.home".equals(pkg)) {
                LauncherHooks.init(this, cl);
            } else if ("com.miui.mishare.connectivity".equals(pkg)) {
                MiShareHooks.init(this, cl);
            } else if ("com.xiaomi.mi_connect_service".equals(pkg)) {
                MiConnectHooks.init(this, cl);
            } else if ("com.android.nfc".equals(pkg)) {
                NfcDispatchHooks.init(this, cl);
            } else if ("com.miui.gallery".equals(pkg)) {
                GalleryTapHooks.init(this, cl);
            } else if ("com.android.fileexplorer".equals(pkg)) {
                FileExplorerShareHooks.init(this, cl);
            } else if (!"com.android.settings".equals(pkg) && !"com.miui.aod".equals(pkg)) {
                // Third-party IME processes: open the MIUI full-screen keyboard optimization gate.
                ImeHooks.init(this, cl);
            }
        } catch (Throwable t) {
            Log.e(Xp.TAG, "init failed for " + pkg, t);
        }
    }
}
