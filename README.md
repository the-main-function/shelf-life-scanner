# Shelf Life Scanner (Android)

A minimal native Android app that scans QR codes and calculates the percentage of shelf life remaining entirely on-device.

## QR payload format

Use this plain-text format in the QR code:

```text
BatchNo=BATCH001
MfgDate=01-01-2026
ExpiryDate=31-12-2026
```

Supported date formats: `DD-MM-YYYY`, `DD/MM/YYYY`, and `YYYY-MM-DD`.

The parser accepts newline, semicolon, comma, or pipe separators between key/value fields. Keys are case-insensitive. Supported key aliases include `Batch`, `BatchNumber`, `ManufacturingDate`, `ManufactureDate`, `ExpDate`, and `ExpirationDate`.

## Calculation

`remaining percentage = (days from today to expiry / total days from manufacturing to expiry) × 100`

The result is rounded to the nearest whole percent and clamped to 0–100. It shows 0% on or after the expiry date, and 100% before the manufacturing date. The app also shows days remaining (never negative).

## Build

1. Install Android Studio (with Android SDK 35 and JDK 17).
2. Open this project folder in Android Studio.
3. Allow Gradle sync to finish.
4. Connect an Android phone with USB debugging enabled, or create an emulator with a camera.
5. Press **Run**.

The first Gradle sync requires internet to download build dependencies. The installed application itself does not need internet.

## Privacy and permissions

- The only declared Android permission is `CAMERA`.
- No `INTERNET` permission.
- No database, file storage, analytics, login, or backend.
- QR contents are processed in memory and are not saved.

## Performance notes

- ML Kit's bundled barcode model is used, avoiding a model download on first scan.
- Detection is restricted to QR codes.
- CameraX uses `STRATEGY_KEEP_ONLY_LATEST` to avoid queuing stale camera frames.


## Build an APK without Android Studio (GitHub Actions)

1. Create a GitHub account if you do not already have one.
2. Create a new repository on GitHub (a private repository is fine).
3. Extract this ZIP on your computer or phone. Upload the **contents** of the `ShelfLifeScanner` folder to the repository's `main` branch. Make sure `.github/workflows/build-apk.yml` is included; some file pickers hide folders beginning with a dot.
4. Open the repository's **Actions** tab. Select **Build Android APK** and tap **Run workflow**. (A push to `main` also starts a build automatically.)
5. Wait for the workflow to finish successfully. Open that run and find **Artifacts** at the bottom.
6. Download `ShelfLifeScanner-debug-apk`, extract the downloaded artifact ZIP, and install `app-debug.apk` on your Android phone. Approve Android's install-unknown-apps prompt for the browser/file manager if asked.

This produces a debug APK for testing, not a Play Store release. The APK is unsigned for Play Store distribution but is installable directly on an Android device. Keep the repository private if the QR format or source code is company-confidential, and obtain company approval before uploading company-owned code to GitHub.
