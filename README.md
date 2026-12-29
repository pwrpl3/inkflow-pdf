# InkFlow PDF

A local-first Android handwriting, drawing, and PDF annotation app built with **Kotlin**, **Jetpack Compose**, and native Android `PdfRenderer` / `PdfDocument`.

## Features
- **Continuous Multi-Page PDF Annotation**: Smooth vertical, horizontal, and 2-page spread layouts with dynamic zoom-aware high-DPI re-rendering (up to 500%) and remembered last reading position.
- **Crisp Vector Stylus Engine**: Ballpoint, Fountain Pen (pressure & velocity), Textured Pencil (tilt), Highlighter (underlay pass), Stroke/Area Eraser, Handwriting Stabilization, Auto Palm Rejection, and hover preview ring.
- **Power Tools**: Lasso selection (move, resize, recolor, duplicate, delete), Hold-to-Snap Smart Shapes (lines, arrows, circles, triangles, rectangles), Ruler & Protractor with magnetic snapping, and rotatable/resizable Photos, Text Boxes & Sticky Notes.
- **Per-Page Extra Notes**: Dedicated multi-page scratchpad attached to any PDF page, auto-saved locally and exportable as a printable PDF.
- **PDF Page Manager & Bookmarks**: Insert blank pages matching PDF dimensions, rotate 90°, reorder, delete, and star/bookmark study pages.
- **Local-First Library**: Live preview thumbnails, folders, pinning, search, one-tap Android Share Sheet, and full-library `.zip` backup/restore.

## Build
```bash
# Requires Android SDK 35 & JDK 17+
./gradlew assembleDebug
# or with system Gradle 8.8+:
gradle assembleDebug
```
The output APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.
