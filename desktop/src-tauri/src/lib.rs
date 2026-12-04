//! PubPab (ปุ๊บปั๊บ) สำหรับคอมพิวเตอร์ (Windows, Linux, macOS)
//!
//! หน้าต่างแอปเปิดหน้าเว็บ PubPab ตัวจริง (อัปเดตตามเว็บเสมอ) แล้วเพิ่มสิ่งที่ browser ทำไม่ได้:
//! แชร์ไฟล์ผ่าน HTTP ในวง LAN (เร็วเต็ม Wi-Fi), โหลดไฟล์จากแอปอื่นลงโฟลเดอร์ Downloads/PubPab,
//! ลากไฟล์เข้าหน้าต่าง, บันทึกไฟล์ที่รับผ่าน WebRTC ลงโฟลเดอร์เดียวกัน และทำงานเบื้องหลัง
//! (ปิดหน้าต่างแล้วยังอยู่ในห้อง, เปิดพร้อมเครื่อง, เด้งแจ้งเตือนข้อความใหม่)

pub mod background;
pub mod commands;
pub mod error;
mod files;
pub mod update;

use background::{Background, BACKGROUND_ARG, MAIN_WINDOW};
use commands::{AppState, EVENT_DRAG, EVENT_DROP, EVENT_DROP_ERROR};
use serde_json::json;
use std::net::{TcpStream, ToSocketAddrs};
use std::thread;
use std::time::Duration;
use tauri::ipc::CapabilityBuilder;
use tauri::webview::NewWindowResponse;
use tauri::{
    AppHandle, DragDropEvent, Emitter, Manager, RunEvent, Runtime, Url, WebviewUrl, WebviewWindowBuilder, WindowEvent,
};
use tauri_plugin_opener::OpenerExt;

pub const DEFAULT_SERVER: &str = "https://pubpab.olilo.online";

/// คำสั่งที่หน้าเว็บเรียกได้ — ต้องตรงกับ build.rs และ capabilities/web.json
pub const WEB_PERMISSIONS: &[&str] = &[
    "core:event:allow-listen",
    "core:event:allow-unlisten",
    "allow-pick-files",
    "allow-share-bytes",
    "allow-read-chunk",
    "allow-download-lan",
    "allow-download-cancel",
    "allow-save-begin",
    "allow-save-chunk",
    "allow-save-end",
    "allow-save-abort",
    "allow-reveal",
    "allow-check-update",
    "allow-install-update",
    "allow-background-state",
    "allow-set-background",
    "allow-notify",
    "allow-set-labels",
    "allow-quit-app",
];

/// ใช้ห้องแชทอื่นได้ด้วย PUBPAB_SERVER (เช่น http://127.0.0.1:8787 ตอนพัฒนาเว็บ)
fn server_url() -> Url {
    std::env::var("PUBPAB_SERVER")
        .ok()
        .and_then(|s| Url::parse(s.trim()).ok())
        .filter(|u| matches!(u.scheme(), "http" | "https") && u.host_str().is_some())
        .unwrap_or_else(|| Url::parse(DEFAULT_SERVER).expect("DEFAULT_SERVER"))
}

/// หน้าเริ่มต้นในตัวแอป (web/index.html)
fn is_local(url: &Url) -> bool {
    url.scheme() == "tauri" || url.host_str() == Some("tauri.localhost") || url.scheme() == "about"
}

/// ลิงก์ออกนอกเว็บ PubPab → เปิดใน browser ปกติ
fn open_external<R: Runtime>(app: &AppHandle<R>, url: &Url) {
    if matches!(url.scheme(), "http" | "https" | "mailto") {
        let _ = app.opener().open_url(url.as_str(), None::<&str>);
    }
}

/// ต่อเน็ตได้ไหม (ลองต่อ TCP ไปที่ server ห้องแชท)
fn reachable(url: &Url) -> bool {
    let (Some(host), Some(port)) = (url.host_str(), url.port_or_known_default()) else { return false };
    let Ok(addrs) = (host, port).to_socket_addrs() else { return false };
    addrs.into_iter().any(|addr| TcpStream::connect_timeout(&addr, Duration::from_secs(4)).is_ok())
}

fn on_drag_drop<R: Runtime>(app: &AppHandle<R>, event: &DragDropEvent) {
    match event {
        DragDropEvent::Enter { .. } => {
            let _ = app.emit(EVENT_DRAG, json!({ "over": true }));
        }
        DragDropEvent::Leave => {
            let _ = app.emit(EVENT_DRAG, json!({ "over": false }));
        }
        DragDropEvent::Drop { paths, .. } => {
            let _ = app.emit(EVENT_DRAG, json!({ "over": false }));
            let paths = paths.clone();
            let app = app.clone();
            // แชร์ไฟล์ใหญ่หลายไฟล์อาจช้า (อ่านขนาด/เปิด server) ไม่ให้หน้าต่างค้าง
            thread::spawn(move || match app.state::<AppState>().share_paths(paths) {
                Ok(shared) if !shared.is_empty() => {
                    let _ = app.emit(EVENT_DROP, shared);
                }
                Ok(_) => {}
                // หน้าเว็บแจ้งเป็นภาษาที่ผู้ใช้เลือก
                Err(error) => {
                    let _ = app.emit(EVENT_DROP_ERROR, error);
                }
            });
        }
        _ => {}
    }
}

/// Linux: WebKitGTK ปิด WebRTC ไว้เป็นค่าเริ่มต้น — เปิดไว้เผื่อ distro ที่ build WebKitGTK มาพร้อม WebRTC
/// (Ubuntu/Debian ไม่มี WebRTC เลย หน้าเว็บจะเห็นว่าไม่มี RTCPeerConnection แล้วส่ง/รับไฟล์ผ่าน LAN อย่างเดียว)
#[cfg(target_os = "linux")]
fn enable_webrtc<R: Runtime>(window: &tauri::WebviewWindow<R>) {
    let _ = window.with_webview(|webview| {
        use webkit2gtk::{SettingsExt, WebViewExt};
        if let Some(settings) = WebViewExt::settings(&webview.inner()) {
            settings.set_enable_webrtc(true);
        }
    });
}

/// Windows (WebView2) และ macOS เปิด WebRTC อยู่แล้ว
#[cfg(not(target_os = "linux"))]
fn enable_webrtc<R: Runtime>(_window: &tauri::WebviewWindow<R>) {}

/// ส่วนที่แอปจริงและเทสใช้ร่วมกัน: plugin, คำสั่ง, ลากไฟล์
pub fn builder<R: Runtime>(builder: tauri::Builder<R>) -> tauri::Builder<R> {
    builder
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_opener::init())
        .invoke_handler(tauri::generate_handler![
            commands::pick_files,
            commands::share_bytes,
            commands::read_chunk,
            commands::download_lan,
            commands::download_cancel,
            commands::save_begin,
            commands::save_chunk,
            commands::save_end,
            commands::save_abort,
            commands::reveal,
            update::check_update,
            update::install_update,
            background::background_state,
            background::set_background,
            background::notify,
            background::set_labels,
            background::quit_app,
        ])
        .manage(update::UpdateState::default())
        .manage(Background::default())
        .on_window_event(|window, event| match event {
            WindowEvent::DragDrop(e) => on_drag_drop(window.app_handle(), e),
            // ทำงานเบื้องหลัง: ปิดหน้าต่าง = ซ่อนไว้ หน้าเว็บยังอยู่ในห้องและเด้งแจ้งเตือนได้
            WindowEvent::CloseRequested { api, .. } if window.label() == MAIN_WINDOW => {
                let background = window.state::<Background>();
                if background.keeps_running() {
                    api.prevent_close();
                    background.hide_window(window);
                }
            }
            _ => {}
        })
}

/// config + capabilities จาก tauri.conf.json และ capabilities/
pub fn context<R: Runtime>() -> tauri::Context<R> {
    tauri::generate_context!()
}

/// ห้องแชทที่ไม่ใช่ตัวจริง: ให้เรียกคำสั่งได้เหมือนกัน (capabilities/web.json มีแค่ตัวจริง)
pub fn allow_server<R: Runtime, M: Manager<R>>(app: &M, server: &Url) -> tauri::Result<()> {
    let origin = server.origin();
    if origin == Url::parse(DEFAULT_SERVER).expect("DEFAULT_SERVER").origin() {
        return Ok(());
    }
    let mut capability =
        CapabilityBuilder::new("pubpab-custom-server").remote(origin.ascii_serialization()).local(false).window("main");
    for permission in WEB_PERMISSIONS {
        capability = capability.permission(*permission);
    }
    app.add_capability(capability)
}

pub fn run() {
    let app = builder(tauri::Builder::default())
        // เปิดซ้ำ → กลับไปที่หน้าต่างเดิม (server LAN มีได้ตัวเดียว)
        // อัปเดตจาก release บน GitHub (ตั้งค่าใน tauri.conf.json → plugins.updater)
        .plugin(tauri_plugin_updater::Builder::new().build())
        .plugin(tauri_plugin_single_instance::init(|app, args, _cwd| {
            // เปิดพร้อมเครื่องซ้ำตอนแอปเปิดอยู่แล้ว ไม่ต้องเด้งหน้าต่าง
            if !args.iter().any(|a| a == BACKGROUND_ARG) {
                background::show_main(app);
            }
        }))
        .plugin(tauri_plugin_notification::init())
        .plugin(tauri_plugin_autostart::Builder::new().args([BACKGROUND_ARG]).build())
        .setup(|app| {
            app.manage(AppState::new(app.handle())?);
            app.state::<update::UpdateState>().enable();
            let server = server_url();
            allow_server(app, &server)?;

            let background = app.state::<Background>();
            background.load(app.path().app_config_dir()?.join("settings.json"));
            background.enable_native();
            background.init_autostart(app.handle());
            // สร้างไอคอนไม่ได้ (เช่น Explorer ไม่ทำงาน) ไม่เป็นไร — ปิดหน้าต่างแล้วย่อไว้แทน
            let _ = background.create_tray(app.handle());
            {
                use tauri_plugin_notification::NotificationExt;
                let handle = app.handle().clone();
                // แตะแจ้งเตือน = เปิดหน้าต่างกลับมา
                app.notification().on_action(move |_| background::show_main(&handle))?;
            }
            // เปิดพร้อมเครื่อง → อยู่ในห้องเงียบ ๆ ไม่เปิดหน้าต่าง
            let hidden = std::env::args().any(|a| a == BACKGROUND_ARG) && background.settings().background;

            let origin = server.origin();
            let nav_app = app.handle().clone();
            let popup_app = app.handle().clone();
            let window = WebviewWindowBuilder::new(app, MAIN_WINDOW, WebviewUrl::App("index.html".into()))
                .title("PubPab")
                .visible(!hidden)
                .inner_size(1100.0, 760.0)
                .min_inner_size(380.0, 560.0)
                .center()
                .on_navigation(move |url| {
                    if is_local(url) || url.origin() == origin {
                        return true;
                    }
                    open_external(&nav_app, url);
                    false
                })
                .on_new_window(move |url, _features| {
                    open_external(&popup_app, &url);
                    NewWindowResponse::Deny
                })
                .build()?;
            enable_webrtc(&window);

            // หน้าเริ่มต้นแสดง "กำลังเชื่อมต่อ" — ต่อเน็ตได้แล้วค่อยไปหน้าเว็บ ไม่งั้นบอกว่าออฟไลน์แล้วลองใหม่
            thread::spawn(move || loop {
                if reachable(&server) {
                    let _ = window.navigate(server);
                    break;
                }
                let _ = window.eval("window.pubpabOffline && window.pubpabOffline()");
                thread::sleep(Duration::from_secs(3));
            });
            Ok(())
        })
        .build(context())
        .expect("เปิดแอป PubPab ไม่ได้");

    app.run(|app, event| match event {
        RunEvent::Exit => {
            if let Some(state) = app.try_state::<AppState>() {
                state.shutdown();
            }
        }
        // Mac: กดไอคอนใน Dock ตอนหน้าต่างถูกซ่อน
        #[cfg(target_os = "macos")]
        RunEvent::Reopen { .. } => background::show_main(app),
        _ => {}
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn local_and_server_urls() {
        assert!(is_local(&Url::parse("http://tauri.localhost/index.html").unwrap()));
        assert!(is_local(&Url::parse("tauri://localhost/index.html").unwrap()));
        assert!(!is_local(&Url::parse("https://tauri.localhost.evil.com/").unwrap()));
        assert_eq!(server_url().as_str(), "https://pubpab.olilo.online/");
    }
}
