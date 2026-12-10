# JamesDSP JNI：类名/方法名参与 JNI 符号解析，禁止混淆与裁剪
-keep class dev.brahmkshatriya.echo.playback.renderer.JamesDsp { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
