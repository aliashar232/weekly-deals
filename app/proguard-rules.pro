# Project-specific rules belong here when production features are introduced.

# Vosk (backlog 39.3) calls into libvosk through JNA, which finds classes and methods by name.
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-keep class org.vosk.** { *; }
-dontwarn java.awt.**
