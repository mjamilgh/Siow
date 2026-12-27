# Siow — Installation Guide

Siow is distributed as **two separate Windows products** built from the same source code, plus a
native Android client:

| Installer / package | Use it if you… | What it contains |
| --- | --- | --- |
| `Siow-Host-Setup-x64-<version>.exe` | want to **create and host** your own Siow server on this computer (and also chat, talk and share your screen) | Complete embedded server runtime (`siow-server.exe`), Host Dashboard, first-run setup, independent database and file storage, invitations, network/TLS diagnostics, configuration **and** all client features |
| `Siow-Client-Setup-x64-<version>.exe` | are **joining** an existing Siow server as a member | Client only: automatic connection to the server endpoint configured in that Client build, sign-in, chat, voice, screen sharing, file sharing. Hosting and server administration are not part of this package. |
| `Siow-Android-<version>.apk` | are joining from an Android phone/tablet | Native Android client; connects to a Siow server over HTTPS/WSS. |

Both Windows installers are self-contained NSIS packages for **Windows 10 or 11, 64-bit**. You do
**not** need Rust, Node.js, Python, a database or any other development tooling. If Microsoft Edge
WebView2 is missing, the installer includes the WebView2 bootstrapper and installs it.

> **Distribution note:** the Windows Host installer, Windows Client installer and signed Android APK
> are published on the repository's GitHub Releases page with a `SHA256SUMS.txt` file. Installers and
> build outputs are never stored in Git history. Each Host installation is independent and starts
> with no preconfigured server, owner account, certificate, database or saved data.

## 1. Install

1. Download the installer or APK you need from the GitHub Releases page and compare its SHA-256 with
   `SHA256SUMS.txt` before running it.
2. Double-click the Windows installer and follow the wizard. The default installation is **per-user**
   and does not require administrator rights:
   - **Siow Host** installs to `%LOCALAPPDATA%\Siow Host`
   - **Siow Client** installs to `%LOCALAPPDATA%\Siow Client`
3. Keep the desktop shortcut option enabled if you want a shortcut on the desktop (`Siow Host` or
   `Siow Client`). A Start Menu shortcut is created under **Siow Host** or **Siow Client**.
4. Start the app from the shortcut or from the Start Menu. The Windows uninstaller registers
   **Siow Host** or **Siow Client** in *Installed apps* / *Add or remove programs*.

Siow Host and Siow Client are separate products with separate installation folders, Start Menu
entries and data folders (`%APPDATA%\com.siow.host` vs `%APPDATA%\com.siow.client`), so both can be
installed on the same computer without interfering with each other.

### Silent / scripted installation (optional)

The NSIS installers accept the standard Tauri flags:

```powershell
Siow-Host-Setup-x64-<version>.exe /S       # silent install, creates desktop + Start Menu shortcuts
Siow-Host-Setup-x64-<version>.exe /S /NS   # silent install without shortcuts
Siow-Host-Setup-x64-<version>.exe /S /P    # passive (progress bar only)
```

The same flags work for `Siow-Client-Setup-x64-<version>.exe`.

## 2. Transport security (HTTPS + WSS)

All host↔client traffic — sign-in, sessions, messages, files, heartbeat and call signaling — is
protected with TLS (**HTTPS** for the API/files, **WSS** for messaging/signaling) on the same single
TCP port (default **8787**). This applies to both products:

- **Siow Host** refuses to start on anything other than loopback (`127.0.0.1`) without a certificate
  and private key (PEM files). There is no plaintext fallback for network binds and no silent
  downgrade. During Host Setup (or later in **Host Dashboard → Server configuration**) you provide the
  certificate and key file paths in place — they are read in place, never copied into app data, never
  logged and never sent to clients. The TLS stack prefers **TLS 1.3**, keeps **TLS 1.2** as the
  minimum, uses ALPN `http/1.1` and disables 0-RTT.
- **Plain HTTP/WS is allowed only on loopback** (`127.0.0.1` / `localhost` / `::1`), for local
  development and automated tests, with an explicit acknowledgement in the setup form. It is never
  used for remote hosts.
- **Siow Client** connects only over `https://` / `wss://` for any remote server, validates the server
  certificate against the operating system trust store with hostname/IP matching, refuses redirects,
  blocks downgrades and offers **no certificate bypass**. A failed certificate check appears as the
  ordinary *Can't connect right now* card (details only in the local `client.log`).
- **Certificate requirements:** valid (not expired, not yet valid), one or more DNS or IP
  subjectAltNames matching the address clients use, matching unencrypted PEM private key
  (PKCS#1/PKCS#8/SEC1, exactly one key), and **trusted by the computers that connect** — a
  certificate from a publicly trusted CA such as Let's Encrypt, or a private CA installed in the
  Windows trust store of every client. Self-signed certificates work for the host's own app window
  (Siow Host pins that window to the exact active certificate on `127.0.0.1:<port>`) but are rejected
  by ordinary remote clients.
- **Renewal without restart:** replace the certificate and key files in place (for example with an
  ACME client). Siow checks them every 30 seconds and hot-reloads a valid renewed pair without
  dropping connections; a broken renewal leaves the previous certificate active and reports the
  error. **Reload certificates** in the Host Dashboard applies a change immediately.
- **Client endpoint:** Siow Client connects automatically to the HTTPS endpoint configured at build
  time (`VITE_SIOW_SERVER_URL`, see `.env.client.example`; the built-in default is compiled from the
  build configuration). For your own Host, build Siow Client with your `https://<your-domain>` or use
  the internal per-computer override (`SIOW_CLIENT_ENDPOINT` or
  `%APPDATA%\com.siow.client\endpoint.txt`) as described in [`CLIENT_GUIDE.md`](CLIENT_GUIDE.md).
  Siow Host has no preset server endpoint; it starts your own server and accepts the addresses clients
  use. See [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md) for domain, DNS, ACME and reverse-proxy
  requirements.

## 3. First launch

- **Siow Host**: the welcome screen offers **Host a server → Set up my server** and **Join a friend →
  Connect to a server**. First-run setup creates the owner (first admin) account, a fresh database
  under `%APPDATA%\com.siow.host\server\siow.db`, and the server configuration. See
  [`HOST_GUIDE.md`](HOST_GUIDE.md).
- **Siow Client**: no welcome or address screen — the app connects automatically (short *Connecting...*
  card), then shows the sign-in / invitation screen with the server name and member count. If the
  server is unreachable it shows a minimal error card with **Retry** and keeps retrying automatically.
  See [`CLIENT_GUIDE.md`](CLIENT_GUIDE.md).
- **Siow for Android**: enter the server HTTPS address (or use the built-in endpoint of the APK build)
  and sign in or register with an invitation code.

The interface starts in Persian (right-to-left). Use the language buttons at the top of the
welcome/connect screen (or **Settings → General → Interface language**) to switch to English.

## 4. Upgrading

Run the installer of the **same product** (newer version) over the existing installation. The
installer upgrades the program files in place and **keeps all user data**:

- **Siow Host:** `%APPDATA%\com.siow.host\settings.json`, `desktop.json` and the whole
  `%APPDATA%\com.siow.host\server\` folder (database `siow.db` and `files\` uploads). Certificate and
  private key files stay at the paths you configured and are never copied or deleted by an upgrade.
- **Siow Client:** `%APPDATA%\com.siow.client\settings.json` (saved session and preferences), plus the
  local diagnostic log `client.log` (and `endpoint.txt` only if an administrator created an internal
  endpoint override).

Siow Host and Siow Client are separate products and upgrade independently. Back up your data folder
before a major upgrade; applying a newer Host installer over an older installation preserves existing
accounts, password hashes, messages, uploads, invitations and sessions.

### Upgrading from a pre-TLS (plaintext) configuration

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
   plaintext. A saved session for a legacy official endpoint may be migrated to the current official
   HTTPS endpoint of that client build while keeping the session, username and preferences; custom
   endpoints, other ports/paths and loopback development addresses are left unchanged. Any other old
   endpoint must have HTTPS enabled on its server (with a valid certificate) before Siow Client can
   connect again.

## 5. Uninstalling and your data

Uninstall **Siow Host** or **Siow Client** from **Settings → Apps → Installed apps** (or **Add or
remove programs**), or run `uninstall.exe` in the installation folder.

- Uninstalling removes the program files, shortcuts and uninstall entry. It **does not delete user
  data by default**: `%APPDATA%\com.siow.host` and `%APPDATA%\com.siow.client` remain untouched, so
  messages, uploads, accounts and settings survive a reinstall. Certificate and key files are stored
  wherever you chose them and are not touched by uninstall.
- Deleting app data is strictly opt-in:
  - In a silent uninstall, data is removed only if you explicitly pass `/DELETEAPPDATA`:
    `uninstall.exe /S /DELETEAPPDATA`
  - In the interactive uninstaller, confirm the app-data deletion checkbox only if you really want to
    erase all messages, files, accounts and settings.
- The uninstaller for one product never touches the other product's installation or data folder, and
  Siow Host never reads, migrates or deletes legacy or unrelated data folders.

### Manual backup

Close Siow, then copy the data folder somewhere safe:

| Product | Copy this folder |
| --- | --- |
| Siow Host | `%APPDATA%\com.siow.host` (contains `settings.json`, `desktop.json` and `server\` with `siow.db` and `files\`) |
| Siow Client | `%APPDATA%\com.siow.client\settings.json` (optional — only saves your login and preferences; `client.log` is a diagnostic log) |

To restore, close Siow, copy the folder back to the same location and start the app again. In Siow
Host the **Host Dashboard → Data folder → Open data folder** button opens the data folder. When moving
a Siow Host installation to another computer, copy the certificate and private key files separately to
the paths configured in `settings.json` (or re-select them in the Host Dashboard); they are never
copied automatically and are never stored inside the app data folder.

## 6. Troubleshooting

- **Windows SmartScreen warning**: the installers are not code-signed, so SmartScreen may ask for
  confirmation. Choose *More info → Run anyway* only if you obtained the installer from a trusted
  source and its SHA-256 matches. For public distribution, sign the installers with a code-signing
  certificate.
- **The app window is blank or fonts look wrong**: make sure Microsoft Edge WebView2 Runtime is
  installed (the installer handles this automatically on a normal Windows 10/11 system).
- **Siow Host will not start: "HTTPS/TLS is required unless the server binds to localhost…"**: the
  server is set to listen on all interfaces (`0.0.0.0`) without certificates. Add certificate and
  private key files in Host Setup / **Host Dashboard → Server configuration** (or choose *This
  computer only (127.0.0.1)* for local development/tests).
- **Siow Host will not start: certificate/key error**: the startup error names the problem — file
  missing/unreadable, certificate expired or not yet valid, no DNS/IP subjectAltName, certificate and
  key do not match, malformed PEM, encrypted or multiple private keys, or (on Unix) private key file
  readable by group/others. Fix the files; the server never falls back to plaintext HTTP.
- **Siow Client shows "Can't connect right now" for a server that is running**: the server's
  certificate is not trusted by Windows, is expired, or does not match the address the Client is
  configured for (SAN mismatch). Install a certificate from a publicly trusted CA for the exact
  domain/IP the Client uses, or install the issuing private CA in Windows' trust store on every
  client computer. There is no bypass option. See [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md).
- **Siow Client cannot connect to your own Host**: make sure the Client build's endpoint matches the
  Host's address (`https://`), the certificate covers that name, the server is running and the port
  is reachable through Windows Firewall / router port forwarding. Siow Host has no built-in
  connection to any external server.
- **Certificate renewal**: replace the certificate and key files in place; Siow hot-reloads them
  within 30 seconds (or click **Reload certificates** in the Host Dashboard). If the new pair is
  invalid, the previous certificate stays active and the error is shown.
- **Friends cannot reach the host**: check Windows Firewall, router port forwarding and the TLS
  requirements — see [`NETWORK_GUIDE.md`](NETWORK_GUIDE.md).
- **UI language**: Persian is the default; switch to English from the top-right language toggle or
  Settings.
