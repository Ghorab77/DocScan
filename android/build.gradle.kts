plugins {
    // AGP 9.5 needs Gradle 9.6 or later (set in both Android workflows: there is no wrapper).
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
    id("com.google.devtools.ksp") version "2.2.21-2.0.5" apply false
    // Standalone screenshot plugin: alpha16 is its last version. AGP 9.5+ offers the same as built-in test suites.
    id("com.android.compose.screenshot") version "0.0.1-alpha16" apply false
}
