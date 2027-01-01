# PustakReader (Android)

A native **Kotlin + Jetpack Compose** ebook reader for Android supporting **EPUB** and **PDF** books, local storage with Room, custom reading themes, font sizing, bookmarks, highlights & notes, Table of Contents, offline & online dictionary lookup, external dictionary app intents, and translation.

## Features

- **Formats**: EPUB (`.epub`) and PDF (`.pdf`) via Android Storage Access Framework (SAF) or direct `ACTION_VIEW` from file managers.
- **Sample Book**: First launch automatically seeds *Lanterns of Curiosity* (a valid 3-chapter EPUB) so every feature can be tested immediately.
- **Library / Bookshelf**:
  - Continue Reading hero card with progress bar
  - Grid / List view toggle
  - Search by title or author & filter chips (`All`, `EPUB`, `PDF`, `In Progress`)
  - Local-only persistence via Room (`books`, `bookmarks`, `highlights`, `vocabulary`)
- **EPUB Reader**:
  - Native Kotlin ZIP/XML/HTML parser (`EpubParser`) supporting OPF metadata, cover images, NCX/Nav TOC, headings, paragraphs, quotes, and lists
  - Themes: **Light**, **Sepia**, **Dark**, **Night (AMOLED)**
  - Font controls: **A− / Slider / A+ (12–34 sp)**, Serif / Sans / Mono, line spacing, and horizontal margins
  - Table of Contents (TOC) modal sheet & chapter navigation slider
  - Tap any paragraph for **Dictionary**, **External Dictionary**, **Translate**, **Highlight + Note**, or **Copy**
- **PDF Reader**:
  - Native Android `PdfRenderer` with pinch-to-zoom & pan
  - Color filter themes (Light, Sepia warm tint, Dark/Night invert)
  - Page slider, bookmarks, and quick Dictionary / Translate lookup
- **Dictionary, External Dictionary & Translation**:
  - Bundled offline JSON dictionary (`app/src/main/assets/dictionary.json`) with phonetic, part of speech, definition, example, Hindi meaning, and simple word stemming
  - One-tap **Online Lookup** (`api.dictionaryapi.dev`)
  - **External Dictionary Intents**: `colordict.intent.action.SEARCH` (GoldenDict, ColorDict, Dictan), `ACTION_PROCESS_TEXT` (QuickDic, WordWeb, etc.), and Wiktionary web fallback
  - **Translation**: Inline translation (offline Hindi + MyMemory API) supporting 11 languages plus direct **Google Translate** intent (`com.google.android.apps.translate`) / `ACTION_TRANSLATE`
  - **Saved Vocabulary** screen accessible from the Library top bar

## Build

```bash
gradle assembleDebug --no-daemon
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`
