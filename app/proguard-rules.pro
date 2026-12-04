# ==============================================================================
# TITAN IDE v26.4 — R8 FULL-MODE AGGRESSIVE OBFUSCATION & HARDENING SHIELD
# ==============================================================================
-allowaccessmodification
-overloadaggressively
-repackageclasses 'o'
-optimizationpasses 5

# Custom confusing lookalike dictionary (turns all classes/methods/fields into unreadable Il1O0 soup)
-obfuscationdictionary obfuscation-dictionary.txt
-classobfuscationdictionary obfuscation-dictionary.txt
-packageobfuscationdictionary obfuscation-dictionary.txt

# Strip source file names, line numbers & local variable debug metadata
-renamesourcefileattribute ""
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Strip ALL Logcat & println calls in Release APK so attackers cannot sniff runtime logs
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int wtf(...);
}
-assumenosideeffects class kotlin.io.ConsoleKt {
    public static void println(...);
    public static void print(...);
}

# Keep ONLY Android Manifest Entry Points (Activities, Services, Receivers, Providers)
-keep public class com.example.MainActivity { *; }
-keep public class com.example.ui.AssistantActivity { *; }
-keep public class com.example.services.TitanAccessibilityService { *; }
-keep public class com.example.services.TitanNotificationListenerService { *; }
-keep public class com.example.services.TitanFloatingBubbleService { *; }
-keep public class com.example.voice.TitanVoiceInteractionService { *; }
-keep public class com.example.voice.TitanVoiceInteractionSessionService { *; }
-keep public class com.example.voice.TitanWakeWordService { *; }
-keep public class com.example.telecom.TitanCallScreeningService { *; }
-keep public class com.example.telecom.TitanCallOverlayService { *; }
-keep public class com.example.telecom.TitanIncomingCallReceiver { *; }
-keep public class com.titan.ide.voice.TitanCallForegroundService { *; }
-keep public class androidx.core.content.FileProvider { *; }

# Keep Room Database & Entities (required by KSP generated impl)
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep class com.example.data.local.db.** { *; }
-dontwarn androidx.room.paging.**

# Keep Jetpack Compose, OkHttp, Coil, Media3, Coroutines safe under R8 Full Mode
-keepclassmembers class * extends androidx.compose.ui.Modifier { *; }
-dontwarn androidx.compose.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn coil.**
-dontwarn org.jsoup.**
-dontwarn kotlinx.coroutines.**
-dontwarn androidx.media3.**
