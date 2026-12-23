plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.android.compose.screenshot")
}

android {
    namespace = "com.docscan.app"
    // Platform 37.2, the level Compose 1.14 asks for. It only changes what the code compiles against.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.docscan.app"
        minSdk = 26
        // The test APK and the local tests take this target too. Without it AGP 9 would use compileSdk.
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"
        // Both ARM kinds by default. -PoneAbi=arm64-v8a makes the smaller APK for 64-bit phones.
        ndk { abiFilters += (findProperty("oneAbi") as String?)?.let { listOf(it) } ?: listOf("arm64-v8a", "armeabi-v7a") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Each test starts with an empty app (no documents, default settings).
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
    }

    signingConfigs {
        // Test-build key kept in the repository so every build can update the
        // installed app without uninstalling it. Use a private key for store releases.
        create("dev") {
            storeFile = file("dev-keystore.p12")
            storePassword = "docscan-dev"
            keyAlias = "docscan-dev"
            keyPassword = "docscan-dev"
            storeType = "pkcs12"
        }
        // The private key for the APK people install (docs/signing.md). Set on GitHub from repository
        // secrets; without it the release falls back to the public test key above.
        System.getenv("DOCSCAN_KEYSTORE")?.takeIf { it.isNotBlank() }?.let { path ->
            create("own") {
                storeFile = file(path)
                storePassword = System.getenv("DOCSCAN_KEYSTORE_PASSWORD")
                keyAlias = "docscan"
                keyPassword = System.getenv("DOCSCAN_KEYSTORE_PASSWORD")
                storeType = "pkcs12"
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("dev")
            // Coverage of the local tests: gradle createDebugUnitTestCoverageReport
            enableUnitTestCoverage = true
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("own") ?: signingConfigs.getByName("dev")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    experimentalProperties["android.experimental.enableScreenshotTest"] = true

    androidResources {
        noCompress += listOf("onnx")
        generateLocaleConfig = true
    }

    testOptions {
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
        animationsDisabled = true
        // Local tests run on GitHub's machine with Robolectric (no device, no Firebase quota).
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.maxHeapSize = "2g" }
    }

    packaging {
        resources.excludes += listOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
        // Native libraries compressed in the APK: a much smaller download (the phone unpacks them
        // when installing).
        jniLibs.useLegacyPackaging = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    // Compose 1.14 alpha beside the stable BOM: 1.14 is the first with the test teardown fix (AOSP 035ce8f)
    // for the rare SlotTable crash. A plain higher version wins over the BOM. All ui, foundation, animation
    // and runtime artifacts move together; material3 and the icons stay with the BOM. Go back to the BOM
    // alone once 1.14 is stable.
    val composeAlpha = "1.14.0-alpha03"
    implementation("androidx.compose.ui:ui:$composeAlpha")
    implementation("androidx.compose.foundation:foundation:$composeAlpha")
    implementation("androidx.compose.animation:animation:$composeAlpha")
    implementation("androidx.compose.runtime:runtime:$composeAlpha")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview:$composeAlpha")
    debugImplementation("androidx.compose.ui:ui-tooling:$composeAlpha")

    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    // Not used by the app itself: androidx.test 1.7 needs 1.2.0, and the test APK may not take a newer
    // version of a library than the app has.
    constraints { implementation("androidx.concurrent:concurrent-futures-ktx:1.2.0") }

    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")

    // Own camera screen (live edge detection, auto-capture, scan modes).
    val camerax = "1.4.1"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    // QR / barcode reading, model bundled in the APK (no Play services, no network).
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    // On-device runtime for PaddleOCR PP-OCRv5 (Arabic + English) and the page corner model
    // (DocQuadNet-256, assets/docquad).
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")
    // Searchable PDF writer (invisible text layer).
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    // PdfBox asks for Bouncy Castle 1.72, which has published security flaws.
    implementation("org.bouncycastle:bcprov-jdk15to18:1.87")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.87")
    implementation("org.bouncycastle:bcutil-jdk15to18:1.87")

    // Local tests (src/test), run on every GitHub build with Robolectric.
    testImplementation(composeBom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    // Same ONNX Runtime for the JVM (Linux/Windows/macOS natives), so PageModelTest runs the model.
    testImplementation("com.microsoft.onnxruntime:onnxruntime:1.20.0")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation("androidx.test.ext:junit-ktx:1.3.0")
    testImplementation("androidx.compose.ui:ui-test-junit4:$composeAlpha")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")

    // Screenshot tests of composable previews (src/screenshotTest), compared on every GitHub build.
    screenshotTestImplementation(composeBom)
    screenshotTestImplementation("com.android.tools.screenshot:screenshot-validation-api:0.0.1-alpha16")
    screenshotTestImplementation("androidx.compose.ui:ui-tooling:$composeAlpha")

    // Instrumented tests, run on Firebase Test Lab devices.
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:$composeAlpha")
    debugImplementation("androidx.compose.ui:ui-test-manifest:$composeAlpha")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    androidTestImplementation("androidx.test.ext:junit-ktx:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-intents:3.7.0")
    androidTestUtil("androidx.test:orchestrator:1.6.1")
}
