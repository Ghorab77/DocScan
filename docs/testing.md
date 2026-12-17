# Testing DocScan (Android)

There is no Android SDK on the development PC: GitHub Actions (`.github/workflows/android-build.yml`) compiles and tests everything.

## What is in place

| Kind | Where | Runs |
|---|---|---|
| Local unit tests (JUnit4 + Robolectric, no mocks; fakes are real Room in-memory databases) | `android/app/src/test` | every push, GitHub machine |
| Compose behaviour tests on Robolectric | `ComponentsTest`, `ProgressOverlayTest`, `CaptureStageTest` (scanning animation, result screen), `ModeRowTest` (chosen camera mode in the middle), `PhotoSizesTest` (HD button list), `FontTest` | every push |
| Page-finder model tests (ONNX Runtime on the JVM) | `PageModelTest`, `PageSearchTest`, `PageFinderTest` | every push |
| Everyday functions | `EverydayTest` (scan cut off halfway, files shared from other apps, PDF page size, names, search), `SecurityTest` (app lock, backup, a restore that fails) | every push |
| Whole app on Robolectric | `WholeScreensTest`: welcome slides and the sample page through edges, light, result and Save; the four tabs, search, document, rename, share, export, a scan offered back; pictures in DocScan-screens.zip on the release page | every push |
| Database tests | `DatabaseTest` (Room in memory); `FunctionsTest` on device | push / Test Lab |
| Screenshot tests (Compose Preview Screenshot Testing, AGP 8.7 plugin `com.android.compose.screenshot`) | `src/screenshotTest`, references in `src/screenshotTestDebug/reference` | every push, EN, AR, font 1.5 |
| Instrumented screen and function tests | `src/androidTest` (`FunctionsTest`, `ScreensTest`, `CameraTest`, `WelcomeTest`) | Firebase Test Lab, 6 devices, EN and AR, only when the commit message has `[test]` or the workflow is started by hand |
| Robo crawl | Test Lab | with the instrumented run |
| Coverage | `enableUnitTestCoverage = true` (JaCoCo) | `gradle createDebugUnitTestCoverageReport` |

Stack: Kotlin 2.1, Compose BOM 2024.12.01, Room, CameraX, ONNX Runtime. No dependency injection framework (the view model builds `Repository.get(app)`), no mocking library.

## Commands

```
gradle -p android testDebugUnitTest                  # local tests
gradle -p android validateDebugScreenshotTest        # compare screenshots
gradle -p android updateDebugScreenshotTest          # write new references
gradle -p android assembleDebug assembleDebugAndroidTest
gradle -p android createDebugUnitTestCoverageReport  # JaCoCo
```

Device tests: Actions, Android APK, Run workflow, or put `[test]` in a commit message. The free quota is about two runs a day.

## Gaps still open

- No navigation test (back handling, folder back, deep links): `AppViewModel.stack` has no unit test.
- Process death during a scan: the note of the pages is tested (`EverydayTest`), the question on the next start is not.
- Window-size sweep (400/610/900 dp) is not covered by screenshot tests.
- No end-to-end journey test with UI Automator (share sheet, permission dialogs).
- No real-camera test: Test Lab devices have no receipt in front of the lens.

Firebase phones have animations switched off, so the moving light is skipped there on purpose; only the local tests cover it.

Photo sizes: `CameraTest.theLargestPhotoSizeIsUsed` logs what each phone offers and what it kept (logcat tag `DocScan`, "photo kept"). `PagePartTest` runs on devices because Robolectric cannot read part of a JPEG.
