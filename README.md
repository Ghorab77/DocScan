# DocScan

An offline document scanner for Android and iPhone. No account, no ads, no watermarks, no network code.

## Android: install on your phone (no computer needed)

1. On the Android phone, open **https://github.com/Ghorab77/DocScan/releases/tag/android-latest** and tap **DocScan-64bit.apk** (smaller, for most recent phones) or **DocScan.apk** (every supported phone).
2. When Android asks, allow your browser to **install unknown apps**, then tap **Install**.
3. Newer builds go to the same page; installing one updates the app and keeps your documents.

The Android app (`android/`) is Kotlin + Jetpack Compose:

| Feature | How |
| :--- | :--- |
| Camera with edge detection, auto-capture, cleanup | ML Kit Document Scanner (runs inside Google Play services) |
| Import photos | Android photo picker |
| Magic / Grayscale / B&W filters, shadow removal | Own image code (`image/ImageProcessor.kt`) |
| Arabic + English text recognition | PaddleOCR PP-OCRv5 mobile models on ONNX Runtime, on the phone |
| Searchable PDF, images, text export | PdfBox-Android, Android share sheet |
| Fingerprint / screen-lock app lock | AndroidX Biometric |
| English and Arabic (RTL) interface | Follows the phone language, or per-app language on Android 13+ |

The APK has no internet permission; CI fails the build if one appears. The scanner camera needs Google Play services (Play services fetches its scanner module once); without it, use **Import photos**. The OCR models are downloaded at build time by `android/scripts/fetch_models.py` and checked against fixed SHA-256 hashes.

The APK is signed with a test key kept in the repository (`android/app/dev-keystore.p12`) so every build installs over the last one. Anyone can sign with that key, so use your own: see [docs/signing.md](docs/signing.md).

### Testing on Firebase Test Lab

The app has instrumented tests for every function and screen (`android/app/src/androidTest`):

- **FunctionsTest**: page finding and crop, flatten, book split, ID card page, long-page stitching, Arabic and English text reading, receipt auto-tag, table finding, Excel and Word files, filters, rotate, redact (text under it removed), signatures, tags, rename, reorder, delete, photo import with auto-crop, export in every format, searchable PDF, PDF password, quality sizes, encrypted backup and restore (wrong password refused), Save to gallery, brightness and contrast, watermark, print PDF, merge documents, move and copy pages, collage, PDF import, folders, white-out.
- **ScreensTest**: library search and tag chips, page viewer (rotate, crop, redact, text, delete), signing, text and table view, reorder, export of every format, settings, language switch (Arabic right-to-left), Save to gallery, Adjust sliders, export with a watermark, Print in the menu, import menu, folders, select pages to a new document, collage, merge, white-out brush.
- **CameraTest**: the camera on the device in every scan mode (Document, Text, Book, ID card, Long page, QR), the name box after a new scan, Text mode opening the text, Done, Cancel, auto/manual.

Firebase Test Lab runs them on virtual phones (newest Android in English and Arabic, oldest supported Android, a tablet) and on two real phones from different makers, then runs a Robo crawl. Devices are chosen from what Test Lab offers that day. The free Spark plan allows 10 virtual and 5 real-device runs a day, so the tests run when you start them (Actions → **Android APK** → Run workflow) or when a commit message contains `[test]`.

To turn it on:

1. Create a free project at console.firebase.google.com.
2. In Google Cloud console for that project, enable **Cloud Testing API** and **Cloud Tool Results API**.
3. IAM & Admin → Service accounts → create one with the **Editor** role → Keys → Add key → JSON.
4. In GitHub, open the repository → Settings → Secrets and variables → **Actions** (not Codespaces or Dependabot, and not an environment):
   - **Secrets** tab → New repository secret: `GCP_SA_KEY` = the whole JSON file's content.
   - **Variables** tab → New repository variable: `FIREBASE_PROJECT_ID` = your Firebase project id.
5. Actions → **Android APK** → Run workflow. Failures show on the run page with the test name, device and message; videos and logs are in the Firebase console under Test Lab.

## iOS

Built with Apple's own frameworks, so nothing extra is bundled:

| Feature | Framework |
| :--- | :--- |
| Camera with live edge detection, auto-capture, multi-page | VisionKit (`VNDocumentCameraViewController`) |
| Edge detection on imported photos, corner editor | Vision (`VNDetectRectanglesRequest`) + Core Image perspective correction |
| Magic / Grayscale / B&W filters, shadow removal | Core Image (`CIDocumentEnhancer`) |
| Text recognition (OCR) | Vision (`VNRecognizeTextRequest`), on device |
| Searchable PDF (invisible text layer) | UIKit PDF renderer + Core Text |
| Library, search over titles and page text | SwiftData |
| Face ID lock | LocalAuthentication |

Edits never change the original photo: crop corners, rotation and filter are stored per page and the page is re-rendered from the original.

Requires iOS 18 or later (iPhone XS and newer). iOS 18 is the first version whose text recognition reads Arabic.

## Project layout

```
project.yml                  XcodeGen spec (the .xcodeproj is generated from it)
.github/workflows/ios-build.yml   Builds an unsigned .ipa on GitHub's Macs
DocScan/App                  App entry
DocScan/Models               SwiftData models, filter / crop / OCR types
DocScan/Services             Image processing, OCR, PDF export, page storage
DocScan/Views                SwiftUI screens
design/project               Screen designs (also on the Claude design canvas)
```

## Install on your iPhone from Windows (no Mac)

iOS apps can only be compiled on macOS. GitHub's free macOS runners do the build; Sideloadly installs it.

1. **Push to GitHub.** Create a repository and push this folder. Public repositories get free macOS build minutes; private ones use your monthly minutes faster.
2. **Build.** Open the repository on GitHub → **Actions** → **iOS build** → **Run workflow** (it also runs on every push to `main`). When it finishes, download the **DocScan-unsigned-ipa** artifact and unzip it to get `DocScan-unsigned.ipa`.
3. **Install Sideloadly** on Windows from sideloadly.io. It needs Apple's iTunes and iCloud for Windows installed from apple.com (not the Microsoft Store versions).
4. **Connect the iPhone** by USB, trust the computer, then in Sideloadly pick the `.ipa`, enter your Apple ID and press **Start**. Sideloadly signs the app with your free Apple ID.
5. **On the iPhone:**
   - Settings → Privacy & Security → **Developer Mode** → on (the phone restarts).
   - Settings → General → VPN & Device Management → tap your Apple ID → **Trust**.

With a free Apple ID the app stops opening after 7 days; install it again with Sideloadly to renew. A paid Apple Developer account ($99/year) gives one-year installs and TestFlight.

## Building on a Mac (later)

```sh
brew install xcodegen
xcodegen generate
open DocScan.xcodeproj
```

Set your team under Signing & Capabilities and run on the iPhone.

## Not done yet

From `offline_scanner_full_stack_plan.md`, still to build: redaction, signatures, book flattening and 2-page split, ID card 2-up, long-page stitching, QR/barcode mode, table export to Excel/Word, PDF password, encrypted backup and restore, auto-tags.
