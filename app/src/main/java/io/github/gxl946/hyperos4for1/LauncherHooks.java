package io.github.gxl946.hyperos4for1;

import android.util.Log;

import java.util.List;

import io.github.libxposed.api.XposedModule;

final class LauncherHooks {
    private LauncherHooks() {}

    static void init(XposedModule mod, ClassLoader cl) {
        LauncherIcons.init(mod);
        try { LauncherShare.init(mod, cl); } catch (Throwable t) { Log.e(Xp.TAG, "LauncherShare init", t); }
        try { WidgetCorners.init(mod, cl); } catch (Throwable t) { Log.e(Xp.TAG, "WidgetCorners init", t); }

        try {
            Class<?> shortcutIcon = Class.forName("com.miui.home.launcher.ShortcutIcon", false, cl);
            Xp.after(mod, shortcutIcon, "applyCompoundDrawables", 1, "hos4-launcher-icon-wrap", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    LauncherIcons.wrapShortcutCompound(thisObj);
                }
            });
            Xp.after(mod, shortcutIcon, "setIconDrawableScale", 1, "hos4-launcher-icon-scale", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    LauncherIcons.syncShortcutScale(thisObj);
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "LauncherHooks ShortcutIcon init", t);
        }

        try {
            Class<?> itemIcon = Class.forName("com.miui.home.launcher.ItemIcon", false, cl);
            Xp.after(mod, itemIcon, "setIconImageView", 2, "hos4-launcher-folder-wrap", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    LauncherIcons.wrapFolderIcon(thisObj);
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "LauncherHooks ItemIcon init", t);
        }

        String[] previewClasses = {
                "com.miui.home.launcher.folder.FolderPreviewIconView",
                "com.miui.home.launcher.folder.FolderIconPreviewContainer1X1$PreviewIconView"
        };
        for (int i = 0; i < previewClasses.length; i++) {
            try {
                Class<?> preview = Class.forName(previewClasses[i], false, cl);
                Xp.after(mod, preview, "setMBuddyInfo", 1, "hos4-launcher-preview-" + i, new Xp.AfterAction() {
                    @Override public void run(Object thisObj, Object result, List<Object> args) {
                        LauncherIcons.replacePreviewIcon(thisObj);
                    }
                });
            } catch (Throwable t) {
                Log.e(Xp.TAG, "LauncherHooks preview init " + previewClasses[i], t);
            }
        }
    }
}