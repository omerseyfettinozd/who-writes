# gomobile-generated bindings are reached through JNI by name.
-keep class go.** { *; }
-keep class io.whowrites.core.wwmobile.** { *; }
-keepclassmembers class * implements io.whowrites.core.wwmobile.EventSink { *; }
-keepclassmembers class * implements io.whowrites.core.wwmobile.Logger { *; }
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class io.whowrites.model.** { *** Companion; kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class io.whowrites.**$$serializer { *; }
