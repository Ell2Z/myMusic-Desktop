# myMusic Desktop

This directory contains the Windows desktop application bootstrap for myMusic.

The Android application remains in the repository root. The desktop client is developed as an independent Kotlin/JVM project under `desktop/`.

## Build

Use JDK 21 and run the Gradle build from this directory. The initial GitHub Actions workflow will package Windows x64 installers.

## Status

Bootstrap stage: build scaffolding first, then migrate reusable music-source, search, lyrics, and playlist functionality from the Android project.
