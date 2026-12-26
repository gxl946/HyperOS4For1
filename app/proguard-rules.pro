# LSPosed loads the entry class by name from META-INF/xposed/java_init.list.
-keep class io.github.gxl946.hyperos4for1.Hook { *; }

# Components declared in AndroidManifest.xml and instantiated by the framework.
-keep class io.github.gxl946.hyperos4for1.MainActivity { *; }
-keep class io.github.gxl946.hyperos4for1.TapShareActivity { *; }
-keep class io.github.gxl946.hyperos4for1.TapPrivateHceService { *; }
-keep class io.github.gxl946.hyperos4for1.ConfigProvider { *; }

# The libxposed API is supplied by the Xposed framework at runtime.
-dontwarn io.github.libxposed.**

-keepclassmembers class * extends io.github.libxposed.api.XposedModule {
    protected *;
    public *;
}