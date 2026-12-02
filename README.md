# uTube

Private research prototype: two Android apps (**uTube** for video, **uTube Music**) built from one shared core.
See `docs/` for [features](docs/FEATURES.md), [architecture](docs/ARCHITECTURE.md),
[phases](docs/PHASES.md) and [research notes](docs/RESEARCH_NOTES.md).

## Status

Phase 0 (setup) is done: module skeleton, Hilt, Compose theme (Material You, dark/AMOLED), type-safe
navigation, persisted settings, and CI. Feature screens are placeholders that say which phase fills them in.

## Requirements

- JDK 17
- Android SDK with platform 35 (set `sdk.dir` in `local.properties` or `ANDROID_HOME`)

## Build

```sh
./gradlew :app-video:assembleDebug :app-music:assembleDebug   # debug APKs
./gradlew testDebugUnitTest                                   # unit tests
./gradlew lintDebug                                           # lint
./gradlew :app-video:installDebug                             # install on a connected device
```

## Layout

```
app-video/  app-music/          app shells: Application, MainActivity, nav host, bottom bar
core/ui                          theme + shared Compose components
core/data                        repositories, DataStore (Room arrives in Phase 4)
core/{extractor,network,player,download,integrations}   stubs, filled in from Phase 1
feature/*                        one module per screen; depends on core/* only (enforced by the build)
build-logic/                     Gradle convention plugins (utube.android.*, utube.hilt)
```

Adding a feature module: create `feature/<name>/build.gradle.kts` with
`alias(libs.plugins.utube.android.feature)` and a namespace, `include` it in `settings.gradle.kts`,
then expose a `@Serializable` route plus a `NavGraphBuilder.<name>Screen()` extension.
