# The WebRTC AAR ships without consumer rules. Its native library looks up
# these callbacks, their declaring classes and their parameter types by name.
-keepclasseswithmembers,includedescriptorclasses class org.webrtc.** {
    @org.webrtc.CalledByNative *;
}
-keepclasseswithmembers,includedescriptorclasses class org.jni_zero.** {
    @org.jni_zero.CalledByNative *;
}

# Hardening: release builds drop Android log calls, so nothing about a session
# reaches the system log.
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}
