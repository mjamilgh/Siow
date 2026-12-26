# Siow — Final Release / Packaging Requirements

These requirements apply to the **final packaging and release phase**. They are recorded now so
they are not lost; installers are built only after development and testing are finished.

> **Status (2026-12-21, after the 01:54 incident):** the two-edition build described below is
> implemented and verified. Current TLS-built application binaries (HTTPS/WSS + official
> `https://didayaa.cv:8787` endpoint) are in `dist-release/`, and fresh **TLS installers** are in
> `dist-installer-tls/` (`Siow-Server-Setup-x64-TLS.exe`, `Siow-Client-Setup-x64-TLS.exe`) — see
> [`VERIFICATION_REPORT.md`](VERIFICATION_REPORT.md). The installers in `dist-installer/` are the
> earlier **pre-TLS** build kept unchanged and must not be distributed. The TLS installers passed
> archive/secret scans and their extracted Server and Client binaries passed live checks, but the
> **installed-app E2E (install, launch, upgrade, uninstall) has not been run on them**: it requires a
> genuinely isolated Windows environment and must never be run against the real profile. The release
> checklist below still applies. Public HTTPS reachability of `https://didayaa.cv:8787` was verified from
> external nodes post-recovery (5/5 HTTPS 200, 4/4 TCP), while an interactive remote client
> session/WebRTC, the first real certificate renewal (~2027-01-19) and installed-app tests remain
> pending (see `VERIFICATION_REPORT.md` §5). The 01:54 incident deleted live user data (intentionally not
> recovered); TLS infrastructure was restored and a fresh clean host state initialized.

## Two separate Windows x64 installers, one shared codebase

| Edition | Installer file | Audience | Contains |
| --- | --- | --- | --- |
| **Siow Server Edition** | `Siow-Server-Setup-x64.exe` | Server owner / host only | Complete embedded Rust server, SQLite database, file storage, Host Dashboard, server configuration, network diagnostics **plus** all normal client features (chat, voice, screen sharing, file sharing). The owner hosts and participates at the same time. |
| **Siow Client Edition** | `Siow-Client-Setup-x64.exe` | Friends and regular users | Client application only: connects automatically to the configured Siow server (no address entry in the UI), then sign-in / invitation registration plus chat, voice, screen sharing and file sharing, live ping and automatic reconnection. |

### Rules

- Both editions come from the **same shared codebase** and speak the identical, compatible
  protocol. Do not fork into two unrelated apps or duplicate the source tree.
- The **Client Edition must not expose** the Host Dashboard, server start/stop controls, server
  configuration, or any administrative features. This must be enforced in the build (compiled out
  or disabled at compile time), not merely hidden with CSS.
- The **Server Edition** keeps full client functionality while hosting.
- Both installers are independent NSIS packages and must work on a clean Windows 10/11 x64 machine
  without Rust, Node, Python or any other development tooling.
- Upgrades must preserve user settings and data (uploads, database, `settings.json`).
- Uninstalling must not silently delete user data.
- **Test each installer separately** (install, launch, upgrade over the previous version, uninstall)
  before release.

## Planned implementation approach (to be applied in the final phase)

1. Add a Cargo feature (for example `host-edition`, enabled by default) that gates the server
   modules, host Tauri commands and the embedded server dependency in the client build; the client
   binary simply does not register or compile host commands.
2. Add a Vite build-time edition flag (for example `VITE_SIOW_EDITION=client|host`) that removes
   the host-mode UI (welcome "Host a server" card, host setup screen, Host Dashboard, host-only
   settings and host-only strings) from the client bundle.
3. Produce two Tauri build configurations from the same project: one with distinct
   `productName`/`identifier`/NSIS output name for Server Edition, one for Client Edition, each with
   its own NSIS hook creating the right Start Menu and desktop shortcuts.
4. Build order at release time:
   - `Siow-Server-Setup-x64.exe` (host + client features)
   - `Siow-Client-Setup-x64.exe` (client only)
   - Copy both into `dist-installer/` and test both installers on Windows separately.
