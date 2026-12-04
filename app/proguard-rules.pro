# Media3 / ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Coil
-keep class coil.** { *; }
-dontwarn coil.**

# AndroidX Biometric
-keep class androidx.biometric.** { *; }
-dontwarn androidx.biometric.**

# ViewModels & Fragments instantiated via reflection
-keep public class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}
-keep public class * extends androidx.lifecycle.ViewModel {
    public <init>(...);
}
-keepclassmembers class * extends androidx.fragment.app.Fragment {
    public <init>();
}
