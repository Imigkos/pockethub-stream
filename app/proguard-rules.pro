# Instrumentation exercises these production entry points by their source names.
# Optimise their bodies and shrink/optimise the dependency graph normally.
-keep,allowoptimization class com.pockethub.launcher.** { *; }
-keep,allowoptimization class com.pockethub.core.** { *; }
# The separate instrumentation APK installs these callbacks at runtime. R8 cannot
# see those writes when shrinking the app; retain this small test bridge.
-keep class androidx.compose.ui.platform.ViewRootForTest** { *; }
-keep class androidx.compose.ui.node.RootForTest** { *; }
-keep class androidx.compose.ui.platform.WindowRecomposerPolicy { *; }
-keep class androidx.compose.ui.platform.WindowRecomposerFactory** { *; }
-keep class androidx.compose.runtime.Recomposer** { *; }
# AndroidJUnitRunner calls this shared API from its separate APK.
-keep class androidx.tracing.** { *; }
