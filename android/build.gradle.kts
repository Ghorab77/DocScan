plugins {
    // 8.8.2 is the minimum for the lint checks shipped with Compose 1.9 and later.
    id("com.android.application") version "8.8.2" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
    id("com.google.devtools.ksp") version "2.1.20-1.0.32" apply false
    // Standalone screenshot plugin (AGP 8.x). AGP 9.5+ offers the same as built-in test suites.
    id("com.android.compose.screenshot") version "0.0.1-alpha16" apply false
}
