# Navigation routes are @Serializable classes; keep them (and their generated serializers) intact under R8.
-keep @kotlinx.serialization.Serializable class com.utube.** { *; }
