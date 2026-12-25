# La parte nativa del detector llama a estas clases por su nombre.
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**
