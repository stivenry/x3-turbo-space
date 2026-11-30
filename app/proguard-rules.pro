-keep class com.x3turbospace.app.core.shizuku.ShellUserService { *; }
-keep class com.x3turbospace.app.IShellUserService { *; }
-keep class com.x3turbospace.app.IShellUserService$Stub { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep <init>(...);
}
