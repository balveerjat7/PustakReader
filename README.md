# PustakReader (Android)

A native **Kotlin + Jetpack Compose** ebook reader for Android designed for **EPUB & PDF reading** and **English learning (especially for Hindi speakers)** — with local Room storage, themes, highlights & notes, pronunciation/TTS, vocabulary flashcards/quiz, and optional online lookup/translation.

## Download

Download the latest signed **Release APK** from [GitHub Releases](https://github.com/balveerjat7/PustakReader/releases).

## Features

### Reading
- **EPUB Reader (Dual Mode)**:
  - **Rich HTML WebView Renderer (default)**: CSS/tables/images, footnote popups, pinch-to-zoom image viewer, internal link jump-back chip, custom `.ttf`/`.otf` fonts, Bionic Reading, inline Hindi hints (capped at 3/paragraph), tap-to-reveal blurred hints, paragraph-by-paragraph Hindi translation, saved-word underline, and exact-phrase multi-highlights.
  - **Classic Native Renderer**: Fast Compose reader with press-and-hold drag-to-select, Bionic Reading, inline Hindi hints, paragraph Hindi, saved-word underline, and multi-highlight phrase spans.
  - **Security hardening**: HTML sanitization, external network blocking (`403`) inside WebView, gesture-gated external links, and bounded ZIP entry reads.
- **PDF Reader (Dual Mode)**:
  - **Original Page View**: Crisp `1600px` `PdfRenderer` pages with 3-page LRU cache + next-page pre-render, double-tap zoom, clamped pan, edge tap zones, Sepia/Dark invert filters, PdfBox word bounding boxes, drag-to-select, and persistent box highlights.
  - **Text Reflow Mode**: 1-tap `PDF` ↔ `Text` toggle reconstructing clean paragraphs (with de-hyphenation) supporting Bionic Reading, saved-word underline, and font/spacing/margin controls.
- **Comfort & Navigation**: Light / Sepia / Dark / Night (AMOLED) themes, Reading Ruler, left-edge brightness swipe, volume-key page turning, TOC, bookmarks, annotations, reading stats/streaks/goals.

### Library & Import
- SAF single/bulk import & recursive folder scan with SHA-256 duplicate detection and missing-file relinking (preserves progress, bookmarks, and highlights).
- Continue Reading hero card, Grid/List toggle, title/author search, format/progress filters, and book difficulty badges.
- Built-in **Project Gutenberg** classics browser (HTTPS-enforced with size caps and ZIP verification).

### English Learning & Vocabulary
- **Word Lookup Sheet**: Bundled offline dictionary (182 starter entries), optional online dictionary (`api.dictionaryapi.dev`), Wikipedia (EN/HI), custom external dictionary app intents (OALD, GoldenDict, ColorDict, QuickDic, custom URL), and **normal + slow (`0.6×`) TTS pronunciation**.
- **Read Aloud & Shadowing Mode**: Sentence-by-sentence Android TTS with speed control and speaking pauses.
- **Sentence-Context Translation**: Optional Google Translate neural MT (no API key) with SHA-256 persistent context cache (`{meaning, fullSentence}`, 800-entry LRU).
- **Vocabulary Screen**: Saved words with context sentences, user sentences, CSV export, **due-first SRS Flashcards** (`HARD`/`GOOD`/`EASY`), and **MCQ Quiz**.
- **Chapter/Page Prep & Recap**: Pre-read Key Words sheet and heuristic Snapshot Recap & Mini Check.

## Offline vs Online Behavior
- **100% Offline**: Reading EPUB/PDF, PDF Text Reflow, bookmarks/highlights, reading stats, TTS/Read Aloud, Bionic Reading, starter offline dictionary (182 words), saved vocabulary, flashcards, MCQ quiz.
- **Online (optional / user-initiated)**: Online dictionary lookup, sentence-context translation on word lookup, inline/paragraph Hindi hints (only when toggled ON), Pre-Read online keywords (only when sheet opened), Wikipedia, and Project Gutenberg downloads.

## Build & CI
- **CI** (`.github/workflows/ci.yml`): Runs on pushes/PRs to `main` (`contents: read`) — executes `testDebugUnitTest`, `assembleDebug`, and unsigned `assembleRelease` (R8 check).
- **Release** (`.github/workflows/release.yml`): Runs only on explicit `v*` tags (`contents: write`) with mandatory signing secrets, monotonic semver `versionCode` (`MAJOR*10000 + MINOR*100 + PATCH`), and publishes both signed APK and R8 `mapping-*.txt`.

Local build (requires JDK 17, Android SDK 35, and Gradle 8.8):
```bash
gradle testDebugUnitTest assembleDebug --no-daemon
```
