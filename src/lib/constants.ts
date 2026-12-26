/** Fixed default TCP port for everything Siow serves: HTTP API, WebSocket signaling and files. */
export const DEFAULT_PORT = 8787;
/** Listen on all IPv4 interfaces so authorized friends on other computers can connect. */
export const DEFAULT_BIND_ADDR = "0.0.0.0";
/** Port used by pre-release builds; upgraded settings using it are moved to DEFAULT_PORT. */
export const LEGACY_DEFAULT_PORT = 38471;

/** Official Siow server endpoint compiled into the Client Edition when no build override is given.
 * Remote endpoints always use HTTPS (WSS is derived from it automatically). */
export const OFFICIAL_CLIENT_ENDPOINT = "https://didayaa.cv:8787";

/** Default and minimum for the owner-configurable active member limit.
 * There is no arbitrary upper limit; any positive safe integer is accepted. */
export const DEFAULT_MAX_USERS = 5;
export const MIN_MAX_USERS = 1;

/** Previous official endpoint (bare IP) kept only to migrate saved sessions safely. */
export const LEGACY_OFFICIAL_CLIENT_ENDPOINT = "https://2.180.49.141:8787";

/** Automatic launch connection retry policy (exponential backoff with jitter). */
export const AUTO_CONNECT_BASE_DELAY_MS = 1000;
export const AUTO_CONNECT_MAX_DELAY_MS = 15000;
