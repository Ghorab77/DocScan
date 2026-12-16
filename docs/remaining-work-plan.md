# Remaining work (16 December 2026)

Every point of `offline_scanner_full_stack_plan.md` and `docs/capture-quality-plan.md` was checked against the
Android code. The capture-quality plan is complete. This is what was still open.

## Done (16 December 2026, c8f0fd3)

All twelve points below are built. 126 local tests and 34 screenshots pass; 65 phone tests pass on each of six
Firebase devices (Android 8 and 15, English and Arabic) with no retry. The question about a cut-off scan, sharing
into the app, the A4 and Letter PDFs and the shortcut have local tests only.

Not seen again: one `ArrayIndexOutOfBoundsException` (index -26) in a phone test on 11 December, with no DocScan
code in its trace.

## The work

| # | Work | From | Done when |
|---|---|---|---|
| 1 | Builds: take libraries from Google's copy of Maven Central first (two builds failed on stalled downloads) | CI | Unit and screenshot tests run |
| 2 | Ask before Cancel or Back discards scanned pages | Flow check | Phone test passes |
| 3 | Crash-safe capture: if Android ends the app during a scan, offer the pages back on the next start | Plan 14 | Local test restores pages with corners, look and turn |
| 4 | Scan from anywhere: share photos or a PDF from another app into DocScan; "Scan" shortcut on the app icon | Plan 18 | Local test of what is accepted and refused |
| 5 | PDF page size: fit the page, A4 or Letter | Plan 19 | Local test of the page sizes |
| 6 | Suggest a name from the page's own text when renaming | Plan 16 | Local test in English and Arabic |
| 7 | Search finds Arabic words however they are spelled (alef forms, marks, digits) | Plan 3, 6 | Local test |
| 8 | A restore that fails halfway leaves nothing behind | Security check | Local test |
| 9 | Camera: notice permission given in system settings, stop waiting for a camera that never answers, say when a rotate or crop fails, no warning after choosing the whole page on purpose | Flow check | Built, phone tests pass |
| 10 | Tidy: unused parameter and text | Review | Built |
| 11 | Review the app's own screenshots in both languages and at large text | Design | Findings fixed |
| 12 | Firebase phone tests, then the APK with measured times | Release | Tests pass |

Found and added while building: Save and share made a PDF without the text of pages still being read.

Limit of 3: the first side of an ID card and the shots of a long page are only in memory until joined, so those
are not offered back.

## Only the owner can do

- Create the private signing key (`docs/signing.md`).
- Try the camera by hand: real paper, real light.

## Left out on purpose

| Point | Why |
|---|---|
| Own encryption of every scan on the phone, locked folders (plan 10) | Android already encrypts the app's files and keeps other apps out; the app lock covers the screen. If a phone loses the key (it happens after some updates), every scan would be gone. |
| Chat or summaries with a local AI model (plan 12) | Decided against in the plan itself. |
| Flutter, Rust and C++ parts | Replaced by native Kotlin and Swift, decided in the plan. |
| Automatic copy of every document in shared storage (plan 13) | Other apps could read them. Save puts a PDF in Downloads when asked. |
| Markdown export | Text, Word and Excel cover it. |
| Older screens redesign | Set aside by the owner. |
| iOS | Out of scope for now. |
