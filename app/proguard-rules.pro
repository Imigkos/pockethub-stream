# Preserve launcher entry points and data-model constructors while optimising
# their bodies and shrinking the dependency graph normally.
-keep,allowoptimization class com.pockethub.launcher.** { *; }
-keep,allowoptimization class com.pockethub.core.** { *; }
