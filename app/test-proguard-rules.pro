# AndroidX Test references this compile-time annotation; it has no runtime behavior.
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
# Spend optimization time on the shipped app, not the disposable test harness.
-dontoptimize
