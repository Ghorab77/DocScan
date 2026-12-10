# Capture quality plan

**Goal:** after a shot, DocScan gives a flat, upright, clean page, on par with leading scanner apps.

Everything is built from public methods and open-licence libraries and models: OpenCV-style algorithms, ONNX Runtime, open models. Nothing is taken from any other app's code, model weights, names or screens.

## Every step of the competitor report, checked against DocScan

| # | Step in the report | DocScan now | Action |
|---|---|---|---|
| 1 | Live outline on small frames (320 px) | Has it (240 px) | — |
| 2 | Reject impossible outlines (too small, crossed, flat corners) | Has it (`plausible()`) | — |
| 3 | Pick the best of several outlines | Has it (edge-support scoring) | — |
| 4 | Neural page finder | DocQuadNet (Apache-2.0), added in f43060a | Done; check on devices |
| 5 | **Focus and exposure aimed at the page** | Missing: the camera focuses wherever it likes | **Add**: CameraX focus and metering on the page's centre, refreshed when the outline moves; tap to focus |
| 6 | **Sharpest frame / blur check** | Missing | **Add**: sharpness score (variance of the Laplacian). Auto mode waits for a sharp, steady frame; manual mode warns "Blurry: retake?" on the review screen |
| 7 | **Book: auto-shoot after a page turn** | Missing | **Add**: in Book mode with Auto on, shoot again once motion stops and the page content has changed (frame difference) |
| 8 | Live outline drawn on the viewfinder | Has it | — |
| 9 | Flat page: four-corner perspective flattening | Has it | — |
| 10 | **True page proportions** (physical size) | Missing: the width and height come from the average side lengths, so a page shot at an angle comes out too long or too short | **Add**: proper aspect-ratio recovery from the four corners and the camera's focal length (the standard whiteboard-rectification method). Snap to A4, Letter or ID-card shape when within 3 % |
| 11 | **Curved book pages** | Missing | **Add**: UVDoc mesh unwarp (MIT), as ONNX on the ONNX Runtime the app already has; Book mode and a "Flatten curve" tool |
| 12 | Two-page book split | Has it | — |
| 13 | **Upright pages (orientation)** | Missing | **Add**: text-box direction plus reader confidence on 0° vs 180°; no new model |
| 14 | Shadow removal / even light | Has it: the Magic filter divides the page by its paper light | Keep; check it on real photos |
| 15 | **Pick the look per document** (colour vs black-and-white) | Missing: everything gets the same default | **Add**: colourfulness check. Pages that are mostly black on paper get B/W-sharp, and pages with photos, stamps or colour get Magic colour |
| 16 | **Sharpen / deblur** | Missing | **Add**: mild unsharp mask in the Magic and B/W filters, stronger when the blur check says soft. Neural deblur is not worth the size |
| 17 | **Finger removal** | Missing | **Add**: skin-colour regions touching the page's side or bottom edges, finger-sized; painted with the paper colour |
| 18 | **Moiré (photos of screens)** | Missing | **Add**: detect periodic peaks in the 2-D spectrum; low-pass at that frequency, then re-sharpen the text |
| 19 | **Clutter around the page** | Missing | **Add**: desk strips or objects left along the edges after cropping are painted with the paper colour; loose specks near the border are removed |
| 20 | Long-page stitching | Has it: vertical overlap matching | **Improve**: also match sideways shift, so a shot taken slightly off to one side lines up |
| 21 | Scene / type recognition (receipt, ID, contract…) | Partly: tags come from the page's text | Keep; ID mode already covers cards |
| 22 | Encrypted models, cloud features | Not wanted (DocScan is offline and open) | — |

## Who builds what

- **Curved pages (11): a separate agent.**
  - Convert UVDoc to ONNX, test it on curved-page photos, then put it in Book mode.
  - Files: a new `image/Unwarp.kt`, `assets/uvdoc/`, licences, and the Book branch of `processPhoto`.
- **Main session:** 5, 6, 7, 10, 13, 15–20, in this order:
  1. Image-only fixes first: 13, 15–19. Each gets a Robolectric test on a drawn page (upside-down page, shadowed page, stripes, finger, desk strip, colour vs text page).
  2. Then 10 and 20, the geometry.
  3. Then 5, 6 and 7, the camera. Tested with drawn sharp and blurred pages, and device tests.
- **Firebase device runs are batched**, because of the quota of about 2 a day.

## Licences to credit in the app

- DocQuadNet (Apache-2.0)
- UVDoc (MIT)
- PaddleOCR (Apache-2.0)
- ONNX Runtime (MIT)

## Designs (Claude design canvas, page "Phase 4 · Capture quality")

Canvas: https://claude.ai/artifact/QijAhjmTTMiKCST46HNrXi. Each board is in English, with its Arabic right-to-left version under it. Same Astryx tokens as Phases 1–3.

| Board | Screen | Plan steps |
|---|---|---|
| 4.1 | Straightened page after the shot: Retake / Next page / Done, chips saying what was fixed | 9, 13, 14 |
| 4.2 | Blurry shot: warning, Retake becomes the main button | 6 |
| 4.3 | Viewfinder: focus ring on the page, steadiness meter, "shoots when sharp" | 5, 6 |
| 4.4 | Book mode: "Turn the page", shoots the next spread by itself | 7, 12 |
| 4.5 | Page tool "Flatten" with before/after and Undo | 11 |
| 4.6 | Clean-up sheet: fingers, page edges, screen pattern, each switchable | 17, 18, 19 |
| 4.7 | Settings: Camera (auto-capture off by default, wait for sharp, book auto-turn) and After each photo (upright, flatten, clean up, choose look) | 5–7, 11, 13, 15–19 |
| 4.8 | Save to phone next to Share (already built) | — |
