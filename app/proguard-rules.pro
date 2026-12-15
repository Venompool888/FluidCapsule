# Preserve stack trace readability for crash reports
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations

# Honor androidx.annotation.Keep on classes, constructors, methods, and fields
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Shizuku UserService is instantiated reflectively by the Shizuku server process
-keep class io.github.venompool888.fluidcapsule.shizuku.SensitiveNotificationGrantUserService {
    public <init>();
    public <init>(android.content.Context);
    public void destroy();
    public java.lang.String grantSensitiveNotifications();
}

# Preserve AIDL binder interfaces and Stub/Proxy classes
-keep class io.github.venompool888.fluidcapsule.shizuku.ISensitiveNotificationGrantService { *; }
-keep class io.github.venompool888.fluidcapsule.shizuku.ISensitiveNotificationGrantService$** { *; }
-keep class * implements android.os.IInterface { *; }
-keepclassmembers class * implements android.os.IInterface {
    public static ** asInterface(android.os.IBinder);
}

# Preserve Shizuku runtime API and provider classes
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**
