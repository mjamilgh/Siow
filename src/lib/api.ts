import type {
  Attachment,
  BadgeAdmin,
  BadgeInput,
  Channel,
  ChannelPermissionEntry,
  ChannelPermissionMatrix,
  CustomEmoji,
  GifSearchResponse,
  HealthInfo,
  InboxChannel,
  Invite,
  InviteOptions,
  LoginResponse,
  Message,
  ModerationEvent,
  ProfileImageKind,
  ProfilePatch,
  ProfileResponse,
  PublicProfile,
  Role,
  SearchHit,
  ServerPublicInfo,
  SessionInfo,
  StorageReport,
  UnreadInfo,
  User,
  BlockedUser,
  DmConversation,
  DmMessage,
  FriendEntry,
  FriendRequest,
  FriendsSnapshot,
  UserLookup,
} from "./types";
import { LEGACY_OFFICIAL_CLIENT_ENDPOINT, OFFICIAL_CLIENT_ENDPOINT } from "./clientOfficialEndpoint";

/** Non-secret client metadata recorded on new sessions (never a token). */
export function clientInfo(): { clientName: string; clientVersion: string; platform: string } {
  const ua = typeof navigator !== "undefined" ? navigator.userAgent : "";
  const tauri = typeof window !== "undefined" && Boolean((window as any).__TAURI_INTERNALS__);
  let platform = "web";
  if (/Windows/i.test(ua)) platform = "Windows";
  else if (/Mac OS X|Macintosh/i.test(ua)) platform = "macOS";
  else if (/Linux/i.test(ua)) platform = "Linux";
  const clientName = tauri ? (__SIOW_EDITION__ === "host" ? "Siow Host" : "Siow Client") : "Siow Web";
  return { clientName, clientVersion: "1.0.0", platform };
}

export class ApiError extends Error {
  status: number;
  /** Whole seconds the server asks the client to wait before retrying (429). */
  retryAfterSecs?: number;
  /** Unix timestamp (seconds) when the request is expected to be allowed again. */
  retryAt?: number;
  constructor(
    status: number,
    message: string,
    retry?: { retryAfterSecs?: number; retryAt?: number }
  ) {
    super(message);
    this.status = status;
    this.name = "ApiError";
    if (retry?.retryAfterSecs !== undefined && Number.isFinite(retry.retryAfterSecs)) {
      this.retryAfterSecs = Math.max(1, Math.ceil(retry.retryAfterSecs));
    }
    if (retry?.retryAt !== undefined && Number.isFinite(retry.retryAt)) {
      this.retryAt = Math.floor(retry.retryAt);
    }
  }
}

export class NetworkError extends Error {
  constructor(message = "network error") {
    super(message);
    this.name = "NetworkError";
  }
}

/**
 * Error code used when an endpoint is rejected because it would send traffic in
 * plaintext to a non-loopback host. UI code maps this to a translated message.
 */
export const INSECURE_ENDPOINT_ERROR = "insecure_endpoint";

/** Loopback hosts are the only place plain HTTP/WS is allowed (local dev/tests). */
export function isLoopbackHostname(hostname: string): boolean {
  const h = hostname.trim().toLowerCase().replace(/^\[|\]$/g, "");
  if (h === "localhost" || h === "::1" || h === "0:0:0:0:0:0:0:1") return true;
  const m = /^127\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(h);
  return Boolean(m && m.slice(1).every((part) => Number(part) <= 255));
}

/**
 * Normalizes a Siow server address.
 *
 * Remote servers always use HTTPS: an address without a scheme defaults to
 * `https://`, and an explicit `http://` is rejected unless the host is
 * loopback (`127.0.0.0/8`, `::1` or `localhost`) for local development and
 * automated tests. There is no plaintext fallback for remote servers.
 */
export function normalizeServerUrl(input: string): string {
  let s = input.trim();
  if (!s) throw new Error("empty address");
  if (/\s/.test(s)) throw new Error("invalid address");
  if (!/^[a-z][a-z0-9+.-]*:\/\//i.test(s)) {
    s = "https://" + s;
  }
  let u: URL;
  try {
    u = new URL(s);
  } catch {
    throw new Error("invalid address");
  }
  if (u.protocol !== "https:" && u.protocol !== "http:") {
    throw new Error("invalid protocol");
  }
  if (!u.hostname) throw new Error("invalid address");
  if (u.username || u.password) throw new Error("invalid address");
  if (u.protocol === "http:" && !isLoopbackHostname(u.hostname)) {
    throw new Error(INSECURE_ENDPOINT_ERROR);
  }
  return `${u.protocol}//${u.host}`;
}

/** Derives the authenticated WebSocket URL from a validated server URL (WSS for HTTPS). */
export function wsUrlFromBase(baseUrl: string, token: string): string {
  const u = new URL(normalizeServerUrl(baseUrl));
  const protocol = u.protocol === "https:" ? "wss:" : "ws:";
  if (protocol === "ws:" && !isLoopbackHostname(u.hostname)) {
    throw new Error(INSECURE_ENDPOINT_ERROR);
  }
  return `${protocol}//${u.host}/ws?token=${encodeURIComponent(token)}`;
}

export function isHttpsUrl(baseUrl: string): boolean {
  try {
    return new URL(baseUrl).protocol === "https:";
  } catch {
    return false;
  }
}

/**
 * Migrates endpoints saved by older Siow versions to the HTTPS-only policy.
 * Remote plaintext `http://` values are upgraded to `https://` on the same
 * host and port without ever being contacted over plaintext; loopback dev
 * addresses are kept as they are. Only used for stored settings/config.
 */
export function upgradeLegacyStoredEndpoint(raw: string): string {
  const s = String(raw ?? "").trim();
  if (!s) return s;
  try {
    if (!/^http:\/\//i.test(s)) return s;
    const u = new URL(s);
    if (isLoopbackHostname(u.hostname)) return s;
    return `https://${u.host}`;
  } catch {
    return s;
  }
}

/**
 * Moves saved endpoints that still point at the previous official bare-IP
 * server to the current official domain endpoint. Only an exact match of the
 * legacy scheme/host/port/root path is rewritten; custom servers, loopback
 * dev addresses and any internal endpoint override are left untouched.
 */
export function migrateLegacyOfficialEndpoint(raw: string): string {
  const s = String(raw ?? "").trim();
  if (!s) return s;
  try {
    const u = new URL(s);
    const legacy = new URL(LEGACY_OFFICIAL_CLIENT_ENDPOINT);
    const rootPath = u.pathname === "" || u.pathname === "/";
    if (
      (u.protocol === "https:" || u.protocol === "http:") &&
      u.host === legacy.host &&
      !u.username &&
      !u.password &&
      rootPath &&
      !u.search &&
      !u.hash
    ) {
      return normalizeServerUrl(OFFICIAL_CLIENT_ENDPOINT);
    }
  } catch {
    // Leave malformed values untouched; normalization/validation rejects them later.
  }
  return s;
}

/** True only for an explicitly local http:// address (localhost/127.0.0.0/8/[::1]). */
export function isLoopbackHttpUrl(raw: string): boolean {
  try {
    const s = raw.trim();
    if (!/^http:\/\//i.test(s)) return false;
    const u = new URL(s);
    return u.protocol === "http:" && isLoopbackHostname(u.hostname);
  } catch {
    return false;
  }
}

/** Blocks any response whose final URL would be plaintext for a non-loopback host. */
function assertNoDowngrade(res: Response, requestedBase: string): void {
  const baseProto = new URL(requestedBase).protocol;
  const finalUrl = res.url || "";
  if (!finalUrl) return;
  let u: URL;
  try {
    u = new URL(finalUrl);
  } catch {
    return;
  }
  if (u.protocol === "http:" && !isLoopbackHostname(u.hostname)) {
    throw new NetworkError("insecure downgrade blocked");
  }
  if (baseProto === "https:" && u.protocol !== "https:") {
    throw new NetworkError("insecure downgrade blocked");
  }
}

function parseRetryAfterHeader(res: Response): number | undefined {
  let raw: string | null = null;
  try {
    raw = res.headers?.get?.("retry-after") ?? null;
  } catch {
    raw = null;
  }
  if (!raw) return undefined;
  const trimmed = raw.trim();
  if (!trimmed) return undefined;
  if (/^\d+$/.test(trimmed)) {
    const secs = Number(trimmed);
    return Number.isFinite(secs) && secs > 0 ? secs : undefined;
  }
  const date = Date.parse(trimmed);
  if (!Number.isNaN(date)) {
    const secs = Math.ceil((date - Date.now()) / 1000);
    return secs > 0 ? secs : 1;
  }
  return undefined;
}

/**
 * Build an ApiError from a non-OK response, preserving server messages and
 * retry metadata (`Retry-After` header and/or JSON `retry_after_secs` /
 * `retry_at` fields). Shared by JSON API requests and file downloads.
 */
export async function errorFromResponse(res: Response): Promise<ApiError> {
  const headerRetry = parseRetryAfterHeader(res);
  let message = res.status === 413 ? "file is too large" : `request failed with status ${res.status}`;
  let bodyRetry: number | undefined;
  let retryAt: number | undefined;
  try {
    const body: unknown = await res.json();
    if (body && typeof body === "object") {
      const rec = body as Record<string, unknown>;
      if (typeof rec.error === "string" && rec.error.trim()) message = rec.error;
      if (typeof rec.retry_after_secs === "number" && Number.isFinite(rec.retry_after_secs) && rec.retry_after_secs > 0) {
        bodyRetry = Math.ceil(rec.retry_after_secs);
      }
      if (typeof rec.retry_at === "number" && Number.isFinite(rec.retry_at) && rec.retry_at > 0) {
        retryAt = Math.floor(rec.retry_at);
      }
    }
  } catch {
    // Non-JSON error body (proxy error, truncated response, ...): keep fallback.
  }
  let retryAfterSecs = bodyRetry ?? headerRetry;
  if (retryAfterSecs === undefined && retryAt !== undefined) {
    const secs = Math.ceil(retryAt - Date.now() / 1000);
    if (secs > 0) retryAfterSecs = secs;
  }
  if (retryAt === undefined && retryAfterSecs !== undefined) {
    retryAt = Math.floor(Date.now() / 1000) + retryAfterSecs;
  }
  return new ApiError(res.status, message, { retryAfterSecs, retryAt });
}

export class ApiClient {
  baseUrl: string;
  token: string | null;

  constructor(baseUrl: string, token: string | null = null) {
    // Every API client validates its endpoint up front: remote plaintext
    // endpoints are refused here, before any request or token is sent.
    this.baseUrl = normalizeServerUrl(baseUrl);
    this.token = token;
  }

  setToken(token: string | null) {
    this.token = token;
  }

  url(path: string): string {
    return this.baseUrl.replace(/\/+$/, "") + path;
  }

  fileUrl(attachment: Attachment | { url: string }): string {
    const sep = attachment.url.includes("?") ? "&" : "?";
    return `${this.url(attachment.url)}${sep}token=${encodeURIComponent(this.token ?? "")}`;
  }

  private async request<T>(
    method: string,
    path: string,
    body?: unknown,
    init?: { signal?: AbortSignal },
    form?: FormData
  ): Promise<T> {
    const headers: Record<string, string> = {};
    if (this.token) headers["Authorization"] = `Bearer ${this.token}`;
    if (body !== undefined) headers["Content-Type"] = "application/json";
    let res: Response;
    try {
      res = await fetch(this.url(path), {
        method,
        headers,
        body: form ?? (body !== undefined ? JSON.stringify(body) : undefined),
        signal: init?.signal,
        // Never follow redirects silently: an HTTPS endpoint must not be able
        // to bounce authenticated requests to plaintext HTTP.
        redirect: "error",
        credentials: "omit",
        cache: "no-store",
        referrerPolicy: "no-referrer",
      });
    } catch {
      throw new NetworkError();
    }
    assertNoDowngrade(res, this.baseUrl);
    if (!res.ok) {
      throw await errorFromResponse(res);
    }
    if (res.status === 204) return undefined as T;
    return (await res.json()) as T;
  }

  static async health(baseUrl: string, timeoutMs = 6000): Promise<HealthInfo> {
    const origin = normalizeServerUrl(baseUrl);
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    try {
      let res: Response;
      try {
        res = await fetch(`${origin}/api/health`, {
          method: "GET",
          signal: controller.signal,
          cache: "no-store",
          redirect: "error",
          credentials: "omit",
          referrerPolicy: "no-referrer",
        });
      } catch (e) {
        if ((e as Error).name === "AbortError") throw new NetworkError("timeout");
        throw new NetworkError("unreachable");
      }
      assertNoDowngrade(res, origin);
      if (!res.ok) throw await errorFromResponse(res);
      const data = (await res.json()) as HealthInfo;
      if (!data || data.ok !== true) throw new ApiError(500, "not a Siow server");
      return data;
    } finally {
      clearTimeout(timer);
    }
  }

  login(username: string, password: string): Promise<LoginResponse> {
    return this.request("POST", "/api/auth/login", { username, password, client: clientInfo() });
  }

  register(invite_code: string, username: string, display_name: string, password: string): Promise<LoginResponse> {
    return this.request("POST", "/api/auth/register", {
      invite_code,
      username,
      display_name,
      password,
      client: clientInfo(),
    });
  }

  logout(): Promise<void> {
    return this.request("POST", "/api/auth/logout");
  }

  me(): Promise<{
    user: User;
    server: ServerPublicInfo;
    permissions: { global: string[]; channel_defaults: string[] };
  }> {
    return this.request("GET", "/api/me");
  }

  channels(): Promise<Channel[]> {
    return this.request("GET", "/api/channels");
  }

  createChannel(name: string, kind: "text" | "voice", topic?: string): Promise<Channel> {
    return this.request("POST", "/api/channels", { name, kind, topic: topic ?? null });
  }

  updateChannel(id: string, patch: { name?: string; topic?: string; position?: number }): Promise<Channel> {
    return this.request("PATCH", `/api/channels/${encodeURIComponent(id)}`, patch);
  }

  deleteChannel(id: string): Promise<{ ok: boolean }> {
    return this.request("DELETE", `/api/channels/${encodeURIComponent(id)}`);
  }

  channelPermissions(channelId: string): Promise<ChannelPermissionMatrix> {
    return this.request("GET", `/api/channels/${encodeURIComponent(channelId)}/permissions`);
  }

  setChannelPermissions(
    channelId: string,
    entries: Pick<ChannelPermissionEntry, "target_type" | "target_id" | "permission" | "allow">[]
  ): Promise<ChannelPermissionMatrix> {
    return this.request("PUT", `/api/channels/${encodeURIComponent(channelId)}/permissions`, { entries });
  }

  messages(
    channelId: string,
    opts: { beforeId?: number; afterId?: number; aroundId?: number; limit?: number } = {}
  ): Promise<Message[]> {
    const q = new URLSearchParams();
    if (opts.beforeId !== undefined) q.set("before_id", String(opts.beforeId));
    if (opts.afterId !== undefined) q.set("after_id", String(opts.afterId));
    if (opts.aroundId !== undefined) q.set("around_id", String(opts.aroundId));
    if (opts.limit !== undefined) q.set("limit", String(opts.limit));
    const qs = q.toString();
    return this.request("GET", `/api/channels/${encodeURIComponent(channelId)}/messages${qs ? `?${qs}` : ""}`);
  }

  sendMessageHttp(
    channelId: string,
    content: string,
    client_id: string,
    attachment_ids: string[],
    reply_to_id?: number | null
  ): Promise<Message> {
    return this.request("POST", `/api/channels/${encodeURIComponent(channelId)}/messages`, {
      content,
      client_id,
      attachment_ids,
      reply_to_id: reply_to_id ?? null,
    });
  }

  editMessage(id: number, content: string): Promise<Message> {
    return this.request("PATCH", `/api/messages/${id}`, { content });
  }

  deleteMessage(id: number): Promise<{ ok: boolean; deleted: boolean }> {
    return this.request("DELETE", `/api/messages/${id}`);
  }

  toggleReaction(id: number, emoji: string): Promise<{ reactions: import("./types").Reaction[] }> {
    return this.request("POST", `/api/messages/${id}/reactions`, { emoji });
  }

  removeReaction(id: number, emoji: string): Promise<{ reactions: import("./types").Reaction[] }> {
    return this.request("DELETE", `/api/messages/${id}/reactions/${encodeURIComponent(emoji)}`);
  }

  setPin(id: number, pinned: boolean): Promise<Message> {
    return this.request("POST", `/api/messages/${id}/pin`, { pinned });
  }

  pinnedMessages(channelId: string): Promise<Message[]> {
    return this.request("GET", `/api/channels/${encodeURIComponent(channelId)}/pins`);
  }

  search(params: {
    q: string;
    channelId?: string;
    sender?: string;
    from?: string;
    to?: string;
    limit?: number;
  }): Promise<SearchHit[]> {
    const q = new URLSearchParams();
    q.set("q", params.q);
    if (params.channelId) q.set("channel_id", params.channelId);
    if (params.sender) q.set("sender", params.sender);
    if (params.from) q.set("from", params.from);
    if (params.to) q.set("to", params.to);
    if (params.limit !== undefined) q.set("limit", String(params.limit));
    return this.request("GET", `/api/search?${q.toString()}`);
  }

  unread(): Promise<UnreadInfo[]> {
    return this.request("GET", "/api/unread");
  }

  inbox(): Promise<InboxChannel[]> {
    return this.request("GET", "/api/inbox");
  }

  markRead(channelId: string, messageId?: number | null): Promise<UnreadInfo> {
    return this.request("POST", `/api/channels/${encodeURIComponent(channelId)}/read`, {
      message_id: messageId ?? null,
    });
  }

  users(): Promise<User[]> {
    return this.request("GET", "/api/users");
  }

  // ----------------------------------------------------------- profiles & badges

  profile(): Promise<ProfileResponse> {
    return this.request("GET", "/api/profile");
  }

  updateProfile(patch: ProfilePatch): Promise<ProfileResponse> {
    return this.request("PATCH", "/api/profile", patch);
  }

  uploadProfileImage(kind: ProfileImageKind, file: File): Promise<ProfileResponse> {
    const form = new FormData();
    form.append("file", file, file.name);
    return this.request<ProfileResponse>("POST", `/api/profile/${kind}`, undefined, undefined, form);
  }

  removeProfileImage(kind: ProfileImageKind): Promise<ProfileResponse> {
    return this.request("DELETE", `/api/profile/${kind}`);
  }

  publicProfile(userId: string): Promise<{ profile: PublicProfile }> {
    return this.request("GET", `/api/users/${encodeURIComponent(userId)}/profile`);
  }

  badges(): Promise<{ badges: BadgeAdmin[] }> {
    return this.request("GET", "/api/badges");
  }

  createBadge(input: BadgeInput): Promise<{ badge: BadgeAdmin }> {
    return this.request("POST", "/api/badges", input);
  }

  updateBadge(id: string, input: BadgeInput): Promise<{ badge: BadgeAdmin }> {
    return this.request("PATCH", `/api/badges/${encodeURIComponent(id)}`, input);
  }

  deleteBadge(id: string): Promise<{ ok: boolean; id: string }> {
    return this.request("DELETE", `/api/badges/${encodeURIComponent(id)}`);
  }

  assignBadge(userId: string, badgeId: string): Promise<{ ok: boolean; assigned: boolean; newly_assigned: boolean }> {
    return this.request("PUT", `/api/users/${encodeURIComponent(userId)}/badges/${encodeURIComponent(badgeId)}`);
  }

  unassignBadge(userId: string, badgeId: string): Promise<{ ok: boolean; removed: boolean }> {
    return this.request("DELETE", `/api/users/${encodeURIComponent(userId)}/badges/${encodeURIComponent(badgeId)}`);
  }

  roles(): Promise<Role[]> {
    return this.request("GET", "/api/roles");
  }

  createRole(input: {
    name: string;
    color?: string;
    rank: number;
    global_permissions: string[];
    channel_permissions: string[];
  }): Promise<Role> {
    return this.request("POST", "/api/roles", input);
  }

  updateRole(
    id: string,
    input: {
      name: string;
      color?: string;
      rank: number;
      global_permissions: string[];
      channel_permissions: string[];
    }
  ): Promise<Role> {
    return this.request("PATCH", `/api/roles/${encodeURIComponent(id)}`, input);
  }

  deleteRole(id: string): Promise<{ ok: boolean }> {
    return this.request("DELETE", `/api/roles/${encodeURIComponent(id)}`);
  }

  setUserRole(userId: string, roleId: string): Promise<User> {
    return this.request("PATCH", `/api/users/${encodeURIComponent(userId)}/role`, { role_id: roleId });
  }

  kickUser(userId: string, reason?: string): Promise<{ ok: boolean }> {
    return this.request("POST", `/api/users/${encodeURIComponent(userId)}/kick`, { reason: reason ?? null });
  }

  banUser(userId: string, reason?: string): Promise<{ ok: boolean }> {
    return this.request("POST", `/api/users/${encodeURIComponent(userId)}/ban`, { reason: reason ?? null });
  }

  unbanUser(userId: string): Promise<{ ok: boolean }> {
    return this.request("POST", `/api/users/${encodeURIComponent(userId)}/unban`);
  }

  moderation(limit = 100): Promise<ModerationEvent[]> {
    return this.request("GET", `/api/moderation?limit=${limit}`);
  }

  sessions(): Promise<SessionInfo[]> {
    return this.request("GET", "/api/sessions");
  }

  revokeSession(id: string): Promise<{ ok: boolean }> {
    return this.request("DELETE", `/api/sessions/${encodeURIComponent(id)}`);
  }

  storage(): Promise<StorageReport> {
    return this.request("GET", "/api/storage");
  }

  deleteStorageFile(id: string): Promise<{ ok: boolean; freed_bytes: number }> {
    return this.request("DELETE", `/api/storage/files/${encodeURIComponent(id)}`);
  }

  cleanupOrphans(): Promise<{ ok: boolean; removed: number; freed_bytes: number }> {
    return this.request("DELETE", "/api/storage/orphans");
  }

  invites(all = false): Promise<Invite[]> {
    return this.request("GET", `/api/invites${all ? "?all=true" : ""}`);
  }

  createInvite(opts: InviteOptions = {}): Promise<Invite> {
    return this.request("POST", "/api/invites", {
      expires_in_secs: opts.expiresInSecs ?? null,
      max_uses: opts.maxUses ?? null,
      note: opts.note ?? null,
    });
  }

  revokeInvite(code: string): Promise<{ ok: boolean }> {
    return this.request("DELETE", `/api/invites/${encodeURIComponent(code)}`);
  }

  /** Authenticated URL for a custom emoji image (header-free contexts like <img>). */
  emojiUrl(emoji: Pick<CustomEmoji, "url">): string {
    return this.fileUrl({ url: emoji.url });
  }

  async listEmojis(): Promise<CustomEmoji[]> {
    const res = await this.request<{ emojis: CustomEmoji[] }>("GET", "/api/emojis");
    return Array.isArray(res.emojis) ? res.emojis : [];
  }

  uploadEmoji(file: File, name: string, shortcode: string): Promise<CustomEmoji> {
    const form = new FormData();
    form.append("name", name);
    form.append("shortcode", shortcode);
    form.append("file", file, file.name);
    return this.request<CustomEmoji>("POST", "/api/emojis", undefined, undefined, form);
  }

  updateEmoji(id: string, patch: { name?: string; shortcode?: string; enabled?: boolean }): Promise<CustomEmoji> {
    return this.request("PATCH", `/api/emojis/${encodeURIComponent(id)}`, patch);
  }

  deleteEmoji(id: string): Promise<{ ok: boolean }> {
    return this.request("DELETE", `/api/emojis/${encodeURIComponent(id)}`);
  }

  searchGifs(query: string, signal?: AbortSignal): Promise<GifSearchResponse> {
    const q = new URLSearchParams();
    if (query.trim()) q.set("q", query.trim());
    const qs = q.toString();
    return this.request("GET", `/api/gifs/search${qs ? `?${qs}` : ""}`, undefined, { signal });
  }

  ingestGif(id: string): Promise<Attachment> {
    return this.request("POST", "/api/gifs/ingest", { id });
  }

  async upload(
    file: File,
    onProgress?: (loaded: number, total: number) => void,
    signal?: AbortSignal
  ): Promise<Attachment> {
    return new Promise<Attachment>((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      xhr.open("POST", this.url("/api/uploads"), true);
      if (this.token) xhr.setRequestHeader("Authorization", `Bearer ${this.token}`);
      xhr.responseType = "text";
      xhr.upload.onprogress = (ev) => {
        if (ev.lengthComputable) onProgress?.(ev.loaded, ev.total);
      };
      xhr.onerror = () => reject(new NetworkError("upload network error"));
      xhr.onabort = () => reject(new NetworkError("upload aborted"));
      xhr.onload = () => {
        // XHR follows redirects automatically, so verify the final URL never
        // downgraded an HTTPS upload to plaintext HTTP.
        if (xhr.responseURL) {
          try {
            const finalUrl = new URL(xhr.responseURL);
            const baseProto = new URL(this.baseUrl).protocol;
            if (
              (finalUrl.protocol === "http:" && !isLoopbackHostname(finalUrl.hostname)) ||
              (baseProto === "https:" && finalUrl.protocol !== "https:")
            ) {
              reject(new NetworkError("insecure downgrade blocked"));
              return;
            }
          } catch {
            reject(new NetworkError("insecure downgrade blocked"));
            return;
          }
        }
        if (xhr.status >= 200 && xhr.status < 300) {
          try {
            resolve(JSON.parse(xhr.responseText) as Attachment);
          } catch {
            reject(new ApiError(500, "invalid upload response"));
          }
        } else {
          let msg = `upload failed (${xhr.status})`;
          try {
            const body = JSON.parse(xhr.responseText);
            if (body?.error) msg = body.error;
          } catch {
            // ignore
          }
          reject(new ApiError(xhr.status, msg));
        }
      };
      if (signal) {
        if (signal.aborted) {
          reject(new NetworkError("upload aborted"));
          return;
        }
        signal.addEventListener("abort", () => xhr.abort(), { once: true });
      }
      const form = new FormData();
      form.append("file", file, file.name);
      xhr.send(form);
    });
  }

  // ------------------------------------------------------- friends, blocks & DMs

  friends(): Promise<FriendsSnapshot> {
    return this.request("GET", "/api/friends");
  }

  lookupUser(username: string): Promise<UserLookup> {
    return this.request("GET", `/api/users/lookup?username=${encodeURIComponent(username)}`);
  }

  sendFriendRequest(username: string): Promise<FriendsSnapshot> {
    return this.request("POST", "/api/friends/requests", { username });
  }

  acceptFriendRequest(id: number): Promise<FriendsSnapshot> {
    return this.request("POST", `/api/friends/requests/${id}/accept`);
  }

  declineFriendRequest(id: number): Promise<FriendsSnapshot> {
    return this.request("POST", `/api/friends/requests/${id}/decline`);
  }

  cancelFriendRequest(id: number): Promise<FriendsSnapshot> {
    return this.request("DELETE", `/api/friends/requests/${id}`);
  }

  removeFriend(userId: string): Promise<FriendsSnapshot> {
    return this.request("DELETE", `/api/friends/${encodeURIComponent(userId)}`);
  }

  blockUser(userId: string): Promise<FriendsSnapshot> {
    return this.request("POST", "/api/blocks", { user_id: userId });
  }

  unblockUser(userId: string): Promise<FriendsSnapshot> {
    return this.request("DELETE", `/api/blocks/${encodeURIComponent(userId)}`);
  }

  dms(): Promise<DmConversation[]> {
    return this.request("GET", "/api/dms");
  }

  openDm(userId: string): Promise<DmConversation> {
    return this.request("POST", "/api/dms", { user_id: userId });
  }

  dmMessages(conversationId: string, opts?: { beforeId?: number; limit?: number }): Promise<DmMessage[]> {
    const params = new URLSearchParams();
    if (opts?.beforeId) params.set("before_id", String(opts.beforeId));
    if (opts?.limit) params.set("limit", String(opts.limit));
    const qs = params.toString();
    return this.request(
      "GET",
      `/api/dms/${encodeURIComponent(conversationId)}/messages${qs ? `?${qs}` : ""}`
    );
  }

  sendDm(conversationId: string, input: { content: string; client_id: string; attachment_ids?: string[] }): Promise<DmMessage> {
    return this.request("POST", `/api/dms/${encodeURIComponent(conversationId)}/messages`, input);
  }

  markDmRead(conversationId: string, messageId?: number | null): Promise<DmConversation> {
    return this.request("POST", `/api/dms/${encodeURIComponent(conversationId)}/read`, {
      message_id: messageId ?? null,
    });
  }
}
