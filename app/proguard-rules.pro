-dontwarn org.checkerframework.**
-dontwarn com.google.errorprone.**
-dontwarn javax.annotation.**
-keep class com.kyant.taglib.** { *; }

# youtubedl-android (yt-dlp/ffmpeg) usa Jackson por reflexión para leer el JSON de yt-dlp
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-dontwarn com.fasterxml.jackson.databind.**
-keep class org.apache.commons.compress.** { *; }
-dontwarn org.apache.commons.compress.**
