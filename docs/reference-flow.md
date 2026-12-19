# The flow DocScan follows

Seen on 17 December 2026 by running CamScanner 7.30.5 on a Samsung A05s (Android 15) in our own Firebase project, with a
made-up receipt and its built-in sample page. We follow the order of steps, the placement and the timing. Names, words,
icons, pictures, colours and code are DocScan's own. The app was only used as anyone would use it.

| Step | What it does | DocScan before | DocScan now (design/prototype/new-flow.html) |
|---|---|---|---|
| Home | Search, 8 shortcuts, recent files; bottom bar with a big camera button | One grid of documents, floating Scan button | Same order; no adverts, no paid plan, Settings instead of Me |
| First use | Offers a sample page to try | Nothing | "Try with a sample page" on the camera slide |
| Camera | Opens on Single; swipe between modes | Same idea | Batch is its own mode, photos beside the shutter |
| After the shutter | Crop screen with the edges already fitted: Left, Right, All, Next | Flattens at once, edges only in trouble | Edges first: Left, Right, All (Auto Crop when the whole photo is kept), then Next |
| After Next | Page goes flat (about 0.3 s), dims while it works (about 1 s), a thin light runs down (about 0.4 s) and uncovers the clean page | The light runs over the frozen photo first | Same order and timing |
| Result | Name at the top, Compare, strip of looks, tools, one finish button in the corner | Two buttons, no name, no Compare | Name, Compare, looks (Original, Enhance, Grayscale, B&W), tools, Save in the corner |
| Finish | Saves in the app and opens the document at once | Save sheet with choices first | Document opens; a short "Saved in DocScan" note |
| Share | Sheet: PDF, Word, images, long image; adds its watermark for free users | Full screen | Sheet with 5 choices, nothing added |
| Imported photo | Result screen at once, photo dims with a spinner, then the clean page | Similar | Same |

| Files | Search; three cards: Import Files, Import Images, Create Folder; "All (n)" list with sort, grid and select; a Signed Documents folder | Documents and folders on the home grid | Same order; tags behind "All" |
| Tools | Five tabs over one long page; a tab jumps to its group, four icons a row | Spread over the document's menus | Same layout, only tools DocScan has |
| Me | Sign in, Premium, adverts, then Account, Sync, Scan, Manage Documents, Widgets, More Settings, Help | Settings | Settings tab: privacy note, camera, text, lock, backup, language |

## Tools, one by one

| Group | CamScanner | DocScan has | DocScan does not have |
|---|---|---|---|
| Scan | ID Cards, Extract Text, ID Photo Maker, Formula, Photo translation, Book, Receipt, Slides, Whiteboard, Timestamp | ID Cards, Extract Text, Book, Long page, Scan Code | ID photo, formula, translation, slides, whiteboard, timestamp; receipts use Single |
| Import | Images, Files | Import Images, Import Files (PDF) | Word, Excel, PowerPoint and Markdown files |
| Convert | Word, Excel, PPT, PDF to Images, PDF to Long Image | To Word, To Excel, PDF to Images, To plain text | PowerPoint, one long picture |
| Edit | Sign, Watermark, Smart Erase, Erase Marks, Restore Photo, Merge, Extract Pages, Reorder, Lock, Compress | Sign, Add Watermark, White-out, Black out, Clean up, Merge, Extract PDF Pages, Reorder Pages, Collage, Lock, Compress | Automatic erasing, restoring old photos |
| Utilities | AI Chat, Solver AI, CountCam, Print, Scan Code | Print, Backup (Scan Code is under Scan) | AI chat, solver, counting |

The "All" shortcut on Home opens Tools. Files has sort (Newest first, By name, Most pages first), grid or list view, and Select for several documents.
Not seen: Batch with several photos, and the ID Cards steps (the test tap did not reach them).
