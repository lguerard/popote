-keep class com.popote.data.** { *; }
-keepattributes Signature
-keepattributes *Annotation*
-dontwarn okhttp3.**
-dontwarn retrofit2.**
# Boutons des widgets : Glance retrouve ces classes par leur nom.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
