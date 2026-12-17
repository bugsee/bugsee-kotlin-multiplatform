# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Kotlin Multiplatform (KMP) wrapper library around native Bugsee crash reporting SDKs for Android and iOS. Provides a unified Kotlin API via expect/actual pattern. Includes a Compose Multiplatform sample app.

## Modules

- **library/** — Core KMP library (`com.bugsee.kmp`). Targets: `android` (the Android-KMP library plugin `com.android.kotlin.multiplatform.library`), `iosArm64`, `iosSimulatorArm64`; no `iosX64` (the Intel-Mac simulator; dropped after 0.2.0, as every published file counts toward Maven Central's monthly limits). Uses explicit API mode and `-Xexpect-actual-classes` compiler flag. `library-protect` and `library-feedback` use the same plugin.
- **library-feedback/** — Optional feedback (in-app chat) artifact (`com.bugsee.kmp.feedback.BugseeFeedback`): wraps the SDK 7 Feedback add-ons, `com.bugsee:bugsee-android-feedback` (reached through `Bugsee.ext(Feedback)`) and the Swift package `github.com/bugsee/feedback-spm` (imported as `swiftPMImport.com.bugsee.library.feedback`). Depends on `:library`.
- **library-protect/** — Compose helper that hides content from recordings (`BugseeProtect`). Depends on `:library`, and on iOS on `:library-compose` (`bugseeSecureHierarchy()`, below).
- **library-compose/** — Compose view hierarchy artifact (`com.bugsee.kmp.compose`): `Modifier.bugseeTag`, and on iOS the Compose tree the SDK cannot see (below). Depends on `:library`; apps with native UI do not need it.
- **composeApp/** — Shared UI of the sample (Compose Multiplatform, an Android-KMP library): used by `androidApp` and built into the iOS framework.
- **androidApp/** — Android app of the sample (`com.bugsee.kmp.sample`): `MainActivity`, the manifest and the Bugsee Gradle plugin. Since AGP 9 an application module cannot apply Kotlin Multiplatform, so it is separate from `composeApp`.
- **iosApp/** — Native iOS app wrapper. Builds the composeApp framework through direct integration (an Xcode build phase runs `:composeApp:embedAndSignAppleFrameworkForXcode`) and gets Bugsee from the SwiftPM linkage package `iosApp/KotlinMultiplatformLinkedPackage`.

## Build Commands

```bash
# Build library
./gradlew :library:build

# Build the Android sample app
./gradlew :androidApp:assembleDebug

# Regenerate the iOS cinterop from the Bugsee SwiftPM package
./gradlew :library:cinteropSwiftPMImportIosSimulatorArm64

# Re-wire iosApp after changing the SwiftPM dependencies (rarely needed: the linkage package updates itself)
XCODEPROJ_PATH="$PWD/iosApp/iosApp.xcodeproj" ./gradlew :composeApp:integrateEmbedAndSign :composeApp:integrateLinkagePackage

# Run all library tests
./gradlew :library:test

# Run Android unit tests (Robolectric, the androidHostTest source set)
./gradlew :library:testAndroidHostTest

# Run a single test class
./gradlew :library:testAndroidHostTest --tests "BugseeAndroidSimpleTest"

# Full test suite via script (auto-detects JDK 21/17)
./scripts/test.sh

# iOS Compose view hierarchy tests linked against several Compose Multiplatform versions: the
# catalog's and the latest patch of each minor since (Maven Central); --latest adds the newest
# published one, --list prints them, or pass versions (scripts/test-compose-versions.sh 1.13.0)
./scripts/test-compose-versions.sh
```

iOS app is built via the Xcode project `iosApp/iosApp.xcodeproj` (no workspace, no CocoaPods), for a device or an Apple-silicon simulator (`composeApp` has `iosArm64` and `iosSimulatorArm64`). Its "Compile Kotlin Framework" build phase runs Gradle. The shared `iosApp` scheme has a Build post-action that runs `BugseeAgent` (from the Bugsee SwiftPM checkout) to upload the dSYMs of device builds; it reads the token and API base from `composeApp/build/bugsee/ios-symbol-upload.properties`, which `:composeApp:writeIosSymbolUploadConfig` writes before Xcode embeds the framework.

### Sample app tokens

No app token is committed. The sample reads them from `local.properties` (or `-P`), through `buildSrc` `SampleBugseeConfig`:

```properties
bugsee.sample.android.token=<Android app token>
bugsee.sample.ios.token=<iOS app token>
# Optional API base for both platforms, e.g. https://apidev.bugsee.com; unset means production.
# The iOS SDK endpoint is this base plus /v2.
bugsee.sample.endpoint=https://apidev.bugsee.com
```

They reach the app through the generated `com.bugsee.kmp.sample.SampleConfig` (BuildKonfig), the Android Gradle plugin's `bugsee { }` block, and the iOS dSYM upload. Without the token of a platform the sample does not launch Bugsee there and says so on the main screen; the build still succeeds (CI has no tokens).

## Architecture

### Expect/Actual Pattern

The library's core abstraction. Common code defines `expect` classes/declarations; each platform provides `actual` implementations:

| Common (expect) | Android (actual) | iOS (actual) |
|---|---|---|
| `BugseeInternal` | Wraps `com.bugsee.library.Bugsee` | Wraps `swiftPMImport.com.bugsee.library` via cinterop |
| `PlatformInfo` | Returns `Platform.ANDROID` | Returns `Platform.IOS` |
| `BugseeAppearance` | Maps to Android SDK appearance | Converts ARGB Int ↔ UIColor |
| `BugseeLogEvent` | Wraps Android log event | Wraps iOS log event |
| `BugseeNetworkEvent` | Wraps Android network event | Wraps iOS network event |
| `BugseeExtendedReport` | Wraps Android report | Wraps iOS report |

### Public API

`Bugsee.kt` is the single public entry point — a singleton object delegating all calls to `BugseeInternal`. All public API surfaces are in `commonMain`. Explicit API mode is enabled, so all new public members must have explicit visibility modifiers.

### iOS-Specific

- `BugseeDelegateWrapper` implements `BugseeDelegateProtocol` for the lifecycle events listener only. Uses weak references to prevent retain cycles. The log and network filters are blocks given to `+setLogEventFilter:` / `+setNetworkEventFilter:` while one is set: a delegate that implements `bugseeFilterLog:` makes the SDK send every console line through it. The report fields filters and the attachments provider run on `BugseeReportHandlerWrapper`, the SDK's report handler.
- `BugseeWrapperAdapter` implements the SPI protocol `BugseeWrapperProtocol` (`Bugsee.SPI`, in the cinterop as `swiftPMImport.com.bugsee.library`) and is registered with `+[Bugsee setWrapper:]` when `BugseeInternal` is created, before launch. It gives the SDK the wrapper metadata (`BugseeWrapperInfo`: type `kmp`, version, build, `context.runtime`), which the SDK reports as `sdk.wrapper`. Android has the same adapter (`androidMain`, implementing `com.bugsee.library.contracts.internal.BugseeWrapper`, registered with `Bugsee.setWrapper`), so every session carries it whatever launch or relaunch started it; neither platform sends a wrapper launch option (`$$WRAPPER`, `wrapper_info`), and apps cannot set one.
- Compose view hierarchy (`:library-compose`): Compose Multiplatform draws into one UIView, which iOS SDK 7 does not look into (SDK 6 read its accessibility elements; SDK 7 dropped that). `BugseeWrapperAdapter` in `:library` answers the SDK's data request `"vh"` (`requestDataWithType`, main thread, 500 ms timeout) with `BugseeManagedHierarchy.capture` (`:library` `iosMain`, behind the opt-in `@BugseeInternalApi`), which the SDK stores as `managed` in `viewtree.json` (the viewer reads it); without `:library-compose` it answers `null`. `Modifier.bugseeTag` (`com.bugsee.kmp.compose`; on Android the SDK's own from `bugsee-android-compose`, whose walker reads its `BugseeTagKey`) is on iOS a `Modifier.Node` marker (`compose/internal/BugseeTagNode.kt`) registering itself while attached; the first attach installs `ComposeViewHierarchy.captureJson` into the hook, and only compositions with a marker are captured. `ComposeViewHierarchy` walks their LayoutNodes and names nodes by tag, semantics, then measure policy class (Android SDK order); drops subtrees clipped out of view and nodes whose semantics only describe drawing (`Shape`); marks secure subtrees `secure` without tags, by the Android SDK's rule: `Password`, a sensitive autofill `ContentType` (password or credit card; on iOS a `ContentType` is a bit set, so containment is checked with `+`) and the `BugseeSecure` key of `bugseeSecureHierarchy()` (opt-in), which iOS `BugseeProtect` sets because its overlay view is invisible to the walk; sends no text. `ComposeInternals` is the only file using compose-ui `internal` declarations (`@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")`): on another Compose Multiplatform version they can throw `IrLinkageError` (klib partial linkage), and the walk falls back to the markers alone (public API), which withholds the tags of markers under a `bugseeSecureHierarchy()` node (found as a `TraversableNode`) but cannot see `Password` or `ContentType`. The adapter answers under a catch-all, once, and on the main thread. Tests: `:library-compose` `ComposeViewHierarchyIosTest` (`runComposeUiTest`; failing internals injected through `ComposeViewHierarchy.treeAccess`), the adapter's guarantees in `:library` `BugseeWrapperAdapterIosTest`; `scripts/test-compose-versions.sh` links the former against other Compose versions (`-Pbugsee.test.composeVersion`).
- `nsexception/` package handles `NSException` ↔ Kotlin exception bridging.
- Color values are ARGB `Int` in common code, converted to/from `UIColor` on iOS.
- iOS SDK 7 comes from the SwiftPM package `github.com/bugsee/spm` (not on CocoaPods) through Kotlin SwiftPM import: `kotlin { swiftPMDependencies { ... } }` in `library/build.gradle.kts`, version `bugsee-ios` in the catalog. The cinterop package is `swiftPMImport.com.bugsee.library` (from the Gradle group and project name). The dependency is published with the library (`*-swiftpm-metadata.json`), so consumers' Kotlin Gradle plugin picks it up transitively. CocoaPods is not used anywhere (library, sample) and not supported for consumers: the Kotlin CocoaPods plugin rejects SwiftPM dependencies, so a consumer's shared module must be integrated directly (`embedAndSignAppleFrameworkForXcode` + `integrateLinkagePackage`). Resolved versions are locked in `.swiftpm-locks/default/swiftImport/Package.resolved` (Gradle) and `iosApp/iosApp.xcodeproj/project.xcworkspace/xcshareddata/swiftpm/Package.resolved` (Xcode); after bumping `bugsee-ios`, commit both together with `iosApp/KotlinMultiplatformLinkedPackage`.
- Local iOS SDK build: set `bugsee.ios.localPackage=<dir>` in `local.properties` (the Xcode build phase reads it too) or pass `-Pbugsee.ios.localPackage=<dir>`. `<dir>` (absolute, or relative to the repository root) is a Swift package with a `Bugsee` product, e.g. `.binaryTarget(name: "Bugsee", path: "Bugsee.xcframework")`. The Feedback add-on (`feedback-spm`, linked by `:library-feedback` and so by the sample) depends on `github.com/bugsee/spm`, so either name the local core's folder `spm` (SwiftPM then uses it for that dependency too, with a "Conflicting identity for spm" warning; with any other name, builds that resolve the Swift packages of `:library-feedback` or the sample, IDE sync included, fail with an explanation, while Android builds and `:library`'s iOS builds keep working), or set `bugsee.ios.localFeedbackPackage=<dir>` to a local `BugseeFeedback` package, e.g. a checkout of `github.com/bugsee/feedback-spm` whose `Package.swift` takes the core by path (`.package(path: "<core dir>")` and `.product(name: "Bugsee", package: "<core folder name>")`). Both properties are read by `buildSrc` `LocalIosPackages`. While either is set, `.swiftpm-locks` is left alone (each module's `Package.resolved` lands next to its build file, git-ignored) and publishing fails. The first Xcode build fails once with "Synthetic project regenerated" and writes the local paths into `iosApp/KotlinMultiplatformLinkedPackage/subpackages/`: do not commit those files (`scripts/check-swiftpm-remote.sh`, run by `pr.yml`, fails on it). To go back, remove the properties and `git checkout iosApp/KotlinMultiplatformLinkedPackage`.

### Launch Options

`BugseeOptions` (keys), `BugseeLaunchOptions` (typed builder) and the internal `BugseeOptionsSpec` (per-platform defaults/known keys) are **generated** into `library/build/generated/bugseeOptions/` by `:library:generateBugseeOptions` (sources in `buildSrc/`). Inputs live in `library/options/`: the committed native SDK option manifests (`android-<version>.json`, `ios-<version>.json`, refreshed with `./gradlew :library:updateBugseeOptionsManifests` after bumping `bugsee-android` / `bugsee-ios` in the version catalog) and the hand-maintained `kmp-options.json` (key → name in Android `Options.*` style, native enum → KMP enum, optional key → extra KDoc paragraph). The build fails on a manifest key without a name; a KMP enum missing a manifest value fails compilation of the generated `BugseeOptionsSpec`. Option enums (`BugseeFrameRate`, `BugseeVideoMode`, …) and the storage (`BugseeLaunchOptionsStore`) are hand-written. `toMap()` sends every option the current platform knows (enums as Android constant names / iOS Ints) plus custom options. Keys from before 0.2.0 (the 0.1.x keys, the Android SDK 6 keys and the iOS SDK 6 keys of its `legacyKeyAliases`, listed in `library/src/commonMain/kotlin/internal/LegacyLaunchOptionKeys.kt`) are not sent: the store logs an error naming the `BugseeOptions` constant to use, when SDK 7 has one. After bumping `bugsee-ios`, compare that list with `legacyKeyAliases` in the iOS SDK's `BugseeOptions.m`.

### Callback Types (Types.kt)

Filters transform events in-place (return modified or null to suppress). Listeners receive one-way notifications. Providers supply data on demand (attachments, extended reports). All defined as type aliases: `EventHandler<T>`, `TransformHandler<T>`, `ProducerHandler<T>`, `ProducerArgHandler<T, R>`.

## Key Build Configuration

- Kotlin: 2.4.21, Compose Multiplatform: 1.12.2 (plugin and sample; `compose-multiplatform` in the catalog). `library-protect` and `library-compose` compile against and declare Compose 1.9.3 (`compose-multiplatform-libraries`), without the Compose Multiplatform plugin, so their consumers are not moved onto 1.12, which needs compileSdk 37 and AGP 9.1+; `library` has no Compose dependency. `library-compose` applies the Compose compiler plugin only because its iOS tests compose content (its own code has no `@Composable`)
- Gradle wrapper: 9.6.1 (AGP 9.4 requires ≥ 9.6.0; JDK 17+), AGP 9.4.1. Library modules use `com.android.kotlin.multiplatform.library` (`kotlin { android { … } }`, a single Android variant); the sample app is the plain `com.android.application` module `androidApp` with AGP's built-in Kotlin
- Android: minSdk 24, compileSdk 35 for the published modules (since AGP 9, `android.aar.metadata.defaultMinCompileSdkToCompileSdk` being on by default, every library AAR declares its compileSdk as `minCompileSdk`, so consumers must compile against 35 or later; `MIGRATION.md` states this requirement) and 37 for the sample (`sample-compileSdk`), JVM target 1.8 (library) / 11 (sample)
- iOS: deployment target 15.0 (library), 16.6 (sample)
- `kotlin.mpp.enableCInteropCommonization=true`
- Language opt-ins (iOS/native code): `kotlinx.cinterop.ExperimentalForeignApi`, `kotlinx.cinterop.UnsafeNumber`, `kotlin.experimental.ExperimentalNativeApi`
- Publishing: Maven Central via `com.vanniktech:maven-publish` plugin (Sonatype Central Portal). Coordinates: `com.bugsee:bugsee-kotlin-multiplatform`, `com.bugsee:bugsee-kotlin-multiplatform-protect`, `com.bugsee:bugsee-kotlin-multiplatform-feedback` and `com.bugsee:bugsee-kotlin-multiplatform-compose`. Version sourced from `version.txt` (`-SNAPSHOT` appended unless `RELEASE=true`). Release via the **Deploy (production)** GitHub Actions workflow from the `release` branch (or `RELEASE=true ./scripts/deploy.sh` locally).
- CI/CD: GitHub Actions on hosted `macos-26` runners with Xcode 26.4.1 pinned (Kotlin/Native 2.4.21's Xcode) — `pr.yml` (build + test, every PR), `main.yml` (build + test + mavenLocal publish on push to `main` / `nextgen`), `deploy-production.yml` (manual release), `compose-versions.yml` (`scripts/test-compose-versions.sh` on Compose Multiplatform bumps and view hierarchy changes, or by hand). See `.github/CI.md`.

## Testing

- Common tests in `library/src/commonTest/`
- Android tests use Robolectric (`library/src/androidHostTest/`, enabled by `withHostTest` in `kotlin { android { } }`) with SDK 28
- iOS tests in `library/src/iosTest/` (run on a simulator: `./gradlew :library:iosSimulatorArm64Test`); the Compose view hierarchy ones are in `library-compose/src/iosTest/` and use `runComposeUiTest` (`ui-test`)
- Dependencies: JUnit 4.13.2, Mockito 5.8.0, Mockito-Kotlin 5.3.1, Robolectric 4.12.1
