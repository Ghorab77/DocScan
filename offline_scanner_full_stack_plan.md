# 100% Offline Document Scanner — Market Gap Analysis, Feature List & Full-Stack Plan

> [!IMPORTANT]
> **Core Architectural Guarantee:** Omit `android.permission.INTERNET` on Android so the OS sandbox enforces **zero outbound network traffic** at the kernel/network-stack level. *(iOS has no equivalent switch: no permission or entitlement blocks networking, and ATS only governs how HTTP connections are made. On iOS the guarantee is that the binary links no networking code or SDKs, which anyone can check by inspecting the app.)* Every workflow—live edge detection, curved-page unwarping, shadow removal, multilingual/Arabic OCR, searchable PDF creation, table export, full-text search, redaction, and encrypted backup—executes 100% on-device.

---

## 1. Market & CamScanner Pain-Point Research

### A. CamScanner-Specific Issues (Static APK Findings + User Complaints)
| Pain Point | Evidence & Root Cause |
| :--- | :--- |
| **Intrusive Ads & Export Watermarks** | User reviews cite full-screen/video ads interrupting scan and export flows and forced watermarks on free PDFs. Static analysis of CamScanner `7.30.5` confirms bundled ad/monetization SDKs including Tencent GDT (`gdtadv2.jar`), ByteDance Pangle/CSJ (`libpanglearmor.so`, `:downloader`, `:bytelive`), AdMob, and UBiX SSP. |
| **Subscription Traps & Paywalled Basics** | Users complain of aggressive upsells, auto-renewing trial friction, and paywalls around core features like batch OCR, watermark removal, and PDF utilities. |
| **Privacy Skepticism, Bloat & Opaque Packing** | Users hesitate to upload IDs, tax forms, and contracts to vendor clouds (compounded by the 2019 malicious third-party ad-SDK incident). Static APK inspection shows a **179 MB** package running **7+ auxiliary OS processes** (`:pushservice`, `:push`, `:downloader`, `:bytelive`), bundled telemetry/anti-fraud SDKs (ByteAPM, Sentry, GeeTest v4, Shumei `libsmsdk.so`, MSA OAID), and **iJiami** (`s.h.e.l.l.S` / `ijiami.dat`) DEX/SO encryption that prevents independent inspection. |
| **Data Lock-In & Bulk Organization Friction** | Long-term users report difficulty backing up large libraries outside vendor clouds and occasional tag/file loss across sync updates. |

### B. Broader Market & Competitor Gaps
| Segment | Key Gaps & Unsolved Problems |
| :--- | :--- |
| **Microsoft Lens** | Officially retired/discontinued; Microsoft’s migration path (OneDrive / M365) forces mandatory sign-in, cloud-first saving, and heavier app bloat. |
| **Adobe Scan & vFlat** | Adobe Scan defaults to uploading documents to Adobe Document Cloud and pushes login/Acrobat walls (with reports of post-capture crashes); vFlat excels at book flattening but gates heavy OCR/exports behind credits/subscriptions and upsell prompts. |
| **Genius Scan** | Fast local capture and clean exports, but gates searchable OCR behind a paid tier and offers minimal automated smart organization/naming. |
| **Open-Source Offline Scanners** *(MakeACopy, OSS Document Scanner, OpenScan, RME)* | 1. **Hidden Play Services dependency:** Many rely on Google ML Kit dynamic downloads rather than truly air-gapped bundled models.<br>2. **Searchable PDF coordinate drift:** Scaling/rotation bugs cause highlighted text to misalign from words.<br>3. **Weak shadow/curve handling:** Basic OpenCV + Otsu thresholding destroys faint text, shadows, and curved book spines.<br>4. **Broken Arabic / RTL / BiDi & Tables:** Mixed Arabic+English sentences reverse numbers (`BiDi` failure), diacritics (*Tashkeel*) and dots erase under thresholding, and RTL table columns invert in Excel/Word exports.<br>5. **Batch OOM & throttling:** Large multi-page scans/OCR crash 3–4 GB RAM devices. |

---

## 2. Differentiated Offline Feature List (Mapped to Engineering Requirements)

Every feature directly targets a documented market failure:

| # | Differentiated Feature | Solves Market Issue | Engineering / Stack Requirement |
| :--- | :--- | :--- | :--- |
| **1** | **Zero Ads, Zero Trackers, Zero Watermarks, Air-Gapped Binary** | CamScanner ad/paywall bloat & Adobe/OneDrive forced cloud | No ad/push/APM SDKs, no `INTERNET` permission in manifest, clean reproducible open build without DEX packers. |
| **2** | **Smart Shadow-Safe Enhancement & Curved Book Unwarping** | Dark finger/phone shadows & curved book spine warping that break Otsu/basic OpenCV | `OpenCV` + `UVDoc-lite` (`ncnn` FP16) mesh unwarping + dual-branch illumination normalization + **Sauvola adaptive thresholding** (preserves Arabic dots & diacritics). |
| **3** | **First-Class Offline Multilingual & Arabic RTL/BiDi OCR** | Broken RTL text flow, reversed numbers, and Play Services ML Kit reliance | Bundled **`PP-OCRv5` mobile** (`det` + `cls` + `rec`, e.g. `arabic_PP-OCRv5_mobile_rec`, ~15–25 MB per language pack in `ncnn`/`MNN`) + **`unicode-bidi` / `ICU4X`** text reordering. |
| **4** | **Precision-Calibrated Searchable PDF (`Tr 3` Text Layer)** | OSS PDF highlight drift & Genius Scan paywalled OCR | Exact affine transform mapping OCR word polygons into PDF `Tr 3` invisible glyph streams via **`QPDF` + `PoDoFo`**, verified by automated pixel-vs-box CI tests. |
| **5** | **Offline Table-to-XLSX / DOCX / Markdown Extractor** | Scrambled invoices/forms & inverted RTL table columns | Lightweight **`PP-Structure`** layout/table detector (`ncnn`/`MNN`) + RTL column-order normalizer + Rust **`rust_xlsxwriter`** & **`docx-rs`**. |
| **6** | **Instant Full-Library Offline Search + Local Auto-Tagging** | Genius Scan manual organization & slow library lookup | **SQLCipher + SQLite FTS5** over OCR text, titles, dates, and regex/keyword offline classifiers (auto-suggests tags like *Receipt*, *Invoice*, *ID*, and date-based filenames locally). |
| **7** | **Zero-Leak Destructive Redaction (Pixel + Text Scrubbing)** | Redactions that only paint an overlay box while leaving underlying OCR/PDF text copyable | **Mosaic / blackout redaction** permanently burns raster blocks into pixels **and** drops intersecting glyphs from `ocr_pages` & exported PDF `Tr 3` streams. |
| **8** | **Memory-Bounded Streaming Batch Engine (100+ Pages)** | Batch OOM crashes on 4 GB phones & post-capture freezes | Sequential Rust `tokio`/`rayon` bounded worker queue (`1–2` pages in flight, downscaled preview cache, streaming disk writes to `PDFium`/`QPDF`, `WorkManager` persistence on Android). |
| **9** | **Non-Destructive Recipe Engine** | Lossy re-cropping or irreversible filter damage | Keep `raw_blob` untouched; store quad, rotation, filter, contrast, ink, and redaction vectors in JSON; render previews lazily. |
| **10** | **Portable Encrypted Offline Vault & Backup (`.scvault`)** | Cloud lock-in & lost folders/tags across device changes | **Android Keystore / iOS Keychain** + `AES-256-GCM` file vault + biometric folder lock + Argon2-encrypted `.scvault` (`.zip` + SQLite snapshot) exported via SAF/USB. |
| **11** | **Complete Offline Document & Capture Toolkit** | Scattered single-purpose tools | Auto-snap camera (30fps stability detection), ID Card / Passport 2-up templates, Book 2-page split, Long-image vertical stitch, `ZXing-C++` QR/Barcode, `PDFium` viewer, merge/split/compress (`jbig2enc` / `libjpeg-turbo`), AES-256 PDF password lock, handwritten Bézier signatures. |
| **12** | **Optional Sideloaded Local AI Pack** *(Opt-in, 6 GB+ RAM)* | CamScanner cloud AI lock-in for summaries/Q&A/translation | Separate optional `.gguf` model import run strictly locally via **`llama.cpp`**—keeps base APK small (~45–75 MB) for everyone else. |

---

## 3. Target Architecture Overview

```mermaid
flowchart TD
    UI["Flutter UI (Dart / Impeller): Camera Overlay, Library, Non-Destructive Editor, PDF Reader, FTS5 Search"]

    UI -->|"Platform Channel + Texture"| Cam["Native Camera Bridge: CameraX (Android) / AVFoundation (iOS)"]
    Cam -->|"Zero-Copy YUV Y-Plane"| LiveCV["C++ Live Detector (OpenCV + ncnn): 30fps Quad Detection + Kalman Smooth + Blur Check"]
    LiveCV -->|"Smoothed 4 Corners"| UI

    UI -->|"flutter_rust_bridge (Async FFI)"| Rust["Rust Core: Bounded Batch Queue, Recipe Engine, BiDi/Auto-Tagger, Vault Crypto, Export"]
    Rust -->|"cxx FFI"| Img["C++ Vision & OCR Core: UVDoc-lite Dewarp, Sauvola/Shadow Removal, PP-OCRv5 (ncnn/MNN), PP-Structure, ZXing-C++, JBIG2"]
    Rust -->|"cxx FFI"| PDF["C++ PDF Engine: PDFium Renderer + QPDF/PoDoFo Streaming Searchable-PDF Writer (Tr 3)"]
    Rust -->|"rusqlite + SQLCipher + FTS5"| DB["Encrypted Local Database: Folders, Tags, Edit Recipes (JSON), OCR Word Boxes, FTS5 Index"]
    Rust -->|"AES-GCM Key-Wrapped Storage"| Vault["App-Private File Vault: Raw Captures, Preview Cache, Vector Signatures, .scvault Backups"]
```

---

## 4. Complete Technology Stack (By Layer)

### A. Presentation & Application Layer (Dart / Flutter)
| Component | Choice | License | Role |
| :--- | :--- | :--- | :--- |
| **UI Framework** | **Flutter 3.x (Impeller enabled)** | BSD-3 | Unified Material 3 / Cupertino UI with full RTL layout support (`Directionality`) |
| **Navigation** | `go_router` | BSD-3 | Declarative routes (library, camera, batch review, editor, PDF viewer, search, vault) |
| **State & DI** | `flutter_riverpod` (or `get_it` + `flutter_bloc`) | MIT | Reactive job-progress streams, batch selection, testability |
| **DTO & Serialization** | `freezed` + `json_annotation` | MIT | Typed Dart models mirrored cleanly with `flutter_rust_bridge` |
| **Biometrics & Auth** | `local_auth` | BSD-3 | Fingerprint / Face ID / PIN gate for app launch or locked folders |
| **Offline File I/O** | Platform SAF bridge (Android) + `UIDocumentPicker` (iOS) + `share_plus` | BSD-3 / MIT | Import photos/PDFs and export `.pdf`, `.xlsx`, `.docx`, `.scvault` without network permissions |
| **Ink, Redaction & Preview** | Flutter `CustomPainter` + `flutter_svg` + `markdown` + `flutter_math_fork` | BSD-3 / MIT | Vector signatures, mosaic/blackout redaction selection, Markdown/table/LaTeX preview |

### B. Platform Native Layer (Kotlin & Swift)
| Platform | Packages / APIs | Role |
| :--- | :--- | :--- |
| **Android (Kotlin)** | **CameraX** (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`), **WorkManager**, **Android Keystore**, **DocumentFile (SAF)**, **BiometricPrompt** | Live YUV `ImageAnalysis` feed, full-res `ImageCapture`, GPU `SurfaceTexture`, hardware master-key wrapping, background OCR/export persistence |
| **iOS (Swift)** | **AVFoundation** (`AVCaptureSession`, `AVCaptureVideoDataOutput`, `AVCapturePhotoOutput`), `CoreVideo` (`CVPixelBuffer`), **Keychain**, `LocalAuthentication` | Zero-copy preview texture + full-res photo capture + Keychain key wrapping |

### C. Rust Orchestration, BiDi, Storage & Export Layer (`rust/`)
| Crate / Component | License | Role |
| :--- | :--- | :--- |
| **`flutter_rust_bridge`** | MIT | Type-safe async Dart $\leftrightarrow$ Rust FFI off the UI thread |
| **`cxx`** | MIT / Apache-2.0 | Safe Rust $\leftrightarrow$ C++ FFI bridge |
| **`rusqlite`** (bundled **SQLCipher** + **FTS5**) | MIT / BSD | Encrypted metadata store + sub-50ms full-text search across thousands of OCR'd pages |
| **`unicode-bidi` + `icu_*` (`icu4x`)** | MIT / Unicode-3.0 | Proper Arabic/Hebrew BiDi text ordering and logical-to-visual alignment (fixes reversed numbers & mixed English/Arabic lines) |
| **`aes-gcm` / `ring` + `zeroize` + `argon2`** | ISC / MIT / Apache-2.0 | File vault encryption and password-encrypted `.scvault` offline backups |
| **`tokio` / `rayon`** | MIT / Apache-2.0 | Bounded concurrent job scheduler (`max_in_flight = 2` for OCR/PDF to guarantee low peak RSS) |
| **`image`, `libjpeg-turbo`, `jbig2enc`** | MIT / BSD / Apache-2.0 | Fast thumbnail rendering, permanent mosaic redaction rasterization, high-ratio 1-bit B&W PDF compression |
| **`rust_xlsxwriter` / `docx-rs`** | MIT / Apache-2.0 | Local structured export to `.xlsx` (with RTL sheet/column support) and `.docx` |

### D. C++ Vision, ML, OCR & PDF Core (`cpp/`)
| Domain | Recommended Library & Models | License | Role |
| :--- | :--- | :--- | :--- |
| **Build System** | **CMake + Ninja** + Android NDK (`arm64-v8a` primary, optional `armeabi-v7a`) + iOS XCFramework | — | Unified native compute library compiled across Android & iOS |
| **Computer Vision** | **OpenCV (`core`, `imgproc`, `calib3d`, `photo`) + Eigen3** | Apache-2.0 / MPL-2 | Live quad detection, Kalman corner smoother, homography (`warpPerspective`), Sauvola adaptive binarization, vertical long-image stitching |
| **ML Runtime** | **Tencent `ncnn`** (FP16 / INT8, ARM NEON + Vulkan) *or* **Alibaba `MNN`** | BSD-3 / Apache-2.0 | ~1.5–2.5 MB runtime; runs offline with zero Google Play Services dependency |
| **Curved Dewarp & Shadow Models** | **`UVDoc-lite`** (grid-based page unwarping) + **lightweight dual-branch shadow-removal CNN** (`ncnn` FP16) | Research / Apache-style (verify per-checkpoint) | Flattens curved book pages & removes phone/hand shadows without erasing fine Arabic dots or diacritics |
| **Offline OCR & Tables** | **PaddleOCR (`PP-OCRv5` mobile: `det` + `cls` + `rec`, e.g. `arabic_PP-OCRv5_mobile_rec`)** + **`PP-Structure`** table recognizer in `ncnn`/`MNN` | Apache-2.0 | Fast (~50–120ms/crop on modern ARM), accurate multilingual & Arabic OCR + table bounding boxes (~15–30 MB per bundled language pack; extra packs importable offline) |
| **Barcodes & QR** | **`ZXing-C++`** | Apache-2.0 | Pure offline 1D/2D barcode and QR scanning & generation |
| **PDF Render & Utility** | **`PDFium`** (BSD-3) + **`QPDF`** (Apache-2.0) + **`PoDoFo` / custom PDF writer** | Permissive (avoids AGPL `MuPDF`) | High-speed tile rendering, merge/split/rotate/compress, AES-256 PDF encryption, and **calibrated `Tr 3` invisible OCR text-layer writer** |
| **Optional Local LLM/VLM** | **`llama.cpp`** (1.5B–3B quantized GGUF sideloaded pack) | MIT | Strictly optional local summarization/Q&A/translation on $\ge 6\text{ GB}$ RAM devices |

---

## 5. Proposed Monorepo Structure

```text
offline_scanner/
├── app/                          # Flutter UI (Dart + RTL + Impeller)
│   ├── lib/
│   │   ├── app/                  # Router, Theme, DI, L10n (EN/AR/etc.)
│   │   ├── features/
│   │   │   ├── library/          # Folders, smart auto-tags, FTS5 search, batch actions
│   │   │   ├── camera/           # Live quad overlay, auto-snap, ID/Book/Batch/QR modes
│   │   │   ├── editor/           # Non-destructive crop, filters, signatures, redaction
│   │   │   ├── pdf_viewer/       # PDFium tile viewer, merge/split/compress/encrypt
│   │   │   ├── ocr_reader/       # OCR text/table preview, BiDi copy, XLSX/DOCX export
│   │   │   └── vault_backup/     # Biometric lock, .scvault export/import
│   │   └── bridge_generated/     # Auto-generated flutter_rust_bridge bindings
│   ├── android/                  # Kotlin: CameraX, SAF, WorkManager, Keystore (NO INTERNET perm)
│   └── ios/                      # Swift: AVFoundation, Keychain, DocumentPicker
├── rust/                         # Rust core crate (cdylib + staticlib)
│   └── src/
│       ├── api/                  # FRB async endpoints & progress streams
│       ├── db/                   # SQLCipher schema, migrations, FTS5 queries, auto-tagger
│       ├── pipeline/             # Bounded page worker queue & non-destructive recipe engine
│       ├── text/                 # unicode-bidi / ICU4X normalization & RTL column mapping
│       ├── vault/                # AES-GCM blob store & .scvault Argon2 archive builder
│       ├── export/               # XLSX / DOCX / Markdown writers
│       └── ffi_cpp/              # cxx bridge declarations into C++ core
├── cpp/                          # C++17 compute core (CMake)
│   ├── include/
│   └── src/
│       ├── detector/             # Live YUV quad detector, Kalman smoother, blur/glare check
│       ├── enhance/              # Planar/UVDoc-lite dewarp, shadow CNN, Sauvola B&W, stitch
│       ├── ocr/                  # ncnn/MNN PP-OCRv5 (det -> cls -> rec) & PP-Structure
│       ├── barcode/              # ZXing-C++ wrapper
│       └── pdf/                  # PDFium renderer + QPDF/PoDoFo Tr 3 Searchable PDF builder
└── models/                       # Quantized ncnn/MNN weights + SHA-256 manifests
    ├── quad_corner_int8/         # Low-contrast edge detection helper
    ├── uvdoc_lite_fp16/          # Curved-page mesh unwarping
    ├── shadow_clean_fp16/        # Illumination/shadow normalization
    └── ppocr_v5_mobile/          # det, cls, multilingual/Arabic rec + table models
```

---

## 6. Data Model & Memory-Safe Pipelines

### SQLCipher + FTS5 Core Tables (`rust/src/db/`)
- **`folders`**: `id`, `parent_id`, `name`, `is_locked` (biometric gate), `created_at`, `updated_at`
- **`documents`**: `id`, `folder_id`, `title`, `cover_page_id`, `page_count`, `auto_category`, `tags_json`, `created_at`, `updated_at`
- **`pages`**: `id`, `document_id`, `sort_order`, `raw_blob_path`, `preview_blob_path`, `thumb_blob_path`, `width_px`, `height_px`, `edit_recipe_json`, `ocr_status` (`pending | done | failed`)
- **`ocr_pages`**: `page_id`, `language`, `logical_text`, `word_boxes_json` *(normalized `[x, y, w, h, angle, text, conf]`)*, `tables_json`
- **`ocr_fts` (`VIRTUAL TABLE ocr_fts USING fts5(...)`)**: Full-text index across `document.title`, `tags`, and `ocr_pages.logical_text`.
- **`signatures`**: `id`, `name`, `vector_paths_json`, `created_at`

### Critical Calibration & Memory Guardrails
1. **Zero Bounding-Box Drift in Searchable PDFs**: Store OCR word polygons in **normalized post-recipe coordinates (`[0..1]`)** *after* crop/rotation/dewarp. Compute each PDF glyph transform matrix cleanly against `(page_width_pt, page_height_pt)` with explicit `Tr 3` mode, then validate alignment automatically in tests using `PDFium` text-position extraction.
2. **Peak RAM Cap on Batch Jobs (`< 150 MB` working set)**: Rust’s bounded queue processes 100–200 page exports **one page at a time**, freeing raw bitmaps after encoding each page into a streaming `QPDF`/`PoDoFo` document writer.
3. **Destructive Redaction Guarantee**: When a page contains `redaction_mosaic` or `redaction_black` in `edit_recipe_json`, export **first** overwrites pixel blocks directly on the unencrypted render bitmap and **drops** any `word_boxes` / `logical_text` intersecting the redacted rectangles before writing the PDF stream.

---

## 7. Phased Roadmap & Verification Gates

### Phase 0 — Foundation & Native FFI Proof (Weeks 1–2)
- Set up monorepo (`app/`, `rust/`, `cpp/`) + CMake toolchains (`arm64-v8a`, iOS).
- Wire `flutter_rust_bridge` + `cxx` (`ping_opencv_ncnn()`), plus CameraX / AVFoundation live preview texture and YUV luminance pass-through.
- Set up SQLCipher + FTS5 schema and Android Keystore / iOS Keychain vault keys.
- **Gate:** Zero `INTERNET` permission in final manifest; CameraX YUV frames reach C++ at $\ge 30\text{ fps}$.

### Phase 1 — Core Scanner MVP & Shadow-Safe Enhancement (Weeks 3–6)
- Live quad detector + Kalman smoother + blur/glare check + auto-snap trigger.
- Planar homography + Sauvola adaptive B&W + Magic Color + Shadow normalization.
- Batch capture UI, drag-to-adjust corner editor, non-destructive `edit_recipe_json`, streaming JPEG/JBIG2-to-PDF export, `PDFium` viewer.
- **Gate:** Golden-image C++ test suite passes on shadowed/skewed pages preserving fine Arabic dots; 100-page PDF export runs under 150 MB peak heap on a 4 GB RAM device.

### Phase 2 — Offline Multilingual OCR, Arabic BiDi & Searchable PDF (Weeks 7–10)
- Integrate `ncnn`/`MNN` + `PP-OCRv5` (`det`, `cls`, `rec`) inside bounded Rust worker queue (`WorkManager` backed on Android).
- Implement `unicode-bidi` / `ICU4X` BiDi normalization for clean Arabic + English + numeric copy/paste.
- Build **calibrated `Tr 3` searchable PDF writer**, SQLite FTS5 library search, and offline regex/keyword auto-tagging & smart file naming.
- **Gate:** Calibrated PDF highlight alignment test (`PDFium` extraction matches OCR word rects within $\le 2\text{ pt}$); FTS5 queries complete in $< 50\text{ ms}$ over 1,000+ indexed pages; BiDi regression suite passes for mixed Arabic/numbers.

### Phase 3 — Power Document Toolkit, Curved Dewarp & Vault Backup (Weeks 11–14)
- Add `UVDoc-lite` (`ncnn` FP16) curved-book unwarping + 2-page book split + ID/Passport 2-up mode + vertical long-image stitch + `ZXing-C++` QR/barcode mode.
- Full `PDFium` + `QPDF` utilities (merge, split, reorder, downsample/compress, AES-256 PDF password, watermarks).
- Vector signatures, **zero-leak destructive redaction** (pixel + `Tr 3` text scrub), biometric locked folders, and encrypted `.scvault` offline backup/restore.
- **Gate:** Inspect redacted PDFs with `PDFium` text extraction to verify 0 redacted characters remain in the PDF stream.

### Phase 4 — Offline Table Extraction, Optional Local LLM & Audit (Weeks 15–18)
- Integrate `PP-Structure` table detector + RTL column normalizer $\rightarrow$ `rust_xlsxwriter` (`.xlsx`), `docx-rs` (`.docx`), and Markdown export.
- Optional sideloaded `llama.cpp` GGUF pack (strictly opt-in, gated on $\ge 6\text{ GB}$ RAM) for offline Q&A/summarization.
- **Gate:** Static APK audit confirms zero network permissions, zero tracker/ad binaries, and full offline functionality in Airplane Mode.

---

## Decisions (made December 2026, for iPhone testing first)

| # | Question | Decision | Why |
| :--- | :--- | :--- | :--- |
| 1 | Platform scope | **iOS first, native Swift / SwiftUI** (project `DocScan/`). Android later as its own Kotlin app; the C++ core in this plan stays the option for sharing code once Android starts. | Testable now on an iPhone 14 from Windows (GitHub Actions macOS build + Sideloadly). VisionKit, Vision, Core Image and PDFKit cover capture, edges, filters, OCR and PDF without bundling OpenCV, ncnn or PDFium. |
| 2 | OCR languages | **Apple Vision, on device.** Arabic + English requested explicitly. No bundled models. | Vision supports Arabic on recent iOS, but may read only English unless Arabic is requested ([report](https://github.com/ahmedma2moun/Home-Expenses/pull/4)). Bundle `PP-OCRv5` Arabic only if on-device tests show Vision is not good enough. |
| 3 | PDF engine | **Apple PDFKit / Quartz** for writing and viewing. | No license question at all on iOS; Quartz's invisible text mode is the PDF `Tr 3` layer. PDFium/QPDF only matter for Android. |
| 4 | Local LLM | **Excluded for now.** | Keeps the MVP focused; revisit after the core scanner ships. On iOS 26, Apple's on-device Foundation Models could later cover summaries without a sideloaded `.gguf`. |

---

## 8. Research Update (December 2026) — Additional Needed Features

New findings since section 1, and what they change:

- **Microsoft Lens is gone.** It left the app stores on February 9, 2026 and stopped scanning on March 9, 2026. Microsoft points users to OneDrive and Microsoft 365 Copilot scanning; OneDrive scanning cannot keep files only on the device. ([Microsoft](https://support.microsoft.com/en-us/lens/), [BetaNews](https://betanews.com/2026/01/13/microsoft-lens-really-is-closing-down-in-a-matter-of-weeks/)). Its users are looking for a free, local replacement now.
- **Trial and subscription traps** remain the top 1-star theme for iPhone scanner apps: charges after cancelling, "free" trials that turn into weekly billing ([App Store reviews](https://apps.apple.com/us/app/scanner-app-scan-pdf-docs/id1568660349?see-all=reviews)).
- **Lost scans and sync glitches**: documents disappearing after updates, iCloud sync switching itself off, an 8-page scan lost on crash ([Scanner Pro reviews](https://apps.apple.com/us/app/scanner-pro-scan-pdf-documents/id333710667?see-all=reviews)).
- **Paywalled OCR / accounts**: Genius Scan charges for OCR; Adobe Scan needs an account, and reviewers ask whether scans are used for AI training ([Zapier](https://zapier.com/blog/best-mobile-scanning-ocr-apps/), [roundup](https://wildandfreetools.com/blog/best-document-scanner-app-reddit-2026/)).
- **iOS 26 adds `RecognizeDocumentsRequest`** in Vision: tables, lists, paragraphs, QR codes, and detected emails, phone numbers and URLs, in 26 languages, on device ([Apple docs](https://developer.apple.com/documentation/vision/recognizedocumentsrequest), [WWDC25 session 272](https://developer.apple.com/videos/play/wwdc2025/272/)). An iPhone 14 can run iOS 26, so feature #5 (tables) needs no PP-Structure on iOS.

### Features to add (beyond the 12 above)

| # | Feature | Solves | iOS implementation |
| :--- | :--- | :--- | :--- |
| **13** | **Your files in the Files app** — every document also saved as a PDF in *On My iPhone › DocScan*, readable without the app | Lock-in, "lost scans", OneDrive-only Lens replacement | `UIFileSharingEnabled` + `LSSupportsOpeningDocumentsInPlace`; write PDFs on each change |
| **14** | **Crash-safe capture** — each page written to disk the moment it is processed; an interrupted batch is offered back on next launch | Lost multi-page scans | Write per page in `PageService.addPages` before the batch finishes; a "pending batch" record |
| **15** | **Honest pricing, stated up front** — core scanning, OCR and export free forever; no trials, no weekly plans | Trial/subscription traps, paywalled OCR | Product decision; if paid at all, a one-time unlock for power tools |
| **16** | **Smart titles** — name each scan from its first heading, date or detected data (e.g. "Electricity bill — Nov 2026") instead of "Scan 3" | Manual naming and organizing | Vision text + `NSDataDetector` (dates, phone numbers); `RecognizeDocumentsRequest` on iOS 26 |
| **17** | **Import existing PDFs and photos into one document**, merge and split | Scattered single-purpose tools | `PDFKit` page import; `PhotosPicker`; `UIDocumentPickerViewController` |
| **18** | **Scan from anywhere** — Share Sheet extension ("Make searchable PDF"), Shortcuts / Siri action, Control Center / Lock Screen control | Too many taps to start a scan | App Intents, Share Extension, `ControlWidget` (iOS 18+) |
| **19** | **Built-in readable/print-ready output** — fixed page sizes (A4 / Letter / original), margins, AirPrint | Odd-sized PDFs that print badly | PDF page-size option in export |

Not added: cloud sync and accounts (against the core promise; Files-app export covers backup), and chat-with-your-scan AI (deferred with decision 4).

### Build order for the iOS app

1. **Now (built):** capture, auto-crop, corner editor, 4 filters, rotate, reorder, on-device OCR, search, searchable PDF / images / text export, Face ID lock.
2. **Next:** #14 crash-safe capture, #13 Files-app copies, #16 smart titles, #17 PDF import/merge.
3. **Then:** tables to Excel/Word via `RecognizeDocumentsRequest` (#5), redaction with text scrubbing (#7), signatures, QR mode, ID-card 2-up, PDF password, encrypted backup (#10), #18 Shortcuts and Share Extension.
4. **Later:** book flattening and long-page stitching (need custom CV), optional on-device AI.
