# Pont JavaScript utilisé par les modules Anti-Overlay / Anti-Clickbait / Ariane
-keepclassmembers class com.poseidon.browser.browser.JsBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
