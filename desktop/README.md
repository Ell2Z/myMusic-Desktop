# myMusic Desktop

Windows desktop client bootstrap for the Android project [myMusic](https://github.com/mytv-android/myMusic).

The Android application remains unchanged in the repository root. The desktop client is an independent Kotlin/JVM + Compose Multiplatform Desktop application under this directory.

## Build locally

Requirements:
- JDK 21
- Gradle 9.2.1

From this directory:

```powershell
gradle run
gradle packageMsi packageExe
```

The native packages are generated under:

- `build/compose/binaries/main/msi/`
- `build/compose/binaries/main/exe/`

## CI

The workflow `.github/workflows/windows-desktop.yml` builds on Windows x64 when:
- code under `desktop/` changes on `desktop-bootstrap`, or
- the workflow is started manually from the GitHub Actions page.

The MSI and EXE installers are uploaded as the `myMusic-Windows-x64` artifact.

## Current scope

This is the first runnable desktop shell, not yet a feature-complete port. The current UI is a scaffold and its search box does not call a music service.

Planned migration stages:
1. Inspect and isolate reusable music-source APIs, data models, search, and lyric parsing from the Android project.
2. Replace Android-only dependencies with JVM-compatible implementations.
3. Select and integrate a Windows-capable playback engine.
4. Migrate playlists, favorites, source switching, and settings.
5. Add automated tests and release packaging.

Android-specific components such as Media3 Android playback, Room, DataStore, WorkManager, Android QuickJS wrappers, widgets, and platform login flows cannot simply be reused in a plain JVM desktop app; each needs a desktop implementation or an explicit exclusion.

## License

The upstream project is licensed under AGPL-3.0. This derivative must preserve the applicable license notices and comply with AGPL-3.0, including source-availability obligations when distributing modified versions.
