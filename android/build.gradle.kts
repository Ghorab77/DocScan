plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.1.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0" apply false
    id("com.google.devtools.ksp") version "2.1.0-1.0.29" apply false
    // Standalone screenshot plugin (AGP 8.x). AGP 9.5+ offers the same as built-in test suites.
    id("com.android.compose.screenshot") version "0.0.1-alpha16" apply false
}
