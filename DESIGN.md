---
version: 1
name: DocScan
description: "Offline document scanner for Android and iPhone, in English and Arabic (right to left). Built on Astryx core theme tokens with DocScan typography. A product UI: the tool should disappear into the task of scanning, fixing and sharing pages."

colors:
  # Light set (library, document, export, settings, pickers)
  accent: "#0064E0"            # --color-accent: primary actions, selection, focus ring. Never decoration.
  accent-muted: "#0082FB33"    # --color-accent-muted: tinted icon tiles, selected rows
  on-accent: "#FFFFFF"
  body: "#F1F4F7"              # --color-background-body: screen background
  surface: "#FFFFFF"           # --color-background-surface: cards, sheets, menus
  neutral: "rgba(5,54,89,0.10)" # --color-neutral: search field, segmented track, quiet buttons
  inverted: "#0A1317"          # --color-background-inverted: selected chip
  text-primary: "#0A1317"
  text-secondary: "#445564"
  text-disabled: "#A4B0BC"
  border: "#05365919"          # hairlines and card edges
  border-control: "#878D95"    # unticked boxes, radios, dashed "New folder" outlines (3:1)
  success: "#0D8626"
  error: "#E3193B"
  text-error: "#D31130"        # "Delete document", destructive labels
  # Dark set (camera, page viewer, crop, text, adjust, redact and sign)
  dark-body: "#0A1317"         # the same ink as the text on light screens
  dark-surface: "#141E23"
  dark-neutral: "#243038"      # quiet buttons on dark-body
  dark-text-primary: "#E8EDF0"
  dark-text-secondary: "#A9B4BC"
  dark-border: "#45535C"
  live-edge: "#4C9BFF"         # page edges and handles over a photo
  dark-accent: "#0171E3"
  dark-error: "#F5394F"

typography:
  family-latin: "Inter, system-ui, sans-serif"          # English; 1.5 line height
  family-arabic: "Cairo"                                # Arabic; 1.6 line height, no letter spacing
  # Astryx mobile scale: base max(14,16)=16, ratio 1.2 pinned at Display 1
  scale: [12, 14, 16, 19, 22, 26, 30, 36, 42]
  title-screen: { size: 36px, weight: 700, letterSpacing: -0.02em }   # "Documents"
  title-document: { size: 30px, weight: 700 }                       # document name
  title-sheet: { size: 19px, weight: 600 }
  body: { size: 16px, weight: 400 }                                 # inputs are never under 16px
  label: { size: 14px, weight: 600 }                                # chips, segmented, list titles
  supporting: { size: 12px, weight: 500 }                           # dates, page counts, nav labels

rounded:
  inner: 4px       # page thumbnails, small swatches
  element: 8px     # list rows, menu items, segments
  container: 16px  # cards, groups, tools, buttons
  page: 28px       # top corners of bottom sheets
  full: 9999px     # pills, round icon buttons, chips

elevation:
  low: "0 1px 1px rgba(0,0,0,.10), 0 2px 8px rgba(0,0,0,.10)"    # page paper on a card
  med: "0 1px 2px rgba(0,0,0,.10), 0 2px 12px rgba(0,0,0,.10)"
  high: "0 2px 2px rgba(0,0,0,.10), 0 8px 24px rgba(0,0,0,.10)"  # menus, bottom sheets
  scan-button: "0 8px 24px rgba(0,100,224,.30)"

motion:
  fast: 175ms      # press, exits, status changes
  medium: 410ms    # entrances and moves: sheets, the page straightening
  slow: 975ms      # one pass of the scanning light (730ms for the first and last)
  ease: "cubic-bezier(0.24, 1, 0.4, 1)"        # entrances and moves
  ease-exit: "cubic-bezier(0.3, 0, 0.6, 0.6)"
  reduced: "nothing travels; the page cross-fades in 200ms or less and a spinner that really turns replaces the light"

touch:
  min-target: 48px   # every control; a 34px chip or 36px pill keeps a 44px hit area
  min-gap: 8px
---

# DocScan design system

DocScan's own design language, written in the DESIGN.md format. Tokens come from the
**Astryx** core theme (light set for paper screens, dark set for camera and editing screens).
DocScan sets only typography and the mobile type scale on top. The rules come from three
sources: **impeccable** (product register), **UI UX Pro Max** (mobile checklist) and the
**Astryx** design specifications (bidirectionality, control rhythm, non-text contrast, elevation,
colour emphasis, system states).

Boards: the "DocScan App Design (English + Arabic)" canvas, pages *Core screens* and *Phases 1–3*.
Android code: `android/app/src/main/java/com/docscan/app/ui/Common.kt` holds the matching tokens.

## Overview

- **Scene:** someone holding a phone over a paper on a desk or a counter, often one-handed, often
  in mixed indoor light, wanting a clean file in seconds. Paper screens are light; anything that
  shows the camera or a page being edited is dark so the page is the brightest thing on screen.
- **Colour strategy:** restrained. Tinted neutrals plus one accent used only for the main action,
  the current selection and focus. Status always pairs colour with a word or an icon.
- **Register:** product. Familiar patterns (top bar, bottom bar, bottom sheets, segmented control)
  over invention. The same button looks the same on every screen.

## Colors

- Screens sit on `body`; cards, sheets and menus on `surface`. Never pure `#000` text.
- One accent per screen region: the camera button in the bottom bar, the primary button in a
  sheet, Share in the document bar.
- `border-control` for anything a person must find to tick or tap on a light surface (3:1).
  `text-disabled` only for text that is truly unavailable.
- Destructive actions use `text-error`, and always ask first.
- Illustrations of paper (lines, stains, photo tones) are artwork and keep their own colours.

## Typography

- One family per script. No display face in buttons, labels or data.
- Use only the scale steps above. Headings are semibold or bold; body is regular.
- English: Inter. Arabic: Cairo, `dir="rtl"`; PDF, Excel and QR stay Latin. Counts and page
  numbers use the digits of the phone's language; numbers inside a document are left as they are.

## Layout

- 4 px grid (Astryx spacing): screen padding 20, card gap 14, row gap 8–12.
- Header: back link at the start, title centred, one action at the end.
- Bottom bars: 4–5 items, icon over a 12 px label, 96 px tall including the gesture area.
- Home, Files, Tools and Settings share one bottom bar with the raised camera button in its middle.
  Documents are rows on Home and rows or a grid in Files.

## Elevation & Depth

- One edge language per surface: cards use a hairline `border`; floating menus and sheets use
  `elevation.high` without a border; page paper uses `elevation.low`.
- Focus rings (2 px accent, 3 px offset) are never shadows.

## Shapes

- Corner radius follows role (see `rounded`). Nested corners stay concentric: a page thumbnail
  (4) inside a tile (12) keeps at least 8 px of space between edges.

## Components

**`bottom-bar`**: Home, Files, camera, Tools, Settings. The camera is a raised accent circle with
`elevation.scan-button`; it is the only accent fill in the bar. The open tab is accent icon and label.

**`edges-screen`**: after every Single or Text photo, taken by hand or by automatic capture. The photo, its edges in `live-edge`, round handles on
the corners (one corner) and bars on the sides (the whole side); Left, Right, Auto, Whole, Curve; then
Retake and Next. Next is the accent button.

**`picker-sheet`**: every chooser and short form (name after scan, rename, merge with, move pages,
move to folder). `surface`, top corners `rounded.page`, 36×4 grabber, title 19/600, content, then
one row of full-width buttons, 52 px tall, `rounded.container`. At most one primary (accent);
the other is quiet (`neutral` fill, `text-primary`). Not a centred dialog.

**`confirm-dialog`**: only for destructive confirmation (delete document, delete pages,
delete folder). Text buttons, destructive one in `text-error`.

**`menu`**: the ⋯ menu. `surface`, `rounded.container`, `elevation.high`, 46 px rows, 220 px wide,
anchored to the ⋯ button at the inline end.

**`chip`**: filters (All, Receipts, IDs, Contracts). 34 px visible, 44 px hit area, `rounded.full`.
Selected: `inverted` fill and white text. Unselected: `surface`, `border` hairline.

**`segmented`**: Quality (Small, Balanced, Best). `neutral` track, selected segment on `surface`
with `elevation.low`, 38 px segments in a 44 px control.

**`switch`**: Material-style; on = accent track, off = outlined thumb in `border-control`.

**`check`**: 22–24 px; ticked = accent fill with a white check; unticked = 2 px `border-control`.
Selected page thumbnails add a 3 px accent ring so selection never relies on the tick alone.

**`dark-tool-button`**: editing tools (Black out, White-out, Undo). `dark-surface`, 52 px,
`rounded.container`; selected = accent fill and `aria-pressed`.

**`done-pill`**: dark headers. 36 px visible, 44 px hit area, accent or inverted fill.

**`folder-tile`**: 56 px, folder icon in accent, name 14/600 and count 12. "New folder" is a dashed
1.5 px `border-control` outline.

**`page-outline`**: the live page edges. 3 px `dark-accent` over a 6 px white casing, so it shows on any
desk colour; round white handles with an accent ring.

**`scanning-light`**: the progress of a capture, never decoration. A white-edged blue band clipped to the
page. It runs over the frozen photo, then over the straightened page, and repeats until the page is
ready; the last pass uncovers the clean page. A short status line sits under the page.

**`result-screen`**: the thumbnail on the camera opens the captured shots here, on the last one, with
previous and next around "2/5" and Remove at the end of that row; it never saves. Two fingers or a double tap
look closer (1x to 5x), only to check the page. Every Single, Text and Batch page stops here until it is kept or dropped (a Book
spread only when taken by hand). The page as large as it fits, the name on top, then looks, tools (Rotate, Crop, Text, Sign; Retake
for a Batch page or when the photo has a problem), then Add page and Save. Save is the only accent button, except on a blurry photo (Retake), with no
edges (Set corners) or in text mode (Show text); Save then moves to the tools. The accent button is
wider in English and equal in Arabic and in large text. The lower part takes at most half the
screen: above that it scrolls and the two buttons stay. On a phone held sideways it stands beside
the page, at the inline end, 340 px wide.

**`share-sheet`**: from Share in a document. Save to phone, then PDF, pictures, Word and Excel, then a link
to every export choice. Saving a scan never opens it: Save goes straight to the document.

**`welcome`**: four slides on first start, each with a made-up page drawn by the app, never a stock
picture. The last one offers the sample page or the camera. Skip is always there.

Playable prototype: `design/prototype/new-flow.html` (14 screens, English and Arabic).

## Right to left

- The Arabic layout mirrors by logical start and end, not by coordinates.
- Arrows that point a direction (back, next, move to, undo) are flipped exactly once.
  Share, upload, rotate and camera icons are not flipped.
- Menus and sheets stay attached to their owner on the inline end.

## Do's and Don'ts

### Do
- Start every new screen from an existing board and these tokens.
- Give every control default, pressed, focus and disabled states.
- Keep the page itself the hero on dark screens.
- Write short, plain labels; one verb per button.

### Don't
- Don't use em dashes in interface copy.
- Don't add a second accent, gradients on text, glass cards or decorative motion.
- Don't use a centred modal where a sheet or inline control works.
- Don't copy another product's look or a DESIGN.md of another brand.
