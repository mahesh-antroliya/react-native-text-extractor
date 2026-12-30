# Models for scripts left out with TextExtractor_scripts are not in the app.
-dontwarn com.google.mlkit.vision.text.**

# ML Kit creates these by name. Its own rules keep the classes but, since Android Gradle Plugin 9,
# no longer their constructors, and then it crashes on first use.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
