# Siow — Final Release / Packaging Requirements

These requirements apply to the **final packaging and release phase**. They are recorded now so
they are not lost; installers are built only after development and testing are finished.

> **Repository note:** build outputs, installers, local verification artifacts, and internal
> operational reports are intentionally not versioned. The rules below describe the two-edition
> packaging model; build from a clean checkout and keep installer and verification artifacts out of
> Git.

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
