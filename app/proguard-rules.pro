# MintLink ProGuard / R8 Rules
-keep class com.muzrc.mintlink.data.** { *; }
-keep class com.muzrc.mintlink.network.** { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**

# ZXing
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.google.zxing.** { *; }
