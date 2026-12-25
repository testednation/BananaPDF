<p align="left"><img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="BananaPDF icon"></p>

# Banana PDF

A fast Android PDF viewer and editor (Kotlin, Jetpack Compose): XFA form inspector, font & resource extractor, k2pdfopt-style reflow engine, and on-device ML Kit OCR studio.

## Features

- PDF viewing (PdfBox-based viewer) with thumbnails, page grid, bookmarks, search, and annotation canvas/toolbar.
- Editor tools: page organizer, extract pages, N-up composer, compression, security (password/permissions), digital signatures, print helper, and metadata editing.
- XFA inspector with interactive form view; resource/font extraction tab.
- OCR: single-page, region, and batch OCR screens; reflow reader with book export.
- Document studio and library screens; startup preferences.

## Build

Android app (minSdk 24, targetSdk 36) built with Gradle (Kotlin DSL, version catalog in `gradle/libs.versions.toml`). Open the project in Android Studio and build/run the `app` module; unit tests for the engines (XFA, OCR, signatures, security, compression, reflow, etc.) are under `app/src/test/`. Note: no `gradlew` wrapper script is committed, so use Android Studio's Gradle or a local Gradle install.

**Mirrors:** [GitHub](https://github.com/testednation/BananaPDF) · [GitLab](https://gitlab.com/ibay770/bananapdf) · [GitFlic](https://gitflic.ru/project/ibay770/bananapdf)
