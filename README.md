# Siow

**Private chat, voice, and screen sharing for small groups — hosted on your own computer.**

[![Platform](https://img.shields.io/badge/platform-Windows%20%7C%20Android-1f6feb?style=flat-square)](#supported-platforms)
[![Desktop](https://img.shields.io/badge/desktop-Tauri%202%20%7C%20Rust-0f172a?style=flat-square)](https://tauri.app/)
[![Frontend](https://img.shields.io/badge/UI-React%2019%20%7C%20TypeScript-149eca?style=flat-square)](https://react.dev/)
[![Android](https://img.shields.io/badge/Android-Kotlin%20%7C%20Compose-3ddc84?style=flat-square)](https://developer.android.com/compose)
[![Transport](https://img.shields.io/badge/transport-HTTPS%20%7C%20WSS-15803d?style=flat-square)](#security-and-privacy)

Siow is a lightweight, self-hosted chat and voice application for small private groups. One person
runs the server on their own Windows computer — no VPS, cloud account, or paid service is required —
and friends join with the Windows or Android client. The interface ships in Persian (RTL) by default
and can be switched to English at any time.

**[Download the latest release](https://github.com/mjamilgh/Siow/releases/latest)** ·
[All releases](https://github.com/mjamilgh/Siow/releases) ·
[v1.0.0](https://github.com/mjamilgh/Siow/releases/tag/v1.0.0) ·
[Releasing guide](docs/RELEASING.md) ·
[Documentation](#documentation)

## Download

| Platform | Requirements | Release asset |
| --- | --- | --- |
| **Windows Client** | Windows 10/11 x64 | `Siow-Client-Setup-x64-<version>.exe` |
| **Android Client** | Android 7.0+ (API 24+) | `Siow-Android-<version>.apk` |

Client builds are published on the [GitHub Releases](https://github.com/mjamilgh/Siow/releases) page
with a `SHA256SUMS.txt` file. Releases contain **client downloads only** — the Server Edition is
built from source and its installer is never attached to client releases.

- **Windows:** download and run the installer. It installs per user without administrator rights
  and includes the WebView2 bootstrapper. Verify the SHA-256 hash before running; the installer is
  not Authenticode-signed, so Windows SmartScreen may show a warning.
- **Android:** download the signed APK, allow installation from your browser or file manager, and
  open it. It is a release build for direct installation, not a debug build or a Play Store package.
- **Verification:** compare each file with `SHA256SUMS.txt`. On Windows use
  `Get-FileHash <file> -Algorithm SHA256`; on Linux use `sha256sum -c SHA256SUMS.txt`.

## Supported platforms

| Platform | Edition | Status |
| --- | --- | --- |
| Windows 10/11 x64 | Client Edition | Prebuilt installer in Releases |
| Windows 10/11 x64 | Server Edition (host + client) | Built from source; see [Host Guide](docs/HOST_GUIDE.md) |
| Android 7.0+ (API 24+) | Native client | Signed release APK in Releases |
| macOS, Linux, iOS | — | No supported client build in this release |

The Android release has been verified on an Android 14 (API 34) emulator. Physical Android devices
and Android 7.0–13 have not been device-tested; see [Verification status](#verification-status).

## Features

| Area | Included |
| --- | --- |
| **Text channels** | Real-time WebSocket delivery, persistent SQLite history, unread badges, replies, reactions, mentions, typing indicators, search, pins, custom emoji, and safe message rendering |
| **Small-group social** | Friends, direct messages, user profiles, roles, badges, per-channel permissions, and blocking |
| **Voice and screen share** | Peer-to-peer WebRTC audio, speaking indicators, shared mute/deafen state, and one screen share at a time with live switching |
| **Media quality** | Per-user voice profiles (Low bandwidth / Balanced / High quality) and per-share resolution, frame-rate, and bitrate controls applied live where supported |
| **File sharing** | Image uploads and lightbox, file uploads with progress, byte-exact downloads, and in-app media playback on desktop |
| **Siow Music bot** | Server-hosted WebRTC audio participant driven by slash commands (`/play`, `/radio`, `/queue`, `/pause`, `/skip`, `/volume`, and more), with public-domain/Creative Commons discovery and direct HTTPS audio streams |
| **Accounts and access** | Owner account, single-use invitation codes, Argon2 password hashing, revocable sessions, rate limiting, and configurable member capacity |
| **Connectivity** | RTT heartbeat, automatic reconnection with backoff, and state resume without duplicate messages |
| **Localization** | Persian (RTL) and English, switchable at any time on both clients |

## Architecture

```text
Windows Client  · Tauri 2 / React / Rust ─────┐
Android Client  · Kotlin / Compose / WebRTC ──┼── HTTPS + WSS ──▶ Siow Server
Server Edition  · host + client (Windows) ────┘                   Rust · Axum · SQLite
```

- **Clients** connect to a single HTTPS port for the API, file transfer, and WebSocket messaging and
  signaling. WebSocket URL is derived automatically as `wss://` for HTTPS endpoints.
- **Voice and screen media** travel directly between participants over WebRTC (DTLS-SRTP); the
  server coordinates signaling. The music bot is the intentional exception, running inside the host
  server.
- **One codebase, two Windows editions:** the Server Edition compiles in the embedded server, host
  dashboard, and `siow-server` binary; the Client Edition compiles those features out entirely.
- **Android** is a native Kotlin/Jetpack Compose client that speaks the same server protocol and
  enforces the same HTTPS-only rule for remote servers.

| Layer | Technology |
| --- | --- |
| Desktop shell | Tauri 2 (Rust) |
| Frontend | React 19, TypeScript, Vite, Zustand, Vazirmatn |
| Server (Server Edition) | Axum HTTPS + WebSocket, `rusqlite` (bundled SQLite), Argon2, rustls / aws-lc-rs |
| Real-time media | WebRTC peer-to-peer audio/video (DTLS-SRTP); optional TURN |
| Music bot | Server-side WebRTC endpoint, Symphonia audio decoding, Opus encoding |
| Android client | Kotlin, Jetpack Compose, OkHttp, Media3, Stream WebRTC |

## Security and privacy

- **Encrypted transport:** HTTPS and WSS use rustls with TLS 1.3 preferred and TLS 1.2 minimum on
  one TCP port (default `8787`). The Server Edition refuses non-loopback startup without valid
  matching certificate and key files.
- **No silent downgrade:** desktop and Android clients validate certificates against the operating
  system trust store, refuse redirects for authenticated requests, and allow plain HTTP/WS only for
  loopback development addresses.
- **Not end-to-end encrypted:** chat messages and files are encrypted in transit, but the server host
  can read stored messages and files. Voice and screen media between human participants travel
  peer-to-peer over DTLS-SRTP.
- **No secrets in Git:** certificates, private keys, signing keystores, `.env` files, runtime
  databases, logs, backups, and installers are ignored. Release assets are attached to GitHub
  Releases, not committed to the repository.
- **Minimal client exposure:** the Client Edition does not include server administration code, host
  controls, TLS private keys, or server certificates.

## Build from source

### Prerequisites

- Windows 10/11 x64 with Visual Studio C++ Build Tools and the WebView2 runtime
- Rust stable with the MSVC toolchain, Node.js 20+, and npm
- JDK 17 and Android SDK 35 for the Android client

### Windows desktop

```powershell
npm install

# Client Edition installer (Siow-Client-Setup-x64.exe)
npm run build:installer:client

# Frontend-only and Server Edition builds
npm run build:client
npm run build:server
```

Release binaries without installers can be produced with
`npx tauri build --config src-tauri/tauri.client.conf.json --no-bundle` (or
`tauri.server.conf.json` for Server Edition). The Server Edition builds the host dashboard and
`siow-server` binary from the same source.

### Android

```powershell
cd android
.\gradlew.bat :app:assembleDebug     # debug build (not for release)
.\gradlew.bat :app:assembleRelease   # signed release APK when keystore.properties exists
```

Copy `android/keystore.properties.example` to `android/keystore.properties` and point it at your own
release keystore to sign release APKs. Never commit the properties file or the keystore.

### Configuration

- **Client endpoint:** `.env.client` is loaded by Vite in `client` mode. Remote endpoints must use
  `https://`; plain `http://` is accepted only for loopback development. Official builds use the
  built-in endpoint defined in `vite.config.ts` / `src/lib/constants.ts`; self-hosted deployments
  provide their own endpoint at build time without committing credentials.
- **TLS certificates:** Siow does not bundle certificates or an ACME client. Provide a certificate
  and private key for the hostname clients use through Host Setup or the Host Dashboard. See the
  [Network Guide](docs/NETWORK_GUIDE.md).
- **Cargo registry mirror:** `src-tauri/.cargo/config.toml` points `crates.io` at a mirror; adjust or
  remove it if that mirror is unreachable from your network.

## Releases and versioning

Siow follows [Semantic Versioning](https://semver.org/): tags are `vX.Y.Z`, with optional
prerelease suffixes such as `v1.1.0-rc.1`. Stable releases are normal GitHub Releases; prerelease
tags are marked as prereleases.

| Release | Date | Notes |
| --- | --- | --- |
| [v1.0.0](https://github.com/mjamilgh/Siow/releases/tag/v1.0.0) | 2026-12-26 | First versioned client release: Windows x64 installer and signed Android APK |

Every release includes the Windows client installer, the signed Android APK, and `SHA256SUMS.txt`.
Pushing a `v*` tag runs [`.github/workflows/release.yml`](.github/workflows/release.yml), which
validates version files, builds and verifies both clients, generates checksums, and only publishes
after the uploaded assets match the local builds. See the [Releasing guide](docs/RELEASING.md) for
versioning, signing secrets, verification steps, and the manual fallback.

## Verification status

- **Windows v1.0.0:** installer verified as Client Edition only (no host commands or server
  sidecar), installed silently, and started successfully with the v1.0.0 interface. Compatible with
  the Siow 1.0.0 server protocol over HTTPS/WSS.
- **Android v1.0.0:** signed release APK (APK Signature Scheme v2), package `com.siow.mobile`,
  version `1.0.0` (code `1`), min SDK 24, target SDK 35. Verified on an Android 14 (API 34) x86_64
  emulator, including HTTPS probe, sign-in, messaging, friends/DMs, file download, and voice-room
  join/leave.
- **Known coverage gaps:** physical Android devices, Android 7.0–13, OEM Android variants, and
  two-party Android voice audio are not verified. Android media playback and some secondary UI
  flows are implemented but not exhaustively tested.

## Tests

```powershell
npm run typecheck
node e2e/security.unit.mjs
node e2e/ping.unit.mjs
node e2e/quality.unit.mjs
node e2e/social.unit.mjs
node e2e/download.unit.mjs

npm run test:server
cargo test --manifest-path src-tauri/Cargo.toml --features host-edition --test tls_integration
cargo test --manifest-path src-tauri/Cargo.toml --features host-edition --lib
cargo test --manifest-path src-tauri/Cargo.toml --lib
```

Browser E2E scripts in `e2e/` expect a built frontend in `dist/` and, for server-backed suites, a
debug `siow-server` binary. `e2e/installer.e2e.mjs` is destructive and must run only in a
disposable Windows VM or Windows Sandbox, never on a real profile.

## Repository layout

```text
src/                      React + TypeScript frontend (UI, i18n, API/WebSocket clients, voice)
src-tauri/                Tauri + Rust crate (server, host commands, desktop integration, tests)
android/                  Native Kotlin + Jetpack Compose Android client and Gradle project
docs/                     Installation, hosting, client, networking, feature, and release guides
e2e/                      Browser E2E, unit checks, and test fixtures
.github/                  Release workflow and generated-notes categories
scripts/release/          Release version consistency checks
```

## Documentation

| Document | Contents |
| --- | --- |
| [Install Guide](docs/INSTALL_GUIDE.md) | Installation, first launch, upgrading, uninstalling, data retention |
| [Client Guide](docs/CLIENT_GUIDE.md) | Sign-in, invitations, chat, voice, screen share, files, troubleshooting |
| [Host Guide](docs/HOST_GUIDE.md) | First-run hosting, dashboard, invitations, members, backup, music bot |
| [Network Guide](docs/NETWORK_GUIDE.md) | Firewall, port forwarding, CGNAT, DNS/TLS certificates, DTLS-SRTP, optional TURN |
| [Release Requirements](docs/RELEASE_REQUIREMENTS.md) | Packaging and edition separation rules |
| [Releasing Guide](docs/RELEASING.md) | Versioning, release workflow, signing secrets, verification, rollback rules |
| [Custom Emojis](docs/CUSTOM_EMOJIS.md) | Server emoji upload, permissions, storage, API |
| [GIF Messaging](docs/GIF_MESSAGING.md) | GIF picker, provider configuration, rendering, limits |
| [Mentions and Typing](docs/MENTIONS_AND_TYPING.md) | Mention syntax, autocomplete, typing indicators |
| [Sound Notifications](docs/SOUND_NOTIFICATIONS.md) | Notification sounds, preferences, Do Not Disturb |
| [Voice Activity](docs/VOICE_ACTIVITY.md) | Voice activity, presence events, room notices |
