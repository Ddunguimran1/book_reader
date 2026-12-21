# Book reader for Android: design

Date: 21 December 2026. Status: waiting for approval.

Items marked **(my call)** were not discussed. They are proposals you can overrule.

## What we are building and why

An Android book reader of our own that combines the best parts of the free and paid readers we looked at, without AI, and without burying people in options.

**It works if** someone can add a book and be reading within a minute, finds the page calm, and only meets the advanced options when they go looking.

**It fails if** the reading page is cluttered, page turns stutter, or a book, note or reading position is ever lost.

## Agreed

- Android only, native (Kotlin).
- No AI. No read aloud.
- The look and the 28 windows on the board: <https://claude.ai/artifact/8JRLdNuyAhBpXHzu7oFnKH>
- Three tabs: Library, Notes, You. The curved carousel sits at the top of the Library.
- All the other features on the list, built in the four stages below.

## Not building

Accounts, our own server, a book shop, social features, ads, copy-protected books (Kindle, Adobe and similar), tablet layouts, an iPhone version. **(my call)**

## Approaches considered

| | Good at | Cost |
|---|---|---|
| **A. Native Kotlin with Readium (chosen)** | Smoothest reading page, large PDFs, pen drawing, phone buttons, folder access | Carousel must be rebuilt; MOBI, AZW3 and FB2 need extra work; Android only |
| B. React inside an Android shell | Pasted carousel fits almost as is; MOBI and FB2 sooner | Large PDFs and drawing likely slower |
| C. Flutter | Easiest route to iPhone later | Less proven reading engines |

A was chosen because people spend nearly all their time on the reading page.

## Stages

Each stage ends with an app you can install and use. Each later stage gets its own short design before it is built.

1. **Read** (detailed below)
2. **Notes:** highlights in four colours, notes and tags on them, offline dictionary, footnote popup, daily review, export (Markdown, text, PDF, CSV), the Notes tab
3. **PDF tools and more formats:** crop, reflow, PDF search and highlight, draw and write; TXT, FB2, MOBI, AZW3, CBZ, CBR
4. **Extras:** backup and sync (Google Drive, WebDAV, file), stats, collections/tags/series, custom fonts, tap areas, auto-scroll, light version of the app

### Known limits that shape later stages

- Readium has no search or highlighting for PDFs. Android's own PDF code has text search and text extraction from Android 15 (API 35), so PDF search, highlight and reflow may work only on newer phones. Stage 3 decides whether to ship an extra PDF library for older ones.
- Readium's comic (CBZ) support is partial, and it does not plan CBR.
- MOBI, AZW3 and FB2 are not supported by Readium. The likely route is converting them to EPUB when they are added.
- Copying code from AGPL or GPL readers would force our app under the same licence. We may study them, not copy them. Readium's licence (BSD) allows any use.

## Stage 1: Read

**Rule: a control that does not work yet is not shown.** In stage 1 the app therefore has two tabs, Library and You. Notes appears in stage 2.

### Windows

| Window | In stage 1 |
|---|---|
| Library | Carousel of up to 7 recent books, title, author, progress, Continue reading, previous/next, "All N books" |
| All books | Grid; sort by recently read, title, author, date added |
| Book details | Cover, progress, Continue, file type and size, Remove |
| Library search | Titles and authors |
| First open | Choose a folder, Choose files. Lists only EPUB and PDF |
| Add books | Folder, files, progress of the current import, skipped files with the reason |
| Reading | Page only, chapter and time left at the bottom |
| Reading controls | Back, bookmark, position slider, Contents, Search, Look |
| Look | Text size, light/sepia/dark, font, turn pages or scroll |
| More options | Margins, line spacing, paragraph spacing, brightness, justify, split long words, only for this book |
| Contents | Chapters and bookmarks |
| Search in book | Matches with surrounding text (EPUB only) |
| You | Library opens on carousel or grid; default reading look; volume keys turn pages; keep screen on; page turn animation |

PDF in stage 1: view, zoom, turn or scroll pages, jump by slider, bookmark, remember position. Text search, contents and Look do not apply, so those buttons are hidden for PDFs.

### Adding books

- **Folder:** we keep Android's permission for it and read books where they are. The folder is checked again each time the app opens, and new files are added.
- **Files:** copied into the app's private storage, because Android limits how many single files an app may keep access to. **(my call)**
- The same file twice (same contents) is skipped and named.
- A damaged, copy-protected or unsupported file is skipped with a plain reason. One bad file never stops the rest.
- A PDF with a password is skipped with that reason in stage 1.
- If a book's file disappears, the book stays in the library with its position and shows "File not found", with a button to find it again.
- **Remove** asks first. It takes the book out of the library and deletes only our own copy, never a file in the user's folder. A removed folder book is not added back by the next check.

### Reading

- Tap the middle to show or hide controls; tap the left or right side, or swipe, to turn pages.
- Position is saved after every page turn and when the app leaves the screen, so a crash loses at most one page.
- Time left is estimated from the reader's own recent pace, with a default until there is enough reading to measure. Pauses over two minutes are ignored. **(my call)**
- Look applies to every book unless "Only for this book" is on.
- Fonts included: Literata, Instrument Serif, Figtree and OpenDyslexic (an easier-to-read font for dyslexia, already in Readium). **(OpenDyslexic is my call)**
- Books cannot reach the internet or run their own scripts, for privacy and safety, as far as Readium lets us switch that off. The build confirms this. **(my call)**

### Carousel

- Built with Android's own drawing: each cover is bent across a mesh, taller toward the screen edges and slightly darker, as on the board. No React, no 3D library.
- Follows the finger, settles on the nearest book, and can be stopped mid-movement.
- Tapping the middle book opens it. Tapping a side book brings it to the middle.
- With "remove animations" on in Android, it changes book without gliding.
- Screen readers hear one item, "Moby-Dick, 31% read, 1 of 7", with next and previous actions.
- 1 or 2 books: no repeating copies; the row simply ends.
- Books without a cover get a generated one with title and author.
- **Built and measured first, as a trial.** Target: no visible stutter on a mid-range phone. If it misses, we simplify the bend, then fall back to flat covers.

### Look of the app

| Role | Value |
|---|---|
| App background, raised, control | `#101012`, `#1b1b1f`, `#2a2a30` |
| Text, quiet text, lines | `#f3ede4`, `#aca79f`, `#36363d` |
| Accent, text on accent | `#ff8a75`, `#240a05` |
| Page light / sepia / dark | `#fbfaf7` / `#ecdcc0` / `#141416` |
| Page text light / sepia / dark | `#1f1d1a` / `#3d2c17` / `#d9d4cb` |
| Titles, interface, book text | Instrument Serif, Figtree, Literata |

Touch targets are at least 48 dp. The interface respects Android's text size setting. All wording sits in the string file so translation stays possible; English only for now.

## How it is put together

One app module, Kotlin, Jetpack Compose. **(my call)**

| Part | Job |
|---|---|
| `library` | Carousel, grid, details, search |
| `importing` | Folder check, file copy, duplicates, covers |
| `reader` | EPUB through Readium's page view; our own PDF page view on Android's PDF code; controls and Look |
| `data` | Books, bookmarks, positions (Room database); settings (DataStore) |

- **Our own PDF view** rather than Readium's add-on, because stage 3 needs cropping and drawing on the page, and Readium's add-on relies on an older third-party viewer. **(my call)**
- EPUB uses Readium's established page view, not its newer Compose one, which is still marked alpha.
- **Works on Android 8 (API 26) and newer. (my call)**
- Readium 3.4.0 needs compile SDK 37.
- The app itself asks for no internet permission in stage 1.

### Data

- **book:** id, title, author, format, location, content fingerprint, size, cover, date added, last opened, position, percent, own look (if any), removed flag
- **bookmark:** id, book, position, label, date
- Database changes between versions always carry data over; never wiped.

## Checks

- Automatic tests: duplicate detection, folder re-check (new, missing, removed), position save and restore, time-left estimate, carousel settling and wrap-around with 0, 1, 2 and 7 books, database upgrades.
- On a real phone: carousel smoothness, a 500+ page PDF, an EPUB with footnotes and images, a right-to-left EPUB, largest system text size, TalkBack, turning the phone, closing the app mid-page.

## What this computer needs

Present: JDK 17, Android command-line tools and `adb` in `D:\dev`, 85 GB free on D.

Missing: Android platform 37 with matching build tools, and a newer Gradle than 8.11.1. There is no Android Studio or emulator, so testing uses a real phone over USB. C has only 5 GB free, so everything goes on D.

## Still open

- **App name.** "Book Reader" is the working title. The app's permanent ID must be fixed before anyone else installs it.
- **How it reaches people.** Play Store or direct download. From 2027 Android starts requiring verified developers more widely, including for direct downloads. Not needed for stage 1.

## Left to the builder

Library versions, file layout within the parts above, animation timings, exact error wording, and how the generated covers look.
