package io.github.gxl946.hyperos4for1;

import io.github.libxposed.api.XposedModule;

final class StatusBarHooks {
    private StatusBarHooks() {}

    static void init(XposedModule mod, ClassLoader cl) {
        Os4StatusStyle.init(mod, cl);
        try { ClockSeconds.init(mod, cl); } catch (Throwable ignored) {}
        try { ControlCenterStyle.init(mod, cl); } catch (Throwable ignored) {}
    }
}