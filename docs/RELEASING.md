# Releasing Siow

Siow uses [Semantic Versioning](https://semver.org/): release tags are `vMAJOR.MINOR.PATCH`, with an
optional prerelease suffix such as `v1.1.0-rc.1`. Stable releases are published as normal GitHub
Releases; tags with a prerelease suffix are published as prereleases and are not marked Latest.

The GitHub Releases page contains **client downloads only**:

| Asset | Platform | Source |
| --- | --- | --- |
| `Siow-Client-Setup-x64-<version>.exe` | Windows 10/11 x64 | `tauri.client.conf.json` build |
| `Siow-Android-<version>.apk` | Android 7.0+ (API 24+) | signed `release` Gradle variant |
| `SHA256SUMS.txt` | All platforms | Generated from the two assets above |

Server installers, debug APKs, app bundles, build caches, signing material, and runtime data are
never attached to a release.

## 1. Prepare the version

Update every version-bearing file before tagging:

- `package.json` and `package-lock.json` (for example with `npm version X.Y.Z --no-git-tag-version`)
- `src-tauri/Cargo.toml`, and the `siow` package entry in `src-tauri/Cargo.lock`
- `src-tauri/tauri.conf.json`
- `src/lib/api.ts` (`clientVersion`)
- `android/app/build.gradle.kts` (`versionName`, and increment `versionCode` for every published APK)
- `android/app/src/main/java/com/siow/mobile/data/ApiClient.kt` (`USER_AGENT` and `clientVersion`)

Then verify that the tag and all files agree:

```powershell
node scripts/release/verify-version.mjs v1.1.0
```

A release may also include hand-written notes at `docs/releases/v1.1.0.md`. If that file exists, the
workflow uses it as the release body; otherwise GitHub generates release notes from commits and the
categories in `.github/release.yml`.

## 2. Test the release candidates

Before pushing a tag:

1. Build the Windows Client Edition installer with `npm run build:installer:client` on Windows,
   verify that it is the client (not the Server Edition), and test install, launch, and connection
   over HTTPS/WSS.
2. Build the signed Android release APK with `.\gradlew.bat :app:assembleRelease` from `android/`,
   verify it with `apksigner verify` and `aapt2 dump badging`, and smoke-test it on an emulator or
   device.
3. Confirm that the app still uses its built-in HTTPS endpoint without a private endpoint or
   credential being committed to the repository.
4. Keep the original locally built files unchanged until the release is published.

## 3. GitHub Actions release workflow

`.github/workflows/release.yml` runs when a tag matching `v*` is pushed. It performs these jobs:

1. **Prepare** — checks whether a release for the tag already exists, draft or published. Any
   existing release is left untouched and the run stops; this also makes reruns and tags whose
   releases were published manually safe. Otherwise it validates the version files and required
   signing secrets.
2. **Windows client** — checks out the tag on `windows-latest`, runs `npm ci` and
   `npm run build:installer:client`, and stages the NSIS installer as
   `Siow-Client-Setup-x64-<version>.exe`.
3. **Android client** — checks out the tag on `ubuntu-latest`, builds `:app:assembleRelease` with
   JDK 17 and Android SDK 35, verifies the APK signature with `apksigner`, checks package identity,
   version, and non-debuggable status with `aapt2`, and stages it as
   `Siow-Android-<version>.apk`. Signing material exists only in temporary runner storage and is
   removed in an `always()` step.
4. **Publish** — downloads the two artifacts, generates `SHA256SUMS.txt`, creates a draft GitHub
   Release, downloads the uploaded assets from GitHub, verifies the downloaded files against the
   checksums and the local artifacts, and only then publishes the release (as a prerelease when the
   tag has a suffix).

The workflow uses standard GitHub-hosted runners and first-party GitHub actions, plus the
`dtolnay/rust-toolchain` and `android-actions/setup-android` setup actions. No paid services or
repository-stored secrets are referenced.

### Required repository secrets

Configure these under **Settings → Secrets and variables → Actions** before pushing a release tag.
They are repository secrets, never files in Git:

| Secret | Contents |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64 encoding of the Android release keystore (`.jks`) |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Release key alias |
| `ANDROID_KEY_PASSWORD` | Key password |

Example setup from a machine that holds the local release keystore:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("C:\path\to\release.jks")) |
  gh secret set ANDROID_KEYSTORE_BASE64 --repo mjamilgh/Siow
gh secret set ANDROID_KEYSTORE_PASSWORD --repo mjamilgh/Siow
gh secret set ANDROID_KEY_ALIAS --repo mjamilgh/Siow
gh secret set ANDROID_KEY_PASSWORD --repo mjamilgh/Siow
```

Use the same release keystore for every APK update; Android only installs an update over an existing
app when it is signed by the same certificate. Back up the keystore and passwords outside the
repository. If a secret is missing, the workflow fails in **Prepare** before building or publishing
anything.

## 4. Publish a version

Once the version bump and verification are complete and merged to `main`:

```powershell
git tag -a v1.1.0 -m "Siow v1.1.0"
git push origin v1.1.0
```

Then watch the **Release** workflow under the repository's **Actions** tab. A failed run leaves no
published release. If it failed before creating the draft, fix the problem and re-run the workflow.
If an unfinished draft release exists, delete that draft (keep the tag), then re-run the workflow;
the guard intentionally never deletes or overwrites an existing release automatically.

The first release, `v1.0.0`, was built and verified locally and published before the automation was
exercised. The workflow skips any tag whose release already exists.

## 5. Security rules

- Never commit signing keystores, `android/keystore.properties`, passwords, certificates, private
  endpoints, or runtime data.
- Do not attach debug, unsigned, or server builds to a release.
- Do not delete or rewrite existing tags or releases to work around a failure.
- Keep releases private by keeping the repository private; the release assets inherit repository
  access.
