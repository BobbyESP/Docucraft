<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Continuous integration

Two workflows live in `.github/workflows/` and share the composite action
`.github/actions/setup-build`, which installs JDK 21 (Temurin), sets up Gradle with its cache and
writes the placeholder `google-services.json`. Read this before changing a workflow, a required
check or the release secrets.

## CI (`ci.yml`)

Runs on every pull request, on pushes to `main`, in the merge queue, by hand (`workflow_dispatch`)
and when the release workflow calls it (`workflow_call`).

| Job | Command | Artifact |
|---|---|---|
| Format | `./gradlew spotlessCheck` | none |
| Unit tests | `./gradlew testDebugUnitTest --continue` | `test-reports`, on failure only |
| Lint | `./gradlew :app:lintDebug --continue` | `lint-reports` |
| Debug build | `./gradlew :app:assembleDebug` | `docucraft-debug` (the debug APK) |
| `CI` | Gate that fails unless Format, Unit tests and Debug build succeeded | none |

**Require only the `CI` job in branch protection.** Its name stays the same when jobs are added or
renamed, and it fails when a job it waits for failed, was cancelled or was skipped.

**Lint is reported but not required.** `./gradlew :app:lintDebug` fails on `NewApi` because
`BlurHalo.kt` calls `RuntimeShader.setFloatUniform` (API 33) behind a version check lint does not
see. The job has `continue-on-error: true` and is not in the `needs` of `CI`. Once the gap is fixed,
add `lint` to those `needs` and drop `continue-on-error`.

### Design decisions

- **The runner is pinned to `ubuntu-24.04`**, never `ubuntu-latest`, so a change of the runner image
  arrives through a pull request. It is set in both workflows.
- **No SDK setup action.** The runner image ships the Android SDK with its licenses accepted, and
  the Android Gradle Plugin downloads the platform and build tools the build asks for.
- **Actions are pinned to a major version tag**, and Dependabot (`.github/dependabot.yml`) keeps the
  tags and the Gradle versions current every week. Gradle major versions come one by one because
  each needs a reading.
- **Only pushes to `main` write the Gradle cache.** Pull requests read the cache of their base
  branch, so they cannot fill the repository's quota or the cache others read.
- **A new push to a pull request cancels its previous run**, while runs on `main` finish so every
  commit has a result.
- **`--continue` on tests and lint** so one module's failure does not hide another's.
- **Instrumented tests are not run.** They need a device ([testing.md](testing.md)).
- **No secret is needed**, so a pull request from a fork runs the same checks. The build runs with a
  placeholder `google-services.json` that has the app's ids (`com.bobbyesp.docucraft` and its
  `.debug` variant) and keys that reach nothing, because the real file is not in the repository and
  the Google services plugin fails without one, in the build, the unit tests and lint alike.

## Release (`release.yml`)

Started by hand (`workflow_dispatch`) on the branch or tag to release. The `Checks` job calls
`ci.yml`, then `Signed release` builds `:app:assembleRelease` and `:app:bundleRelease` and keeps
`docucraft-release-apk` and `docucraft-release-bundle` as artifacts.

- **The secrets are checked before anything builds**, because without a keystore Gradle succeeds
  and leaves an unsigned APK. A missing secret fails the run, and a step after the build fails it if
  any `*-unsigned.apk` is left.
- **The keystore is decoded into the runner's temp directory** and handed to `app/build.gradle.kts`
  through `SIGNING_KEY_STORE_PATH`. Without that variable, the release build type has no signing
  config.
- **The release writes no cache** (`cache-read-only: 'true'`) and brings the real
  `google-services.json`, so it skips the placeholder.
- **Its concurrency group is `signed-release-<ref>`**, not the workflow's name, because the checks
  it calls take the workflow's group and would wait on the release.

### Secrets

| Secret | Value |
|---|---|
| `SIGNING_KEY_STORE_BASE64` | The keystore, base64-encoded |
| `SIGNING_STORE_PASSWORD` | The keystore's password |
| `SIGNING_KEY_ALIAS` | The key's alias |
| `SIGNING_KEY_PASSWORD` | The key's password |
| `GOOGLE_SERVICES_JSON_BASE64` | `app/google-services.json`, base64-encoded |

All five are required. `scripts/set-release-secrets.ps1` sets them with the GitHub CLI. It checks the
keystore and its password with `keytool`, reads the alias from the keystore, and sends each value
through stdin so none shows in a process list.

```powershell
./scripts/set-release-secrets.ps1 C:\keys\docucraft_keystore.jks 'the password' `
    -GoogleServicesJson app\google-services.json
# Also: -KeyPassword, -Alias, -Repo owner/name, -PrintOnly
```

Without `-GoogleServicesJson` the script sets four secrets and says so, and the release then fails
its check for the fifth.

## Changing a workflow

- **A workflow change is tested by its own pull request.** Dependabot and scheduled jobs read only
  the default branch.
- **A new check job goes in the `needs` of `CI`** so that it blocks merges.
- **A new Gradle job uses `.github/actions/setup-build`** with `cache-read-only` set to the
  workflow's `GRADLE_CACHE_READ_ONLY`, so it follows the cache policy.
