# JESD Calculator release rules (R8)

# Keep useful crash info
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Kotlin metadata / annotations (Compose relies on them at runtime in a few places)
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keep class kotlin.Metadata { *; }
-dontwarn kotlin.**
-dontwarn kotlinx.**

# Compose: consumer rules ship with the libraries; keep composable lambdas' enclosing classes safe
-keep class androidx.compose.runtime.** { *; }
-dontwarn androidx.compose.**

# App entry points referenced from the manifest
-keep class com.navin.jesdcalculator.MainActivity { *; }
-keep class androidx.core.content.FileProvider { *; }

# org.json is part of the Android platform
-dontwarn org.json.**
