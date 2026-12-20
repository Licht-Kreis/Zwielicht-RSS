# Keep JNI bridge invoked by the Rust native library (libzwielicht.so).
-keep class org.lichtkreis.rss.Core {
    public static java.lang.String download(java.lang.String, java.lang.String, boolean);
    public static native java.lang.String run(java.lang.String);
}

# Keep AppWidget receivers declared in AndroidManifest.xml.
-keep class org.lichtkreis.rss.MetroWidget { *; }
-keep class org.lichtkreis.rss.FluentWidget { *; }
