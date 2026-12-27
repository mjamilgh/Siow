# Siow

**Private chat, voice, and screen sharing for small groups — hosted on your own computer.**

[![Platform](https://img.shields.io/badge/platform-Windows%20%7C%20Android-1f6feb?style=flat-square)](#supported-platforms)
[![Desktop](https://img.shields.io/badge/desktop-Tauri%202%20%7C%20Rust-0f172a?style=flat-square)](https://tauri.app/)
[![Frontend](https://img.shields.io/badge/UI-React%2019%20%7C%20TypeScript-149eca?style=flat-square)](https://react.dev/)
[![Android](https://img.shields.io/badge/Android-Kotlin%20%7C%20Compose-3ddc84?style=flat-square)](https://developer.android.com/compose)
[![Transport](https://img.shields.io/badge/transport-HTTPS%20%7C%20WSS-15803d?style=flat-square)](#security-and-privacy)

Siow is a lightweight, self-hosted chat and voice application for small private groups. It is
distributed as **two distinct products** plus an Android client:

- **Siow Host** — for anyone who wants to create and operate their own Siow server. It includes the
  embedded server runtime, Host Dashboard, first-run setup (own admin account, database, domain/TLS
  certificates, network settings) and all client features. Every installation starts fresh with its
  own independent data folder (`%APPDATA%\com.siow.host`) and no preconfigured owner data.
- **Siow Client** — for friends joining an existing Siow server. It connects automatically to the
  server endpoint configured for that Client build and includes sign-in, invitations, chat, voice,
  screen sharing and file sharing; hosting and administration are not included.
- **Siow for Android** — a native client that connects to a Siow server over HTTPS/WSS.

No VPS, cloud account, or paid service is required by Siow itself: one person runs the Host on their
own Windows computer and friends join with Siow Client or the Android app. The interface ships in
Persian (RTL) by default and can be switched to English at any time.

**[Download the latest release](https://github.com/mjamilgh/Siow/releases/latest)** ·
[All releases](https://github.com/mjamilgh/Siow/releases) ·
[v1.0.0](https://github.com/mjamilgh/Siow/releases/tag/v1.0.0) ·
[Releasing guide](docs/RELEASING.md) ·
[Documentation](#documentation)

## Download

| Product | Platform | Requirements | Release asset |
| --- | --- | --- | --- |
| **Siow Host** | Windows | Windows 10/11 x64 | `Siow-Host-Setup-x64-<version>.exe` |
| **Siow Client** | Windows | Windows 10/11 x64 | `Siow-Client-Setup-x64-<version>.exe` |
| **Siow for Android** | Android | Android 7.0+ (API 24+) | `Siow-Android-<version>.apk` |

Release builds are published on the [GitHub Releases](https://github.com/mjamilgh/Siow/releases) page
with a `SHA256SUMS.txt` file. Every release includes the Windows Host installer, the Windows Client
installer, the signed Android APK, and checksums for all three files.

- **Windows Host:** download and run `Siow-Host-Setup-x64-<version>.exe` if you want to run your own
  server. On first launch choose **Host a server → Set up my server** and enter your own server name,
  owner (first admin) account and password, optional public address/domain, port/network settings and
  HTTPS certificate/key paths. It creates a new independent database under `%APPDATA%\com.siow.host`
  and never connects to any existing server. See the [Host Guide](docs/HOST_GUIDE.md).
- **Windows Client:** download and run `Siow-Client-Setup-x64-<version>.exe` if you are joining an
  existing server. It installs per user without administrator rights and includes the WebView2
  bootstrapper. The Client connects automatically to the server endpoint configured in the build;
  hosting and administration are not included.
- **Android:** download the signed APK, allow installation from your browser or file manager, and
  open it. It is a release build for direct installation, not a debug build or a Play Store package.
- **Verification:** compare each file with `SHA256SUMS.txt` before running it. On Windows use
  `Get-FileHash <file> -Algorithm SHA256`; on Linux use `sha256sum -c SHA256SUMS.txt`. The Windows
  installers are not Authenticode-signed, so Windows SmartScreen may show a warning; only continue
  after the hash matches.

## Supported platforms

| Platform | Product | Status |
| --- | --- | --- |
| Windows 10/11 x64 | Siow Host (server runtime + Host Dashboard + client) | Prebuilt installer in Releases; see [Host Guide](docs/HOST_GUIDE.md) |
| Windows 10/11 x64 | Siow Client | Prebuilt installer in Releases; see [Client Guide](docs/CLIENT_GUIDE.md) |
| Android 7.0+ (API 24+) | Siow for Android (native client) | Signed release APK in Releases |
| macOS, Linux, iOS | — | No supported build in this release |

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
Android Client  · Kotlin / Compose / WebRTC ──┼── HTTPS + WSS ──▶ Siow Host
Siow Host       · server + dashboard + client ┘                   Rust · Axum · SQLite
```

- **Clients** connect to a single HTTPS port for the API, file transfer, and WebSocket messaging and
  signaling. WebSocket URL is derived automatically as `wss://` for HTTPS endpoints.
- **Voice and screen media** travel directly between participants over WebRTC (DTLS-SRTP); the
  server coordinates signaling. The music bot is the intentional exception, running inside the host
  server.
- **One codebase, two products:** Siow Host compiles in the embedded server, Host Dashboard, and
  `siow-server` binary; Siow Client compiles those features out entirely. Both share the same client
  UI and protocol.
- **Android** is a native Kotlin/Jetpack Compose client that speaks the same server protocol and
  enforces the same HTTPS-only rule for remote servers.

| Layer | Technology |
| --- | --- |
| Desktop shell | Tauri 2 (Rust) |
| Frontend | React 19, TypeScript, Vite, Zustand, Vazirmatn |
| Server (Siow Host) | Axum HTTPS + WebSocket, `rusqlite` (bundled SQLite), Argon2, rustls / ring |
| Real-time media | WebRTC peer-to-peer audio/video (DTLS-SRTP); optional TURN |
| Music bot | Server-side WebRTC endpoint, Symphonia audio decoding, Opus encoding |
| Android client | Kotlin, Jetpack Compose, OkHttp, Media3, Stream WebRTC |

## Security and privacy

- **Encrypted transport:** HTTPS and WSS use rustls with TLS 1.3 preferred and TLS 1.2 minimum on
  one TCP port (default `8787`). Siow Host refuses non-loopback startup without valid matching
  certificate and key files; no certificate or key is bundled or reused across installations.
- **No silent downgrade:** desktop and Android clients validate certificates against the operating
  system trust store, refuse redirects for authenticated requests, and allow plain HTTP/WS only for
  loopback development addresses.
- **Not end-to-end encrypted:** chat messages and files are encrypted in transit, but the server host
  can read stored messages and files. Voice and screen media between human participants travel
  peer-to-peer over DTLS-SRTP.
- **No secrets in Git:** certificates, private keys, signing keystores, `.env` files, runtime
  databases, logs, backups, and installers are ignored. Release assets are attached to GitHub
  Releases, not committed to the repository. The Host distribution and Host frontend bundle contain
  no owner-specific endpoint, account, certificate, or database data.
- **Minimal client exposure:** Siow Client does not include server administration code, host
  controls, TLS private keys, or server certificates.

## Build from source

### Prerequisites

- Windows 10/11 x64 with Visual Studio C++ Build Tools and the WebView2 runtime
- Rust stable with the MSVC toolchain, Node.js 20+, and npm
- JDK 17 and Android SDK 35 for the Android client

### Windows desktop

```powershell
npm install

# Siow Client installer (Siow-Client-Setup-x64.exe)
npm run build:installer:client

# Siow Host installer (Siow-Host-Setup-x64.exe)
npm run build:installer:host

# Frontend-only builds (client and host editions)
npm run build:client
npm run build:server
```

Release binaries without installers can be produced with
`npx tauri build --config src-tauri/tauri.client.conf.json --no-bundle` (or
`tauri.server.conf.json` for Siow Host). Siow Host builds the Host Dashboard and `siow-server`
binary from the same source; Siow Client compiles the server, host commands and host UI out.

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
  `https://`; plain `http://` is accepted only for loopback development. A Client build connects to
  the endpoint configured at build time (`VITE_SIOW_SERVER_URL`, see `.env.client.example`); a
  self-hosted deployment builds Siow Client for its own `https://<domain>` (or uses the internal
  per-computer override) without committing credentials. Siow Host builds ignore `.env.client` and
  contain no preset server endpoint.
- **Host setup:** every Siow Host installation creates its own data folder
  (`%APPDATA%\com.siow.host`), owner account, database, and server configuration during first-run
  setup. The optional public address/domain, port, bind address, member limit, and TLS certificate/key
  paths are stored in `settings.json` and managed from the Host Dashboard.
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
| [v1.0.0](https://github.com/mjamilgh/Siow/releases/tag/v1.0.0) | 2026-12-26 | First versioned release: Siow Host (Windows x64), Siow Client (Windows x64), and signed Android APK |

Every release includes the Windows Client installer, the Windows Host installer, the signed Android
APK, and `SHA256SUMS.txt`. Pushing a `v*` tag runs
[`.github/workflows/release.yml`](.github/workflows/release.yml), which validates version files,
builds and verifies all three products, scans the Host bundle/installer for owner-specific or legacy
data references, generates checksums, and only publishes after the uploaded assets match the local
builds. See the [Releasing guide](docs/RELEASING.md) for versioning, signing secrets, verification
steps, and the manual fallback.

## Verification status

- **Windows Host v1.0.0:** installer built 2026-12-27 (Windows x64 NSIS, unsigned), verified by
  static NSIS script and payload inspection (product `Siow Host`, identifier `com.siow.host`,
  embedded `siow.exe` and `siow-server.exe`, opt-in `/DELETEAPPDATA` limited to
  `%APPDATA%\com.siow.host`, no `com.siow.server` or owner-specific strings/local paths) and
  16/16 isolated runtime checks with fresh test certificates and credentials: first-run setup,
  Argon2 owner and member accounts in a new SQLite database under `%APPDATA%\com.siow.host\server`,
  live membership-limit changes, Host Dashboard diagnostics, HTTPS/WSS client-to-host invitation,
  login and messaging, normal-quit auto-resume on relaunch, headless `siow-server.exe` default data
  path, and refusal of plaintext off-loopback. The Host process made only local test connections,
  added no firewall rule, and left existing Siow Server/Client data untouched.
- **Windows Client v1.0.0:** installer verified as Client Edition only (no host commands or server
  sidecar), installed silently, and started successfully with the v1.0.0 interface. Compatible with
  the Siow 1.0.0 server protocol over HTTPS/WSS.
- **Android v1.0.0:** signed release APK (APK Signature Scheme v2), package `com.siow.mobile`,
  version `1.0.0` (code `1`), min SDK 24, target SDK 35. Verified on an Android 14 (API 34) x86_64
  emulator, including HTTPS probe, sign-in, messaging, friends/DMs, file download, and voice-room
  join/leave.
- **Known coverage gaps:** the Host uninstaller's retention and opt-in deletion logic was verified
  statically rather than executed against a live profile (destructive installer tests require a
  disposable Windows VM or Windows Sandbox); public internet reachability, router port forwarding
  and publicly trusted certificate issuance for a Host are deployment-specific and were not verified
  from the build machine. On Android, physical devices, Android 7.0–13, OEM variants, and two-party
  voice audio are not verified; media playback and some secondary UI flows are implemented but not
  exhaustively tested.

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
| [Install Guide](docs/INSTALL_GUIDE.md) | Installing Siow Host and Siow Client, first launch, upgrading, uninstalling, data retention |
| [Client Guide](docs/CLIENT_GUIDE.md) | Sign-in, invitations, chat, voice, screen share, files, troubleshooting |
| [Host Guide](docs/HOST_GUIDE.md) | Host vs Client, first-run setup and admin account, domain/TLS, Host Dashboard, invitations, data/backups/recovery, updates, music bot |
| [Network Guide](docs/NETWORK_GUIDE.md) | Firewall, port forwarding, CGNAT, DNS/TLS certificates, DTLS-SRTP, optional TURN |
| [Release Requirements](docs/RELEASE_REQUIREMENTS.md) | Packaging and edition separation rules |
| [Releasing Guide](docs/RELEASING.md) | Versioning, release workflow, signing secrets, verification, rollback rules |
| [Custom Emojis](docs/CUSTOM_EMOJIS.md) | Server emoji upload, permissions, storage, API |
| [GIF Messaging](docs/GIF_MESSAGING.md) | GIF picker, provider configuration, rendering, limits |
| [Mentions and Typing](docs/MENTIONS_AND_TYPING.md) | Mention syntax, autocomplete, typing indicators |
| [Sound Notifications](docs/SOUND_NOTIFICATIONS.md) | Notification sounds, preferences, Do Not Disturb |
| [Voice Activity](docs/VOICE_ACTIVITY.md) | Voice activity, presence events, room notices |
