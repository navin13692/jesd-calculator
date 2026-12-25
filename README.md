# JESD Calculator

An offline Android calculator for JESD204B and JESD204C link planning. Enter the LMFSN parameters and the sampling rate to get the lane rate, payload rate and aggregate link rate, plus a visual **L × F** frame mapping of how converter samples are packed onto each lane.

**Privacy Policy:** <https://navin13692.github.io/jesd-calculator/privacy-policy.html>

## Features

- **Three modes:** JESD204C 64b/66b, JESD204C 8b/10b and JESD204B 8b/10b.
- **Calculator:** inputs L (lanes), M (converters), F (octets per frame), S (samples per frame), N (converter resolution), N' (bits per sample) and Fs (MSPS / GSPS). Results are the lane rate (line rate), payload (data) rate and aggregate rate across all lanes, with input validation and a formulas card for the selected mode.
- **L × F frame mapping:** a table with L lane rows and F octet columns. Each cell shows the converter (M) and sample (S) indices and the bit slices it carries. Octets shared by several samples are drawn side by side, MSB on the left, with widths proportional to the bit count. Tail bits (T = N' − N) and high-density (HD) mode are indicated, and tapping a cell shows a bit-by-bit view (Bit 7 down to Bit 0).
- **Save / load / export / import:** save named configurations together with their results, load or delete them later, and export or import saved configurations as JSON. `.json` files can be opened directly with JESD Calculator.
- **Share:** share a calculation as a JPEG image or as an importable JSON file, and share the full mapping table as a JPEG image.
- **100% offline:** no internet permission, no ads, no analytics, no tracking. Saved configurations stay in the app's private storage on the device.

## Requirements

- JDK 17
- Android SDK with compile SDK 36 (set `sdk.dir` in a local `local.properties`, which is not committed)
- minSdk 24, targetSdk 36

## Build

```bash
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`.

### Release builds

Release signing reads `keystore/keystore.properties` (keys: `storeFile`, `storePassword`, `keyAlias`, `keyPassword`). That folder and all keystore files are git-ignored and are **not** part of this repository. Without them, the release build is produced unsigned:

```bash
./gradlew bundleRelease
```

## Project layout

| Path | Contents |
| --- | --- |
| `app/src/main/java/com/navin/jesdcalculator/` | Kotlin / Jetpack Compose source |
| `app/src/test/` | Unit tests |
| `docs/` | Privacy policy served by GitHub Pages |
| `play-store/` | Store listing text, icon, feature graphic and screenshots |
| `icon-src/` | Icon source artwork and generator script |

## License

No license has been specified yet. All rights reserved by the author unless a license is added.
