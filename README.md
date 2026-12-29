# Alya Beat (AKARI)

A sound-first Android & Windows desktop music player (`com.rahul.auris`, Android **v4.2.9** / Desktop **v1.1.0**) built by **Rahul Debnath • @eclipse-lab-dev** with Kotlin, Jetpack Compose, Media3, Room, and Electron.

## Build APK with GitHub Actions

This repository is pre-configured with `.github/workflows/build-apk.yml` to run unit tests and build signed R8 **Release** APKs (`AKARI-v<version>.apk` and `AKARI-latest.apk`) automatically on GitHub Releases.

### Quick Start
1. Push changes to `main` (or trigger **Actions → Build AKARI APK → Run workflow**).
2. Download the signed release APKs from **Releases** (`AKARI-v4.2.9.apk` and `AKARI-latest.apk`).

### Permanent Release Signing Key (Recommended)
To guarantee seamless in-place updates even if GitHub Actions cache expires, configure these secrets under **Settings → Secrets and variables → Actions**:
- `KEYSTORE_BASE64` (`base64 -w 0 my-upload-key.jks`)
- `STORE_PASSWORD`
- `KEY_PASSWORD`

The workflow refuses to silently generate a replacement keystore once GitHub Releases already exist.

## Windows Desktop Client (`desktop/`)

- Run `npm --prefix desktop run check` for syntax validation.
- GitHub Actions workflow `.github/workflows/build-windows-exe.yml` builds NSIS Setup & Portable EXEs on `windows-latest`.
- Includes dual-deck crossfade, 500 MB LRU disk cache, virtualized track list, pitch-locked playback speed (`0.5×–2.0×`), sleep timer, and global OS media keys.
