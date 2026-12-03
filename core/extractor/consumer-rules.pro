# NewPipeExtractor: Rhino runs YouTube's player JS (signature / n-param deobfuscation) by reflection.
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
# Rhino references desktop-JVM-only APIs (javax.script for rhino-engine, java.beans for JSON bean
# conversion, jdk.dynalink for its invokedynamic linker). None are used on Android's interpreted path.
-dontwarn javax.script.**
-dontwarn java.beans.**
-dontwarn jdk.dynalink.**
# Generated protobuf-lite messages are accessed reflectively.
-keep class org.schabi.newpipe.extractor.services.youtube.protos.** { *; }
