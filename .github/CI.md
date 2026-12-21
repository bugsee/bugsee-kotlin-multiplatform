# CI/CD

Four workflows. Three replace the gerrit patchset and merge jobs and reuse the
repo's own `scripts/{build,test,deploy}.sh`, so CI and local runs stay identical.

| Workflow | Trigger | Environment | `RELEASE` | What it does |
|---|---|---|---|---|
| `pr.yml` | any PR (stacked PRs included) | — | `false` | `check-swiftpm-remote.sh` + `build.sh` + `test.sh all` |
| `main.yml` | push to `main` / `nextgen`, manual | — | `false` | `build.sh` + `test.sh all` + `deploy.sh --local` (mavenLocal) |
| `deploy-production.yml` | manual dispatch from `release` | `production` | `true` | `build.sh` + `test.sh all` + `deploy.sh --skip-tests` (publish + auto-release to Maven Central), then the `update-sdk-metadata` job sets `latest` in the SDK version file (`sdk-metadata` environment) |
| `compose-versions.yml` | PRs touching the catalog or the Compose view hierarchy, manual | — | — | `test-compose-versions.sh` (the iOS view hierarchy tests linked against several Compose Multiplatform versions) |

`test.sh all` = Robolectric unit tests (`testAndroidHostTest` in every module with an
`androidHostTest` source set) and iOS simulator tests for `:library`, `:library-protect`,
`:library-feedback` and `:library-compose`. `build.sh` assembles every published target, including the `iosArm64`
device slice that the simulator tests never compile, and the Android sample
(`:androidApp:assembleDebug`).

## Compose versions

The iOS Compose view hierarchy (`:library-compose`) reaches compose-ui internals, and the module
is compiled against the oldest Compose Multiplatform it supports (`compose-multiplatform-libraries`
in the catalog), while apps link it with their own. `compose-versions.yml` runs
`ComposeViewHierarchyIosTest` linked against each version `scripts/test-compose-versions.sh`
picks: the catalog's, and the latest patch of every minor release since, read from Maven Central,
so a new release is picked up without a change here.

- **Pull requests** that touch `gradle/libs.versions.toml` (a Compose Multiplatform bump), the
  walk, its tests, the script or the workflow.
- **By hand** (*Run workflow*), with chosen versions.

The job summary has one row per version: build, partial-linkage warnings in the library, the
mode the tree was built in (`layout_nodes` or the `markers` fallback) and failed tests. A failed
LayoutNode test with `markers` means that release changed the internals: apps on it get the
markers-only tree until the module follows. The logs are uploaded on failure.

## Runners: GitHub-hosted, not the org Mac

`bugsee-android` and `bugsee-cocoa` run on the org's self-hosted Mac
(`[self-hosted, macOS, ARM64]`). This repo deliberately does **not**:

- **It cannot.** That runner's group (`Default`) is restricted to selected
  repositories with *public repositories disallowed*, and this repo is public.
  Jobs targeting it would queue forever.
- **It should not.** Opening that runner to a public repo lets pull requests from
  forks execute code on a persistent machine holding other repos' credentials
  (signing keyring, AWS profile). The fork-PR approval policy only covers
  first-time contributors.

GitHub-hosted runners are free and unmetered for public repositories, and each
job gets a clean VM — so none of the shared-runner workarounds (`--clean`,
disabled file watching, on-disk report archiving) are needed.

Every job runs on **`macos-26`** (standard arm64). It is the only hosted image
with an Xcode 26.4.x, which is what Kotlin/Native 2.4.21 is built against;
`macos-15` stops at Xcode 26.3. Image contents (Xcodes, simulators, JDKs,
Android SDK) are listed in
[actions/runner-images](https://github.com/actions/runner-images/blob/main/images/macos/macos-26-arm64-Readme.md)
and change weekly. Avoid the `-xlarge` / `-large` labels: larger runners are
billed even for public repositories.

The shared `.github/actions/setup` action:

- selects **Xcode 26.4.1** explicitly rather than trusting the image default
  (26.6) — move its `xcode-version` default together with the Kotlin version;
- installs Temurin **JDK 21** (Gradle 9 and AGP 9 need 17+);
- restores the Gradle cache (`gradle/actions/setup-gradle`) and `~/.konan`
  (Kotlin/Native toolchain, keyed on `gradle/libs.versions.toml`). The Gradle
  cache is written only by pushes to `main` and `nextgen` (via `main.yml`);
  a PR reads its base branch's cache, falling back to `main`'s.

The Android SDK comes with the image. The iOS SDK is resolved by the Kotlin Gradle
plugin from its SwiftPM package (`github.com/bugsee/spm`), so the build needs network
access to GitHub and `download.bugsee.com`.

Test reports are uploaded as an artifact **only on failure**, kept 7 days.
Unlike `bugsee-android` / `bugsee-cocoa` (private, hence their "no uploads from
CI" guard), a public repository's Actions usage is free and does not draw on the
org's shared storage allowance — see
[Actions billing](https://docs.github.com/en/billing/concepts/product-billing/github-actions).

## Why there is no staging / SNAPSHOT deploy

`bugsee-android` publishes a SNAPSHOT on every push to `main`. This repo does not:
it publishes through the Sonatype **Central Portal**, which accepts SNAPSHOTs only
for namespaces with snapshots enabled on central.sonatype.com, and that has not
been done for `com.bugsee`. `deploy.sh` refuses a remote SNAPSHOT publish up front
instead of failing after the test run.

`main.yml` runs `deploy.sh --local` instead. That still exercises every
publication — POMs, KMP metadata, all Android/iOS targets — so a broken
publishing setup shows up on merge, not on release day.

Real SNAPSHOTs would need snapshots enabled for the `com.bugsee` namespace; the
plugin (`com.vanniktech.maven.publish` 0.37.0) publishes them to the Central
Portal since 0.31.

## Releasing

1. On `release`, bump `version.txt` (and SDK versions in
   `gradle/libs.versions.toml` if needed) through a PR, so `pr.yml` runs.
2. Actions → **Deploy (production)** → *Run workflow*, branch **`release`**, type
   the version from `version.txt`.

A Maven Central release is permanent — it cannot be deleted or re-published under
the same version.

The workflow file must exist on `release` for step 2 (dispatch runs the file from
the chosen branch), so keep `release` merged up from `main`.

## SDK version file

After a successful publish, the separate `update-sdk-metadata` job runs the shared
action `bugsee/.github/actions/update-sdk-metadata` (pinned by commit SHA) to set
`latest` in `https://download.bugsee.com/sdk/meta/kmp/versions.json`. The version
comes from the `deploy` job's `version` output (the `version.txt` value that was
published). The job holds no secret except its AWS OIDC token, and runs only when
`deploy` succeeded (this workflow has no dry-run mode).

It uses the `sdk-metadata` environment with variable `SDK_METADATA_ROLE_ARN`
(role `bugsee-sdk-metadata-kmp`, from `iam/sdk-metadata-roles.yaml` in
bugsee/.github). Until the variable is set the job fails.
Because the release is dispatched from `release`, the environment's deployment
branch policy must allow exactly `release`, the same rule as `production`.
The job first waits up to 90 minutes for the version's POM on Maven Central, so
`latest` never names a version Gradle cannot resolve yet; on a timeout it fails
and *Re-run failed jobs* finishes it.

## Environment and secrets

`production` environment with deployment branch policy **`release` only**. That
policy is the real guard — required reviewers are not available on the current
plan — and it also means the secrets below are never handed to a run from any
other branch or from a fork. Keep the policy in place.

Secrets on the `production` environment:

| Name | Purpose |
|---|---|
| `MAVEN_CENTRAL_USERNAME` | Central Portal **user token** name (not the account login) — same value as `mavenCentralUsername` |
| `MAVEN_CENTRAL_PASSWORD` | Central Portal user token password — same value as `mavenCentralPassword` |
| `SIGNING_KEY` | ASCII-armored PGP **private** key block, header and footer included |
| `SIGNING_PASSWORD` | Its passphrase — same value as `signing.password` |

```
gh secret set MAVEN_CENTRAL_USERNAME --env production --repo bugsee/bugsee-kotlin-multiplatform
gh secret set MAVEN_CENTRAL_PASSWORD --env production --repo bugsee/bugsee-kotlin-multiplatform
gpg --armor --export-secret-keys <signing.keyId> | gh secret set SIGNING_KEY --env production --repo bugsee/bugsee-kotlin-multiplatform
gh secret set SIGNING_PASSWORD       --env production --repo bugsee/bugsee-kotlin-multiplatform
```

**All four are already set.** They carry the same credentials as
`bugsee-android` (same `com.bugsee` namespace, same key):
`MAVEN_CENTRAL_USERNAME`/`PASSWORD` = its `NEXUS_USERNAME`/`PASSWORD` (Central
Portal user token), `SIGNING_KEY`/`SIGNING_PASSWORD` = its secrets of the same
name — master key `0DEF44F1F9AB1FCF` (short id `F9AB1FCF`) plus subkey
`4CFA136C`. Rotate them in both repos together.

Armoring is only an encoding, so the export needs no passphrase. The secrets
reach only the two steps that need them, not the whole job — in particular not
the test step, whose test-only dependencies (Robolectric, Mockito, …) have no
reason to see them. The publish step still runs Gradle with the build's own
plugins, so exposure is narrowed, not eliminated.

### Why signing needed a build change

The classic `signing.secretKeyRingFile` is a filesystem path, which cannot be put
in a secret. The workflow therefore passes
`ORG_GRADLE_PROJECT_signingInMemoryKey` / `…KeyPassword`, which the vanniktech
plugin reads natively. Both `build.gradle.kts` files now enable
`signAllPublications()` when **either** `signing.keyId` or `signingInMemoryKey` is
present, and `deploy.sh` accepts either set — local releases with
`~/.gradle/gradle.properties` work exactly as before.
