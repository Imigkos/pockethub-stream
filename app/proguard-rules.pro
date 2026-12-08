# Instrumentation exercises these production entry points by their source names.
# Optimise their bodies and shrink/optimise the dependency graph normally.
-keep,allowoptimization class com.pockethub.launcher.** { *; }
-keep,allowoptimization class com.pockethub.core.** { *; }
