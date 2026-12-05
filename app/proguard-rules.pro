# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in /sdk/tools/proguard/proguard-android.txt

# Keep MediaProjection related
-keep class android.media.projection.** { *; }

# Keep services
-keep class com.billiardanalyzer.v2.** { *; }
