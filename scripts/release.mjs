#!/usr/bin/env node
/**
 * ออก release ของแอป PubPab ทุกระบบ (ใช้ Node 20+ ไม่ต้องติดตั้งอะไรเพิ่ม)
 *
 *   node scripts/release.mjs check               เลขเวอร์ชันตรงกันทุกที่ + CHANGELOG.md มีหัวข้อของเวอร์ชันนี้ (CI รันทุก PR)
 *   node scripts/release.mjs download <dir>      โหลดไฟล์ที่ CI build จาก commit บน main (--sha <commit> เลือก commit เอง)
 *   node scripts/release.mjs apk <dir>           build + เซ็น APK (flavor github) ด้วยกุญแจใน .signing/
 *   node scripts/release.mjs prepare <dir>       เซ็นไฟล์อัปเดต, เขียน latest.json, SHA256SUMS.txt, RELEASE_NOTES.md
 *   node scripts/release.mjs publish <dir> --target <commit> [--title "..."]   สร้าง GitHub release (gh)
 *
 * กุญแจทั้งหมดอยู่ใน .signing/ บนเครื่องผู้ออก release เท่านั้น (ไม่อยู่ใน repo และไม่อยู่ใน GitHub)
 * - pubpab-release.p12 + password.txt                  เซ็น APK
 * - tauri-updater.key + tauri-updater-password.txt     เซ็นไฟล์อัปเดตของแอปคอม (กุญแจสาธารณะอยู่ใน tauri.conf.json)
 */
import { spawnSync } from "node:child_process";
import { createHash, createPublicKey, verify } from "node:crypto";
import { copyFileSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from "node:fs";
import { basename, dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const SIGNING = join(ROOT, ".signing");
const REPO = "saycodedevelop/pubpab-premium";
const APK_CERT_SHA256 = "0c87e52fead1f1b3494b17f95730d92c2e27b932f90146a1763ec38c9c6f03ef";
/** workflow ที่ build ไฟล์ release → ชื่อ artifact */
const CI_ARTIFACTS = {
  "windows.yml": ["pubpab-windows-setup"],
  "linux.yml": ["pubpab-linux-packages"],
  "macos.yml": ["pubpab-macos-apple-silicon", "pubpab-macos-intel"],
};

// ---------- เวอร์ชัน + CHANGELOG ----------

export function appVersions(root = ROOT) {
  const gradle = readFileSync(join(root, "apk/gradle.properties"), "utf8").match(/^appVersion=(.+)$/m)?.[1]?.trim();
  const cargo = readFileSync(join(root, "desktop/Cargo.toml"), "utf8")
    .match(/\[workspace\.package\][^[]*?^version\s*=\s*"([^"]+)"/ms)?.[1];
  return { android: gradle, desktop: cargo };
}

/** versionCode ของ Android = major·1,000,000 + minor·1,000 + patch (เหมือน apk/app/build.gradle.kts) */
export function versionCode(version) {
  const [major, minor, patch] = version.split(".").map(Number);
  return major * 1_000_000 + minor * 1000 + patch;
}

/** แยก CHANGELOG.md เป็นรายเวอร์ชัน: [{ version, date, th, en }] (ใหม่สุดก่อน) */
export function parseChangelog(text) {
  const entries = [];
  let entry = null;
  let lang = null;
  for (const line of text.split(/\r?\n/)) {
    const head = /^## (\d+\.\d+\.\d+)(?:\s+—\s+(\d{4}-\d{2}-\d{2}))?\s*$/.exec(line);
    if (head) {
      entry = { version: head[1], date: head[2] ?? null, th: "", en: "" };
      entries.push(entry);
      lang = null;
      continue;
    }
    if (!entry) continue;
    if (/^## /.test(line)) throw new Error(`หัวข้อเวอร์ชันผิดรูปแบบ: "${line}" (ต้องเป็น "## 1.2.3 — 2026-01-31")`);
    if (/^### ไทย\s*$/.test(line)) lang = "th";
    else if (/^### English\s*$/.test(line)) lang = "en";
    else if (/^### /.test(line)) throw new Error(`${entry.version}: หัวข้อย่อยต้องเป็น "### ไทย" หรือ "### English" ไม่ใช่ "${line}"`);
    else if (lang) entry[lang] += line + "\n";
  }
  for (const e of entries) {
    e.th = e.th.trim();
    e.en = e.en.trim();
  }
  return entries;
}

const newer = (a, b) => versionCode(a) > versionCode(b);

/** ปัญหาของเวอร์ชัน/CHANGELOG (ว่าง = ผ่าน) */
export function checkRelease(root = ROOT) {
  const problems = [];
  const { android, desktop } = appVersions(root);
  if (!android || !desktop) problems.push("หาเลขเวอร์ชันไม่เจอใน apk/gradle.properties หรือ desktop/Cargo.toml");
  else if (android !== desktop) problems.push(`เลขเวอร์ชันไม่ตรงกัน: Android ${android}, แอปคอม ${desktop}`);
  if (android && !/^\d+\.\d+\.\d+$/.test(android)) problems.push(`เลขเวอร์ชัน "${android}" ต้องเป็นแบบ 1.2.3`);
  let entries = [];
  try {
    entries = parseChangelog(readFileSync(join(root, "CHANGELOG.md"), "utf8"));
  } catch (e) {
    problems.push(`CHANGELOG.md: ${e.message}`);
  }
  if (!entries.length) problems.push("CHANGELOG.md ไม่มีหัวข้อเวอร์ชันเลย");
  else if (android && entries[0].version !== android)
    problems.push(`หัวข้อบนสุดของ CHANGELOG.md เป็น ${entries[0].version} แต่แอปเป็น ${android} — เพิ่ม "## ${android} — วันที่" ไว้บนสุด`);
  for (const [i, e] of entries.entries()) {
    if (!e.date) problems.push(`CHANGELOG.md ${e.version}: ไม่มีวันที่ (## ${e.version} — 2026-01-31)`);
    if (!e.th) problems.push(`CHANGELOG.md ${e.version}: ไม่มีข้อความใต้ "### ไทย"`);
    if (!e.en) problems.push(`CHANGELOG.md ${e.version}: ไม่มีข้อความใต้ "### English"`);
    const next = entries[i + 1];
    if (next && !newer(e.version, next.version)) problems.push(`CHANGELOG.md: ${e.version} ต้องใหม่กว่า ${next.version} ที่อยู่ข้างล่าง`);
  }
  return problems;
}

// ---------- ไฟล์ใน release ----------

/** ไฟล์ที่ต้องมีใน release ของเวอร์ชัน v (ชื่อ = ชื่อที่ CI/gradle ตั้ง ยกเว้น .exe กับ .apk ที่ตั้งใหม่ให้อ่านง่าย) */
export function releaseFiles(v) {
  return {
    apk: `PubPab-${v}-android.apk`,
    exe: `PubPab-${v}-windows-setup.exe`,
    dmgArm: `PubPab_${v}_aarch64.dmg`,
    dmgIntel: `PubPab_${v}_x64.dmg`,
    appArm: `PubPab_${v}_aarch64.app.tar.gz`,
    appIntel: `PubPab_${v}_x64.app.tar.gz`,
    deb: `PubPab_${v}_amd64.deb`,
    rpm: `PubPab-${v}-1.x86_64.rpm`,
    appImage: `PubPab_${v}_amd64.AppImage`,
  };
}

/** key ใน latest.json ที่ tauri-plugin-updater หา ({os}-{arch}-{ชนิดที่ติดตั้ง} ก่อน แล้วค่อย {os}-{arch}) → ไฟล์ */
export function updaterTargets(v) {
  const f = releaseFiles(v);
  return {
    "windows-x86_64": f.exe,
    "darwin-aarch64": f.appArm,
    "darwin-x86_64": f.appIntel,
    "linux-x86_64": f.appImage,
    "linux-x86_64-appimage": f.appImage,
    "linux-x86_64-deb": f.deb,
    "linux-x86_64-rpm": f.rpm,
  };
}

const downloadUrl = (v, name) => `https://github.com/${REPO}/releases/download/v${v}/${name}`;

export function buildLatestJson({ version, entry, signatures, apkSha256, pubDate }) {
  const platforms = {};
  for (const [target, name] of Object.entries(updaterTargets(version))) {
    platforms[target] = { signature: signatures[name], url: downloadUrl(version, name) };
  }
  return {
    version,
    notes: entry.en,
    notes_i18n: { th: entry.th, en: entry.en },
    pub_date: pubDate,
    platforms,
    android: {
      version,
      versionCode: versionCode(version),
      url: downloadUrl(version, releaseFiles(version).apk),
      sha256: apkSha256,
    },
  };
}

// ---------- ลายเซ็นไฟล์อัปเดต (minisign แบบที่ tauri ใช้) ----------

const sha256File = (path) => createHash("sha256").update(readFileSync(path)).digest("hex");

/** ตรวจลายเซ็น minisign (ed25519 ของ BLAKE2b-512 ของไฟล์) กับกุญแจสาธารณะใน tauri.conf.json — แบบเดียวกับที่แอปตรวจ */
export function verifyUpdaterSignature(data, signatureB64, pubkeyB64) {
  const pubLines = Buffer.from(pubkeyB64, "base64").toString("utf8").trim().split("\n");
  const pub = Buffer.from(pubLines[pubLines.length - 1], "base64");
  const sigLines = Buffer.from(signatureB64, "base64").toString("utf8").trim().split("\n");
  const sig = Buffer.from(sigLines[1], "base64");
  const trusted = sigLines[2]?.replace(/^trusted comment: /, "") ?? "";
  const globalSig = Buffer.from(sigLines[3] ?? "", "base64");
  if (pub.length !== 42 || sig.length !== 74) return false;
  if (!pub.subarray(2, 10).equals(sig.subarray(2, 10))) return false; // key id ไม่ตรง = เซ็นด้วยกุญแจอื่น
  const key = createPublicKey({
    key: Buffer.concat([Buffer.from("302a300506032b6570032100", "hex"), pub.subarray(10)]),
    format: "der",
    type: "spki",
  });
  const hashed = sig.subarray(0, 2).toString() === "ED";
  const message = hashed ? createHash("blake2b512").update(data).digest() : data;
  if (!verify(null, message, key, sig.subarray(10))) return false;
  return verify(null, Buffer.concat([sig.subarray(10), Buffer.from(trusted)]), key, globalSig);
}

function signUpdaterFile(path) {
  const keyPath = join(SIGNING, "tauri-updater.key");
  const password = readFileSync(join(SIGNING, "tauri-updater-password.txt"), "utf8").trim();
  const cli = join(ROOT, "desktop/node_modules/@tauri-apps/cli/tauri.js");
  if (!existsSync(cli)) fail("ไม่มี Tauri CLI — รัน npm ci ในโฟลเดอร์ desktop ก่อน");
  rmSync(`${path}.sig`, { force: true });
  // รหัสผ่านส่งทาง env (ไม่โผล่ในรายการ process) — ล้าง TAURI_SIGNING_PRIVATE_KEY ที่อาจตั้งไว้ ไม่ให้ชนกับ --private-key-path
  const env = { ...process.env, TAURI_SIGNING_PRIVATE_KEY_PASSWORD: password };
  delete env.TAURI_SIGNING_PRIVATE_KEY;
  run(process.execPath, [cli, "signer", "sign", "--private-key-path", keyPath, path], { env, quiet: true });
  const signature = readFileSync(`${path}.sig`, "utf8").trim();
  rmSync(`${path}.sig`);
  return signature;
}

// ---------- คำสั่ง ----------

function fail(message) {
  console.error(`✗ ${message}`);
  process.exit(1);
}

function run(cmd, args, { env, quiet = false, cwd = ROOT } = {}) {
  const r = spawnSync(cmd, args, { cwd, env: env ?? process.env, encoding: "utf8", stdio: quiet ? "pipe" : "inherit" });
  if (r.error) fail(`${cmd}: ${r.error.message}`);
  if (r.status !== 0) fail(`${basename(cmd)} ${args[0] ?? ""} ไม่สำเร็จ${quiet ? `\n${r.stdout ?? ""}${r.stderr ?? ""}` : ""}`);
  return r.stdout ?? "";
}

function currentVersion() {
  const problems = checkRelease();
  if (problems.length) fail(`ยังออก release ไม่ได้:\n  - ${problems.join("\n  - ")}`);
  return appVersions().android;
}

function changelogEntry(version) {
  return parseChangelog(readFileSync(join(ROOT, "CHANGELOG.md"), "utf8")).find((e) => e.version === version);
}

function checkSums(dir) {
  const sums = join(dir, "SHA256SUMS.txt");
  for (const line of readFileSync(sums, "utf8").split(/\r?\n/).filter(Boolean)) {
    const [hash, name] = line.split(/\s+\*?/);
    if (sha256File(join(dir, name)) !== hash) fail(`${name} ไม่ตรงกับ SHA256SUMS.txt ของ CI`);
  }
}

function cmdCheck() {
  const problems = checkRelease();
  if (problems.length) fail(`พบปัญหา:\n  - ${problems.join("\n  - ")}`);
  const { android } = appVersions();
  console.log(`✓ เวอร์ชัน ${android} (versionCode ${versionCode(android)}) ตรงกันทุกที่ และมีใน CHANGELOG.md ทั้งไทยและอังกฤษ`);
}

function cmdDownload(dir, sha) {
  const version = currentVersion();
  const commit = sha ?? run("git", ["rev-parse", "origin/main"], { quiet: true }).trim();
  mkdirSync(dir, { recursive: true });
  const names = releaseFiles(version);
  for (const [workflow, artifacts] of Object.entries(CI_ARTIFACTS)) {
    const runs = JSON.parse(
      run("gh", ["run", "list", "-R", REPO, "--workflow", workflow, "--commit", commit, "--json", "databaseId,conclusion,status"], {
        quiet: true,
      }),
    );
    const ok = runs.find((r) => r.status === "completed" && r.conclusion === "success");
    if (!ok) fail(`${workflow} ยังไม่ผ่านที่ commit ${commit.slice(0, 7)} (${runs.map((r) => r.conclusion || r.status).join(", ") || "ไม่มี run"})`);
    for (const artifact of artifacts) {
      const into = join(dir, ".ci", artifact);
      rmSync(into, { recursive: true, force: true });
      run("gh", ["run", "download", String(ok.databaseId), "-R", REPO, "-n", artifact, "-D", into], { quiet: true });
      checkSums(into);
      for (const file of readdirSync(into)) {
        if (file === "SHA256SUMS.txt") continue;
        // ตัวติดตั้ง Windows ตั้งชื่อใหม่ให้อ่านง่าย (CI ตั้งเป็น PubPab_x.y.z_x64-setup.exe)
        const target = /-setup\.exe$/.test(file) ? names.exe : file;
        copyFileSync(join(into, file), join(dir, target));
      }
      console.log(`✓ ${artifact} (run ${ok.databaseId}) ตรง SHA256SUMS ของ CI`);
    }
  }
  rmSync(join(dir, ".ci"), { recursive: true, force: true });
  console.log(`✓ ไฟล์จาก CI ของ commit ${commit.slice(0, 7)} อยู่ใน ${dir}`);
}

function cmdApk(dir) {
  const version = currentVersion();
  const env = {
    ...process.env,
    PUBPAB_KEYSTORE_PATH: join(SIGNING, "pubpab-release.p12"),
    PUBPAB_KEYSTORE_PASSWORD: readFileSync(join(SIGNING, "password.txt"), "utf8").trim(),
    PUBPAB_KEY_ALIAS: "pubpab",
  };
  env.PUBPAB_KEY_PASSWORD = env.PUBPAB_KEYSTORE_PASSWORD;
  if (!env.JAVA_HOME) fail("ตั้ง JAVA_HOME ก่อน (JDK 17+)");
  const apkDir = join(ROOT, "apk");
  const win = process.platform === "win32";
  const gradlew = join(apkDir, win ? "gradlew.bat" : "gradlew");
  run(win ? "cmd.exe" : gradlew, [...(win ? ["/c", gradlew] : []), ":app:clean", ":app:assembleGithubRelease", "--console=plain", "-q"], {
    env,
    cwd: apkDir,
  });
  const built = join(apkDir, "app/build/outputs/apk/github/release/app-github-release.apk");
  if (!existsSync(built)) fail("ไม่พบ APK ที่เซ็นแล้ว — PUBPAB_KEYSTORE_PATH ถูกไหม");
  // ตรวจใบรับรองกับ apksigner ของ Android SDK
  const sdk = readFileSync(join(apkDir, "local.properties"), "utf8").match(/^sdk\.dir=(.+)$/m)?.[1]?.replace(/\\:/g, ":").replace(/\\\\/g, "\\");
  const tools = sdk && readdirSync(join(sdk, "build-tools")).sort().at(-1);
  if (!tools) fail("หา Android SDK build-tools ไม่เจอ (sdk.dir ใน apk/local.properties)");
  const apksigner = join(sdk, "build-tools", tools, "lib", "apksigner.jar");
  const certs = run(join(env.JAVA_HOME, "bin", win ? "java.exe" : "java"), ["-jar", apksigner, "verify", "--print-certs", built], { quiet: true });
  if (!certs.includes(`certificate SHA-256 digest: ${APK_CERT_SHA256}`)) fail("APK ไม่ได้เซ็นด้วยกุญแจของ PubPab");
  mkdirSync(dir, { recursive: true });
  copyFileSync(built, join(dir, releaseFiles(version).apk));
  console.log(`✓ ${releaseFiles(version).apk} เซ็นด้วยใบรับรอง ${APK_CERT_SHA256.slice(0, 16)}…`);
}

function cmdPrepare(dir) {
  const version = currentVersion();
  const names = releaseFiles(version);
  const missing = Object.values(names).filter((n) => !existsSync(join(dir, n)));
  if (missing.length) fail(`ไฟล์ยังไม่ครบใน ${dir}:\n  - ${missing.join("\n  - ")}`);
  const extra = readdirSync(dir).filter(
    (n) => !Object.values(names).includes(n) && !["latest.json", "SHA256SUMS.txt", "RELEASE_NOTES.md"].includes(n) && statSync(join(dir, n)).isFile(),
  );
  if (extra.length) fail(`มีไฟล์ที่ไม่ใช่ของ ${version} ใน ${dir}: ${extra.join(", ")}`);

  const entry = changelogEntry(version);
  const pubkey = JSON.parse(readFileSync(join(ROOT, "desktop/src-tauri/tauri.conf.json"), "utf8")).plugins.updater.pubkey;
  const signatures = {};
  for (const name of new Set(Object.values(updaterTargets(version)))) {
    const signature = signUpdaterFile(join(dir, name));
    if (!verifyUpdaterSignature(readFileSync(join(dir, name)), signature, pubkey))
      fail(`ลายเซ็นของ ${name} ไม่ผ่านกุญแจสาธารณะใน tauri.conf.json — กุญแจใน .signing/ ไม่ใช่ชุดเดียวกัน`);
    signatures[name] = signature;
    console.log(`✓ เซ็นและตรวจลายเซ็น ${name}`);
  }
  const latest = buildLatestJson({
    version,
    entry,
    signatures,
    apkSha256: sha256File(join(dir, names.apk)),
    pubDate: new Date().toISOString().replace(/\.\d{3}Z$/, "Z"),
  });
  writeFileSync(join(dir, "latest.json"), JSON.stringify(latest, null, 2) + "\n");

  const assets = [...Object.values(names), "latest.json"];
  writeFileSync(join(dir, "SHA256SUMS.txt"), assets.map((n) => `${sha256File(join(dir, n))}  ${n}`).join("\n") + "\n");

  const template = readFileSync(join(ROOT, "scripts/release-notes.md"), "utf8");
  const notes = template
    .replaceAll("{{version}}", version)
    .replaceAll("{{changes_th}}", entry.th)
    .replaceAll("{{changes_en}}", entry.en)
    .replaceAll("{{apk_cert}}", APK_CERT_SHA256);
  if (/\{\{\w+\}\}/.test(notes)) fail(`scripts/release-notes.md มีตัวแปรที่ไม่รู้จัก: ${notes.match(/\{\{\w+\}\}/)[0]}`);
  writeFileSync(join(dir, "RELEASE_NOTES.md"), notes);
  console.log(`✓ latest.json, SHA256SUMS.txt (${assets.length} ไฟล์) และ RELEASE_NOTES.md อยู่ใน ${dir}`);
}

function cmdPublish(dir, target, title) {
  const version = currentVersion();
  if (!target) fail("ระบุ --target <commit บน main ที่ CI build ไฟล์เหล่านี้>");
  const assets = [...Object.values(releaseFiles(version)), "latest.json", "SHA256SUMS.txt"].map((n) => join(dir, n));
  const missing = assets.filter((p) => !existsSync(p));
  if (missing.length) fail(`ยังไม่ได้ prepare: ไม่มี ${missing.map((p) => basename(p)).join(", ")}`);
  checkSums(dir);
  run("gh", [
    "release", "create", `v${version}`, "-R", REPO, "--target", target, "--latest",
    "--title", title ?? `PubPab ${version}`, "--notes-file", join(dir, "RELEASE_NOTES.md"), ...assets,
  ]);
  console.log(`✓ ออก v${version} แล้ว: https://github.com/${REPO}/releases/tag/v${version}`);
}

function option(args, name) {
  const i = args.indexOf(name);
  return i >= 0 ? args[i + 1] : undefined;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const [cmd, ...args] = process.argv.slice(2);
  const dir = args[0] && !args[0].startsWith("--") ? resolve(args[0]) : undefined;
  const needDir = () => dir ?? fail(`ระบุโฟลเดอร์ เช่น node scripts/release.mjs ${cmd} ../release-files`);
  switch (cmd) {
    case "check":
      cmdCheck();
      break;
    case "download":
      cmdDownload(needDir(), option(args, "--sha"));
      break;
    case "apk":
      cmdApk(needDir());
      break;
    case "prepare":
      cmdPrepare(needDir());
      break;
    case "publish":
      cmdPublish(needDir(), option(args, "--target"), option(args, "--title"));
      break;
    default:
      console.log(readFileSync(fileURLToPath(import.meta.url), "utf8").split("*/")[0]);
      process.exit(cmd ? 1 : 0);
  }
}
