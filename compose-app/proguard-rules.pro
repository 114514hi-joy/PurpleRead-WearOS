# Keep JNI / native bridges
-keep class com.lowh202.h2rebuild.** { *; }
-keep class app.cash.quickjs.** { *; }

# Keep JS engine & host bridge (called by QuickJS reflection)
-keep class com.gemini.purplereader.JsSourceEngine$** { *; }
-keep interface com.gemini.purplereader.JsSourceEngine$** { *; }

# Keep Jsoup (used via JS host bridge & Legado)
-keep class org.jsoup.** { *; }
-dontwarn org.jsoup.**

# Keep data models and engines cleanly
-keep class com.gemini.purplereader.Models$** { *; }
-keep class com.gemini.purplereader.AudioEngine$** { *; }
-keep class com.gemini.purplereader.LocalStore$** { *; }
-keep class com.gemini.purplereader.BookSourceManager$** { *; }
-keep class com.gemini.purplereader.CencDecryptor { *; }
-keep class com.gemini.purplereader.AudioPlaybackService { *; }
-keep class com.gemini.purplereader.AppHolder { *; }
