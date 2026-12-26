# Siow — Client Guide (Siow Client Edition)

This guide is for friends joining Siow. **Siow Client Edition** (`Siow-Client-Setup-x64.exe`)
contains only the client. Hosting, the Host Dashboard, server configuration and administration are
not part of this edition.

The Client Edition connects **automatically** to its configured Siow server. There is no server
address, host or port to type, and the connection address is never displayed in the app.

## 1. Install and sign in

1. Install and open **Siow Client**. The interface starts in Persian (right-to-left); use the
   **فارسی / English** buttons at the top of the window to switch language at any time.
2. The app connects by itself: the **Welcome to Siow** screen shows a short **Connecting to Siow...**
   card, then the sign-in form once the server answers. The form has a chip with the server name
   and member count (for example *Connected to Siow · 1/5*, with Persian digits in Persian).
   - If the server cannot be reached, a small **Can't connect right now** card appears with a
     **Retry** button. Siow keeps retrying automatically in the background (with increasing delays
     and a little randomness) and opens the sign-in screen as soon as the server is reachable.
     No technical details are shown; diagnostics are written only to the local `client.log`.
   - The same card appears when the server's **HTTPS certificate cannot be trusted** (untrusted or
     self-signed, expired, or issued for a different address). Siow never offers to ignore a
     certificate problem — see [Connection security](#2-connection-security-https--wss).
3. **First time — register with an invitation code**: open the **Register with invite** tab, enter
   the 8-character single-use code from the host, choose a display name, a username (3–24
   characters: letters, digits, `.`, `_`, `-`) and a password (at least 8 characters), then click
   **Create account & connect**.
   - If the server already has 5 accounts, the register tab shows a notice that the server has
     reached its maximum number of members.
4. **Returning user**: open the **Sign in** tab, enter username and password and click **Sign in**.
   After the first successful sign-in, your username and session token are saved on this computer.
5. **Next launches**: Siow connects and signs you in automatically using the saved session. If the
   session has expired or was revoked on the server (for example after a long time away), the app
   returns to the sign-in screen with your username already filled in and shows *Your session has
   expired. Please sign in again.*

Your host creates invitation codes. If a code has expired or was already used, ask the host for a
new one.

## 2. Connection security (HTTPS + WSS)

Everything the Client Edition sends to the Siow server — sign-in, session tokens, messages, file
uploads and downloads, heartbeat, and voice / screen-share signaling — travels over **HTTPS and
WSS on one TCP port** (default **8787**). WebRTC voice and screen media do not pass through the
Siow server; they are encrypted separately between participants (see below).

- **Certificate validation against Windows:** the app validates the server certificate against the
  Windows certificate trust store and checks that it matches the server address. A valid,
  in-date certificate from a trusted authority (for example Let's Encrypt for the host's domain)
  connects normally. A self-signed or private-CA certificate is **rejected** unless its issuing CA
  has been installed in Windows' trust store on this computer. An expired, not-yet-valid or
  name-mismatched certificate is always rejected.
- **No bypass:** there is no "continue anyway", "ignore certificate" or trust-on-first-use option.
  If validation fails you see the ordinary **Can't connect right now** card, the app keeps
  retrying, and a diagnostic line is written to `client.log`. Ask the host to fix the certificate.
- **No plaintext, no downgrade:** remote servers must use `https://` / `wss://`. An address entered
  without a scheme (Server Edition's *Connect to a server* screen or an internal override) is
  treated as `https://`. Plain `http://` / `ws://` is accepted **only** for loopback
  (`127.0.0.1`, `localhost`, `::1`) development and automated tests. Redirects are refused, and
  the app blocks any attempt to bounce an HTTPS request or upload down to plaintext HTTP. Saved
  endpoints from older versions that used remote `http://` are upgraded to `https://` when loaded
  and are never contacted in plaintext. A saved session for the retired official bare-IP endpoint
  (`https://2.180.49.141:8787`, or a stored `http://` variant) is migrated to `https://didayaa.cv:8787`
  while keeping the session and user data.
- **Voice and screen media — DTLS-SRTP:** WebRTC audio and video are encrypted directly between
  participants with **DTLS-SRTP**. The server only relays call signaling and never receives media
  keys. The voice room shows a per-peer badge derived from the browser's real
  `RTCPeerConnection.getStats()`:
  - **Media encrypted (DTLS-SRTP)** — the transport reports `dtlsState = connected` together with
    an active SRTP cipher (the negotiated DTLS version/cipher and SRTP cipher are shown on hover).
  - **Verifying media encryption…** — the connection is still negotiating.
  - **Media encryption unverified** — stats do not prove an encrypted transport; treat the media
    as not verified.
  - **Media encryption status unavailable** — the browser did not return usable transport stats.
- **What is — and is not — end-to-end encrypted:**
  - **In transit to the server:** TLS protects messages, files, passwords and session tokens
    against anyone on the network path. The host's server decrypts them: messages and files are
    stored on the host computer and are readable by the host. This is transport encryption, **not**
    end-to-end encryption for chat or files.
  - **Media:** DTLS-SRTP encrypts voice and screen-share media between participants, so the server
    does not see or decrypt the media itself.
  - **STUN / TURN:** the default public STUN servers only help find a direct network path; TURN
    relays (if you configure one) forward the already-encrypted DTLS-SRTP packets and never see
    media keys or plaintext media. TURN control/login traffic uses `turn:` (plaintext) unless your
    host gives you a `turns:` (TLS) URL.
  - **On this computer:** `settings.json` (saved session and preferences) and `client.log` are
    ordinary local files protected by your Windows account, not extra application-level
    encryption.

## 3. Using the server

- **Connection status & live ping**: at the bottom of the channel sidebar, directly above the voice
  and user controls, a small pill shows the connection state and the current latency, for example
  **Connected · 12 ms**. The value is a live round-trip measurement over the authenticated
  WebSocket (WSS when the server uses HTTPS) heartbeat, updated about every 3 seconds:
  - **green** — below 100 ms
  - **yellow** — 100–200 ms
  - **red** — above 200 ms
  - **`-- ms`** (gray) — no measurement available yet, or the connection is down / reconnecting

  Hovering the pill explains that it is the connection round-trip (not voice-call media latency).
- **Automatic reconnection**: if the network drops or the host restarts the server, the app stays
  open and shows **Connection lost. Reconnecting...** with the attempt number and a **Reconnect now**
  button. The ping pill switches to `-- ms`. Siow reconnects automatically with increasing delays,
  restores presence, and messages you send while offline are delivered after reconnecting. If the
  server no longer accepts the saved session after repeated attempts, you are taken back to the
  sign-in screen to sign in again.
- **Text channels** (e.g. `#general`): click a channel and type in the composer. Messages are
  delivered in real time and stored on the host. Unread channels show a badge; the sender sees
  pending → delivered states and can retry a failed message. HTML is rendered as plain text
  (XSS-safe); extremely long messages are rejected.
- **Attachments**: use the attach button or drag files onto the chat. You can send images, videos
  and arbitrary files (up to 10 per message and the host's size limit, default 100 MB). Uploads show
  progress; images open in a lightbox, videos play in the app, files download byte-exact.
- **Voice**: open the voice channel (e.g. `Lounge`) and click **Join**. Your microphone is only used
  while you are in a voice room. Buttons: **Mute**, **Deafen**, **Share** (screen), **Leave**.
  Speaking is shown by a green ring around avatars; muted/deafened states are visible to everyone in
  the room. Each remote peer tile shows the **DTLS-SRTP media encryption badge** described in
  section 2; the voice room note explains that media is encrypted between participants and the
  server relays signaling only.
- **Voice & Video quality** (**Settings → Voice & Network → Voice & Video**): choose how your own
  microphone and screen share are sent to the room. These preferences are stored only on this
  computer, never on the server, and never change anybody else's settings.
  - **Voice quality**: **Low bandwidth** (Opus 24 kbps, mono, DTX, FEC), **Balanced** (48 kbps, mono,
    FEC; default) or **High quality** (96 kbps, stereo, FEC). Changing the profile during a call updates
    the microphone bitrate immediately and renegotiates Opus on the existing call when supported; if
    that cannot complete, the panel says so and the choice applies the next time you join voice.
  - **Screen share quality**: resolution **480p** (854×480) / **720p** (1280×720) / **1080p**
    (1920×1080) / **Source**, frame rate **15 / 30 / 60 FPS**, and preset **Low** (0.8 Mbps) /
    **Balanced** (2.5 Mbps; default) / **High** (6 Mbps) / **Custom** (300–12000 kbps bitrate). Defaults
    are **720p, 30 FPS, Balanced**; they apply the next time you start sharing.
  - **While sharing**: a compact pill in the share panel shows the quality actually being sent, for
    example `720p · 30 FPS`. Click it to open the same controls without leaving the share and adjust
    them live. Lowering resolution/FPS or changing bitrate/preset applies in place. Raising resolution
    or FPS above the current capture briefly restarts capture ("Restarting screen capture…") and swaps
    the stream without leaving the call. Some browsers/Windows versions require you to approve or pick
    the source again: the current share stays live and a **Pick source again** button / notice is
    shown. If your system or capture source cannot deliver the requested values, the pill and
    **Currently active** panel show the actual lower result. Only the sharer sees these controls;
    other participants simply receive the stream.
  - **Currently active** in *Settings → Voice & Network* shows what is applied to your current call
    and share, and whether a new voice profile is still applying or will be used next time you join.
- **Screen sharing**: while in voice click **Share** and pick a screen/window. One person shares at
  a time; when the sharer stops, somebody else can share. Everybody in the room sees the stream
  panel.
- **Music (`Siow Music` bot, slash commands)**: join a voice channel, then type slash commands in the
  message box of a text channel you can use — for example `/help`, `/search moonlight`, `/play solo`,
  `/play 2`, `/radio jazz`, `/play https://…`, `/queue`, `/nowplaying`, `/pause`, `/resume`, `/skip`,
  `/stop`, `/volume 80`, `/shuffle`, `/repeat all`, `/remove 2`, `/clear`, `/join`, `/leave`. As soon
  as your draft starts with `/`, the composer shows a **Siow Music command** banner and sends it to the
  bot instead of posting it as chat — commands never appear as user messages. The bot answers in chat:
  every reply is a persisted message from **Siow Music** with a **Bot** badge, written in the language
  of your client (Persian RTL or English LTR). To hear playback you must be in the voice channel: a
  **Siow Music** tile appears in the room and the bot sends real Opus audio over a normal DTLS-SRTP
  WebRTC connection to every listener (no extra port or setup needed on the local network; listeners
  separated from the host by NAT/firewall may not hear the bot yet). `/play <song or artist>` searches
  Internet Archive and Wikimedia Commons (plus Jamendo when the host configured it): a single match
  plays immediately, several matches are listed as numbered results that you choose with
  `/play <number>`. `/search <text>` only lists results, each with provider, verified license and
  duration — only public-domain, CC0, CC BY and CC BY-SA catalog audio is offered (NC/ND/unknown
  licenses are filtered out). `/radio <station>` lists or plays public Radio Browser stations (license
  not verified by Siow), and `/play <URL>` plays a direct audio file or stream URL (MP3, AAC, Ogg
  Vorbis/Opus, FLAC, WAV, Icecast/Shoutcast; license not verified). Numbered results belong only to you
  and the channel where you searched, expire after **5 minutes**, and are cleared by `/stop` or
  `/leave`; only the numbers shown in your last list can be selected. The shared queue holds up to 50
  tracks and rejects duplicates; finite tracks advance automatically, live radio keeps playing with a
  **LIVE** badge and live “Artist - Title” updates until stopped, `/stop` ends the session and removes
  the bot, and `/leave` makes it leave. All standard commands need only **Use music** permission in
  that channel — ordinary members can play, queue, change volume, pause/resume, skip, shuffle, repeat,
  remove and stop playback. Web pages, YouTube/Spotify/SoundCloud links and local files are not
  supported, and private/local network addresses are rejected. See [`HOST_GUIDE.md`](HOST_GUIDE.md) §8
  for the full command list, providers, licensing, host settings and limits.
- **Voice & Network settings** (**Settings → Voice & Network**): choose microphone and speakers,
  test your microphone level, and configure STUN/TURN servers. Defaults are the free public Google
  STUN servers (`stun.l.google.com:19302`, `stun1.l.google.com:19302`). Direct peer-to-peer
  connections are always tried first. TURN is optional and configured on each participant's device
  — if your host runs a coturn relay, ask them for the TURN URL (prefer a `turns:` URL when
  available), username and password. Changes apply the next time you join voice.
- **Settings → General**: interface language (Persian RTL default / English), account and
  connection status, data folder, and sign out (optionally **Sign out of this server?** confirms
  first). The server address is not shown in the Client Edition.

## 4. If you cannot connect

| Symptom | What to check |
| --- | --- |
| **Can't connect right now** card | Siow keeps retrying automatically; press **Retry** to try immediately. Check that this computer has internet access. If it still fails, the server may be temporarily offline — ask the host. |
| **Can't connect right now** while the host says the server is running | Almost always a **certificate** problem: the server's HTTPS certificate is self-signed/untrusted, expired, not yet valid, or issued for a different address than the one the app connects to. Siow rejects it by design and has no bypass. Ask the host to check the Host Dashboard's **HTTPS / WSS transport** panel and install a valid certificate that matches the server address. |
| **Can't connect right now** right after the host renewed the certificate | If the renewed certificate is valid and trusted, the app reconnects on its next retry. If it is untrusted or has the wrong name, the same card stays — the host must fix the certificate. |
| Server's address shows `https://` was added automatically, or a remote `http://` address is rejected | Remote servers must use HTTPS/WSS. Enter the host's address without `http://` (for example `chat.example.com` or `chat.example.com:8787`) or with `https://`; plain `http://` is only for localhost development and tests. |
| **Connection lost. Reconnecting...** banner while using the app | Usually a short network drop or a host restart. Wait for the automatic reconnect (or press **Reconnect now**). Chat history stays visible; the ping pill shows `-- ms` until the connection is back. |
| Back at the sign-in screen with *Your session has expired* | Your saved session is no longer valid on the server. Sign in again with your username and password. |
| Ping pill shows `-- ms` | No heartbeat response is available (connecting, reconnecting or server busy). If it persists while the connection is up, check your network. |
| "This server already has the maximum number of members" | The server already has 5 accounts. |
| Invitation code rejected | Codes are single-use and case-insensitive (they are stored upper-case); ask the host for a new code. |
| Voice connects but no audio / peer failed | Check Windows microphone permissions, select the right microphone in Settings, and ask the host about TURN if you are on restrictive networks (mobile hotspot, strict office Wi-Fi). |
| Voice badge shows **Verifying media encryption…** for a long time, or **Media encryption unverified** | The WebRTC encrypted transport has not been confirmed. Wait a few seconds; if it stays unverified, leave and rejoin voice, and check that your network/TURN relay allows UDP (or TURN over TLS). Do not treat the call as verified until the **Media encrypted (DTLS-SRTP)** badge appears. |
| Screen share button does nothing | Make sure you joined the voice room first, and that another member is not already sharing. |
| Screen share pill shows a lower resolution/FPS than selected | The display/source or browser cannot deliver that combination (for example a 1080p screen for a 1080p target, or a virtual display capped at 30 FPS). The pill shows what is actually being sent; the `Currently active` panel explains when the system capped it. |
| Share notice "Pick source again" | The browser blocked an automatic capture restart while you raised resolution or FPS. Your current share is still live; click **Pick source again** and approve/pick the source, or stop and start sharing. |
| Voice quality shows "Applies the next time you join voice" | Your current call could not be renegotiated (for example the other peer is still connecting). The call is not interrupted; the selected profile is used on your next voice connection. |
| Typing `/…` + Enter does nothing, or the composer rejects a command | You need access to that channel and **Use music** in it; commands longer than 2200 characters are rejected. Ask the host to check role/channel permissions. |
| Bot replies "Join a voice channel first…" or you hear no music | Join a voice channel first (and check you are not deafened and your output device is right in Settings → Voice & Network). The bot plays into the voice channel you are connected to. Listeners separated from the host by NAT/firewall may not receive bot audio yet. |
| Bot replies with an error (no results, "Online music discovery is unavailable right now…", 404, unsupported audio, blocked host/address, plain HTTP) | Only licensed catalog audio is offered; try another query, `/radio`, or a public `https://` direct audio/stream URL (MP3/AAC/Ogg/FLAC/WAV). For legal `http://` stations ask the host about the HTTP allowlist; Jamendo results require the host's Jamendo client ID. |
| "You are using music commands too quickly" / rate-limit message | Commands are limited to 20 per 10 s and searches to 8 per 30 s (per user; also per channel). Wait a moment and try again. |
| "Those search results have expired" / "There are no active search results for this channel" | Numbered results last 5 minutes, belong to your user + that channel, and are cleared by `/stop` or `/leave`. Run `/search <text>` again. |
| "That track is already playing or in the queue" / "The queue is full (maximum 50 tracks)" | Use `/queue` to see the list, `/remove <number>` or `/clear` to free space before adding more. |
| "There is no active music session in that voice channel" | Nothing is playing or joined there; start again with `/play …` or `/join`. |
| "The server has reached its limit of concurrent music sessions" | The host's server already runs the maximum number of music sessions; ask the host to stop one or raise the limit in the Host Dashboard (restart required). |
| Persian replies are LTR or English replies are RTL | The bot answers in the language of the requesting client. Switch the interface language in Settings → General (Persian RTL / English LTR); bot messages use `dir="auto"`. |

The host must keep the server running, reachable and configured with **HTTPS certificates** (Windows
Firewall and, for the public internet, router port forwarding and a certificate trusted by your
computer). See [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md) for the host-side setup.

### Advanced / deployment notes (not needed for ordinary use)

- **Local diagnostics**: connection failures, certificate rejections and automatic retry attempts
  are logged only to `%APPDATA%\com.siow.client\client.log`. They are never shown in the UI, and
  never contain passwords, session tokens or certificate private keys.
- **Internal server endpoint**: the Client Edition ships with the official server endpoint compiled
  in — **`https://didayaa.cv:8787`** by default (set at build time with the `VITE_SIOW_SERVER_URL`
  build variable, see `.env.client`). For a test or self-hosted deployment the endpoint can be
  overridden on a computer without rebuilding: set the `SIOW_CLIENT_ENDPOINT` environment variable
  or create `%APPDATA%\com.siow.client\endpoint.txt` containing one line
  (`https://host[:port]` or just `host[:port]` — a missing scheme means `https://`). Remote
  `http://` values are rejected; plain `http://127.0.0.1:<port>` / `http://localhost:<port>` is
  accepted only for local development and automated tests. An invalid override is ignored (with a
  line in `client.log`) and the built-in endpoint is used. This is internal configuration only —
  the Client Edition UI has no networking screens and never displays the endpoint. Legacy
  migration only matches the exact previous official endpoint (`https://2.180.49.141:8787`, or the
  same host/port/path stored as `http://`); custom endpoints, other ports/paths and loopback values
  are never rewritten.
- **Official endpoint certificate**: the official server is `didayaa.cv` (DNS A record
  `2.180.49.141`; no apex AAAA record), serving a publicly trusted Let's Encrypt certificate whose
  only subjectAltName is `DNS:didayaa.cv`. Connecting to `https://didayaa.cv:8787` therefore requires
  the host to serve that certificate and key on TCP 8787; `www.didayaa.cv` is not part of the
  official endpoint or the certificate. The retired bare-IP endpoint `https://2.180.49.141:8787`
  is no longer used by the Client; ordinary Let's Encrypt certificates cover DNS names only, so a
  self-hosted deployment should use `https://<your-domain>` with a matching certificate (build-time
  `VITE_SIOW_SERVER_URL` or the internal endpoint override). See [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md)
  §4.1–4.2 for the official DNS/certificate/renewal setup and the generic own-domain requirements.

## 5. Your data

Siow Client stores only local preferences (including language and **Voice & Video quality**) and your
saved session in `%APPDATA%\com.siow.client\settings.json`, plus the local diagnostic log
`client.log` (and `endpoint.txt` only if an administrator created it). Messages, uploads, accounts and
invitations live on the host's computer. Signing out forgets the saved session on this computer.
Uninstalling keeps these files unless you explicitly opt in to deleting app data.

The ping value is measured to the Siow server over the WebSocket connection. Voice audio and media
travel peer-to-peer, so call latency can differ from the displayed value.

