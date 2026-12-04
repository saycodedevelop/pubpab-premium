// node --test scripts/release.test.mjs
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import {
  buildLatestJson,
  checkRelease,
  parseChangelog,
  pngSize,
  releaseFiles,
  STORE_LIMITS,
  storeNotes,
  updaterTargets,
  verifyUpdaterSignature,
  versionCode,
} from "./release.mjs";

const HERE = dirname(fileURLToPath(import.meta.url));
const ROOT = join(HERE, "..");

test("เลขเวอร์ชันใน repo ตรงกัน และ CHANGELOG.md ครบ", () => {
  assert.deepEqual(checkRelease(ROOT), []);
});

test("versionCode เหมือน apk/app/build.gradle.kts", () => {
  assert.equal(versionCode("0.3.0"), 3000);
  assert.equal(versionCode("0.4.0"), 4000);
  assert.equal(versionCode("1.2.3"), 1_002_003);
});

test("แยก CHANGELOG ตามเวอร์ชันและภาษา", () => {
  const text = [
    "# Changelog",
    "intro",
    "## 1.1.0 — 2026-02-01",
    "### ไทย",
    "- ใหม่",
    "  - ย่อย",
    "### English",
    "- New",
    "",
    "## 1.0.0 — 2026-01-01",
    "### ไทย",
    "- แรก",
    "### English",
    "- First",
  ].join("\r\n");
  assert.deepEqual(parseChangelog(text), [
    { version: "1.1.0", date: "2026-02-01", th: "- ใหม่\n  - ย่อย", en: "- New" },
    { version: "1.0.0", date: "2026-01-01", th: "- แรก", en: "- First" },
  ]);
  assert.throws(() => parseChangelog("## 1.0.0\n### Français\n- x"), /ไทย/);
  assert.throws(() => parseChangelog("## 1.0.0\n## v1.0.1"), /รูปแบบ/);
});

test("latest.json ตรงกับ fixture ที่เทสของแอปคอม (Rust) และ Android (Kotlin) ใช้", () => {
  const v = "9.8.7";
  const signatures = Object.fromEntries(Object.values(releaseFiles(v)).map((n) => [n, `SIG-${n}`]));
  const json = buildLatestJson({
    version: v,
    entry: { th: "- **อัปเดต** ในแอป\n  - Android", en: "- **In-app** updates\n  - Android" },
    signatures,
    apkSha256: "ab".repeat(32),
    pubDate: "2026-01-31T12:00:00Z",
  });
  const fixture = JSON.parse(readFileSync(join(HERE, "fixtures/latest.json"), "utf8"));
  assert.deepEqual(json, fixture);
  // ทุกไฟล์อัปเดตมีลายเซ็นของตัวเอง
  for (const [target, name] of Object.entries(updaterTargets(v))) {
    assert.equal(json.platforms[target].signature, `SIG-${name}`);
    assert.ok(json.platforms[target].url.endsWith(`/v${v}/${name}`));
  }
});

// ลายเซ็นจริงจากกุญแจใน .signing/ (เซ็นไฟล์ที่มีข้อความ VECTOR) — ลายเซ็นไม่ใช่ความลับ
const VECTOR = "PubPab updater test vector\n";
const VECTOR_SIG =
  "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVRbDVYS1RhdzRYQzA5NEd4Vko1QVliTDR3Q0ZFSzh1NWM3c0kvWmpRbHB2UFJPZ2NhSE1rYTEzRWV2d09RekZ5ZWlSNENlSGZNd1RlSWE4L0d2REI4ZCtMSnZ4Zjg1dlFJPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2Mzc4MzQ2CWZpbGU6dmVjdG9yLnR4dAo0VlNKWkgveENicEJmNHM5Y2ZkRHQrZTltTjJrRGF0WVFKVWxQbjhvTHhERG5xY0QraTNadE5Tcy9lSm5NU281UmNQakovYXF5YXFGazY2ZGYwTTNDdz09Cg==";

test("ตรวจลายเซ็นไฟล์อัปเดตกับกุญแจสาธารณะใน tauri.conf.json", () => {
  const pubkey = JSON.parse(readFileSync(join(ROOT, "desktop/src-tauri/tauri.conf.json"), "utf8")).plugins.updater.pubkey;
  assert.equal(verifyUpdaterSignature(Buffer.from(VECTOR), VECTOR_SIG, pubkey), true);
  // ไฟล์ถูกแก้ = ไม่ผ่าน
  assert.equal(verifyUpdaterSignature(Buffer.from(VECTOR + "x"), VECTOR_SIG, pubkey), false);
  // trusted comment ถูกแก้ = ไม่ผ่าน
  const lines = Buffer.from(VECTOR_SIG, "base64").toString().split("\n");
  lines[2] = lines[2].replace("vector.txt", "other.txt");
  assert.equal(verifyUpdaterSignature(Buffer.from(VECTOR), Buffer.from(lines.join("\n")).toString("base64"), pubkey), false);
});

test("มีอะไรใหม่บนหน้าร้าน: เฉพาะเรื่องของ Android เป็นข้อความธรรมดา", () => {
  const md = [
    "- **ใหม่** ข้อของทุกเครื่อง [ลิงก์](https://example.com) และ `โค้ด`",
    "  - **Android:** ข้อย่อยของ Android",
    "  - **Windows / Mac / Linux:** ข้อย่อยของคอม",
    "    - ลึกลงไปของคอม",
    "- **Android:** ข้อหลักของ Android",
    "- **Android:** supports Android 16",
    "- **Linux:** ข้อของ Linux",
    "  - ข้อย่อยใต้ Linux",
    "- **แอปคอม** ข้อของแอปคอม",
    "- ข้อสุดท้าย",
  ].join("\n");
  assert.equal(
    storeNotes(md),
    ["• ใหม่ ข้อของทุกเครื่อง ลิงก์ และ โค้ด", "  ◦ ข้อย่อยของ Android", "• ข้อหลักของ Android", "• Supports Android 16", "• ข้อสุดท้าย"].join("\n"),
  );
});

test("มีอะไรใหม่ยาวเกิน: ตัดข้อย่อยก่อน ยังเกินอีกต้องย่อ CHANGELOG เอง", () => {
  const long = "ก".repeat(200);
  const md = [`- ${long}`, `  - ${long}`, `- ${long}`].join("\n");
  assert.equal(storeNotes(md), `• ${long}\n• ${long}`);
  assert.throws(() => storeNotes([`- ${long}`, `- ${long}`, `- ${long}`].join("\n")), /ย่อข้อหลัก/);
  assert.equal(STORE_LIMITS.notes, 500);
});

test("CHANGELOG ทุกเวอร์ชันย่อเป็นมีอะไรใหม่ของหน้าร้านได้ (ไม่เกิน 500 ตัวอักษร)", () => {
  for (const e of parseChangelog(readFileSync(join(ROOT, "CHANGELOG.md"), "utf8"))) {
    for (const lang of ["th", "en"]) assert.ok([...storeNotes(e[lang])].length <= 500, `${e.version} ${lang}`);
  }
});

test("อ่านขนาดภาพ PNG จาก header", () => {
  const icon = readFileSync(join(ROOT, "fastlane/metadata/android/en-US/images/icon.png"));
  assert.deepEqual(pngSize(icon), { width: 512, height: 512 });
  assert.equal(pngSize(Buffer.from("not a png at all, really not")), null);
});
