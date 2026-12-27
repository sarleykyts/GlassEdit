# GlassEdit — Offline Android + Desktop Image Editing Suite

Built strictly to the GlassEdit Build Plan for **Code On The Go (CoGo)** (`:app`) and **Compose for Desktop** (`:desktopApp`).

## Build Targets

### Android (CoGo Quick Build)
- Single Android module target: `:app` (with pure-Kotlin `:shared` models/use cases).
- `glassedit.includeDesktop=false` in `gradle.properties` keeps `:desktopApp` excluded during CoGo Quick Build.
- After building, inspect the merged `AndroidManifest.xml` to confirm `android.permission.INTERNET` is absent (`tools:node="remove"` is configured in `app/src/main/AndroidManifest.xml`).
- If `io.github.kyant0:backdrop:2.0.1` conflicts with CoGo's Compose BOM, change `kyantBackdrop = "1.0.6"` in `gradle/libs.versions.toml`.

### Desktop (PC Only — never inside CoGo)
Run from a PC with JDK 17+:
```bash
./gradlew -Pglassedit.includeDesktop=true :desktopApp:run
./gradlew -Pglassedit.includeDesktop=true :desktopApp:packageDistributionForCurrentOS
```
Outputs `.exe` / `.msi` (on Windows) with `-Xmx2g` JVM heap and `Semaphore(4)` concurrency.

## Red-Line Constraints Verified
1. Single Android Gradle module (`:app`); `:desktopApp` is completely isolated.
2. Zero `play-services-*` dependencies (`com.google.mlkit:text-recognition:16.0.1` & `segmentation-selfie:16.0.0-beta6`).
3. `android.permission.INTERNET` and `ACCESS_NETWORK_STATE` forcibly removed with `tools:node="remove"`.
4. Global `Semaphore(2)` wraps every Android `BitmapFactory.decode*` / `ImageDecoder.decode*` call.
5. Incremental zoom (`scale *= zoom`) used in `CollageCellCanvas.kt` and `GeometryMath.applyIncrementalZoom`.
6. Output encoding strips source EXIF by default and never writes GPS tags.
7. Unified output path: `Download/GlassEdit` (`MediaStore.Downloads` on Android, `~/Downloads/GlassEdit` on Desktop).
8. Glass blur reserved strictly for overlays (`GlassBar`, `GlassSheet`, `GlassDialog`, `GlassToast`), never inside `LazyVerticalGrid` items (`GlassCard`).
9. Three themes only (`AMOLED`, `Glacier`, `Vintage`), live-switched via `CompositionLocalProvider` with luminance-based adaptive ink.
10. `MainActivity.onCreate` runs zero synchronous I/O; Backdrop activation is delayed until after first frame layout.
