# Nine Tools (v1.0)

Native Android all-in-one media, APK, PDF, and Gemini AI studio built with Kotlin, Jetpack Compose, Material 3, Media3, and PDFBox Android.

## Architecture

- `:app`: Application entry point, DI container, edge-to-edge UI shell, fixed top bar, Telegram-style bottom navigation bar, horizontal category swipe (`HorizontalPager`), and first-launch Permissions walkthrough.
- `:core:common`, `:core:ui`, `:core:storage`, `:core:media`, `:core:database`, `:core:ai`: Bilingual localization (`FA` RTL default / `EN` LTR), glassmorphic Material 3 theme with bundled `Vazirmatn`, `Plus Jakarta Sans`, and `JetBrains Mono` fonts, structured `Nine Tools/` MediaStore & SAF output manager, Media3 Transformer + PCM/ID3 engines, Room processing history, and Android Keystore AES/GCM encrypted Gemini API manager.
- `:feature:home`, `:feature:images`, `:feature:videos`, `:feature:music`, `:feature:apk`, `:feature:pdf`, `:feature:ai`, `:feature:history`, `:feature:settings`, `:feature:about`:
  - **Images**: Format converter (JPG/PNG/WEBP), single & batch compressor, crop/rotate, numeric resize/stretch, multi-photo collage studio, 10 filter presets + 12 manual adjustments, multi-layer bilingual text overlay, EXIF viewer/editor/privacy strip, plus AI Expand, AI Enhance, AI Object Remover, Image-to-Prompt, and OCR.
  - **Videos**: H.264/HEVC/WebM transcoding, audio extraction, millisecond trimmer with ExoPlayer preview, metadata inspector/remux, sequential clip merger, and AI Video Subtitle generator (≤60s limit) with SRT/VTT export and Media3 burn-in.
  - **Music**: WAV/M4A/AAC/OGG/FLAC converter, ID3v2 tag editor, album art changer/cropper, waveform trimmer, multi-track remix/merger studio, 0.5x–20x Sonic speed changer, and AI Audio-to-Text with copyright-safe summary mode.
  - **APK**: APKS & XAPK extractors (preserving multi-split/OBB layout), local static APK security inspector, and installed app APK extractor via scoped `<queries>`.
  - **PDF**: Interactive PDF Editor (annotations, highlight, freehand ink, shapes, sticky notes, image/signature pad overlays, watermark, page numbers, rotate/delete/reorder/extract), PDF to Word (`.docx`) + optional AI OCR, Images to PDF, PDF to TXT, Merge, Split, Compress, Lock/Unlock with password, image/page extraction, and metadata editor.

## AI Configuration

AI features use the user's personal Google Gemini API key entered in-app under **AI Service Manager** (`https://aistudio.google.com/app/apikey`), encrypted locally with Android Keystore (`AES/GCM`) and sent exclusively via HTTPS `x-goog-api-key` headers.

## Build & CI

- Requirements: JDK 21, Android SDK 36 (`minSdk = 33`, `targetSdk = 36`), Gradle 9.3.1.
- GitHub Actions (`.github/workflows/android-build.yml`) runs `:app:testDebugUnitTest` and builds `Nine-Tools-v1.0-universal.apk` (release-signed when `RELEASE_KEYSTORE_BASE64` + credentials are configured in repository Secrets, or debug fallback otherwise).
