# Third-party notices

Relay's original source code is licensed under the PolyForm Noncommercial
License 1.0.0 (`LICENSE`). Relay depends on the third-party works listed
below, which remain under their own licenses. Nothing in Relay's license
relicenses these dependencies.

## Runtime dependencies

| Dependency | Version | License |
| --- | --- | --- |
| androidx.activity:activity-compose | 1.13.0 | Apache-2.0 |
| androidx.documentfile:documentfile | 1.1.0 | Apache-2.0 |
| androidx.glance:glance-appwidget | 1.1.1 | Apache-2.0 |
| androidx.media3:media3-exoplayer / media3-session / media3-extractor | 1.10.1 | Apache-2.0 |
| androidx.room3:room3-runtime / room3-compiler | 3.0.0 | Apache-2.0 |
| androidx.work:work-runtime-ktx | 2.11.2 | Apache-2.0 |
| androidx.compose.ui:ui-tooling / ui-tooling-preview | 1.11.4 | Apache-2.0 |
| io.coil-kt.coil3:coil-compose / coil-network-ktor3 | 3.5.0 | Apache-2.0 |
| io.ktor:ktor-client-* / ktor-serialization-kotlinx-json | 3.5.1 | Apache-2.0 |
| org.jetbrains.compose.* (Compose Multiplatform) | 1.11.1 | Apache-2.0 |
| org.jetbrains.kotlinx:kotlinx-coroutines-core / -android | 1.11.0 | Apache-2.0 |
| org.jetbrains.kotlinx:kotlinx-serialization-json | 1.11.0 | Apache-2.0 |
| com.squareup.okio:okio | 3.16.20 | Apache-2.0 |
| net.jthink:jaudiotagger (Mac app only) | 3.0.1 | LGPL-2.1-or-later |
| com.google.zxing:core | 3.5.3 | Apache-2.0 |
| com.journeyapps:zxing-android-embedded | 4.3.0 | Apache-2.0 |

Apache License 2.0 text: <https://www.apache.org/licenses/LICENSE-2.0.txt>

## Test-only dependencies

| Dependency | Version | License |
| --- | --- | --- |
| org.json:json | 20240303 | JSON License (MIT-style, with the "shall be used for Good, not Evil" clause). Used in unit tests only; not shipped in release artifacts. |

## Icons

Material Icons by Google LLC, licensed under Apache-2.0. Relay vendors a small,
bounded subset of path data in `composeApp/src/commonMain/kotlin/dev/relay/music/ui/RelayIcons.kt`
for transport, navigation and section actions. Theme packs cannot supply icons.

## Vendored code

| Work | Location | License |
| --- | --- | --- |
| miniaudio (single-file C audio library) | `audio/miniaudio.h` | Public domain or MIT-0, at the recipient's choice (dual statement embedded in the file header and at the end of the file). |

## Depth add-on only

These are in the optional depth add-on (`depth-add-on`), not in Relay itself.

| Component | Version | License |
| --- | --- | --- |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) for Android | 1.32.0 | MIT |
| [Depth Anything V2 Small](https://github.com/DepthAnything/Depth-Anything-V2), as the 8-bit ONNX file from [onnx-community](https://huggingface.co/onnx-community/depth-anything-v2-small) | revision `4472b73` | Apache-2.0 |

Only the Small model is under Apache-2.0. The larger ones may not be used commercially.

## Build-time tooling

Kotlin 2.4.10, Kotlin Multiplatform, Compose compiler plugin, Android Gradle
Plugin 9.1.1, KSP, Gradle 9.3.1 and the foojay toolchains resolver plugin are
build-time tooling distributed under Apache-2.0 terms. They are not part of
the application's distributed code.

## Rose ornament (1905)

- Source: Wikimedia Commons, [File:Rose ornament, 1905.svg](https://commons.wikimedia.org/wiki/File:Rose_ornament,_1905.svg)
- Artist: anonymous, published in *Le prix courant*, 1905
- License: public domain (published before 1931, anonymous)
- Use: cropped and recolored as the translucent rose tattoo in the sections menu, and in the sections-menu mockup.

## Hilma af Klint, *The Swan* (1915)

- Source: Wikimedia Commons, [File:Hilma af Klint Svanen.jpg](https://commons.wikimedia.org/wiki/File:Hilma_af_Klint_Svanen.jpg)
- License: public domain
- Use: documentation mockup only (`docs/mockups/sections-menu-2.*`), not bundled in the app.

## Inter

- Source: [The Inter Project Authors / Google Fonts](https://github.com/google/fonts/tree/main/ofl/inter)
- License: SIL Open Font License 1.1
- Use: bundled variable UI font (`composeResources/font/inter_variable.ttf`), weights 100–900.

## Space Grotesk

- Source: [The Space Grotesk Project Authors / Google Fonts](https://github.com/google/fonts/tree/main/ofl/spacegrotesk)
- License: SIL Open Font License 1.1
- Use: bundled variable font (`composeResources/font/space_grotesk_variable.ttf`), a choice in appearance.

## Atkinson Hyperlegible Next

- Source: [The Atkinson Hyperlegible Next Project Authors / Google Fonts](https://github.com/google/fonts/tree/main/ofl/atkinsonhyperlegiblenext)
- License: SIL Open Font License 1.1
- Use: bundled variable font (`composeResources/font/atkinson_hyperlegible_next_variable.ttf`), a choice in appearance.
