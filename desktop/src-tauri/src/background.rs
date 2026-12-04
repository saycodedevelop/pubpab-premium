//! ทำงานเบื้องหลัง (เหมือนแอป Android): ปิดหน้าต่างแล้วยังอยู่ในห้อง, เปิดเองตอนเปิดเครื่อง,
//! เด้งแจ้งเตือนข้อความใหม่ตอนไม่ได้ดูหน้าต่างอยู่
//!
//! - ปิดหน้าต่าง = ซ่อนไว้ หน้าเว็บยังต่อห้องอยู่ — เปิดกลับได้จากไอคอน PubPab (ถาดระบบ / แถบเมนู Mac),
//!   แตะแจ้งเตือน, กดไอคอนใน Dock หรือเปิดแอปอีกครั้ง (single instance)
//! - Linux ที่ไม่มี libappindicator (ไม่มีไอคอนถาดระบบ) ย่อหน้าต่างแทนการซ่อน
//! - เปิดเครื่อง → แอปเปิดเองแบบซ่อนหน้าต่าง ([`BACKGROUND_ARG`])
//! - หน้าเว็บส่งข้อความแจ้งเตือนที่แปลแล้วมาให้ ([`notify`]) แอปเด้งเฉพาะตอนหน้าต่างไม่ได้อยู่ข้างหน้า
//! - ค่าตั้งค่าเก็บใน `settings.json` ในโฟลเดอร์ config ของแอป

use crate::error::AppError;
use serde::{Deserialize, Serialize};
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Mutex, MutexGuard};
use tauri::menu::{Menu, MenuItem, PredefinedMenuItem};
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::{AppHandle, Manager, Runtime, State, WebviewWindow};

/// อาร์กิวเมนต์ตอนเปิดพร้อมเครื่อง: เปิดแบบซ่อนหน้าต่าง
pub const BACKGROUND_ARG: &str = "--background";
/// หน้าต่างหลัก (หน้าเว็บ PubPab)
pub const MAIN_WINDOW: &str = "main";
const TRAY: &str = "main";
const MENU_OPEN: &str = "open";
const MENU_QUIT: &str = "quit";
/// แจ้งเตือนยาวเกินนี้ตัดทิ้ง (ระบบแสดงได้ไม่กี่บรรทัดอยู่แล้ว)
const MAX_TITLE: usize = 120;
const MAX_BODY: usize = 600;

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Settings {
    /// ปิดหน้าต่างแล้วอยู่ในห้องต่อ + เปิดเองตอนเปิดเครื่อง (เริ่มต้น: เปิด เหมือนแอป Android)
    pub background: bool,
    /// บอกแล้วว่าปิดหน้าต่างแล้วแอปยังทำงานอยู่ (บอกครั้งเดียว)
    pub hidden_hint_shown: bool,
    /// ลงทะเบียนเปิดพร้อมเครื่องตามค่าตั้งค่าไปแล้ว — หลังจากนี้แตะเฉพาะตอนผู้ใช้เปลี่ยนค่าในหน้าตั้งค่า
    pub autostart_applied: bool,
}

impl Default for Settings {
    fn default() -> Settings {
        Settings { background: true, hidden_hint_shown: false, autostart_applied: false }
    }
}

/// ข้อความบนเมนูของไอคอน และแจ้งเตือนตอนซ่อนหน้าต่างครั้งแรก — หน้าเว็บส่งมาตามภาษาที่เลือก
#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Labels {
    pub open: String,
    pub quit: String,
    pub hidden: String,
}

impl Default for Labels {
    fn default() -> Labels {
        Labels {
            open: "Open PubPab".into(),
            quit: "Quit PubPab".into(),
            hidden: "PubPab is still running in the background and will notify you about new messages".into(),
        }
    }
}

/// สิ่งที่หน้าตั้งค่าในหน้าเว็บแสดง
#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BackgroundInfo {
    pub enabled: bool,
}

#[derive(Default)]
pub struct Background {
    /// settings.json — None = ไม่บันทึกลงดิสก์ (เทส)
    path: Mutex<Option<PathBuf>>,
    settings: Mutex<Settings>,
    labels: Mutex<Labels>,
    /// แอปจริงมี plugin แจ้งเตือน + เปิดพร้อมเครื่อง (เทสไม่มี — เรียก plugin ที่ไม่มีจะ panic)
    native: AtomicBool,
    /// มีไอคอนที่ถาดระบบ / แถบเมนู
    tray: AtomicBool,
}

fn lock<T>(m: &Mutex<T>) -> MutexGuard<'_, T> {
    m.lock().unwrap_or_else(|e| e.into_inner())
}

impl Background {
    /// อ่านค่าตั้งค่าจากไฟล์ (ไม่มีไฟล์ / ไฟล์เสีย = ค่าเริ่มต้น) แล้วบันทึกที่เดิมทุกครั้งที่เปลี่ยน
    pub fn load(&self, path: PathBuf) {
        let settings = std::fs::read(&path)
            .ok()
            .and_then(|bytes| serde_json::from_slice::<Settings>(&bytes).ok())
            .unwrap_or_default();
        *lock(&self.settings) = settings;
        *lock(&self.path) = Some(path);
    }

    pub fn settings(&self) -> Settings {
        lock(&self.settings).clone()
    }

    fn update(&self, change: impl FnOnce(&mut Settings)) -> std::io::Result<()> {
        let mut settings = lock(&self.settings);
        change(&mut settings);
        let Some(path) = lock(&self.path).clone() else { return Ok(()) };
        if let Some(dir) = path.parent() {
            std::fs::create_dir_all(dir)?;
        }
        std::fs::write(path, serde_json::to_vec_pretty(&*settings).map_err(std::io::Error::other)?)
    }

    pub fn info(&self) -> BackgroundInfo {
        BackgroundInfo { enabled: lock(&self.settings).background }
    }

    /// แอปจริง: มี plugin แจ้งเตือน + เปิดพร้อมเครื่องแล้ว
    pub fn enable_native(&self) {
        self.native.store(true, Ordering::Relaxed);
    }

    fn native(&self) -> bool {
        self.native.load(Ordering::Relaxed)
    }

    /// ปิดหน้าต่างแล้วแอปยังอยู่ต่อไหม
    pub fn keeps_running(&self) -> bool {
        self.native() && lock(&self.settings).background
    }

    /// เปิดแอปครั้งแรก: ลงทะเบียนเปิดพร้อมเครื่องตามค่าตั้งค่า (ครั้งเดียว)
    ///
    /// หลังจากนั้นไม่แตะเองอีก — ผู้ใช้ปิดใน Task Manager / Login Items / โฟลเดอร์ autostart แล้ว แอปไม่เปิดกลับให้เอง
    pub fn init_autostart<R: Runtime>(&self, app: &AppHandle<R>) {
        if !lock(&self.settings).autostart_applied {
            self.apply_autostart(app);
        }
    }

    /// เปิด/ปิดเปิดพร้อมเครื่องให้ตรงกับค่าตั้งค่า
    ///
    /// build แบบ debug ไม่ลงทะเบียน — ไม่ให้แอปตัวทดสอบเปิดเองตอนเปิดเครื่อง
    fn apply_autostart<R: Runtime>(&self, app: &AppHandle<R>) {
        if !self.native() || cfg!(debug_assertions) {
            return;
        }
        use tauri_plugin_autostart::ManagerExt;
        let launcher = app.autolaunch();
        let applied = if lock(&self.settings).background { launcher.enable() } else { launcher.disable() };
        if applied.is_ok() {
            let _ = self.update(|s| s.autostart_applied = true);
        }
    }

    /// ไอคอนที่ถาดระบบ (Windows/Linux) / แถบเมนู (Mac): คลิก = เปิดหน้าต่าง, เมนู = เปิด / ออกจากแอป
    pub fn create_tray<R: Runtime>(&self, app: &AppHandle<R>) -> tauri::Result<()> {
        if !tray_supported() {
            return Ok(());
        }
        let menu = tray_menu(app, &lock(&self.labels))?;
        let mut tray = TrayIconBuilder::with_id(TRAY)
            .tooltip("PubPab")
            .menu(&menu)
            .on_menu_event(|app, event| match event.id().as_ref() {
                MENU_OPEN => show_main(app),
                MENU_QUIT => app.exit(0),
                _ => {}
            })
            .on_tray_icon_event(|tray, event| {
                if let TrayIconEvent::Click { button: MouseButton::Left, button_state: MouseButtonState::Up, .. } =
                    event
                {
                    show_main(tray.app_handle());
                }
            });
        if let Some(icon) = app.default_window_icon() {
            tray = tray.icon(icon.clone());
        }
        // Windows: คลิกซ้าย = เปิดหน้าต่าง, คลิกขวา = เมนู (Mac คลิกแล้วขึ้นเมนูตามปกติของแถบเมนู)
        #[cfg(not(target_os = "macos"))]
        {
            tray = tray.show_menu_on_left_click(false);
        }
        tray.build(app)?;
        self.tray.store(true, Ordering::Relaxed);
        Ok(())
    }

    /// ปุ่มปิดหน้าต่าง: ซ่อนไว้ (หรือย่อ ถ้าไม่มีไอคอนให้กดเปิดกลับ) — ครั้งแรกบอกว่าแอปยังทำงานอยู่
    pub fn hide_window<R: Runtime>(&self, window: &tauri::Window<R>) {
        if self.tray.load(Ordering::Relaxed) {
            let _ = window.hide();
        } else {
            let _ = window.minimize();
        }
        if !lock(&self.settings).hidden_hint_shown && self.update(|s| s.hidden_hint_shown = true).is_ok() {
            let hidden = lock(&self.labels).hidden.clone();
            self.show_notification(window.app_handle(), "PubPab", &hidden);
        }
    }

    fn show_notification<R: Runtime>(&self, app: &AppHandle<R>, title: &str, body: &str) -> bool {
        if !self.native() {
            return false;
        }
        use tauri_plugin_notification::NotificationExt;
        app.notification().builder().title(clip(title, MAX_TITLE)).body(clip(body, MAX_BODY)).show().is_ok()
    }
}

/// Linux: ไอคอนถาดระบบต้องใช้ libayatana-appindicator / libappindicator — ไม่มีแล้วสร้างไอคอน แอปจะ panic
#[cfg(target_os = "linux")]
fn tray_supported() -> bool {
    ["libayatana-appindicator3.so.1", "libappindicator3.so.1", "libayatana-appindicator3.so", "libappindicator3.so"]
        .into_iter()
        // SAFETY: โหลดแค่ไลบรารีของระบบชุดเดียวกับที่ tray-icon จะโหลดเอง (ไม่ได้เรียกฟังก์ชันอะไร)
        .any(|name| unsafe { libloading::Library::new(name) }.is_ok())
}

#[cfg(not(target_os = "linux"))]
fn tray_supported() -> bool {
    true
}

fn tray_menu<R: Runtime>(app: &AppHandle<R>, labels: &Labels) -> tauri::Result<Menu<R>> {
    let open = MenuItem::with_id(app, MENU_OPEN, &labels.open, true, None::<&str>)?;
    let separator = PredefinedMenuItem::separator(app)?;
    let quit = MenuItem::with_id(app, MENU_QUIT, &labels.quit, true, None::<&str>)?;
    Menu::with_items(app, &[&open, &separator, &quit])
}

/// เปิดหน้าต่างหลักกลับมาข้างหน้า (ไอคอน, แจ้งเตือน, เปิดแอปซ้ำ, Dock)
pub fn show_main<R: Runtime>(app: &AppHandle<R>) {
    if let Some(window) = app.get_webview_window(MAIN_WINDOW) {
        let _ = window.unminimize();
        let _ = window.show();
        let _ = window.set_focus();
    }
}

/// ผู้ใช้กำลังดูหน้าต่างอยู่ — ไม่ต้องเด้งแจ้งเตือน
fn in_front<R: Runtime>(window: &WebviewWindow<R>) -> bool {
    window.is_visible().unwrap_or(false)
        && !window.is_minimized().unwrap_or(false)
        && window.is_focused().unwrap_or(false)
}

/// ตัดข้อความยาวที่ขอบตัวอักษร (ไม่ตัดกลางสระภาษาไทยแบบ byte)
fn clip(text: &str, max: usize) -> String {
    let text = text.trim();
    match text.char_indices().nth(max) {
        Some((end, _)) => format!("{}…", text[..end].trim_end()),
        None => text.to_owned(),
    }
}

#[tauri::command]
pub fn background_state(state: State<'_, Background>) -> BackgroundInfo {
    state.info()
}

/// เปิด/ปิดทำงานเบื้องหลัง (อยู่ต่อหลังปิดหน้าต่าง + เปิดพร้อมเครื่อง)
#[tauri::command]
pub fn set_background<R: Runtime>(
    app: AppHandle<R>,
    state: State<'_, Background>,
    enabled: bool,
) -> Result<BackgroundInfo, AppError> {
    state.update(|s| s.background = enabled).map_err(|e| AppError::with("settings-save", e))?;
    state.apply_autostart(&app);
    Ok(state.info())
}

/// เด้งแจ้งเตือนข้อความใหม่ ถ้าผู้ใช้ไม่ได้ดูหน้าต่างอยู่ — true = เด้งแล้ว
#[tauri::command]
pub fn notify<R: Runtime>(app: AppHandle<R>, state: State<'_, Background>, title: String, body: String) -> bool {
    if app.get_webview_window(MAIN_WINDOW).is_some_and(|w| in_front(&w)) {
        return false;
    }
    state.show_notification(&app, &title, &body)
}

/// ข้อความบนเมนูของไอคอนตามภาษาที่เลือกในหน้าเว็บ
#[tauri::command]
pub fn set_labels<R: Runtime>(app: AppHandle<R>, state: State<'_, Background>, labels: Labels) -> Result<(), AppError> {
    let mut current = lock(&state.labels);
    if *current == labels {
        return Ok(());
    }
    *current = labels;
    if let Some(tray) = app.tray_by_id(TRAY) {
        let menu = tray_menu(&app, &current).map_err(|e| AppError::with("unknown", e))?;
        tray.set_menu(Some(menu)).map_err(|e| AppError::with("unknown", e))?;
    }
    Ok(())
}

/// ปุ่ม "ออกจาก PubPab" ในหน้าตั้งค่า (เครื่องที่ไม่มีไอคอนถาดระบบก็ออกได้)
#[tauri::command]
pub fn quit_app<R: Runtime>(app: AppHandle<R>) {
    app.exit(0);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn settings_default_to_background_and_survive_bad_files() {
        let dir = std::env::temp_dir().join(format!("pubpab-settings-{}", pubpab_lan::random_id(8)));
        let path = dir.join("settings.json");
        let state = Background::default();
        state.load(path.clone());
        assert_eq!(state.settings(), Settings::default());
        assert!(state.settings().background);

        state.update(|s| s.background = false).unwrap();
        let again = Background::default();
        again.load(path.clone());
        assert!(!again.settings().background);

        // ไฟล์เสีย / ค่าที่ไม่รู้จัก = ค่าเริ่มต้น, key ที่ขาดไป = ค่าเริ่มต้นของ key นั้น
        std::fs::write(&path, b"{ not json").unwrap();
        again.load(path.clone());
        assert_eq!(again.settings(), Settings::default());
        std::fs::write(&path, br#"{ "hiddenHintShown": true, "extra": 1 }"#).unwrap();
        again.load(path.clone());
        assert_eq!(again.settings(), Settings { background: true, hidden_hint_shown: true, autostart_applied: false });
        let _ = std::fs::remove_dir_all(dir);
    }

    #[test]
    fn keeps_running_only_in_the_real_app() {
        let state = Background::default();
        assert!(!state.keeps_running(), "tests close the window normally");
        state.enable_native();
        assert!(state.keeps_running());
        state.update(|s| s.background = false).unwrap();
        assert!(!state.keeps_running());
    }

    #[test]
    fn clips_on_character_boundaries() {
        assert_eq!(clip("  สวัสดี  ", 10), "สวัสดี");
        assert_eq!(clip("สวัสดีครับ", 6), "สวัสดี…");
        assert_eq!(clip("ab cd", 3), "ab…");
    }
}
