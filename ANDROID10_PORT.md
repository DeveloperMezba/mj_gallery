# Android 10 (API 29) compatibility port

Target: Android 10 / API 29. Keep 32-bit ARM (`armeabi-v7a`) in the APK.

## Implemented on the `android10` branch

- Lowered `minSdk` to 29 in the app and all Android library/feature modules.
- Set the branch app's `targetSdk` to 29 and enabled `requestLegacyExternalStorage` for Android 10.
- Added the Android 10 `READ_EXTERNAL_STORAGE` + `WRITE_EXTERNAL_STORAGE` permission request path.
- Added API-gated MediaStore behavior: Android 10 uses the primary external volume, date-modified fallback identity, and Q-compatible query columns.
- Favorites use the app's local database on Android 10 instead of Android 11's MediaStore favorite flag.
- Edit replace, move, and permanent delete use the legacy storage permission path on Android 10.
- Android 10 does not expose the MediaStore trash/restore API. The gallery's active-selection Trash action becomes a clearly confirmed permanent delete on API 29; Restore/Trash-bin behavior is unavailable.
- Removed the unguarded Android 11 storage-volume callback and guarded newer storage-volume APIs.

## Single-APK workflow

`.github/workflows/android10-apk.yml` builds one installable universal **debug** APK for the `android10` branch, with the configured ABI set including `armeabi-v7a`. It uploads only:

`MJ-Gallery-Android10-debug.apk`

The APK is a debug-signed test build and uses the debug application ID suffix. It is not a production-signed release.

## Verification still required

A compatible `minSdk` declaration and API guards do not prove runtime compatibility. The workflow runs the repository's debug checks and assembles the APK. A successful CI run and Android 10 device/emulator tests are still required before calling this port complete.

Android 10 limitations currently documented: MediaStore trash/restore is unavailable; removable-volume browsing is not included in the API 29 volume fallback (primary external storage is used).