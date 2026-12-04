//! อัปเดตแอปจาก release ล่าสุดบน GitHub (tauri-plugin-updater)
//!
//! - ไฟล์ `latest.json` ใน release บอกเวอร์ชัน, ลิงก์ไฟล์ของแต่ละระบบ และลายเซ็น (เซ็นด้วยกุญแจใน `.signing/`
//!   ตอนออก release ด้วย `scripts/release.mjs` — กุญแจสาธารณะอยู่ใน tauri.conf.json)
//! - หน้าเว็บเรียก `check_update` ตอนเปิด แล้วแสดงแถบ "มีเวอร์ชันใหม่" + changelog ตามภาษาที่เลือก
//! - `install_update` โหลด + ติดตั้ง แล้วเปิดแอปใหม่ (Windows: ตัวติดตั้ง NSIS ปิดแอปให้เอง)
//! - Linux: AppImage เขียนทับไฟล์เดิม, .deb/.rpm ติดตั้งด้วย `pkexec dpkg -i` / `pkexec rpm -U` (ถามรหัสผ่านเครื่อง)
//!   ตัว plugin รู้ว่าลงแบบไหนจากเครื่องหมายที่ Tauri CLI ฝังไว้ในไฟล์แอปตอน bundle แล้วเลือกไฟล์ใน latest.json
//!   ตาม key `linux-x86_64-deb` / `linux-x86_64-rpm` / `linux-x86_64` (AppImage)
//! - แอปที่ไม่รู้ว่าลงแบบไหน (build เอง) อัปเดตในแอปไม่ได้ → หน้าเว็บพาไปหน้า release ให้โหลดเอง

use crate::commands::AppState;
use crate::error::AppError;
use serde::Serialize;
use serde_json::{json, Value};
use std::collections::BTreeMap;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Mutex;
use tauri::{AppHandle, Emitter, Manager, Runtime, State};
use tauri_plugin_updater::{Update, UpdaterExt};

/// ความคืบหน้าการโหลด `{ downloaded, total }` (total = null ถ้า server ไม่บอกขนาด)
pub const EVENT_UPDATE_PROGRESS: &str = "pubpab:update-progress";
/// หน้าโหลดแอปทุกระบบ (เวอร์ชันล่าสุด)
pub const RELEASES_PAGE: &str = "https://github.com/saycodedevelop/pubpab-premium/releases/latest";

/// เวอร์ชันใหม่ที่เจอล่าสุด — `install_update` ใช้ตัวนี้
#[derive(Default)]
pub struct UpdateState {
    /// มี plugin updater ไหม (แอปจริงเปิดใน `run()`, เทสไม่มี — `app.updater()` จะ panic ถ้าไม่มี plugin)
    enabled: AtomicBool,
    pending: Mutex<Option<Update>>,
}

impl UpdateState {
    pub fn enable(&self) {
        self.enabled.store(true, Ordering::Relaxed);
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateInfo {
    pub version: String,
    pub current: String,
    /// changelog แยกภาษา เช่น `{ "th": "...", "en": "..." }` (หน้าเว็บเลือกภาษาที่ตรงที่สุด)
    pub notes: BTreeMap<String, String>,
    /// ติดตั้งในแอปได้ไหม — false = ต้องโหลดเองจาก `page`
    pub can_install: bool,
    pub page: &'static str,
}

/// ติดตั้งในแอปได้ไหม: Windows/macOS ได้เสมอ, Linux เฉพาะ AppImage / .deb / .rpm ที่มาจาก release
pub fn can_install() -> bool {
    #[cfg(target_os = "linux")]
    {
        use tauri::utils::{config::BundleType, platform::bundle_type};
        std::env::var_os("APPIMAGE").is_some()
            || matches!(bundle_type(), Some(BundleType::AppImage | BundleType::Deb | BundleType::Rpm))
    }
    #[cfg(not(target_os = "linux"))]
    {
        true
    }
}

/// changelog จาก `notes_i18n` ใน latest.json — ถ้าไม่มีใช้ `notes` เป็นภาษาอังกฤษ
pub fn notes_of(raw: &Value, body: Option<&str>) -> BTreeMap<String, String> {
    let mut notes: BTreeMap<String, String> = raw
        .get("notes_i18n")
        .and_then(Value::as_object)
        .map(|map| {
            map.iter()
                .filter_map(|(lang, text)| Some((lang.clone(), text.as_str()?.trim().to_owned())))
                .filter(|(_, text)| !text.is_empty())
                .collect()
        })
        .unwrap_or_default();
    if notes.is_empty() {
        if let Some(body) = body.map(str::trim).filter(|b| !b.is_empty()) {
            notes.insert("en".into(), body.to_owned());
        }
    }
    notes
}

fn info_of(update: &Update) -> UpdateInfo {
    UpdateInfo {
        version: update.version.clone(),
        current: update.current_version.clone(),
        notes: notes_of(&update.raw_json, update.body.as_deref()),
        can_install: can_install(),
        page: RELEASES_PAGE,
    }
}

/// มีเวอร์ชันใหม่ไหม — null = ใช้เวอร์ชันล่าสุดอยู่แล้ว
#[tauri::command]
pub async fn check_update<R: Runtime>(
    app: AppHandle<R>,
    state: State<'_, UpdateState>,
) -> Result<Option<UpdateInfo>, AppError> {
    if !state.enabled.load(Ordering::Relaxed) {
        return Err(AppError::with("update-check", "updater not available"));
    }
    let updater = app.updater().map_err(|e| AppError::with("update-check", e))?;
    let update = updater.check().await.map_err(|e| AppError::with("update-check", e))?;
    let info = update.as_ref().map(info_of);
    *state.pending.lock().unwrap_or_else(|e| e.into_inner()) = update;
    Ok(info)
}

/// โหลด + ติดตั้งเวอร์ชันที่ `check_update` เจอ แล้วเปิดแอปใหม่
#[tauri::command]
pub async fn install_update<R: Runtime>(app: AppHandle<R>, state: State<'_, UpdateState>) -> Result<(), AppError> {
    if !can_install() {
        return Err(AppError::new("update-manual"));
    }
    let update = state.pending.lock().unwrap_or_else(|e| e.into_inner()).clone().ok_or(AppError::new("update-none"))?;
    let progress = app.clone();
    let mut downloaded: u64 = 0;
    update
        .download_and_install(
            move |chunk, total| {
                downloaded += chunk as u64;
                let _ = progress.emit(EVENT_UPDATE_PROGRESS, json!({ "downloaded": downloaded, "total": total }));
            },
            || {},
        )
        .await
        .map_err(|e| AppError::with("update-install", e))?;
    // ลบไฟล์ชั่วคราว / ปิด LAN server ก่อน (เหมือนตอนปิดแอปปกติ)
    if let Some(files) = app.try_state::<AppState>() {
        files.shutdown();
    }
    app.restart()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn notes_prefer_translations() {
        let raw = json!({ "notes": "x", "notes_i18n": { "th": " ใหม่ ", "en": "New", "ja": "" } });
        let notes = notes_of(&raw, Some("x"));
        assert_eq!(notes.get("th").map(String::as_str), Some("ใหม่"));
        assert_eq!(notes.get("en").map(String::as_str), Some("New"));
        assert!(!notes.contains_key("ja"));
    }

    #[test]
    fn notes_fall_back_to_body() {
        let notes = notes_of(&json!({}), Some(" Fixes "));
        assert_eq!(notes.get("en").map(String::as_str), Some("Fixes"));
        assert!(notes_of(&json!({}), None).is_empty());
    }

    /// latest.json ที่ scripts/release.mjs สร้าง (fixture เดียวกับเทสของสคริปต์และแอป Android) อ่านได้ด้วย plugin จริง
    #[test]
    fn release_manifest_from_script_parses() {
        let raw: Value = serde_json::from_str(include_str!("../../../scripts/fixtures/latest.json")).unwrap();
        let release: tauri_plugin_updater::RemoteRelease = serde_json::from_value(raw.clone()).unwrap();
        assert_eq!(release.version.to_string(), "9.8.7");
        let base = "https://github.com/saycodedevelop/pubpab-premium/releases/download/v9.8.7/";
        for (target, file) in [
            ("windows-x86_64", "PubPab-9.8.7-windows-setup.exe"),
            ("darwin-aarch64", "PubPab_9.8.7_aarch64.app.tar.gz"),
            ("darwin-x86_64", "PubPab_9.8.7_x64.app.tar.gz"),
            ("linux-x86_64", "PubPab_9.8.7_amd64.AppImage"),
            ("linux-x86_64-appimage", "PubPab_9.8.7_amd64.AppImage"),
            ("linux-x86_64-deb", "PubPab_9.8.7_amd64.deb"),
            ("linux-x86_64-rpm", "PubPab-9.8.7-1.x86_64.rpm"),
        ] {
            assert_eq!(release.download_url(target).unwrap().as_str(), format!("{base}{file}"), "{target}");
            assert_eq!(release.signature(target).unwrap(), &format!("SIG-{file}"), "{target}");
        }
        let notes = notes_of(&raw, release.notes.as_deref());
        assert_eq!(
            notes.get("th").map(String::as_str),
            Some(
                "- **อัปเดต** ในแอป
  - Android"
            )
        );
        assert_eq!(notes.len(), 2);
    }

    #[test]
    fn install_only_where_supported() {
        if cfg!(target_os = "linux") {
            // เทสรันจาก cargo — ไม่ใช่ไฟล์จาก bundle และไม่ใช่ AppImage
            if std::env::var_os("APPIMAGE").is_none() {
                assert!(!can_install());
            }
        } else {
            assert!(can_install());
        }
    }
}
