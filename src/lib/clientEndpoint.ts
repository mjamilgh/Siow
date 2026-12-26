import { normalizeServerUrl } from "./api";
import { OFFICIAL_CLIENT_ENDPOINT } from "./constants";
import { tauri } from "./tauri";

/**
 * Internal-only Client Edition endpoint resolution.
 *
 * Precedence:
 *   1. Desktop runtime override read by the Tauri command `get_client_endpoint`
 *      (environment variable `SIOW_CLIENT_ENDPOINT`, then `<app data>/endpoint.txt`).
 *   2. Hidden local storage key used by browser preview/test builds. It is never
 *      rendered or mentioned by the UI.
 *   3. The endpoint compiled in at build time (`VITE_SIOW_SERVER_URL`, see .env.client).
 *
 * The resolved URL is kept in frontend module state and only handed to ApiClient /
 * WsClient; ordinary Client UI never displays or asks for it.
 */
export const CLIENT_ENDPOINT_STORAGE_KEY = "siow.internal.endpoint.v1";

/** Writes a compact diagnostic line to local logs only (never shown in the UI). */
export function logClientDiagnostic(message: string): void {
  if (__SIOW_EDITION__ !== "client") return;
  const safe = `[${new Date().toISOString()}] ${String(message ?? "")}`.replace(/[\r\n\t]+/g, " ").slice(0, 500);
  if (!tauri.isTauri()) {
    console.warn("[siow]", safe);
    return;
  }
  void tauri.logClientDiagnostic(safe).catch(() => {});
  try {
    console.warn("[siow]", safe);
  } catch {
    // ignore
  }
}

function tryNormalize(raw: string | null | undefined, source: string): string | null {
  if (!raw) return null;
  const trimmed = String(raw).trim();
  if (!trimmed) return null;
  try {
    return normalizeServerUrl(trimmed);
  } catch {
    logClientDiagnostic(`ignored invalid internal endpoint override (${source})`);
    return null;
  }
}

export async function resolveClientEndpoint(): Promise<string> {
  // 1. Desktop runtime configuration (no rebuild required).
  if (tauri.isTauri()) {
    try {
      const override = await tauri.getClientEndpoint();
      const normalized = tryNormalize(override, "runtime");
      if (normalized) return normalized;
    } catch {
      logClientDiagnostic("could not read internal endpoint override; using built-in endpoint");
    }
  } else {
    // 2. Hidden local storage override for browser preview / automated tests.
    try {
      if (typeof localStorage !== "undefined") {
        const stored = localStorage.getItem(CLIENT_ENDPOINT_STORAGE_KEY);
        const normalized = tryNormalize(stored, "local-preview");
        if (normalized) return normalized;
      }
    } catch {
      // ignore storage errors
    }
  }

  // 3. Build-time endpoint (VITE_SIOW_SERVER_URL in .env.client).
  const compiled =
    typeof __SIOW_CLIENT_ENDPOINT__ !== "undefined" && __SIOW_CLIENT_ENDPOINT__
      ? __SIOW_CLIENT_ENDPOINT__
      : OFFICIAL_CLIENT_ENDPOINT;
  const normalized = tryNormalize(compiled, "build");
  if (normalized) return normalized;

  // OFFICIAL_CLIENT_ENDPOINT is a known-valid constant; this is a last-resort guard.
  return normalizeServerUrl(OFFICIAL_CLIENT_ENDPOINT);
}
