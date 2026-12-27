/**
 * Owner/deployment-specific endpoint constants for the official Client build.
 *
 * This module is imported only by the Client Edition endpoint resolver and
 * legacy endpoint migration. Host builds must never import it (the Host
 * installer contains no preconfigured server endpoint).
 *
 * Remote endpoints always use HTTPS (WSS is derived from it automatically).
 */
export const OFFICIAL_CLIENT_ENDPOINT = "https://didayaa.cv:8787";

/** Previous official endpoint (bare IP) kept only to migrate saved sessions safely. */
export const LEGACY_OFFICIAL_CLIENT_ENDPOINT = "https://2.180.49.141:8787";
