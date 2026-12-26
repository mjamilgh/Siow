# Siow

Siow is a lightweight, self-hosted chat and voice application for small private groups. One person
runs the server on their own Windows computer — no VPS, cloud account, or paid service is required —
and friends join with the Client Edition. The interface ships in Persian (RTL) by default and can be
switched to English at any time.

The project is a Tauri 2 desktop application: a React 19 + TypeScript + Vite frontend, an embedded
Rust server for the Server Edition, and a native Kotlin/Jetpack Compose client for Android.

## Highlights

- **Text channels** — real-time delivery over WebSockets, persistent history in SQLite, unread
  badges, replies, reactions, mentions, typing indicators, search, and safe message rendering.
- **Small-group social features** — friends, direct messages, user profiles, roles, badges, and
  per-channel permissions.
- **Group voice and video** — peer-to-peer WebRTC audio, speaking indicators, mute/deafen state
  shared with the room, and one screen share at a time with live switching.
- **Media quality controls** — per-user voice profiles (Low bandwidth / Balanced / High quality) and
  per-share resolution, frame-rate, and bitrate controls that apply live when the browser supports
  it.
- **File sharing** — image lightbox, in-app video playback, arbitrary files with upload progress,
  and byte-exact downloads.
- **Music bot (`Siow Music`)** — a server-hosted WebRTC audio participant driven by chat slash
  commands (`/help`, `/search`, `/play`, `/radio`, `/queue`, `/nowplaying`, `/pause`, `/resume`,
  `/skip`, `/stop`, `/clear`, `/remove`, `/volume`, `/shuffle`, `/repeat`, `/join`, `/leave`). It
  discovers audio from public-domain and Creative Commons catalogs, plays direct HTTPS audio URLs and
  legal Icecast/Shoutcast streams, and posts localized bot replies in chat.
- **HTTPS + WSS transport** — one TCP port serves the API, WebSocket messaging/signaling, and files
  over TLS. The embedded server uses `rustls` (TLS 1.3 preferred, TLS 1.2 minimum, HTTP/1.1 ALPN,
  no 0-RTT) and refuses to start on non-loopback addresses without valid, matching certificate and
  key files. Plain HTTP/WS is allowed only on loopback for development and tests.
- **No TLS bypass in clients** — certificates are validated against the operating system trust
  store.
- **Accounts and access control** — owner account, single-use invitation codes, Argon2 password
  hashing, revocable sessions, rate limiting, and an owner-configurable member capacity (default 5).
- **Live latency and automatic reconnection** — an authenticated WebSocket heartbeat measures RTT
  every few seconds; dropped connections reconnect with backoff while state resumes without
  duplicate messages.
- **Two desktop editions from one codebase** — Server Edition (host + client features) and Client
  Edition (client only; hosting and administration code are compiled out).
- **Native Android client** — Kotlin and Jetpack Compose, sharing the same server protocol, with
  chat, friends, direct messages, voice, and the server's official HTTPS endpoint model.

## Architecture

| Layer | Technology |
| --- | --- |
| Desktop shell | Tauri 2 (Rust) |
| Frontend | React 19, TypeScript, Vite, Zustand, Vazirmatn font |
| Embedded server (Server Edition only) | `axum` HTTPS + WebSocket, `rusqlite` (bundled SQLite), `argon2`, `rustls` / `aws-lc-rs` |
| Real-time media | WebRTC peer-to-peer audio/video (DTLS-SRTP); optional TURN |
| Music bot | Server-side WebRTC endpoint, pure-Rust audio decoding (`symphonia`, `ogg`) and Opus encoding (`opus-rs`) |
| Android client | Kotlin, Jetpack Compose, OkHttp, Media3, Stream WebRTC |

The server listens on TCP **8787** by default. In Server Edition, the host's own window connects to
the local HTTPS listener; the Client Edition connects only to the configured HTTPS endpoint. Chat
messages and files are encrypted in transit between clients and the host server, and voice/screen
media between human participants travels directly over DTLS-SRTP rather than through the server.
The server host can read stored messages and files — this is transport encryption, not
end-to-end encryption for chat or file storage. The music bot is the one intentional exception to
peer-to-peer media: it runs inside the host server and sends audio to listeners over WebRTC.

### Editions

| Area | Server Edition | Client Edition |
| --- | --- | --- |
| Cargo features | `host-edition` | none |
| Embedded server and `siow-server` binary | compiled | not compiled |
| Host dashboard and admin commands | compiled | compiled out |
| Frontend | host + client UI | client UI only |
| Identity | `Siow Server` / `com.siow.server` | `Siow Client` / `com.siow.client` |

## Repository layout

```text
src/                      React + TypeScript frontend
  components/, screens/   UI views (chat, voice, profile, dashboard, settings, emoji, music)
  i18n/                   Persian and English dictionaries
  lib/                    API/WebSocket clients, store, WebRTC voice engine, helpers
  styles/                 Application styles
src-tauri/                Tauri + Rust crate
  src/server/             Embedded server: HTTP, WebSocket, SQLite, files, TLS, signaling, music bot
  src/commands.rs         Shared Tauri commands
  src/host_commands.rs    Host/admin Tauri commands (host-edition only)
  src/bin/siow-server.rs  Headless server binary (host-edition only)
  src/desktop.rs          Windows desktop integration
  examples/               Test-only servers and fixture generators (never bundled)
  tests/                  Rust integration tests
  capabilities/, icons/   Tauri capabilities and application icons
  tauri.conf.json         Base configuration (Server Edition defaults)
  tauri.server.conf.json  Server Edition build configuration
  tauri.client.conf.json  Client Edition build configuration
android/                  Native Android client (Kotlin, Jetpack Compose, Gradle)
e2e/                      Node/Playwright browser E2E and unit checks, plus test fixtures
docs/                     Installation, hosting, client, networking, release, and feature guides
```

## Getting started

### Prerequisites

- Windows 10/11 x64 (desktop app)
- Rust stable with the MSVC toolchain
- Node.js 20+ and npm
- Visual Studio C++ Build Tools and the WebView2 runtime
- Tauri CLI (installed through `npm install` from `@tauri-apps/cli`)

### Install and build

```powershell
npm install

# Frontends
npm run build          # Server Edition frontend (host + client UI) -> dist/
npm run build:client   # Client Edition frontend (client only) -> dist/

# Release binaries without installers (output under src-tauri/target/release)
npx tauri build --config src-tauri/tauri.server.conf.json --no-bundle
npx tauri build --config src-tauri/tauri.client.conf.json --no-bundle

# NSIS installers
npm run build:server            # Siow Server installer
npm run build:installer:client  # Siow Client installer
```

Development mode: `npm run tauri:dev` (default) or `npm run dev` for the frontend alone on
`http://127.0.0.1:1420`.

### Configuration templates

- **Client Edition endpoint** — copy `.env.client.example` to `.env.client` and set
  `VITE_SIOW_SERVER_URL` to your own HTTPS endpoint before running `npm run build:client`. Remote
  endpoints must use `https://`; plain `http://` is accepted only for loopback development and
  tests. Without an override, the Client Edition uses the built-in official endpoint defined in
  `vite.config.ts` / `src/lib/constants.ts`.
- **TLS certificates** — Siow does not bundle certificates, private keys, or an ACME client.
  Generate or obtain a certificate and private key for the host name clients will use (for example
  with your own ACME client or a trusted reverse proxy) and select those PEM files in Host Setup or
  Host Dashboard → Server configuration. See [`docs/NETWORK_GUIDE.md`](docs/NETWORK_GUIDE.md).
- **Android release signing** — copy `android/keystore.properties.example` to
  `android/keystore.properties`, point it at your own keystore, and keep both the properties file
  and the keystore out of version control. Debug builds do not require a release keystore.
- **Cargo registry mirror** — `src-tauri/.cargo/config.toml` points `crates.io` at the USTC sparse
  mirror. Adjust or remove it if that mirror is not reachable from your network.

### Runtime data locations

| Component | Location |
| --- | --- |
| Server configuration | `%APPDATA%\com.siow.server\settings.json` |
| Server database and uploads | `%APPDATA%\com.siow.server\server\{siow.db, files\}` |
| Client settings and saved session | `%APPDATA%\com.siow.client\settings.json` |
| Client diagnostics | `client.log` in the client application data directory |
| Installed desktop binaries | `%LOCALAPPDATA%\Siow Server` and `%LOCALAPPDATA%\Siow Client` |

## Android client

The `android/` directory contains a native client (minSdk 24, target/compile SDK 35, JDK 17):

```powershell
cd android
.\gradlew.bat assembleDebug
```

For a signed release build, create `android/keystore.properties` from
`android/keystore.properties.example` and provide your own keystore. The build signs release
artifacts only when that file exists. The Android client requires HTTPS for every remote host;
cleartext traffic is permitted only for loopback development addresses.

## Tests

```powershell
npm run typecheck                              # TypeScript checks
node e2e/security.unit.mjs                     # Endpoint policy, migration, DTLS-SRTP parsing, dictionary parity
node e2e/ping.unit.mjs                         # Latency threshold checks
node e2e/quality.unit.mjs                      # Voice/video quality sanitization checks
node e2e/social.unit.mjs                       # Social feature checks
node e2e/download.unit.mjs                     # Download helper checks

npm run test:server                            # Rust server integration tests
cargo test --manifest-path src-tauri/Cargo.toml --features host-edition --test tls_integration
cargo test --manifest-path src-tauri/Cargo.toml --features host-edition --lib
cargo test --manifest-path src-tauri/Cargo.toml --lib
cargo test --manifest-path src-tauri/Cargo.toml --features host-edition --test music_integration
cargo test --manifest-path src-tauri/Cargo.toml --features host-edition --test music_commands_integration
```

Additional Rust suites under `src-tauri/tests/` cover server integration, TLS, profiles, file
downloads, social direct messages and friends, emoji/GIF behavior, and music playback. Browser E2E
scripts in `e2e/` (`browser.e2e.mjs`, `client.e2e.mjs`, `music.e2e.mjs`, `quality.e2e.mjs`,
`profile.e2e.mjs`, `social.e2e.mjs`, `focused.e2e.mjs`, `emoji_gif.e2e.mjs`) expect a built frontend
in `dist/` and, for server-backed suites, a debug `siow-server` binary built with `--features
host-edition`. Results and screenshots are written under `e2e/artifacts/` and are ignored by Git.

`e2e/installer.e2e.mjs` is a destructive installed-app test that requires the NSIS installers. Run
it only inside a disposable Windows VM or Windows Sandbox, never on a real profile. Installers are
not stored in this repository.

## Documentation

| Document | Contents |
| --- | --- |
| [`docs/INSTALL_GUIDE.md`](docs/INSTALL_GUIDE.md) | Installation, first launch, upgrades, uninstall, data retention |
| [`docs/HOST_GUIDE.md`](docs/HOST_GUIDE.md) | First-run hosting setup, dashboard, invitations, members, configuration, backup, music bot |
| [`docs/CLIENT_GUIDE.md`](docs/CLIENT_GUIDE.md) | Sign-in, invitations, chat, voice, screen share, files, reconnection troubleshooting |
| [`docs/NETWORK_GUIDE.md`](docs/NETWORK_GUIDE.md) | Firewall, port forwarding, CGNAT, DNS/TLS certificates, DTLS-SRTP, optional TURN |
| [`docs/RELEASE_REQUIREMENTS.md`](docs/RELEASE_REQUIREMENTS.md) | Packaging and edition separation rules |
| [`docs/CUSTOM_EMOJIS.md`](docs/CUSTOM_EMOJIS.md) | Server emoji upload, permissions, storage, API |
| [`docs/GIF_MESSAGING.md`](docs/GIF_MESSAGING.md) | GIF picker, provider configuration, rendering, limits |
| [`docs/MENTIONS_AND_TYPING.md`](docs/MENTIONS_AND_TYPING.md) | Mention syntax, autocomplete, typing indicators |
| [`docs/SOUND_NOTIFICATIONS.md`](docs/SOUND_NOTIFICATIONS.md) | Notification sounds, preferences, Do Not Disturb |
| [`docs/VOICE_ACTIVITY.md`](docs/VOICE_ACTIVITY.md) | Voice activity, presence events, room notices |

## Security and repository hygiene

- Keep private keys, certificates, API tokens, `.env` files, signing keystores, production
  databases, logs, backups, and server configuration out of Git. `.gitignore` excludes these by
  default; local runtime data lives under `%APPDATA%`, not in this repository.
- Test passwords, invite codes, and tokens in `e2e/` and `src-tauri/tests/` are synthetic fixtures
  for ephemeral loopback servers.
- Generated build outputs, installers, local verification screenshots/reports, and development
  session transcripts are intentionally not versioned.
