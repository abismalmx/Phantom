# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Phantom: keep AIDL stubs and parcelables used across the profile boundary
-keep class dev.phantom.app.services.** { *; }
-keep class dev.phantom.app.util.ApplicationInfoWrapper { *; }
-keep class dev.phantom.app.util.UriForwardProxy { *; }
-keep class dev.phantom.app.util.IUriOpener { *; }
-keep class dev.phantom.app.privilege.** { *; }

# Shizuku
-keep class rikka.shizuku.** { *; }
-keep class dev.rikka.shizuku.** { *; }

# EncryptedSharedPreferences / Tink
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**
-keep class androidx.security.crypto.** { *; }

# Device admin receiver referenced from manifest
-keep class dev.phantom.app.receivers.** { *; }
