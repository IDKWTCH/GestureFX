# MediaPipe Tasks Vision & JNI / Protobuf reflection rules for R8 shrinking.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.mediapipe.proto.** { *; }
-keep class com.google.protobuf.** { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { *; }
-keep class com.google.common.flogger.** { *; }
-keep class com.google.flogger.** { *; }

# Keep reflection/annotations metadata used by MediaPipe AutoValue & Protobuf.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Keep native JNI entrypoints and enum metadata.
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep optional compile-only annotations from causing R8 failures.
-dontwarn com.google.auto.value.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.checkerframework.**
-dontwarn javax.annotation.**
-dontwarn javax.lang.model.**
-dontwarn com.google.mediapipe.proto.CalculatorProfileProto$CalculatorProfile
-dontwarn com.google.mediapipe.proto.GraphTemplateProto$CalculatorGraphTemplate
-dontwarn sun.misc.Unsafe
