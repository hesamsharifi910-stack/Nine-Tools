# Nine Tools (v1.0)

Native Android all-in-one media, APK, PDF, and Gemini AI studio built with Kotlin, Jetpack Compose, Material 3, Media3, and PDFBox Android.

## Architecture

- `:app`: Application entry point, DI container, integrated home tiles, edge-to-edge UI shell, fixed top bar, Telegram-style bottom navigation bar, horizontal category swipe (`HorizontalPager`), history/settings/about routes, and first-launch Permissions & Privacy walkthrough.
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

- Requirements: JDK 21, Android SDK 37 (`compileSdk = 37`, `minSdk = 33`, `targetSdk = 36`), Gradle Wrapper 9.3.1, Kotlin 2.4.21, KSP 2.3.14. The app compiles against API 37 for Android 17 compatibility; targetSdk remains 36 until API 37 runtime behavior is device-tested.
- Run locally with `./gradlew :app:testDebugUnitTest :app:assembleDebug` (the Gradle wrapper is executable on Linux/macOS).
- GitHub Actions (`.github/workflows/android-build.yml`) runs unit tests and builds an APK artifact. Without signing Secrets it builds a debug APK; with all four release Secrets it builds a privately signed release APK.
- Required GitHub Secrets for release signing: `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD`. Never commit the keystore or passwords.
- The current `applicationId` is `com.aistudio.ninetools.v9t2k`. Keep it unchanged after distributing an installable build, otherwise Android will treat a later build as a different app instead of an update.


## Important release-signing note

The repository intentionally does not contain a release keystore. To update an already-installed Release APK, configure the exact same original keystore and credentials in the four GitHub Actions Secrets above. A newly generated key cannot sign an in-place update for an app signed with a different key. The current application ID is preserved as `com.aistudio.ninetools.v9t2k`; do not change it after distributing the app.

The APK security scan is heuristic rather than a full antivirus engine. PDF-to-DOCX is a text-oriented conversion and does not guarantee exact reconstruction of complex page layouts. The current Android MediaCodec-based audio export does not encode MP3; supported formats depend on the device and are shown in the converter.
