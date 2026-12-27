#!/usr/bin/env node
// Security policy unit checks for the frontend transport rules:
//   - server URL normalization (HTTPS by default, loopback-only plain HTTP)
//   - WSS derivation and downgrade rejection
//   - legacy stored endpoint migration (remote http:// -> https://)
//   - DTLS-SRTP verification from WebRTC transport stats
//   - En/Fa host dictionary key parity
//
// Usage: node e2e/security.unit.mjs
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import { build } from "esbuild";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
let passed = 0;

function check(name, fn) {
  try {
    fn();
    passed += 1;
    console.log(`  PASS  ${name}`);
  } catch (e) {
    console.error(`  FAIL  ${name}: ${e.message}`);
    process.exitCode = 1;
  }
}

function equal(actual, expected, label) {
  if (actual !== expected) throw new Error(`${label ?? "value"}: expected ${JSON.stringify(expected)}, got ${JSON.stringify(actual)}`);
}

function throws(fn, label) {
  let threw = false;
  try {
    fn();
  } catch {
    threw = true;
  }
  if (!threw) throw new Error(`${label ?? "call"} should have thrown`);
}

// Bundle api.ts (extensionless TS imports) into an ESM module in memory.
const apiBundle = await build({
  entryPoints: [path.join(ROOT, "src", "lib", "api.ts")],
  bundle: true,
  format: "esm",
  platform: "neutral",
  write: false,
  logLevel: "silent",
});
const api = await import(`data:text/javascript;base64,${Buffer.from(apiBundle.outputFiles[0].text, "utf8").toString("base64")}`);
const official = await import(pathToFileURL(path.join(ROOT, "src", "lib", "clientOfficialEndpoint.ts")).href);

// Bundle voice.ts (extensionless imports + TS) into a single ESM module in memory.
const voiceBundle = await build({
  entryPoints: [path.join(ROOT, "src", "lib", "voice.ts")],
  bundle: true,
  format: "esm",
  platform: "neutral",
  write: false,
  logLevel: "silent",
});
const voiceUrl = `data:text/javascript;base64,${Buffer.from(voiceBundle.outputFiles[0].text, "utf8").toString("base64")}`;
const voice = await import(voiceUrl);

console.log("Endpoint policy");
check("official endpoints: didayaa.cv current, previous bare IP only as legacy", () => {
  equal(official.OFFICIAL_CLIENT_ENDPOINT, "https://didayaa.cv:8787");
  equal(official.LEGACY_OFFICIAL_CLIENT_ENDPOINT, "https://2.180.49.141:8787");
});
check("scheme-less public hostname/IP defaults to https://", () => {
  equal(api.normalizeServerUrl("didayaa.cv:8787"), "https://didayaa.cv:8787");
  equal(api.normalizeServerUrl("2.180.49.141:8787"), "https://2.180.49.141:8787");
});
check("scheme-less hostname defaults to https:// and strips paths", () => {
  equal(api.normalizeServerUrl("chat.example.com/some/path?x=1"), "https://chat.example.com");
});
check("explicit https is kept", () => {
  equal(api.normalizeServerUrl("https://chat.example.com:8787/"), "https://chat.example.com:8787");
});
check("explicit remote http:// is rejected", () => {
  throws(() => api.normalizeServerUrl("http://didayaa.cv:8787"));
  throws(() => api.normalizeServerUrl("http://2.180.49.141:8787"));
  throws(() => api.normalizeServerUrl("http://192.168.1.20:8787"));
});
check("explicit loopback http:// is allowed (localhost, 127/8, ::1)", () => {
  equal(api.normalizeServerUrl("http://127.0.0.1:8787"), "http://127.0.0.1:8787");
  equal(api.normalizeServerUrl("http://localhost:8787"), "http://localhost:8787");
  equal(api.normalizeServerUrl("http://[::1]:8787"), "http://[::1]:8787");
  equal(api.normalizeServerUrl("http://127.4.5.6:8787"), "http://127.4.5.6:8787");
});
check("non-http protocols and credentials are rejected", () => {
  throws(() => api.normalizeServerUrl("ws://chat.example.com"));
  throws(() => api.normalizeServerUrl("ftp://chat.example.com"));
  throws(() => api.normalizeServerUrl("https://user:pass@chat.example.com"));
});
check("wsUrlFromBase uses wss:// for https endpoints", () => {
  equal(api.wsUrlFromBase("https://didayaa.cv:8787", "a b"), "wss://didayaa.cv:8787/ws?token=a%20b");
});
check("wsUrlFromBase rejects plaintext for remote hosts", () => {
  throws(() => api.wsUrlFromBase("http://192.168.1.20:8787", "tok"));
  throws(() => api.wsUrlFromBase("wss://chat.example.com", "tok"));
});
check("wsUrlFromBase allows ws:// only on loopback", () => {
  equal(api.wsUrlFromBase("http://127.0.0.1:8787", "tok"), "ws://127.0.0.1:8787/ws?token=tok");
});
check("legacy stored remote http endpoint migrates to https, loopback stays", () => {
  equal(api.upgradeLegacyStoredEndpoint("http://192.168.1.20:8787"), "https://192.168.1.20:8787");
  equal(api.upgradeLegacyStoredEndpoint("http://2.180.49.141:8787"), "https://2.180.49.141:8787");
  equal(api.upgradeLegacyStoredEndpoint("http://127.0.0.1:8787"), "http://127.0.0.1:8787");
  equal(api.upgradeLegacyStoredEndpoint("https://chat.example.com"), "https://chat.example.com");
});
check("previous official bare-IP endpoint migrates to didayaa.cv; custom/loopback/invalid values stay", () => {
  equal(api.migrateLegacyOfficialEndpoint("https://2.180.49.141:8787"), "https://didayaa.cv:8787");
  equal(api.migrateLegacyOfficialEndpoint("http://2.180.49.141:8787"), "https://didayaa.cv:8787");
  equal(api.migrateLegacyOfficialEndpoint("https://2.180.49.141:8787/"), "https://didayaa.cv:8787");
  equal(
    api.migrateLegacyOfficialEndpoint(api.upgradeLegacyStoredEndpoint("http://2.180.49.141:8787")),
    "https://didayaa.cv:8787"
  );
  equal(api.migrateLegacyOfficialEndpoint("https://didayaa.cv:8787"), "https://didayaa.cv:8787");
  equal(api.migrateLegacyOfficialEndpoint("https://chat.example.com:8787"), "https://chat.example.com:8787");
  equal(api.migrateLegacyOfficialEndpoint("http://127.0.0.1:8787"), "http://127.0.0.1:8787");
  equal(api.migrateLegacyOfficialEndpoint("https://2.180.49.141:9999"), "https://2.180.49.141:9999");
  equal(api.migrateLegacyOfficialEndpoint("https://2.180.49.141:8787/custom"), "https://2.180.49.141:8787/custom");
  equal(api.migrateLegacyOfficialEndpoint("https://2.180.49.141:8787/?x=1"), "https://2.180.49.141:8787/?x=1");
  equal(api.migrateLegacyOfficialEndpoint("https://2.180.49.141:8787/#frag"), "https://2.180.49.141:8787/#frag");
  equal(api.migrateLegacyOfficialEndpoint("https://user:pass@2.180.49.141:8787"), "https://user:pass@2.180.49.141:8787");
  equal(api.migrateLegacyOfficialEndpoint("not a url"), "not a url");
});
check("isLoopbackHttpUrl is true only for loopback http://", () => {
  equal(api.isLoopbackHttpUrl("http://127.0.0.1:8787"), true);
  equal(api.isLoopbackHttpUrl("http://localhost:8787"), true);
  equal(api.isLoopbackHttpUrl("http://10.0.0.5:8787"), false);
  equal(api.isLoopbackHttpUrl("https://127.0.0.1:8787"), false);
});

console.log("DTLS-SRTP verification");
function reportOf(entries) {
  return new Map(entries.map((e) => [e.id ?? String(Math.random()), e]));
}
const pair = { id: "CP1", type: "candidate-pair", state: "succeeded", nominated: true, selected: true, transportId: "T1" };
check("connected DTLS transport with SRTP cipher is verified", () => {
  const r = voice.parseDtlsSrtpStats(
    reportOf([
      pair,
      {
        id: "T1",
        type: "transport",
        dtlsState: "connected",
        srtpCipher: "AEAD_AES_128_GCM",
        dtlsCipher: "TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256",
        tlsVersion: "FEFD",
      },
    ])
  );
  equal(r.status, "verified");
  equal(r.srtpCipher, "AEAD_AES_128_GCM");
  equal(r.dtlsState, "connected");
  equal(r.tlsVersion, "DTLS 1.2");
});
check("DTLS 1.3 wire version is normalized", () => {
  const r = voice.parseDtlsSrtpStats(
    reportOf([{ id: "T1", type: "transport", dtlsState: "connected", srtpCipher: "AEAD_AES_256_GCM", tlsVersion: "FEFC" }])
  );
  equal(r.status, "verified");
  equal(r.tlsVersion, "DTLS 1.3");
});
check("negotiating DTLS transport stays pending", () => {
  const r = voice.parseDtlsSrtpStats(reportOf([{ id: "T1", type: "transport", dtlsState: "connecting" }]));
  equal(r.status, "pending");
});
check("connected transport without SRTP cipher is not verified", () => {
  const r = voice.parseDtlsSrtpStats(reportOf([{ id: "T1", type: "transport", dtlsState: "connected" }]));
  equal(r.status, "unverified");
});
check("stats without a transport are unverified", () => {
  const r = voice.parseDtlsSrtpStats(reportOf([pair]));
  equal(r.status, "unverified");
});
check("older engine without dtlsState verifies via active pair + SRTP cipher", () => {
  const r = voice.parseDtlsSrtpStats(reportOf([pair, { id: "T1", type: "transport", srtpCipher: "AES_CM_128_HMAC_SHA1_80" }]));
  equal(r.status, "verified");
  equal(r.srtpCipher, "AES_CM_128_HMAC_SHA1_80");
});
check("older engine without dtlsState or SRTP cipher is unverified", () => {
  const r = voice.parseDtlsSrtpStats(reportOf([pair, { id: "T1", type: "transport", iceState: "connected" }]));
  equal(r.status, "unverified");
});
check("non-map stats report is unsupported", () => {
  equal(voice.parseDtlsSrtpStats(null).status, "unsupported");
});
// Async checks evaluated separately (the check helper is synchronous).
{
  let ok = false;
  try {
    equal((await voice.inspectDtlsSrtp(null)).status, "unsupported");
    const r = await voice.inspectDtlsSrtp({
      getStats: async () =>
        reportOf([{ id: "T1", type: "transport", dtlsState: "connected", srtpCipher: "AEAD_AES_128_GCM" }]),
    });
    equal(r.status, "verified");
    const bad = await voice.inspectDtlsSrtp({
      getStats: async () => {
        throw new Error("stats failed");
      },
    });
    equal(bad.status, "unverified");
    ok = true;
  } catch (e) {
    console.error(`  FAIL  inspectDtlsSrtp async: ${e.message}`);
    process.exitCode = 1;
  }
  if (ok) {
    passed += 1;
    console.log("  PASS  inspectDtlsSrtp handles live stats, missing getStats and errors fail-closed");
  }
}

console.log("Dictionaries");
check("hostDictionary En/Fa have identical keys and new TLS/error strings", () => {
  const s = fs.readFileSync(path.join(ROOT, "src", "i18n", "hostDictionary.ts"), "utf8");
  const [en, fa] = s.split("export const hostFa");
  const keys = (x) => [...x.matchAll(/^\s*"([^"]+)"\s*:/gm)].map((m) => m[1]);
  const ek = keys(en);
  const fk = keys(fa);
  equal(JSON.stringify(fk), JSON.stringify(ek), "key parity");
  for (const k of [
    "hostSetup.errTlsRequired",
    "hostDash.tlsReload",
    "hostDash.tlsNotTrusted",
    "connect.errInsecureEndpoint",
  ]) {
    if (!ek.includes(k)) throw new Error(`missing key ${k}`);
  }
});

console.log(`security unit checks: ${passed} passed`);
