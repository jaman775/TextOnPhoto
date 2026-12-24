# Pixel Studio BD V3 — Android Studio project

## Added in V3
- Import custom `.ttf` and `.otf` fonts using Android's document picker.
- Imported fonts are copied into the app's private `files/fonts` folder.
- Select imported fonts from Text > Font Manager.
- Export and import `.plp` project archives containing text layers, basic text styling,
  shapes, canvas dimensions/background color, optional background image, and imported font files.
- Project archive format is a Pixel Studio BD format (`PIXELSTUDIO_BD_PLP`, version 1).

## Important compatibility note
The `.plp` extension is used by other apps too. This implementation is a ZIP-based
Pixel Studio BD project format and is **not claimed to be compatible with PixelLab's
proprietary `.plp` files**. PixelLab compatibility requires a documented format/specification
or sample files that can legally be reverse-engineered and tested.

## Build
Open this folder in Android Studio, sync Gradle, connect an Android device/emulator,
then Run. Build an APK with Build > Build Bundle(s) / APK(s) > Build APK(s).

## Font notes
Android TTF/OTF fonts are imported. Bengali glyph support depends on the font file
containing the required Bengali Unicode glyphs. Some variable or color fonts may not
render identically across Android versions.


## Git & GitHub workflow

This project includes a GitHub Actions workflow at
`.github/workflows/android-ci.yml`. It builds a debug APK on pushes and pull
requests to `main`, `master`, or `develop`, and also supports manual runs.

### Start Git locally

```bash
git init
git add .
git commit -m "Initial Pixel Studio BD project"
git branch -M main
git remote add origin https://github.com/YOUR-USERNAME/PixelStudioBD.git
git push -u origin main
```

Replace the remote URL with your own GitHub repository URL.

### Download the APK from GitHub Actions

1. Push the project to GitHub.
2. Open the repository's **Actions** tab.
3. Select the **Android CI** run.
4. When the run succeeds, download **PixelStudioBD-debug-apk** under Artifacts.

The workflow creates a debug APK for testing. A signed release APK/AAB needs a
private signing key and GitHub Secrets; never commit signing keys or passwords.

### Notes

- GitHub Actions uses JDK 17 and the installed Gradle command.
- This project currently has no Gradle Wrapper checked in. The workflow uses
  the Gradle installation on the runner. Adding a Gradle Wrapper is recommended
  for reproducible builds.
