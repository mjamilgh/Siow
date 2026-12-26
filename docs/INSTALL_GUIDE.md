# Siow — Installation Guide

Siow ships as two independent Windows installers built from the same source code:

| Installer | Use it if you… | What it contains |
| --- | --- | --- |
| `Siow-Server-Setup-x64.exe` | want to **host** the server on this computer (and also chat, talk and share your screen) | Complete embedded server, Host Dashboard, invitations, network diagnostics, configuration **and** all client features |
| `Siow-Client-Setup-x64.exe` | are **joining** Siow as a member | Client only: automatic connection to the configured Siow server (no address to enter), sign-in, chat, voice, screen sharing, file sharing. Hosting/admin features are not part of this build. |

Both installers are self-contained NSIS packages for **Windows 10 or 11, 64-bit**. You do **not** need Rust,
Node.js, Python, a database or any other development tooling. If Microsoft Edge WebView2 is missing, the
installer includes the WebView2 bootstrapper and installs it.

> **Repository note:** the installers in `dist-installer/` are an earlier **pre-TLS** build kept as
> historical artifacts; they do not include the HTTPS/WSS or `didayaa.cv` changes and must not be
> distributed. Fresh **TLS installers** built from the current source are in `dist-installer-tls/`
> (`Siow-Server-Setup-x64-TLS.exe`, `Siow-Client-Setup-x64-TLS.exe`). Their payload, secret scan and
> extracted Server/Client binaries were verified, but **install, upgrade and uninstall on a clean
> machine have not yet been exercised with the TLS installers** (installed-app E2E is blocked pending
> an isolated Windows environment) — see `docs/VERIFICATION_REPORT.md` before distributing. This guide
> describes the product built from the current source.

## 1. Install

1. Double-click the installer you need.
2. Follow the wizard. The default installation is **per-user** and does not require administrator rights:
   - `Siow Server` installs to `%LOCALAPPDATA%\Siow Server`
   - `Siow Client` installs to `%LOCALAPPDATA%\Siow Client`
3. Keep the desktop shortcut option enabled if you want a shortcut on the desktop (`Siow Server` or `Siow Client`).
   A Start Menu shortcut is created under **Siow Server** or **Siow Client**.
4. Start the app from the shortcut or from the Start Menu.

The two editions have separate installation folders, separate Start Menu entries and separate data folders,
so both can be installed on the same computer without interfering with each other.

### Silent / scripted installation (optional)

The NSIS installer accepts the standard Tauri flags:

```powershell
Siow-Server-Setup-x64.exe /S              # silent install, creates desktop + Start Menu shortcuts
Siow-Server-Setup-x64.exe /S /NS          # silent install without shortcuts
Siow-Server-Setup-x64.exe /S /P           # passive (progress bar only)
```

## 2. Transport security (HTTPS + WSS)

All host↔client traffic — sign-in, sessions, messages, files, heartbeat and call signaling — is
protected with TLS (**HTTPS** for the API/files, **WSS** for messaging/signaling) on the same single
TCP port (default **8787**). This applies to both editions:

- **Server Edition** refuses to start on anything other than loopback (`127.0.0.1`) without a
  certificate and private key (PEM files). There is no plaintext fallback for network binds and no
  silent downgrade. During setup (or later in **Host Dashboard → Server configuration**) you provide
  the certificate and key file paths in place — they are read in place, never copied into app data,
  never logged and never sent to clients. The TLS stack prefers **TLS 1.3**, keeps **TLS 1.2** as
  the minimum, uses ALPN `http/1.1` and disables 0-RTT.
- **Plain HTTP/WS is allowed only on loopback** (`127.0.0.1` / `localhost` / `::1`), for local
  development and automated tests, with an explicit acknowledgement in the setup form. It is never
  used for remote hosts.
- **Client Edition** connects only over `https://` / `wss://` for any remote server, validates the
  server certificate against the Windows trust store with hostname/IP matching, refuses redirects,
  blocks downgrades and offers **no certificate bypass**. A failed certificate check appears as the
  ordinary *Can't connect right now* card (details only in the local `client.log`).
- **Certificate requirements:** valid (not expired, not yet valid), one or more DNS or IP
  subjectAltNames matching the address clients use, matching unencrypted PEM private key
  (PKCS#1/PKCS#8/SEC1, exactly one key), and **trusted by the computers that connect** — a
  certificate from a publicly trusted CA such as Let's Encrypt, or a private CA installed in the
  Windows trust store of every client. Self-signed certificates work for the host's own app window
  (the Server Edition pins that window to the exact active certificate on `127.0.0.1:<port>`) but
  are rejected by ordinary remote clients.
- **Renewal without restart:** replace the certificate and key files in place (for example with an
  ACME client). Siow checks them every 30 seconds and hot-reloads a valid renewed pair without
  dropping connections; a broken renewal leaves the previous certificate active and reports the
  error. **Reload certificates** in the Host Dashboard applies a change immediately.
- **Official endpoint:** the Client Edition's built-in endpoint is
  **`https://didayaa.cv:8787`**. The official server is `didayaa.cv` (DNS A record `2.180.49.141`,
  no apex AAAA record; `www.didayaa.cv` is not used) and serves a publicly trusted Let's Encrypt
  certificate whose only subjectAltName is `DNS:didayaa.cv`. The certificate is obtained and renewed
  with an ACME DNS-01 client and hot-reloaded by Siow; a public deployment with its own domain
  (for example `chat.example.com`) works the same way with a Client configured for
  `https://chat.example.com`. See [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md) §4.1–4.2 for the official
  DNS/certificate/renewal setup and the generic domain, ACME and reverse-proxy requirements.

## 3. First launch

- **Siow Server**: the welcome screen offers **Host a server → Set up my server** and **Join a friend → Connect to a server**.
  See [`HOST_GUIDE.md`](HOST_GUIDE.md).
- **Siow Client**: no welcome or address screen — the app connects automatically (short *Connecting...*
  card), then shows the sign-in / invitation screen with the server name and member count. If the
  server is unreachable it shows a minimal error card with **Retry** and keeps retrying automatically.
  See [`CLIENT_GUIDE.md`](CLIENT_GUIDE.md).

The interface starts in Persian (right-to-left). Use the language buttons at the top of the
welcome/connect screen (or **Settings → General → Interface language**) to switch to English.

## 4. Upgrading

Run the installer of the **same edition** (newer version) over the existing installation. The installer upgrades
the program files in place and **keeps all user data**:

- Server Edition: `%APPDATA%\com.siow.server\settings.json` and the whole `%APPDATA%\com.siow.server\server\`
  folder (database `siow.db` and `files\` uploads).
- Client Edition: `%APPDATA%\com.siow.client\settings.json` (saved session and preferences), plus the
  local diagnostic log `client.log` (and `endpoint.txt` only if an administrator created an internal
  endpoint override).

Server Edition and Client Edition are separate products and upgrade independently.

### Upgrading from a pre-TLS (plaintext) installation

The database schema, accounts, Argon2 password hashes, sessions, invitations, messages and files are
**unchanged** — nothing is recreated or lost. Two security migrations happen automatically on first
start:

1. **Old host configuration without certificates:** if the saved host configuration listened on all
   interfaces (`0.0.0.0`) without a certificate/key, Siow moves *Listen on* to **127.0.0.1**
   (`This computer only`) so the server is never exposed in plaintext. To host for friends again, open
   **Host Dashboard → Server configuration**, add the certificate and private key file paths, save,
   stop and start the server, then switch *Listen on* back to all interfaces.
2. **Old remote `http://` endpoints and sessions:** stored remote `http://` server addresses are
   rewritten to `https://` on the same host and port when loaded, and are never contacted over
   plaintext. A saved session for the retired official bare-IP endpoint
   (`https://2.180.49.141:8787`, or a stored `http://` variant) is additionally migrated to
   `https://didayaa.cv:8787` while keeping the session, username and preferences; custom endpoints,
   other ports/paths and loopback development addresses are left unchanged. Any other old endpoint
   must have HTTPS enabled on its server (with a valid certificate) before the Client Edition can
   connect again.

## 5. Uninstalling and your data

Uninstall from **Settings → Apps → Installed apps** (or **Add or remove programs**), or run
`uninstall.exe` in the installation folder.

- Uninstalling removes the program files and shortcuts. It **does not delete user data by default**:
  `%APPDATA%\com.siow.server` and `%APPDATA%\com.siow.client` remain untouched, so messages, uploads,
  accounts and settings survive a reinstall. Certificate and key files are stored wherever you chose
  them and are not touched by uninstall.
- Deleting app data is strictly opt-in:
  - In a silent uninstall, data is removed only if you explicitly pass `/DELETEAPPDATA`:
    `uninstall.exe /S /DELETEAPPDATA`
  - In the interactive uninstaller, confirm the app-data deletion checkbox only if you really want to erase
    all messages, files, accounts and settings.

### Manual backup

Close Siow, then copy the data folder somewhere safe:

| Edition | Copy this folder |
| --- | --- |
| Server Edition | `%APPDATA%\com.siow.server` (contains `settings.json` and `server\`) |
| Client Edition | `%APPDATA%\com.siow.client\settings.json` (optional — only saves your login and preferences; `client.log` is a diagnostic log) |

To restore, close Siow, copy the folder back to the same location and start the app again. On the
Server Edition the **Host Dashboard → Data folder → Open data folder** button opens the server data
folder. When moving a Server installation to another computer, copy the certificate and private
key files separately to the paths configured in `settings.json` (or re-select them in the Host
Dashboard); they are never copied automatically.

## 6. Troubleshooting

- **Windows SmartScreen warning**: the preview installers are not code-signed, so SmartScreen may ask for
  confirmation. Choose *More info → Run anyway* only if you obtained the installer from a trusted source.
  For public distribution, sign the installers with a code-signing certificate.
- **The app window is blank or fonts look wrong**: make sure Microsoft Edge WebView2 Runtime is installed
  (the installer handles this automatically on a normal Windows 10/11 system).
- **Server will not start: "HTTPS/TLS is required unless the server binds to localhost…"**: the server
  is set to listen on all interfaces (`0.0.0.0`) without certificates. Add certificate and private key
  files in Host Setup / **Host Dashboard → Server configuration** (or choose *This computer only
  (127.0.0.1)* for local development/tests).
- **Server will not start: certificate/key error**: the startup error names the problem — file
  missing/unreadable, certificate expired or not yet valid, no DNS/IP subjectAltName, certificate and
  key do not match, malformed PEM, encrypted or multiple private keys, or (on Unix) private key file
  readable by group/others. Fix the files; the server never falls back to plaintext HTTP.
- **Client shows "Can't connect right now" for a server that is running**: the server's certificate
  is not trusted by Windows, is expired, or does not match the address the Client is configured for
  (SAN mismatch). Install a certificate from a publicly trusted CA for the exact domain/IP the Client
  uses, or install the issuing private CA in Windows' trust store on every client computer. There is
  no bypass option. See [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md).
- **Client cannot connect after upgrading from a plaintext setup**: remote plaintext `http://` is no
  longer accepted. Configure HTTPS on the Server (certificate + key) and make sure the Client's
  endpoint uses `https://` for the host's name/IP. The official built-in endpoint is already
  `https://didayaa.cv:8787`; saved sessions from the retired official bare-IP endpoint
  (`https://2.180.49.141:8787`) are migrated to it automatically. See the upgrade notes in section 4.
- **Certificate renewal**: replace the certificate and key files in place; Siow hot-reloads them
  within 30 seconds (or click **Reload certificates** in the Host Dashboard). If the new pair is
  invalid, the previous certificate stays active and the error is shown.
- **Friends cannot reach the host**: check Windows Firewall, router port forwarding and the TLS
  requirements — see [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md).
- **UI language**: Persian is the default; switch to English from the top-right language toggle or Settings.
