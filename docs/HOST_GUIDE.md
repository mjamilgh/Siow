# Siow — Host Mode Guide (Server Edition)

This guide is for the person who installs **Siow Server Edition** and hosts the server on their own
Windows computer. The host has all client features too: you can chat, join voice, share your screen and
send files while the server is running.

> Up to **5 accounts** can exist on one Siow server (the host counts as one).

## 1. Transport security in one minute

- Everything between Siow clients and the server — sign-in, sessions, messages, files, heartbeat, voice
  and screen-share signaling — uses **HTTPS and WSS on one TCP port** (default **8787**). The official
  hosted deployment is **`https://didayaa.cv:8787`** (see [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md) §4.1).
- The embedded server refuses to start without valid certificates when it listens on anything other than
  loopback (`0.0.0.0`). There is **no plaintext fallback** for network binds.
- Plain HTTP/WS is allowed **only** when *Listen on* is set to **This computer only (127.0.0.1)** — a local
  development/test mode with an explicit acknowledgement.
- The TLS configuration prefers **TLS 1.3** and keeps **TLS 1.2** as the compatibility floor. ALPN is
  restricted to `http/1.1`; TLS early data (0-RTT) is not enabled.
- Certificates must be valid (not expired, not yet valid), contain a DNS or IP subjectAltName, match the
  private key, and be **trusted by the computers that connect**. Clients validate against the operating
  system trust store and have no bypass option. Self-signed certificates work for the host's own app
  (see below) but are rejected by ordinary remote clients.
- The host app's own window connects to `https://127.0.0.1:<port>` (and `wss://127.0.0.1:<port>/ws`).
  Because that loopback address does not match a public domain certificate, the Server Edition pins its
  WebView2 to the **exact active leaf certificate** of its own running server. This pin applies only to
  the host's embedded window; it never affects remote clients or browsers.

See [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md) for obtaining a certificate (domain + ACME client or a
TLS-terminating reverse proxy) and for the public-IP vs. domain details.

## 2. First-run setup

1. Install and open **Siow Server** (`Siow-Server-Setup-x64.exe`).
2. On the welcome screen choose **Host a server → Set up my server**.
3. Fill in the setup form:

   | Field | Notes |
   | --- | --- |
   | Server name | 1–48 characters, shown to everybody (default `Siow`) |
   | Your display name | 1–32 characters, shown in chat and voice |
   | Username | 3–24 characters: letters, digits, `.`, `_`, `-` (this is the owner account) |
   | Password / Confirm password | At least 8 characters |
   | Port | Default **8787**. One TCP port serves the HTTPS API, WSS messaging/signaling and files. Valid range 1024–65535. |
   | Listen on | **All network interfaces (`0.0.0.0`)** by default so friends can connect — this **requires certificates**. Choose *This computer only (127.0.0.1)* for local development/tests. |
   | Maximum attachment size (MB) | 1–4096, default 100 |
   | Certificate file (`.pem` / `.crt`) | PEM certificate (or full chain) for the domain name friends use. Read in place — never copied or logged. |
   | Private key file (`.pem` / `.key`) | Unencrypted PEM private key matching the certificate (PKCS#1, PKCS#8 or SEC1; exactly one key). Never copied, logged or returned to clients. |
   | Confirmation checkbox | Required when certificates are set: *I confirm the certificate is publicly trusted and matches the address friends will use*. |
   | Start the server automatically when Siow opens | Enabled by default |

4. **Plain HTTP (loopback only)**: if you leave the certificate fields empty, you may only choose
   *This computer only (127.0.0.1)* and tick *I understand and allow plain HTTP only on 127.0.0.1 for
   local development/testing*. Without HTTPS, messages and files are **not encrypted in transit**; this
   mode exists for local development and automated tests only. The server itself rejects plaintext on any
   non-loopback address.
5. Click **Create & start server**. Siow validates the TLS material (if provided), creates the SQLite
   database and starts listening on the chosen port, signs you in as the owner and opens the server. If
   the certificate is invalid, expired, not yet valid, has no subjectAltName, does not match the key or
   cannot be parsed, startup fails with a TLS error and the server does **not** fall back to HTTP.

Everything is stored on this computer (see *Data & backup* below). No cloud account, VPS or paid service
is used by Siow itself. A publicly trusted certificate normally requires a domain name that you control
(see [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md)).

## 3. Host Dashboard

Open the **Host Dashboard** from the server icon in the sidebar header or the user bar at the bottom of
the sidebar (only the host's own session sees it).

- **Status card** — running/stopped, server name, **TCP port 8787** pill, transport badge
  (**HTTPS/WSS enabled** or **Plain HTTP on 127.0.0.1 only**) and **Start server / Stop server / Refresh**
  buttons. Stopping the server disconnects everybody; messages, files and accounts stay on disk. Start it
  again with **Start server** (this is also how configuration changes are applied).
- **Stats** — uptime, online now, total members (out of 5) and people in voice.
- **Addresses** — local (`https://127.0.0.1:8787` when TLS is enabled), LAN (`https://<lan-ip>:8787`,
  e.g. `https://192.168.1.20:8787` — remote/LAN clients still need a certificate whose SAN matches the
  address they type), optional Tailscale/overlay address, and the other addresses reported by the server.
  Use the copy button to copy the address for diagnostics, for the Server Edition's *Connect to a server*
  screen, or for sharing with another host. (The **Client Edition** connects automatically to its
  configured server endpoint, so its users never type an address.)
- **Network diagnostics** (while running) — **Run diagnostics** checks:
  - local TCP listening and, when TLS is enabled, a real local TLS handshake + HTTPS `/api/health`
    request, plus the **HTTPS / WSS transport** panel described below;
  - each LAN interface address (TCP reachable);
  - Windows Firewall rule presence for **`Siow Server (TCP 8787)`** (or your custom port), with a
    **Create firewall rule** button. Windows shows a UAC prompt; the rule opens inbound TCP 8787 only.
    By default the rule covers the *Private* and *Domain* profiles; tick *Also allow on Public networks*
    only if you really use a public network profile;
  - active Windows network profiles and a warning if a profile is Public;
  - your public IP address (**Check public IP**) with a CGNAT hint: compare it with the WAN address in
    your router's admin page. If they differ, your ISP uses CGNAT and classic port forwarding will not
    work — see [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md);
  - Note: Siow can verify this computer, your LAN and local listening state. **Remote reachability from
    the internet and public certificate trust on remote machines are not verified from the host
    computer** — a friend on another network must test it.
- **HTTPS / WSS transport panel** (when TLS is enabled):
  - **Probe result** — "TLS handshake and local health check on port N passed" followed by either
    "Certificate validates against the OS trust store (server name …)" or "TLS handshake works, but the
    chain only validates against itself — not the OS trust store". The second line means remote clients
    will reject the certificate (self-signed/private CA not installed on clients, or the chain is
    incomplete). The probe uses the certificate's first SAN as the TLS server name and connects locally;
    it does not prove external reachability.
  - **Certificate** — subject, issuer, valid-until date, SANs (DNS names and IP addresses), status
    (days remaining / renewal due / expired) and **Client trust** (whether the served chain validates
    against the OS trust store under rustls' webpki rules).
  - **TLS protocols** — `TLS 1.3 – TLS 1.2`.
  - **Private key file** — whether permissions are restricted (best-effort ACL check on Windows via
    `icacls`; on Unix, group/other permission bits are rejected at startup). The key file path itself is
    not shown in diagnostics, logs or any client API.
  - **Hot reload** — reload count, **Reload certificates** button, last reload error (if any), and the
    renewal note. Renewal threshold is shown as *Renewal is due soon* when fewer than 14 days remain
    (for short-lived certificates, one third of their own lifetime is used instead).
- **Certificate renewal (no restart needed)**: replace the certificate and key files **in place** (same
  paths) using your ACME client or manual process. Siow checks the two files every **30 seconds**
  (length + modification time), validates the new pair fully, and hot-reloads it into the running
  listener without dropping connections. A broken, mismatched or expired renewal is rejected and the
  previous, known-good certificate stays active; the failure appears in the panel as *Last reload
  failed* and in the host log. You can also click **Reload certificates** to apply a change immediately.
  For the official `didayaa.cv` deployment, renewal is automated by the scheduled task
  **`Siow ACME Certificate Renewal`** (see [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md) §4.1); it writes the
  renewed PEM files to the same paths under `%APPDATA%\com.siow.server\acme\lego\certificates\`, which
  Siow hot-reloads within 30 seconds.
- **Server configuration** — edit server name, port, maximum attachment size, listen address
  (`0.0.0.0` / `127.0.0.1`), the **certificate / private key file paths** (PEM), and the music bot
  settings (**Maximum concurrent music sessions**, **Plain HTTP music host exceptions**, optional
  **Jamendo client ID** — see §8). Both TLS paths must be provided together or left both empty;
  listening on all interfaces without certificates is refused when saving. **Save configuration** stores
  the settings; **stop and start the server** to apply them (music settings also take effect on the next
  server start). This is how an existing server (including one migrated from an older plaintext
  configuration) gets HTTPS without recreating accounts or data.
- **Router port forwarding** — built-in step-by-step instructions for forwarding **only TCP 8787** to this
  computer. No other router ports are required for chat, voice or screen sharing: WebRTC media is
  peer-to-peer and needs no inbound router ports. The optional coturn relay paragraph lists coturn's own
  ports (UDP/TCP 3478 and the relay range you configure, e.g. UDP 49160–49200) **only if you deliberately
  run coturn**.
- **CGNAT and restrictive ISPs** — explains the CGNAT situation and overlay/reverse-proxy options.
- **Invitation codes** — create single-use 8-character codes with **New invite code**. Copy a code and send it
  privately to one friend. Each code creates exactly one account; a failed registration does not consume the
  code. Revoke unused codes at any time.
- **Members (n/5)** — list of accounts with owner badge and online status.
- **Data folder** — shows the server data directory and has **Open data folder**.

### Upgrading an older host configuration

Existing databases, accounts, Argon2 password hashes, sessions, invitations, messages and files are kept
unchanged. On first start after the upgrade:

- If the old configuration listened on all interfaces **without** certificates, Siow moves the listen
  address to `127.0.0.1` so the server is not exposed in plaintext. Add certificate and key paths in
  **Host Dashboard → Server configuration**, save, stop and start the server, and switch *Listen on* back
  to all interfaces when the certificate is ready.
- Old stored remote `http://` endpoints are rewritten to `https://`. On Client Edition, a saved session
  for the retired official bare-IP endpoint (`https://2.180.49.141:8787`, or a stored `http://` variant
  of it) is migrated to `https://didayaa.cv:8787` while keeping the session, user data and preferences;
  custom endpoints, other ports/paths and loopback values are not changed.

## 4. Inviting friends

1. Friends install **Siow Client Edition** (`Siow-Client-Setup-x64.exe`). It connects automatically
   over HTTPS/WSS to its configured Siow server endpoint — there is no address or port to type.
2. Give each friend a fresh **invitation code** from the Host Dashboard (**Invitation codes → New
   invite code**). Ask them to open **Register with invite**, enter the code, choose a display name,
   username and password, and click **Create account & connect**.
3. The Client Edition validates the server certificate against the Windows trust store, connects on its
   own and shows the server name and member count (e.g. *Connected to Siow · 1/5*). If the certificate is
   invalid/expired/untrusted or does not match the server name, or the server is unreachable, the friend
   sees the minimal *Can't connect right now* card with **Retry** while the app keeps retrying
   automatically — no certificate bypass is offered. If the server is full (5/5) the register tab shows a
   notice and new registrations are rejected by the server.

Friends using the **Client Edition** connect automatically to whatever server endpoint their Client
build is configured for. The official Client build targets the official Siow server endpoint
(`https://didayaa.cv:8787` by default, set at build time with `VITE_SIOW_SERVER_URL`). For a custom
server, the endpoint can be overridden internally via the `SIOW_CLIENT_ENDPOINT` environment variable or
`%APPDATA%\com.siow.client\endpoint.txt` on the friend's computer — it must be `https://` for any remote
host (plain `http://` is accepted only for loopback tests) — see [`CLIENT_GUIDE.md`](CLIENT_GUIDE.md)
(Advanced / deployment notes). The Server Edition also keeps a manual **Join a friend → Connect to a
server** flow; remote addresses entered there require `https://` as well.

## 5. Hosting and participating at the same time

- The host session behaves like any other client: text channels (`#general`, …), voice channel (`Lounge`),
  file uploads, screen sharing. Hosting is indicated by the *Hosting* badge in the sidebar.
- **Voice & Video quality** (**Settings → Voice & Network → Voice & Video**) works identically while
  hosting: voice profiles (**Low bandwidth** 24 kbps mono + DTX, **Balanced** 48 kbps mono, **High
  quality** 96 kbps stereo; all with Opus FEC) and screen-share quality (**480p / 720p / 1080p /
  Source**, **15 / 30 / 60 FPS**, **Low / Balanced / High / Custom** 300–12000 kbps; default 720p,
  30 FPS, Balanced). Preferences are per-user and stored locally in
  `%APPDATA%\com.siow.server\settings.json` under `mediaQuality` — they are **not** part of the server
  configuration and are never applied to other members. While sharing, click the quality pill in the
  share panel to adjust live and see the actual applied capture quality; voice changes apply live when
  the call can renegotiate, otherwise from your next voice connection. See
  [`CLIENT_GUIDE.md`](CLIENT_GUIDE.md) for the full behaviour and notices.
- **Voice / screen-share media encryption**: media is sent directly between participants with WebRTC
  **DTLS-SRTP**; the server carries signaling only and never receives media keys. The voice room shows a
  per-peer badge — *Media encrypted (DTLS-SRTP)* with the negotiated DTLS version/cipher and SRTP cipher
  when the transport reports `dtlsState = connected` and an active SRTP cipher — or a verifying /
  unverified / unavailable state.
- **Sign out / disconnect** from the sidebar or **Settings → Sign out**:
  - As the host this stops the server and returns to the welcome screen; data, accounts and the host
    configuration stay. Start hosting again from the welcome card (**Start your server**) with your owner
    password.
- **Auto-start**: if enabled, opening Siow starts the server automatically and resumes your host session.
- If the server is stopped or crashes, clients show an offline/reconnecting banner and automatically
  reconnect when the server is back (Siow retries with increasing delays; *Reconnect now* tries
  immediately). The sidebar connection pill shows **Reconnecting...** and `-- ms` during the outage and
  returns to a live `NN ms` value once the connection is restored.

## 6. Data & backup

| Path | Contents |
| --- | --- |
| `%APPDATA%\com.siow.server\settings.json` | App preferences (language, audio devices, **Voice & Video quality**), saved host configuration (server name, port, bind address, max upload, TLS certificate/key file paths, owner username), optional saved host session |
| `%APPDATA%\com.siow.server\server\siow.db` | SQLite database: users (Argon2 password hashes), channels, messages, invitations, sessions |
| `%APPDATA%\com.siow.server\server\files\` | Uploaded attachments |

The music bot keeps its sessions, queues, search contexts and decoded audio **in memory only**: no
audio or media is written to disk or logs. The text replies to music commands are ordinary chat
messages persisted in `siow.db` and authored by the synthetic bot account **Siow Music** (user id
`siow-music-bot`, username `siow_music`); the commands users type are not stored as chat. Music
settings (`maxMusicSessions`, `musicAllowHttpHosts`, `jamendoClientId`) are stored in `settings.json`
with the rest of the host configuration; the Jamendo client ID is kept host-side and is never sent to
clients.

Certificate and key files stay at the paths you chose; Siow reads them in place and never copies the
private key into its data folder, logs or backups. Back up those files with your ACME client or secret
store separately.

To back up: stop the server (or the whole app) and copy `%APPDATA%\com.siow.server` to a safe place.
To restore or move the server to another computer: install Siow Server Edition there, close it, copy the
folder to the same `%APPDATA%\com.siow.server` location, make sure the certificate/key files exist at the
configured paths, then start Siow. Upgrades and uninstalls keep this folder unless you explicitly ask to
delete app data (see [`INSTALL_GUIDE.md`](INSTALL_GUIDE.md)).

## 7. Security notes

- Passwords are hashed with Argon2; login and registration are rate-limited. Invitations are single-use.
- Remote traffic is TLS-only: HTTPS for REST/auth/files/heartbeat, WSS for messaging and WebRTC
  signaling. Security headers include HSTS (when TLS is enabled), `X-Content-Type-Options: nosniff`,
  `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, a restrictive `Permissions-Policy`, a default
  `Content-Security-Policy` and `Cache-Control: no-store`.
- Clients trust the operating system certificate store and reject invalid, expired, untrusted or
  hostname-mismatched certificates; there is no “ignore certificate” option. Only the host app's own
  WebView2 window has the narrowly scoped exact-certificate pin for its own loopback listener.
- Messages and files are stored on the host computer and are readable by the host; TLS protects them in
  transit, not from the server operator. Voice and screen media are DTLS-SRTP-encrypted between
  participants.
- Plain HTTP/WS exists only for loopback (`127.0.0.1` / `localhost` / `::1`) development and tests.
- The music bot makes outbound HTTPS requests from the host computer to its catalog providers
  (Internet Archive, Wikimedia Commons, optional Jamendo), to Radio Browser for `/radio`, and to the
  audio/radio URLs users request (plain HTTP only for hostnames you explicitly allowlist). Private,
  loopback, link-local and reserved addresses are always blocked after DNS resolution and on every
  redirect hop. Music commands, discovery searches and audio fetches are rate-limited server-side.
- Only expose the single Siow TCP port (8787 by default). Do not forward other ports unless you
  intentionally operate an optional TURN (coturn) relay. See [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md).

## 8. Music bot (`Siow Music`)

Siow includes a command-driven, server-hosted music bot. Users type **slash commands in chat**
(`/help`, `/search`, `/play`, `/radio`, `/queue`, `/pause`, …) and the bot answers with chat messages
and plays audio into a voice channel. It is not a fake/visual-only participant: the server itself is a
real WebRTC audio endpoint, and every listener receives a normal Opus audio track in the voice room.

- **Commands are not chat.** A slash-prefixed message is sent over the WebSocket as `music.command` and
  is never stored or broadcast as user chat. Every answer is posted by the synthetic **Siow Music** bot
  (`siow-music-bot`, username `siow_music`, not a database account) as a normal persisted chat message
  with a **Bot** badge (`data-bot="true"`), localized in English (LTR) or Persian (RTL) according to
  the requesting client's language. Parsing/validation errors are bot replies; rate-limit rejections are
  returned to the requesting client as a WebSocket error instead.
- **No panel is required.** There is no separate Music panel; command replies, the shared queue,
  playback state, the **Siow Music** voice tile and live radio titles are synchronized to every client
  viewing the channel through the WebSocket state/events, with a REST mirror at
  `GET/POST /api/channels/{id}/music`. The bot tile is shown inside the voice room while a session
  exists.

### How it works

- While a music session is active, the server adds the synthetic participant **Siow Music** to the
  voice-room snapshot. Each listener's browser opens a regular WebRTC peer connection to it (the browser
  stays the offerer; the server answers through the existing signaling WebSocket) and receives **one
  Opus 48 kHz / 20 ms stereo track** over DTLS-SRTP. No inbound router port or firewall rule is opened;
  the bot peer currently uses host ICE candidates only, so listeners separated from the host by
  NAT/firewall may not receive bot audio until server-side TURN/ICE configuration is added. Voice and
  screen sharing between people still uses the optional TURN relay as before.
- The server fetches provider API responses and audio itself (`reqwest`) through a validating DNS
  resolver with per-hop redirect checks, decodes the audio in pure Rust (`symphonia` for MP3,
  AAC/ADTS/MP4, Ogg Vorbis, FLAC and WAV; Ogg Opus packets are demuxed/depacketized with `ogg`) and
  sends real-time paced Opus frames from bounded buffers. No FFmpeg or other external program is
  required, no host microphone/speaker is captured, and **no new inbound port** is opened. Live
  Icecast/Shoutcast streams provide ICY titles; titles, artists and cover art are read from file tags.
- Media for the bot is generated by the server (unlike human-to-human calls, which stay peer-to-peer).
  The server never records or stores audio; sessions, queues and search contexts live in memory only.
  Bot replies are ordinary chat messages and are therefore part of chat history.
- **Sessions:** one session per voice channel, at most 2 concurrent sessions server-wide by default
  (configurable 1–8). A session starts when someone plays, queues, or runs `/join`, and ends on `/stop`
  or `/leave`, when the voice channel is deleted, or when the server stops; the bot leaves the room
  automatically. The shared queue holds up to **50** tracks, duplicate URLs are rejected, finite tracks
  auto-advance, and live radio never auto-advances.

### Commands

Commands are case-insensitive, must start with `/`, are limited to 2200 characters (search/radio
queries 200 characters), and reject control characters. Persian/Arabic-Indic digits are accepted as
numbers (`/play ۲` = `/play 2`). Type them in any text channel where you can use music while you are
in a voice channel.

| Command | Aliases | What it does |
| --- | --- | --- |
| `/help` | `/h`, `/commands` | List every command and the licensing note |
| `/search <text>` | `/find` | Search the online catalogs and list numbered, playable, licensed results without playing |
| `/play <song or artist>` | `/p` | Search online catalogs: one match plays immediately in your voice channel (or is listed if no voice target exists); several matches are listed for `/play <number>` |
| `/play <number>` | `/p` | Play/queue the numbered result from **your** last `/search` or `/radio` list in this channel |
| `/play <URL>` | `/p` | Play or queue a direct audio file or radio stream URL |
| `/radio <station or query>` | `/station` | Search public internet radio stations (one match plays immediately if a voice target exists, otherwise numbered list) |
| `/queue` | `/q` | Show the current track and the waiting queue with numbers |
| `/nowplaying` | `/np` | Show the current track, provider and license, status and queue summary |
| `/pause`, `/resume` | `/unpause` | Pause or resume the current track |
| `/skip` | `/next` | Skip to the next queued track |
| `/stop` | — | Stop playback, clear the queue, end the session and remove the bot from voice |
| `/leave` | — | Make the bot leave the voice channel and end the session |
| `/clear` | — | Clear the waiting queue (current track keeps playing) |
| `/remove <number>` | `/rm` | Remove a waiting track by its `/queue` number |
| `/volume <0-100>` | `/vol` | Set the shared playback volume (applied before Opus encoding) |
| `/shuffle` | `/sh` | Toggle shuffle for the queue; `/shuffle on` / `/shuffle off` also accepted |
| `/repeat <off\|one\|all>` | `/loop` | Set the repeat mode |
| `/join` | — | Bring Siow Music into your voice channel (idle) |

**Target voice channel:** the bot uses the voice channel you are currently connected to. If you are
not in voice, it falls back to the origin channel when that is a usable voice channel, or to an active
session room you can access. Every voice target must be a voice channel you can view and where you have
**Use music**. Otherwise the bot replies that you must join a voice channel first.

**Search contexts:** search and radio results are stored in memory per user + origin channel, capped at
512 contexts (oldest evicted), and expire after **5 minutes**. `/play <number>` only sees the results
shown in that user's last list in that channel (the displayed prefix), so another user or channel cannot
select your result index. An empty search does not overwrite stored results. Ending the session with
`/stop` or `/leave`, deleting the channel, or restarting the server also clears the channel's stored
results.

### Discovery, providers and licensing

Online discovery (`/search`, `/play <query>`, `/radio`) runs on the server against these providers:

| Provider | Endpoint | Notes |
| --- | --- | --- |
| **Internet Archive** | `archive.org` Advanced Search + item metadata | Default enabled; catalog audio only |
| **Wikimedia Commons** | `commons.wikimedia.org` MediaWiki API | Default enabled; audio files with explicit licenses |
| **Jamendo** | `api.jamendo.com` | **Only** when the host configures a Jamendo client ID; empty disables it |
| **Radio Browser** | `de1.api.radio-browser.info` | `/radio` only; public station directory |

- Results are interleaved across providers (at most 5 per provider, at most 12 total), de-duplicated by
  URL, and ordered deterministically. A failing provider is isolated; if every provider fails the bot
  says discovery is unavailable (direct URLs and radio still work), and if nothing playable is found it
  says so.
- **Licensing policy:** catalog audio is offered only when its license explicitly classifies as
  **Public Domain**, **CC0 1.0**, **CC BY** or **CC BY-SA**. Non-commercial (NC), no-derivatives (ND)
  and unknown licenses are filtered out. Search results show `Provider: … · License: … (verified) (url)
  · Playable: yes`.
- **Unverified sources:** direct user-supplied URLs are labeled `User-supplied URL — license not
  verified by Siow`, and Radio Browser stations are labeled `Public internet radio stream — license not
  verified by Siow`. Only stream the latter where you have the right to do so.
- **Radio filters:** stations using HLS, failing the directory's last-check status, or using codecs
  other than MP3, AAC, AAC+, Ogg, Opus or FLAC are filtered out; the stream URL must also pass the URL
  policy below.

### Supported audio sources

| Source | Supported |
| --- | --- |
| Direct audio URLs: MP3, AAC (ADTS/MP4), Ogg Vorbis, Ogg Opus, FLAC, WAV over HTTPS (plain HTTP only for owner-allowlisted hostnames) | Yes — finite tracks, auto-advance when finished |
| Icecast / Shoutcast-compatible internet radio streams (MP3, AAC, Ogg, Opus, FLAC) with optional ICY metadata | Yes — shown as **Radio stream** with a **LIVE** badge and live “Artist - Title” updates |
| Licensed catalog audio discovered via `/search`, `/play <query>`, `/radio` | Yes — Internet Archive, Wikimedia Commons, optional Jamendo, Radio Browser |
| Web pages, YouTube, Spotify, SoundCloud, playlists, HLS/`.m3u8` or DRM streams | **No** — only direct audio URLs / stream endpoints and provider results are fetched |
| Local files on the server or client computer | **No** — URLs only; private/loopback addresses are blocked |

### Permissions and rate limits

| Permission | Default roles | Meaning |
| --- | --- | --- |
| **Use music** (`use_music`) | Owner, Administrator, Moderator, Member | Required to send music commands in a channel (origin channel must be visible and allow it) and to target a voice channel with the bot; all standard commands and controls need only this permission |
| **Manage music playback** (`manage_music`) | Owner, Administrator, Moderator | Retained configurable channel permission for administrative integrations; ordinary chat commands and controls do **not** require it |

Both permissions support per-channel **allow / deny / inherit** overrides in the Host Dashboard
(Channel permissions). Denying **Use music** disables music commands for that channel. Existing
installations are migrated automatically when the server starts: the permissions are added to the
default role mapping (additive, backward compatible; existing channels, messages, accounts and
overrides are untouched).

Server-side rate limits (never weakened for tests):

- Per WebSocket connection: `music.*` bucket **60 messages / 10 s**.
- Commands: **20 / 10 s per user** and **40 / 10 s per channel**.
- Search-triggering commands (`/search`, `/radio`, `/play <query>`): **8 / 30 s per user** and
  **16 / 30 s per channel**. Exceeding this returns a WebSocket `rate_limited` error to the client
  instead of a bot chat message.

### URL, security and resource safety

- **HTTPS only by default.** Plain `http://` URLs are rejected. If a legal radio station or audio host
  only serves `http://`, the owner can explicitly allowlist that exact hostname (see below).
- **Private networks are always blocked** after DNS resolution and on every redirect hop: loopback,
  private, link-local, carrier-grade NAT, multicast, broadcast, unspecified and other reserved ranges
  are refused (SSRF protection), including numeric/hex IP tricks and userinfo/credential URLs.
- Redirects are re-validated per hop, limited to 5 hops; URLs are limited to 2048 characters.
  Connections time out after 10 s, reads after 12 s (test-only flag can shorten this), provider
  requests time out after `min(read timeout, 8 s)` and provider JSON responses are capped at 512 KiB.
  Finite tracks are capped at 256 MiB. Ogg/MP3/AAC/WAV etc. are content-sniffed and validated; invalid
  or corrupted audio produces a localized bot error and does not start playback.
- Commands are parsed and permission-checked on the server; reply texts are capped at 3800 characters
  and built from fixed English/Persian templates. Errors (not found, unsupported content type,
  unsupported format/codec, invalid/corrupt audio, blocked host/address, insecure scheme, decode
  failure, queue full, duplicates, no session, no/expired search results) are posted as bot chat
  messages, and sessions clean up safely.
- All channel permission checks and rate limits happen on the server; the client composer only
  prevents obviously invalid input (overlong command, missing **Use music**).

### Server settings

In **Host Dashboard → Server configuration** (changes take effect the next time the server starts):

- **Maximum concurrent music sessions (1–8)**: at most this many voice channels can have an active
  music session at once (default **2**; one session per voice channel). Flag:
  `--music-max-sessions <1-8>` for `siow-server.exe`.
- **Plain HTTP music host exceptions**: an optional owner-managed list of hostnames (one per line,
  hostname only — no scheme, port, path or credentials) for which `http://` URLs are allowed. Leave
  empty to require HTTPS for everything. These hosts are fetched unencrypted, so audio, stream and
  metadata are exposed on your network; private/loopback addresses remain blocked. Flag: repeated
  `--music-allow-http-host <host>`.
- **Jamendo client ID** (optional, 1–128 characters `[A-Za-z0-9._-]`): enables the Jamendo catalog
  provider. The value is kept host-side, is never sent to clients or written to bot replies, and
  clearing the field disables Jamendo. Flag: `--jamendo-client-id <id>`.

`siow-server.exe` validates these flags and exits with status 2 on invalid values. Music sessions,
queues, search contexts and audio are in memory only; see §6 for data stored on disk.

### Troubleshooting

| Symptom | What to check |
| --- | --- |
| Typing `/…` and Enter does nothing / composer refuses the command | You need channel access and **Use music** in the channel where you type. Commands longer than 2200 characters are rejected. Check role/channel permissions with the host. |
| "Join a voice channel first…" | Join a voice channel before running playback commands, or use a channel/voice room you can access with **Use music**. |
| Nothing audible although the bot replies "Now playing" | Join the voice channel, check you are not deafened and check your output device in Settings → Voice & Network. The bot peer uses host ICE candidates only, so listeners behind NAT/firewall may need a TURN/network fix on the host side. |
| "You are using music commands too quickly" / rate-limit error | Wait a few seconds (commands: 20/10 s) or 30 s for searches; rate limits are enforced server-side. |
| "Online music discovery is unavailable right now…" | All catalog providers failed or timed out; retry later, or use `/play <direct audio URL>` / `/radio <station>`. |
| No results from `/search` or `/radio` | Only public-domain, CC0, CC BY and CC BY-SA catalog audio is offered; try a different query, a direct URL, or `--jamendo-client-id` if you expect Jamendo results. |
| "Those search results have expired" / "There are no active search results for this channel" | Results last 5 minutes and belong to the user + channel that ran the search; run `/search` again. `/stop` and `/leave` also clear stored results. |
| "That track is already playing or in the queue" / "The queue is full (maximum 50 tracks)" | Use `/queue`, `/remove <n>` or `/clear` before adding more. |
| "There is no active music session in that voice channel" | Nothing is playing/joined there; start with `/play` or `/join`. |
| "The server has reached its limit of concurrent music sessions" | Another voice channel is already using a session; `/stop` it, or raise the limit in the Host Dashboard (restart required). |
| "This link uses plain HTTP…" | Use an `https://` URL, or ask the host to allowlist the station hostname (see above). |
| "This host is blocked…" / "This address points to a private…" | The URL points to a local/private address or contains credentials. Use a public HTTPS URL. |
| "The audio source was not found" / "did not return a supported audio stream" | The link is a web page or returned 404/HTML — use the direct audio file or stream URL. |
| "This audio format or codec is not supported" / "invalid or malformed" | Use MP3, AAC (ADTS/MP4), Ogg Vorbis/Opus, FLAC or WAV. HLS/`.m3u8`, DRM, YouTube/Spotify/SoundCloud and web pages are not supported. |
| Persian replies show left-to-right or English replies right-to-left | The bot replies in the language of the requesting client; switch the client language in Settings → General (Persian RTL / English LTR). Bot messages use `dir="auto"`. |
