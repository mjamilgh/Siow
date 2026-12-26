#!/usr/bin/env node
// Siow Client Edition browser E2E: real client-only frontend build (dist/) from
// `npm run build:client` + real headless Rust server + Chromium.
//
// Covers: automatic launch connection without address UI, unreachable state with
// automatic backoff retries + manual Retry, transition to auth when the server
// comes back, endpoint never displayed in ordinary UI, register + login auth
// errors, saved-session auto-restore, expired-session re-auth, live WebSocket
// heartbeat ping (unique ids, echoed pongs, cadence, RTT pill + quality colors),
// server stop -> reconnect banner + "-- ms" -> automatic recovery/ping resume,
// sign-out, and static checks for the client-only bundle.
//
// Usage:
//   npm run build:client
//   node e2e/client.e2e.mjs
import fs from "node:fs";
import net from "node:net";
import path from "node:path";
import {
  ROOT,
  sleep,
  assert,
  assertEqual,
  startStaticServer,
  makeTempDir,
  startHeadlessServer,
  launchBrowser,
  newLoggedPage,
  apiJson,
  apiLogin,
  apiCreateInvite,
  waitFor,
} from "./lib.mjs";

const ART = path.join(ROOT, "e2e", "artifacts", "client");
fs.rmSync(ART, { recursive: true, force: true });
fs.mkdirSync(ART, { recursive: true });
const REPORT = path.join(ART, "client-e2e-report.json");

const PORT = 39100 + Math.floor(Math.random() * 200);
const SERVER_NAME = "Client E2E Server";
const BASE = `http://127.0.0.1:${PORT}`;
const OWNER = { username: "owner", password: "OwnerPass!123", display: "Server Owner" };
const SARA = { username: "sara", display: "Sara Client", password: "SaraPass!123" };
const ENDPOINT_KEY = "siow.internal.endpoint.v1";
const SETTINGS_KEY = "siow.settings.v1";
const FIXED_ENDPOINT = "didayaa.cv:8787";
const LEGACY_ENDPOINT = "2.180.49.141:8787";

const logs = [];
const results = [];
const statsReport = {};
let browser = null;
let server = null;
let web = null;
let context = null;
let page = null;
let shotCounter = 0;
let dataDir = null;

async function shot(name) {
  shotCounter += 1;
  const file = path.join(ART, `${String(shotCounter).padStart(2, "0")}-${name}.png`);
  await page.screenshot({ path: file });
  return file;
}

async function step(name, fn) {
  const t0 = Date.now();
  try {
    const extra = await fn();
    const ms = Date.now() - t0;
    results.push({ name, ok: true, ms, extra: extra ?? null });
    console.log(`  PASS  ${name} (${ms} ms)${extra ? "  " + (typeof extra === "string" ? extra : JSON.stringify(extra)) : ""}`);
    return extra;
  } catch (e) {
    const ms = Date.now() - t0;
    results.push({ name, ok: false, ms, error: e.message });
    console.log(`  FAIL  ${name} (${ms} ms)\n        ${e.message.split("\n").join("\n        ")}`);
    if (page && !page.isClosed()) {
      try {
        await page.screenshot({ path: path.join(ART, "FAIL.png") });
      } catch {
        // ignore
      }
    }
    throw e;
  }
}

// ------------------------------------------------------------------ helpers

function field(label) {
  const esc = label.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  return page
    .locator("label.field", { has: page.locator("span", { hasText: new RegExp(`^${esc}$`) }) })
    .locator("input, select, textarea")
    .first();
}

async function bodyText() {
  return ((await page.locator("body").innerText()) ?? "").replace(/\s+/g, " ");
}

async function assertNoEndpointInUi(where) {
  const text = await bodyText();
  for (const needle of ["127.0.0.1", BASE, `:${PORT}`, "didayaa.cv", "2.180.49.141", "http://", "https://", "Server address", "server address"]) {
    assert(!text.includes(needle), `${where}: UI must not expose "${needle}" (text: ${text.slice(0, 300)})`);
  }
  const inputAudit = await page.evaluate(() => {
    return Array.from(document.querySelectorAll("input, textarea")).map((el) => ({
      type: el.getAttribute("type") ?? "",
      placeholder: el.getAttribute("placeholder") ?? "",
      value: el.value ?? "",
      aria: el.getAttribute("aria-label") ?? "",
    }));
  });
  for (const inp of inputAudit) {
    const all = `${inp.type} ${inp.placeholder} ${inp.value} ${inp.aria}`;
    for (const needle of ["127.0.0.1", `:${PORT}`, "didayaa.cv", "2.180.49.141", "http://", "https://", "192.168"]) {
      assert(!all.includes(needle), `${where}: input must not contain "${needle}" (${JSON.stringify(inp)})`);
      assert(!/address|host|port/i.test(inp.placeholder), `${where}: no networking input placeholders (${JSON.stringify(inp)})`);
    }
  }
}

async function waitOnline(timeout = 30000) {
  await page.locator(".app-shell").waitFor({ timeout });
  await page.waitForFunction(() => !document.querySelector(".conn-banner"), null, { timeout });
  await page.locator("textarea.composer-input").waitFor({ timeout });
}

async function waitReadyChip(name, timeout = 30000) {
  await page.locator(".client-server-chip").waitFor({ timeout });
  await waitFor(
    async () => {
      const text = ((await page.locator(".client-server-chip").innerText()) ?? "").replace(/\s+/g, " ");
      return text.includes(name);
    },
    `client server chip should show ${name}`,
    timeout,
    150
  );
}

async function waitAuthForm(timeout = 15000) {
  await page.locator(".connect-auth-card form.auth-form").waitFor({ timeout });
}

function parseMs(text) {
  const m = String(text).match(/([0-9\u06F0-\u06F9]+)\s*ms/);
  if (!m) return null;
  const digits = m[1].replace(/[\u06F0-\u06F9]/g, (d) => String(d.charCodeAt(0) - 0x06f0));
  return Number(digits);
}

async function waitNumericPing(timeout = 12000) {
  let last = "";
  await waitFor(
    async () => {
      const loc = page.locator(".conn-pill-ping");
      if ((await loc.count()) === 0) return false;
      last = ((await loc.innerText()) ?? "").trim();
      return parseMs(last) !== null;
    },
    "ping pill should show a measured numeric value",
    timeout,
    200
  );
  return last;
}

function expectedQualityClass(ms) {
  if (ms < 100) return "q-good";
  if (ms <= 200) return "q-fair";
  return "q-poor";
}

function registerSocketTracker() {
  const events = [];
  const sockets = [];
  page.on("websocket", (ws) => {
    const entry = { url: ws.url(), openedAt: Date.now(), closed: false, sent: 0, received: 0 };
    sockets.push(entry);
    ws.on("framesent", (ev) => {
      entry.sent += 1;
      const payload = typeof ev === "string" ? ev : ev?.payload?.toString?.("utf8") ?? String(ev);
      let data = null;
      try {
        data = JSON.parse(payload);
      } catch {
        // ignore non-JSON frames
      }
      if (data && data.type === "ping") {
        events.push({ dir: "ping", id: data.id, t: Date.now(), rawKeys: Object.keys(data).sort() });
      }
    });
    ws.on("framereceived", (ev) => {
      entry.received += 1;
      const payload = typeof ev === "string" ? ev : ev?.payload?.toString?.("utf8") ?? String(ev);
      let data = null;
      try {
        data = JSON.parse(payload);
      } catch {
        // ignore non-JSON frames
      }
      if (data && data.type === "pong") {
        events.push({ dir: "pong", id: data.id, t: Date.now() });
      }
    });
    ws.on("close", () => {
      entry.closed = true;
    });
  });
  return {
    events,
    sockets,
    reset() {
      events.length = 0;
    },
    pings() {
      return events.filter((e) => e.dir === "ping");
    },
    pongs() {
      return events.filter((e) => e.dir === "pong");
    },
  };
}

async function assertHeartbeat(tracker, minPings, timeoutMs = 12000) {
  await waitFor(() => {
    const ps = tracker.pings();
    if (ps.length < minPings) return false;
    const pos = tracker.pongs();
    return ps.every((p) => pos.some((q) => q.id === p.id));
  }, `expected >= ${minPings} ping frames with matching pongs`, timeoutMs, 50);
  const pings = tracker.pings();
  const pongs = tracker.pongs();
  const ids = pings.map((p) => p.id);
  for (const id of ids) {
    assert(typeof id === "string" && /^[A-Za-z0-9_-]{1,64}$/.test(id), `heartbeat id should be a safe opaque token, got ${JSON.stringify(id)}`);
    assertEqual(pings.filter((p) => p.id === id).length, 1, `heartbeat id ${id} must be unique`);
    const matching = pongs.filter((p) => p.id === id);
    assertEqual(matching.length, 1, `server must echo pong with id ${id}`);
  }
  // Every pong we saw must belong to a ping that was sent (no stale/unsolicited accepted).
  for (const pong of pongs) {
    assert(ids.includes(pong.id), `pong id ${pong.id} must match a sent ping`);
  }
  // Only one heartbeat in flight: the previous pong arrives before the next ping is sent.
  for (let i = 0; i + 1 < pings.length; i++) {
    const pong = pongs.find((p) => p.id === pings[i].id);
    assert(pong, `missing pong for ${pings[i].id}`);
    assert(pong.t <= pings[i + 1].t, `heartbeat ${pings[i].id} overlapped the next ping`);
    const rtt = pong.t - pings[i].t;
    assert(rtt >= 0 && rtt < 5000, `implausible local RTT ${rtt} ms`);
  }
  // Cadence between consecutive pings should track the ~3 s heartbeat interval.
  const gaps = [];
  for (let i = 1; i < pings.length; i++) gaps.push(pings[i].t - pings[i - 1].t);
  for (const gap of gaps) {
    assert(gap >= 1800 && gap <= 5500, `heartbeat interval out of 2-5 s range: ${gap} ms (gaps ${gaps.join(", ")})`);
  }
  return { ids, gaps, pongs: pongs.map((p) => ({ id: p.id, rttMs: 0 })) };
}

async function settingsFromStorage() {
  return page.evaluate((key) => {
    const raw = localStorage.getItem(key);
    return raw ? JSON.parse(raw) : null;
  }, SETTINGS_KEY);
}

// --------------------------------------------------------------------- main

async function main() {
  console.log("Siow Client Edition browser E2E");
  dataDir = makeTempDir("siow-client-e2e-");

  // Static check: this must be the Client Edition bundle, not the host build.
  const assetDir = path.join(ROOT, "dist", "assets");
  assert(fs.existsSync(assetDir), "dist/assets missing — run `npm run build:client` first");
  const jsFiles = fs.readdirSync(assetDir).filter((f) => f.endsWith(".js"));
  const cssFiles = fs.readdirSync(assetDir).filter((f) => f.endsWith(".css"));
  const allJs = jsFiles.map((f) => fs.readFileSync(path.join(assetDir, f), "utf8")).join("\n");
  const allCss = cssFiles.map((f) => fs.readFileSync(path.join(assetDir, f), "utf8")).join("\n");
  assert(allCss.includes(".client-auth-inner"), "dist must be the client build (client auth CSS missing)");
  for (const forbidden of [
    "host_start",
    "host_stop",
    "host_create_invite",
    "host_add_firewall_rule",
    "get_public_ip",
    // Host-edition screens and their shared-dictionary strings must not ship in the client bundle.
    "Host dashboard",
    "Create firewall rule",
    "New invite code",
    "Host a server",
    "Set up my server",
    "Connect to a Siow server",
    "Test connection",
    "Join a friend",
    "Server address",
    "192.168.1.20:8787",
    "hostDash.",
    "hostSetup.",
    "welcome.title",
    "connect.test",
  ]) {
    assert(!allJs.includes(forbidden), `client bundle must not contain host command/UI marker "${forbidden}"`);
  }
  assert(allJs.includes("client_endpoint"), "client bundle should wire the internal get_client_endpoint command");
  assert(allJs.includes("log_client_diagnostic"), "client bundle should wire the internal diagnostic logger");
  assert(allJs.includes(`https://${FIXED_ENDPOINT}`), "client bundle should compile the fixed HTTPS endpoint");
  assert(allJs.includes("siow.internal.endpoint.v1"), "client bundle should reference the hidden endpoint override key");
  assert(allJs.includes("siow-client-title") || allJs.includes("connect.clientTitle"), "client bundle should include the client auth strings");

  web = await startStaticServer(path.join(ROOT, "dist"), 0);
  browser = await launchBrowser({ headless: true });
  context = await browser.newContext({ viewport: { width: 1280, height: 900 } });
  // Internal endpoint override for browser builds (mirrors the desktop runtime
  // override). It lives in hidden storage and is never rendered by the app.
  await context.addInitScript(
    ({ key, fallback }) => {
      const override = sessionStorage.getItem("__siow_test_endpoint__");
      localStorage.setItem(key, override || fallback);
    },
    { key: ENDPOINT_KEY, fallback: BASE }
  );
  page = await newLoggedPage(context, "client", logs);

  const healthCalls = [];
  page.on("request", (req) => {
    if (req.url().endsWith("/api/health")) healthCalls.push(Date.now());
  });
  const tracker = registerSocketTracker();

  // ================================================ 1. unreachable automatic flow
  await step("launch with server down: automatic connecting -> minimal unreachable card, no address UI, Persian RTL default", async () => {
    await page.goto(web.url, { waitUntil: "domcontentloaded" });
    await page.locator(".client-auth-inner").waitFor({ timeout: 10000 });
    assertEqual(await page.evaluate(() => document.documentElement.lang), "fa", "client default language");
    assertEqual(await page.evaluate(() => document.documentElement.dir), "rtl", "client default direction is RTL");
    assertEqual(await page.locator(".welcome-inner").count(), 0, "client edition must never show the welcome mode cards");
    await page.locator(".client-conn-card.is-error").waitFor({ timeout: 12000 });
    await shot("unreachable-fa");
    // Switch to English through the in-app language toggle.
    await page.locator(".lang-toggle button", { hasText: "English" }).click();
    await waitFor(
      async () => ((await page.locator(".client-conn-title").innerText()) ?? "").includes("Can't connect right now"),
      "English unreachable title",
      5000,
      100
    );
    assertEqual(await page.evaluate(() => document.documentElement.lang), "en", "language switched to English");
    assertEqual(await page.evaluate(() => document.documentElement.dir), "ltr", "layout switched to LTR");
    assertEqual(await page.locator(".client-conn-card .btn").count(), 1, "Retry button on error card");
    assertEqual((await page.locator(".client-conn-card .btn").innerText()).trim(), "Retry", "Retry label");
    assertEqual(await page.locator(".client-auth-inner input").count(), 0, "no inputs on unreachable screen");
    await assertNoEndpointInUi("unreachable screen");
    assert((await bodyText()).includes("keeps trying automatically"), "unreachable copy should mention automatic retry");
    await shot("unreachable-en");
    return "unreachable card rendered without endpoint details (fa RTL -> en LTR)";
  });

  await step("automatic retry with backoff happens without input, and manual Retry triggers an immediate probe", async () => {
    const first = healthCalls.length;
    assert(first >= 1, "initial health probe occurred");
    await waitFor(() => healthCalls.length >= first + 2, "automatic retry probes should continue while unreachable", 9000, 150);
    const autoTimes = healthCalls.slice();
    const gaps = [];
    for (let i = 1; i < autoTimes.length; i++) gaps.push(autoTimes[i] - autoTimes[i - 1]);
    // First auto retry is ~1 s (with +/-25% jitter).
    assert(gaps[0] >= 500 && gaps[0] <= 2200, `first auto retry delay should be ~1 s with jitter, got ${gaps[0]} ms`);
    const beforeClick = healthCalls.length;
    await page.locator(".client-conn-card .btn").click();
    await page.locator(".client-conn-icon.is-loading").waitFor({ timeout: 3000 }).catch(() => {});
    await waitFor(() => healthCalls.length > beforeClick, "manual Retry should trigger an immediate health probe", 4000, 100);
    await page.locator(".client-conn-card.is-error").waitFor({ timeout: 10000 });
    await assertNoEndpointInUi("after manual retry");
    return `auto probes=${autoTimes.length}, first gap=${gaps[0]} ms, manual retry registered`;
  });

  // ================================================ 2. server comes up -> auth
  await step("server comes online: auto-retry transitions to the auth screen (no reload) with server name + count, no endpoint shown", async () => {
    server = await startHeadlessServer({
      dataDir,
      port: PORT,
      name: SERVER_NAME,
      ownerUser: OWNER.username,
      ownerPass: OWNER.password,
      ownerDisplay: OWNER.display,
    });
    const ownerLogin = await apiLogin(BASE, OWNER.username, OWNER.password);
    const invite = await apiCreateInvite(BASE, ownerLogin.token);
    statsReport.inviteCode = invite.code;

    // Wait for the background auto-retry loop to notice the server; no interaction.
    await page.locator(".client-conn-card.is-error").waitFor({ state: "detached", timeout: 20000 });
    await waitReadyChip(SERVER_NAME, 20000);
    await waitAuthForm(10000);
    const chip = ((await page.locator(".client-server-chip").innerText()) ?? "").replace(/\s+/g, " ");
    assert(chip.includes("Connected to Client E2E Server"), `ready chip text: ${chip}`);
    assert(chip.includes("1/5"), `ready chip member count: ${chip}`);
    assertEqual(await page.locator(".welcome-inner").count(), 0, "no welcome screen in client edition");
    assertEqual(await page.locator(".connect-inner").count(), 0, "no manual connect screen in client edition");
    assertEqual(await page.locator(".client-auth-inner input").count(), 2, "only login username/password inputs");
    await assertNoEndpointInUi("ready auth screen");
    await shot("auth-ready");
    return "auto-retried into auth screen; server chip shows name and 1/5";
  });

  // ================================================ 3. register + heartbeat
  const firstInviteCode = () => statsReport.inviteCode;
  let currentToken = "";

  await step("register via invite as Sara: enters main, heartbeat sends unique ping ids, matched pongs, 2-5 s cadence, live numeric ping with threshold color", async () => {
    tracker.reset();
    await page.getByRole("tab", { name: "Register with invite" }).click();
    await page.locator('input[placeholder="8-character code from the host"]').fill(firstInviteCode());
    await field("Display name").fill(SARA.display);
    await field("Username").fill(SARA.username);
    await field("Password").fill(SARA.password);
    const submit = page.locator('.connect-auth-card button[type="submit"]');
    assert((await submit.innerText()).includes("Create account & connect"), "register submit label");
    await submit.click();
    await page.locator(".app-shell").waitFor({ timeout: 20000 });
    await waitOnline(20000);
    await shot("main-registered");

    // Sidebar shows Member badge, server name, and 2/5 members.
    await waitFor(
      async () => {
        const mode = ((await page.locator(".server-head-mode").innerText()) ?? "").replace(/\s+/g, " ");
        return mode.includes("Member") && mode.includes("2/5");
      },
      "client sidebar Member 2/5",
      10000,
      150
    );

    // Live WebSocket heartbeat frames.
    const hb = await assertHeartbeat(tracker, 3, 12000);
    // Live ping pill and threshold color.
    const pingText = await waitNumericPing(10000);
    const pingMs = parseMs(pingText);
    assert(pingMs !== null, `numeric ping text: ${pingText}`);
    const pingClass = (await page.locator(".conn-pill-ping").getAttribute("class")) ?? "";
    const expected = expectedQualityClass(pingMs);
    assert(pingClass.split(/\s+/).includes(expected), `ping color class for ${pingMs} ms should be ${expected}, got "${pingClass}"`);
    assertEqual(((await page.locator(".conn-pill-status").innerText()) ?? "").trim(), "Connected", "connection pill status online");
    const pillTitle = (await page.locator(".conn-pill").getAttribute("title")) ?? "";
    assert(/WebSocket/i.test(pillTitle), `ping tooltip should explain WebSocket RTT: ${pillTitle}`);
    // Pill is placed in the sidebar bottom, directly above the voice/user controls.
    const pillInSidebar = await page.evaluate(() => {
      const pill = document.querySelector(".conn-pill");
      const bottom = document.querySelector(".sidebar-bottom");
      const dock = document.querySelector(".user-dock");
      if (!pill || !bottom || !dock || pill.parentElement !== bottom) return false;
      return Boolean(pill.compareDocumentPosition(dock) & Node.DOCUMENT_POSITION_FOLLOWING);
    });
    assert(pillInSidebar, "ping pill should sit in the sidebar bottom right with the voice/user controls");

    const settings = await settingsFromStorage();
    assert(settings?.session?.mode === "client" && settings.session.token, "client session saved after registration");
    assertEqual(settings.session.baseUrl, BASE, "stored session targets the internal endpoint");
    currentToken = settings.session.token;
    statsReport.heartbeat = { pings: hb.ids.length, gaps: hb.gaps, uiText: pingText, uiQuality: expected };
    await assertNoEndpointInUi("main view");
    // Open settings modal and ensure the address row is not rendered in the client edition.
    await page.locator('button[aria-label="Settings"]').click();
    await page.locator(".modal").waitFor({ timeout: 5000 });
    const modalText = ((await page.locator(".modal").innerText()) ?? "").replace(/\s+/g, " ");
    for (const needle of ["127.0.0.1", BASE, "didayaa.cv", "2.180.49.141", "Server address", "Address"]) {
      assert(!modalText.includes(needle), `client settings modal must not show "${needle}"`);
    }
    await shot("settings-no-address");
    await page.locator(".modal .modal-head-extra > button.icon-btn:last-child").first().click();
    await page.locator(".modal").waitFor({ state: "detached", timeout: 5000 });
    return `registered; ${hb.ids.length} heartbeats ${hb.gaps.map((g) => `${g}ms`).join("/")}; ping ${pingText} (${expected})`;
  });

  // ================================================ 4. saved-session restore
  await step("relaunch/reload with saved session: auto-connects, validates session via /api/me, restores main with numeric ping and no auth prompt", async () => {
    const meCalls = [];
    const onReq = (req) => {
      if (req.url().endsWith("/api/me")) meCalls.push(Date.now());
    };
    page.on("request", onReq);
    tracker.reset();
    await page.reload({ waitUntil: "domcontentloaded" });
    await waitOnline(25000);
    page.off("request", onReq);
    assert(meCalls.length >= 1, "saved session should be validated via /api/me on auto-restore");
    assertEqual(await page.locator(".client-auth-inner").count(), 0, "auth screen not shown when saved session is valid");
    assert((await page.locator(".user-dock-name").innerText()).trim() === SARA.display, "restored user display name");
    const hb = await assertHeartbeat(tracker, 2, 10000);
    const pingText = await waitNumericPing(10000);
    assert(parseMs(pingText) !== null, `numeric ping after restore: ${pingText}`);
    await assertNoEndpointInUi("restored main");
    await shot("restored-main");
    const settings = await settingsFromStorage();
    assertEqual(settings.session.token, currentToken, "stored token unchanged by restore");
    return `restored main, /api/me calls=${meCalls.length}, ping ${pingText}, heartbeats=${hb.ids.length}`;
  });

  // ================================================ 5. expired session re-auth
  await step("expired saved token: auto-restore gets 401, clears session, shows auth with saved username and no endpoint details; wrong password vs correct login", async () => {
    await page.evaluate((key) => {
      const s = JSON.parse(localStorage.getItem(key));
      s.session.token = "expired-invalid-token";
      localStorage.setItem(key, JSON.stringify(s));
    }, SETTINGS_KEY);
    tracker.reset();
    await page.reload({ waitUntil: "domcontentloaded" });
    await waitAuthForm(15000);
    await waitReadyChip(SERVER_NAME, 10000);
    const stored = await settingsFromStorage();
    assert(!stored.session, "expired session must be cleared from storage");
    assertEqual(await field("Username").inputValue(), SARA.username, "saved username prefilled after re-auth");
    assert((await bodyText()).includes("Your session has expired"), "session-expired message shown");
    await assertNoEndpointInUi("expired re-auth screen");
    await shot("reauth-expired");

    // Auth failure vs network failure is distinguishable: 401 shows credentials error.
    await field("Password").fill("WrongPassword!1");
    await page.locator('.connect-auth-card button[type="submit"]').click();
    await page.locator(".form-error").waitFor({ timeout: 8000 });
    const errText = ((await page.locator(".form-error").innerText()) ?? "").trim();
    assert(errText.includes("Incorrect username or password"), `auth failure message: ${errText}`);
    assert((await page.locator(".client-server-chip").count()) === 1, "still on ready auth screen after 401");

    await field("Password").fill(SARA.password);
    await page.locator('.connect-auth-card button[type="submit"]').click();
    await waitOnline(20000);
    await waitNumericPing(10000);
    const settings = await settingsFromStorage();
    assert(settings?.session?.mode === "client" && settings.session.token && settings.session.token !== "expired-invalid-token", "fresh session token stored after re-login");
    currentToken = settings.session.token;
    return "expired token cleared, auth error distinguished, re-login restored main";
  });

  // ================================================ 6. server stop/restart + ping
  await step("server stops: reconnect banner + ping shows '-- ms' (no quality color) and auto-retry increments; server restarts: auto-reconnect, ping resumes, messaging works", async () => {
    await server.stop();
    await page.locator(".conn-banner").waitFor({ timeout: 10000 });
    const bannerText = ((await page.locator(".conn-banner").innerText()) ?? "").replace(/\s+/g, " ");
    assert(/Reconnecting|Connection lost/i.test(bannerText), `banner text: ${bannerText}`);
    await waitFor(
      async () => {
        const status = ((await page.locator(".conn-pill-status").innerText()) ?? "").trim();
        const ping = ((await page.locator(".conn-pill-ping").innerText()) ?? "").trim();
        const cls = (await page.locator(".conn-pill-ping").getAttribute("class")) ?? "";
        return /Reconnecting|Connection lost/i.test(status) && ping === "-- ms" && !/q-good|q-fair|q-poor/.test(cls);
      },
      "offline ping pill should show -- ms without quality color",
      8000,
      150
    );
    await shot("offline-reconnecting");
    // Wait until the client has made at least a second automatic reconnect attempt (1s + 2s backoff).
    await waitFor(
      async () => {
        const text = ((await page.locator(".conn-banner").innerText()) ?? "").replace(/\s+/g, " ");
        const m = text.match(/Attempt\s+(\d+)/);
        return m && Number(m[1]) >= 2;
      },
      "banner should show automatic reconnect attempt >= 2",
      12000,
      150
    );
    assertEqual(await page.locator(".app-shell").count(), 1, "app shell stays mounted while server is down");
    assertEqual(await page.locator(".client-auth-inner").count(), 0, "network outage must not show the auth screen");
    await assertNoEndpointInUi("offline main view");

    tracker.reset();
    server = await startHeadlessServer({
      dataDir,
      port: PORT,
      name: SERVER_NAME,
      ownerUser: null,
      ownerPass: null,
      maxUploadMb: 5,
    });
    await page.waitForFunction(() => !document.querySelector(".conn-banner"), null, { timeout: 30000 });
    await waitFor(
      async () => ((await page.locator(".conn-pill-status").innerText()) ?? "").trim() === "Connected",
      "pill back to Connected after restart",
      10000,
      150
    );
    const pingText = await waitNumericPing(10000);
    const pingMs = parseMs(pingText);
    assert(pingMs !== null, `numeric ping after reconnect: ${pingText}`);
    const pingCls = (await page.locator(".conn-pill-ping").getAttribute("class")) ?? "";
    assert(pingCls.split(/\s+/).includes(expectedQualityClass(pingMs)), `ping quality color after reconnect: "${pingCls}" for ${pingMs} ms`);
    const hb = await assertHeartbeat(tracker, 2, 10000);

    // WebSocket messaging works after the automatic reconnection.
    const marker = "client e2e message after reconnect";
    const ta = page.locator("textarea.composer-input");
    await ta.fill(marker);
    await ta.press("Enter");
    await waitFor(
      async () => {
        const loc = page.locator(".messages-inner .msg", { has: page.locator(".msg-text", { hasText: marker }) }).first();
        if ((await loc.count()) === 0) return false;
        const cls = (await loc.getAttribute("class")) ?? "";
        return !cls.includes("msg-pending") && !cls.includes("msg-failed");
      },
      "message committed after auto-reconnect",
      12000,
      200
    );
    const refreshed = await apiLogin(BASE, SARA.username, SARA.password);
    const channels = (await apiJson(BASE, "/api/channels", { token: refreshed.token })).json;
    const general = channels.find((c) => c.name === "general") ?? channels.find((c) => c.kind === "text");
    const msgs = (await apiJson(BASE, `/api/channels/${encodeURIComponent(general.id)}/messages?limit=50`, { token: refreshed.token })).json;
    assert(msgs.some((m) => m.content === marker), "message stored server-side after reconnect");
    currentToken = refreshed.token;
    await shot("after-restart");
    return `offline pill '-- ms'; reconnected; ping ${pingText}; ${hb.ids.length} new heartbeats; message delivered`;
  });

  // ================================================ 7. sign out
  await step("sign out: returns to automatic-ready auth screen (no reload, no endpoint shown), saved session removed, username kept", async () => {
    await page.locator('.user-dock-actions button[aria-label="Sign out"]').click();
    await page.locator(".signout-pop").waitFor({ timeout: 5000 });
    await page.locator(".signout-pop .btn-danger").click();
    await waitAuthForm(10000);
    await waitReadyChip(SERVER_NAME, 10000);
    const stored = await settingsFromStorage();
    assert(!stored.session, "session removed after sign out");
    assertEqual(stored.lastClient?.userName, SARA.username, "last username remembered");
    assertEqual(await field("Username").inputValue(), SARA.username, "username prefilled after sign out");
    assertEqual(await page.locator(".app-shell").count(), 0, "main shell gone after sign out");
    assertEqual(await page.locator(".welcome-inner").count(), 0, "never returns to welcome in client edition");
    await assertNoEndpointInUi("post sign-out auth screen");
    await shot("signed-out");
    return "signed out -> ready auth screen without endpoint details";
  });

  // ================================================ 8. legacy endpoint migration
  await step("saved previous bare-IP endpoint migrates to didayaa.cv over HTTPS, keeps session/user data, never contacts the retired IP or plaintext", async () => {
    const migrationContext = await browser.newContext({ viewport: { width: 1280, height: 900 } });
    const remoteRequests = [];
    const legacySettings = {
      language: "fa",
      session: {
        baseUrl: `https://${LEGACY_ENDPOINT}`,
        token: "legacy-session-token-7f3a",
        user: { id: "legacy-user-1", username: "sara", display_name: "Sara Client", avatar_color: "#5865f2" },
        serverName: "Legacy Siow",
        mode: "client",
      },
      lastClient: {
        baseUrl: `http://${LEGACY_ENDPOINT}`,
        serverName: "Legacy Siow",
        userName: "sara",
        displayName: "Sara Client",
      },
    };
    try {
      await migrationContext.route("**/*", async (route) => {
        const url = route.request().url();
        if (url.startsWith(web.url)) return route.continue();
        remoteRequests.push(url);
        return route.abort("connectionrefused");
      });
      const mp = await migrationContext.newPage();
      await mp.goto(web.url, { waitUntil: "domcontentloaded" });
      await mp.evaluate(
        ([key, value]) => localStorage.setItem(key, value),
        [SETTINGS_KEY, JSON.stringify(legacySettings)]
      );
      await mp.reload({ waitUntil: "domcontentloaded" });
      await waitFor(
        async () => {
          const stored = await mp.evaluate((key) => {
            const raw = localStorage.getItem(key);
            return raw ? JSON.parse(raw) : null;
          }, SETTINGS_KEY);
          return (
            stored?.session?.baseUrl === `https://${FIXED_ENDPOINT}` &&
            stored?.lastClient?.baseUrl === `https://${FIXED_ENDPOINT}`
          );
        },
        "stored legacy endpoints migrate to the official domain",
        10000,
        100
      );
      const stored = await mp.evaluate((key) => JSON.parse(localStorage.getItem(key)), SETTINGS_KEY);
      assertEqual(stored.session.token, legacySettings.session.token, "saved session token preserved");
      assertEqual(stored.session.user.username, "sara", "saved session user preserved");
      assertEqual(stored.session.serverName, "Legacy Siow", "saved session server name preserved");
      assertEqual(stored.lastClient.userName, "sara", "last client username preserved");
      assertEqual(stored.lastClient.baseUrl, `https://${FIXED_ENDPOINT}`, "last client endpoint migrated");
      assertEqual(stored.session.mode, "client", "session mode preserved");
      assertEqual(stored.language, "fa", "language preference preserved");
      await mp.locator(".client-auth-inner").waitFor({ timeout: 10000 });
      assert(
        !remoteRequests.some((u) => u.includes("2.180.49.141")),
        `must never contact the retired bare-IP endpoint: ${JSON.stringify(remoteRequests)}`
      );
      assert(
        remoteRequests.some((u) => u.startsWith(`https://${FIXED_ENDPOINT}/api/health`)),
        `auto-connect should probe the new official HTTPS endpoint: ${JSON.stringify(remoteRequests)}`
      );
      assert(remoteRequests.every((u) => u.startsWith("https://")), `no remote plaintext request: ${JSON.stringify(remoteRequests)}`);
      const migrationText = ((await mp.locator("body").innerText()) ?? "").replace(/\s+/g, " ");
      for (const needle of ["didayaa.cv", "2.180.49.141", "http://", "https://", "Server address"]) {
        assert(!migrationText.includes(needle), `migration UI must not expose "${needle}"`);
      }
      return "legacy endpoint migrated in storage; session token/user/language preserved; only HTTPS didayaa.cv probed";
    } finally {
      await migrationContext.close().catch(() => {});
    }
  });

  // ================================================ summary
  const ok = results.every((r) => r.ok);
  fs.writeFileSync(
    REPORT,
    JSON.stringify({ when: new Date().toISOString(), edition: "client", port: PORT, ok, results, stats: statsReport, logs: logs.slice(-200) }, null, 2)
  );
  console.log(`\nClient E2E: ${results.filter((r) => r.ok).length}/${results.length} steps passed`);
  if (!ok) process.exitCode = 1;
}

try {
  await main();
} catch (e) {
  console.error(`\nClient E2E failed: ${e.message}`);
  try {
    fs.writeFileSync(
      REPORT,
      JSON.stringify({ when: new Date().toISOString(), edition: "client", port: PORT, ok: false, results, stats: statsReport, logs: logs.slice(-200) }, null, 2)
    );
  } catch {
    // ignore report failures
  }
  process.exitCode = 1;
} finally {
  try {
    await browser?.close();
  } catch {
    // ignore
  }
  await web?.close().catch(() => {});
  await server?.stop().catch(() => {});
  try {
    fs.rmSync(dataDir, { recursive: true, force: true });
  } catch {
    // ignore
  }
  await sleep(100);
}
