# MintLink ProGuard / R8 Rules
-keep class com.muzrc.mintlink.data.** { *; }
-keep class com.muzrc.mintlink.network.** { *; }
-keep class com.muzrc.mintlink.shizuku.** { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod

# Shizuku API & UserService
-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**

# ZXing
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.google.zxing.** { *; }
