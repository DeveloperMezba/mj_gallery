# Android 10 (API 29) compatibility port

Target: Android 10 / API 29, including 32-bit ARM (armeabi-v7a).

## Baseline audit

- The app and all Android library/feature modules currently declare minSdk 30.
- The app manifest declares Android 11+ media permissions but does not yet provide a complete API 29 permission path.
- The MediaStore implementation relies on Android 11+ volume enumeration, generation tracking, trashed-item query flags/columns, and write-request consent APIs.
- Transfer and edit flows also assume API 30 MediaStore behavior.
- The project uses current AndroidX, Compose, Kotlin, AGP, and Media3 versions; each dependency's API 29 support must be verified before lowering minSdk.

## Port requirements

1. Add an API 29 storage/permission path without changing Android 11+ behavior.
2. Implement API-gated MediaStore querying and stable fallback change detection for API 29 (no generation columns).
3. Replace API 30 write/delete consent flows on API 29 with the appropriate recoverable-security/document-provider flow.
4. Define API 29 behavior for trash (Android 10 has no MediaStore trash API).
5. Verify every module and dependency supports API 29; retain armeabi-v7a.
6. Add API 29 build and instrumentation coverage for browse, view, edit, delete, and transfer.

## Safety

Do not treat a lowered minSdk as proof of Android 10 compatibility. Do not merge this port into main until API 29 build and device/emulator tests pass.
