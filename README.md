# Nine Tools

An offline Android toolbox for **images, video, music, APK and PDF** files.
No account, no ads, and no internet permission: everything runs on your device.

Built with Kotlin, Jetpack Compose (Material 3), Media3 and PdfBox-Android.
Persian (RTL, default) and English interface, light and dark themes.

## Features

| Section | Tools |
|---|---|
| **Images** | Format converter (JPG/PNG/WEBP), compressor, crop & resize (free, 1:1, 3:4, 4:3, 3:2, 16:9), dimensions with static preview, collage, filters & effects, text on image (with your own fonts), EXIF viewer/editor |
| **Video** | Converter, extract audio, trimmer with preview, metadata, merger |
| **Music** | Converter (including MP3), tag editor, album art, waveform trimmer with live playhead, remix & mixer, speed changer (0.2x to 10x) |
| **APK** | APKS/XAPK to APK, install APKS/XAPK, local static security scan, installed-app extractor |
| **PDF** | Editor (annotations, drawing, shapes, signature, watermark, page tools), PDF to Word (.docx), images to PDF, merge, split & extract, compress, lock/unlock, extract images, metadata |

Output files are saved in a `Nine Tools/` folder. A built-in viewer in the top bar lets you open and delete them.

## Install

Download the latest APK from the [Releases](../../releases) page and allow installation from unknown sources when asked.
Requires **Android 13 (API 33)** or newer.

## Build from source

Requirements: JDK 21, Android SDK 36, Gradle (wrapper included).

The debug build expects a `debug.keystore` in the project root (it is git-ignored):

```bash
keytool -genkeypair -keystore debug.keystore -storepass android \
  -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 \
  -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
./gradlew :app:assembleDebug
```

Run unit tests with `./gradlew :app:testDebugUnitTest`.

### Release signing and CI

GitHub Actions (`.github/workflows/android-build.yml`) runs the tests and builds the APK on every push.
Pushing a tag such as `v1.5.6` (it must match `versionName`) builds a **release-signed** APK and
publishes it as a GitHub Release, using `RELEASE_NOTES.md` as the description.

Release signing needs these repository secrets: `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`,
`RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`. Keep your keystore private and backed up:
updates can only be installed over an existing install if they are signed with the same key.

## Project layout

- `:app` - application shell, navigation, top bar, folder viewer
- `:core:common`, `:core:ui`, `:core:storage`, `:core:media`, `:core:database` - shared models, theme and components, storage, media engines, history database
- `:feature:images`, `:feature:videos`, `:feature:music`, `:feature:apk`, `:feature:pdf`, `:feature:about` - the tool sections

## License

Released under the [MIT License](LICENSE). Third-party components and fonts are listed in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

---

## به فارسی

**نواین تولز** یک جعبه‌ابزار آفلاین اندروید برای کار با عکس، ویدئو، موسیقی، APK و PDF است.
بدون حساب کاربری، بدون تبلیغات و بدون مجوز اینترنت؛ همه‌چیز روی خود دستگاه انجام می‌شود.

- نیازمند اندروید ۱۳ یا بالاتر
- فایل APK را از بخش [Releases](../../releases) دانلود کنید
- رابط فارسی و انگلیسی، حالت روشن و تاریک
- منتشر شده با لایسنس MIT؛ استفاده، تغییر و بازنشر آزاد است به شرط حفظ نام و کپی‌رایت نویسنده
