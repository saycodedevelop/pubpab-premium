//! คำสั่งที่หน้าเว็บ PubPab เรียกได้ (ฝั่งเว็บ: `client/src/lib/native.ts` ใน repo pubpab)
//!
//! ทุกคำสั่งต้องอยู่ใน `build.rs` และ capability ของเว็บ (`capabilities/web.json`) ด้วย
//! error ส่งเป็น code ให้หน้าเว็บแปลเป็นภาษาที่ผู้ใช้เลือก (ดู `error.rs`)

use crate::error::AppError;
use crate::files::{self, PART_SUFFIX};
use pubpab_lan::{self as lan, Cancel, LanServer, PathSource, ServeEvent, ServeStatus, DEFAULT_PORT};
use serde::Serialize;
use std::collections::HashMap;
use std::fs::{self, File};
use std::io::{BufWriter, Read, Write};
use std::net::{IpAddr, Ipv4Addr};
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};
use tauri::ipc::{InvokeBody, Request, Response};
use tauri::{AppHandle, Emitter, Manager, Runtime, State};
use tauri_plugin_dialog::DialogExt;
use tauri_plugin_opener::OpenerExt;

pub const EVENT_SERVE: &str = "pubpab:serve";
pub const EVENT_DOWNLOAD: &str = "pubpab:download";
pub const EVENT_DRAG: &str = "pubpab:drag";
pub const EVENT_DROP: &str = "pubpab:drop";
/// ลากไฟล์เข้าแอปแล้วแชร์ไม่ได้สักไฟล์ → หน้าเว็บแจ้ง error ในภาษาที่ผู้ใช้เลือก
pub const EVENT_DROP_ERROR: &str = "pubpab:drop-error";

/// ไฟล์จากหน้าเว็บ (วางจากคลิปบอร์ด) ใหญ่กว่านี้ไม่รับ — ไฟล์ใหญ่ให้ลากเข้าแอปหรือกดแนบแทน
const MAX_SHARE_BYTES: usize = 256 * 1024 * 1024;
/// read_chunk ทีละไม่เกินนี้
const MAX_CHUNK: u64 = 4 * 1024 * 1024;
const PROGRESS_EVERY: Duration = Duration::from_millis(150);
const WRITE_BUFFER: usize = 1024 * 1024;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct NativeFile {
    pub id: String,
    pub name: String,
    pub size: u64,
    pub mime: String,
    pub lan: Vec<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SavedFile {
    saved_id: String,
    name: String,
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct ServePayload {
    tid: String,
    file_id: String,
    remote: String,
    size: u64,
    bytes: u64,
    status: &'static str,
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct DownloadPayload<'a> {
    file_id: &'a str,
    bytes: u64,
}

struct SaveJob {
    out: BufWriter<File>,
    part: PathBuf,
    name: String,
}

pub struct AppState {
    server: LanServer,
    /// ไฟล์ชั่วคราวจากหน้าเว็บ (ลบตอนปิดแอป)
    shares_dir: PathBuf,
    /// Downloads\PubPab
    save_dir: PathBuf,
    downloads: Mutex<HashMap<String, Arc<Cancel>>>,
    saves: Mutex<HashMap<String, Arc<Mutex<SaveJob>>>>,
    /// savedId → ไฟล์ที่บันทึกแล้ว (หน้าเว็บไม่รู้ path จริง)
    saved: Mutex<HashMap<String, PathBuf>>,
}

impl AppState {
    /// แอปจริง: server เปิดทุกวง LAN, ไฟล์ชั่วคราวใน cache ของแอป, บันทึกลง Downloads\PubPab
    pub fn new<R: Runtime>(app: &AppHandle<R>) -> tauri::Result<AppState> {
        let path = app.path();
        let downloads = path.download_dir().or_else(|_| path.home_dir().map(|home| home.join("Downloads")))?;
        let shares_dir = path.app_cache_dir()?.join("shared");
        Ok(AppState::with_options(app, IpAddr::V4(Ipv4Addr::UNSPECIFIED), shares_dir, downloads.join("PubPab")))
    }

    /// `bind` = IP ที่ LAN server ฟัง (เทสใช้ 127.0.0.1)
    pub fn with_options<R: Runtime>(
        app: &AppHandle<R>,
        bind: IpAddr,
        shares_dir: PathBuf,
        save_dir: PathBuf,
    ) -> AppState {
        let emitter = app.clone();
        let server = LanServer::new(bind, move |e: ServeEvent| {
            let status = match e.status {
                ServeStatus::Start => "start",
                ServeStatus::Progress => "progress",
                ServeStatus::Done => "done",
                ServeStatus::Failed => "failed",
            };
            let payload = ServePayload {
                tid: e.tid,
                file_id: e.file_id,
                remote: e.remote.to_string(),
                size: e.size,
                bytes: e.bytes,
                status,
            };
            let _ = emitter.emit(EVENT_SERVE, payload);
        });
        let _ = fs::remove_dir_all(&shares_dir);
        files::remove_stale_parts(&save_dir);
        AppState {
            server,
            shares_dir,
            save_dir,
            downloads: Mutex::default(),
            saves: Mutex::default(),
            saved: Mutex::default(),
        }
    }

    /// ตอนปิดแอป: ไม่ให้ใครโหลดต่อ และลบไฟล์ชั่วคราว
    pub fn shutdown(&self) {
        self.server.stop();
        for cancel in self.downloads.lock().unwrap().values() {
            cancel.cancel();
        }
        let _ = fs::remove_dir_all(&self.shares_dir);
    }

    /// แชร์ไฟล์บนดิสก์ให้เครื่องอื่นโหลด — เปิด server ตอนแชร์ไฟล์แรก (Windows ถามเรื่อง firewall ตอนนี้)
    pub fn share_path(&self, path: PathBuf, mime: Option<String>) -> Result<NativeFile, AppError> {
        let meta = fs::metadata(&path).map_err(|e| AppError::with("open-file", e))?;
        if !meta.is_file() {
            return Err(AppError::new("folder-not-supported"));
        }
        let name = path.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_else(|| "file".into());
        let mime = mime.unwrap_or_else(|| files::mime_of(&name).to_owned());
        let source = PathSource { path, name: name.clone(), size: meta.len(), mime: mime.clone() };
        let shared = self.server.share(Arc::new(source));
        // เปิด server ไม่ได้ (เช่น ไม่มีวง LAN) ก็ยังส่งผ่าน WebRTC ได้ แค่ไม่มีลิงก์ LAN
        // ลิงก์ https (แอป 0.7.0 ขึ้นไป เข้ารหัส) ทุก IP ก่อน แล้วค่อย http (หน้าเว็บ/แอปรุ่นเก่า) — port เดียวกัน
        let lan = match self.server.start(DEFAULT_PORT) {
            Ok(port) => lan::url::offer(
                &lan::local_addresses(),
                port,
                &shared.id,
                &shared.key,
                self.server.fingerprint().as_deref(),
            ),
            Err(_) => Vec::new(),
        };
        Ok(NativeFile { id: shared.id.clone(), name, size: meta.len(), mime, lan })
    }

    /// แชร์หลายไฟล์ ข้ามอันที่ส่งไม่ได้ — ถ้าไม่ได้สักไฟล์คืน error แรก
    pub fn share_paths(&self, paths: Vec<PathBuf>) -> Result<Vec<NativeFile>, AppError> {
        let mut shared = Vec::new();
        let mut first_error = None;
        for path in paths {
            match self.share_path(path, None) {
                Ok(f) => shared.push(f),
                Err(e) => {
                    first_error.get_or_insert(e);
                }
            }
        }
        match first_error {
            Some(e) if shared.is_empty() => Err(e),
            _ => Ok(shared),
        }
    }

    fn remember(&self, path: PathBuf) -> SavedFile {
        let saved_id = lan::random_id(16);
        let name = path.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default();
        self.saved.lock().unwrap().insert(saved_id.clone(), path);
        SavedFile { saved_id, name }
    }

    fn create_part(&self) -> Result<(PathBuf, File), AppError> {
        fs::create_dir_all(&self.save_dir)
            .map_err(|e| AppError::with("create-folder", format!("{}: {e}", self.save_dir.display())))?;
        let part = self.save_dir.join(format!(".{}{PART_SUFFIX}", lan::random_id(12)));
        let file = File::create(&part).map_err(|e| AppError::with("save-file", e))?;
        Ok((part, file))
    }
}

fn header<'a>(request: &'a Request<'_>, name: &str) -> Option<&'a str> {
    request.headers().get(name).and_then(|v| v.to_str().ok())
}

fn raw_body<'a>(request: &'a Request<'_>) -> Result<&'a [u8], AppError> {
    match request.body() {
        InvokeBody::Raw(bytes) => Ok(bytes),
        InvokeBody::Json(_) => Err(AppError::new("bad-data")),
    }
}

fn finish_part(dir: &Path, part: &Path, name: &str) -> Result<PathBuf, AppError> {
    files::finish(part, dir, &files::sanitize(name)).map_err(|e| {
        let _ = fs::remove_file(part);
        AppError::with("save-file", e)
    })
}

/// หน้าต่างเลือกไฟล์ของระบบ — กดยกเลิก = []
/// title = หัวหน้าต่างในภาษาที่ผู้ใช้เลือก (หน้าเว็บรุ่นเก่าไม่ส่งมา → ให้ระบบใช้หัวข้อของมันเอง)
#[tauri::command]
pub async fn pick_files<R: Runtime>(
    app: AppHandle<R>,
    state: State<'_, AppState>,
    title: Option<String>,
) -> Result<Vec<NativeFile>, AppError> {
    let mut dialog = app.dialog().file();
    if let Some(title) = title.filter(|t| !t.trim().is_empty()) {
        dialog = dialog.set_title(title.chars().take(200).collect::<String>());
    }
    if let Some(window) = app.get_webview_window("main") {
        dialog = dialog.set_parent(&window);
    }
    let Some(picked) = dialog.blocking_pick_files() else { return Ok(Vec::new()) };
    let paths = picked.into_iter().filter_map(|p| p.into_path().ok()).collect();
    state.share_paths(paths)
}

/// ไฟล์จากหน้าเว็บ (เช่นวางรูปจากคลิปบอร์ด) → เก็บชั่วคราวแล้วแชร์
/// body = ตัวไฟล์, header x-name (encodeURIComponent) และ x-mime
#[tauri::command]
pub async fn share_bytes(request: Request<'_>, state: State<'_, AppState>) -> Result<NativeFile, AppError> {
    let bytes = raw_body(&request)?;
    if bytes.len() > MAX_SHARE_BYTES {
        return Err(AppError::new("too-big"));
    }
    let name = files::sanitize(&files::percent_decode(header(&request, "x-name").unwrap_or("file")));
    let mime = header(&request, "x-mime").filter(|m| files::valid_mime(m)).map(str::to_owned);
    let dir = state.shares_dir.join(lan::random_id(12));
    let path = dir.join(&name);
    fs::create_dir_all(&dir).and_then(|_| fs::write(&path, bytes)).map_err(|e| AppError::with("temp-file", e))?;
    state.share_path(path, mime)
}

/// อ่านไฟล์ที่แชร์ไว้ทีละก้อน (ส่งผ่าน WebRTC ให้คนที่ใช้ LAN ไม่ได้) → ArrayBuffer ในหน้าเว็บ
#[tauri::command]
pub async fn read_chunk(id: String, offset: u64, len: u64, state: State<'_, AppState>) -> Result<Response, AppError> {
    let shared = state.server.get(&id).ok_or(AppError::new("not-shared"))?;
    let len = len.min(MAX_CHUNK);
    let mut buf = Vec::with_capacity(len as usize);
    shared
        .source
        .open(offset)
        .and_then(|r| r.take(len).read_to_end(&mut buf))
        .map_err(|e| AppError::with("read-file", e))?;
    Ok(Response::new(buf))
}

/// โหลดไฟล์จากแอปอื่นในวง LAN ลง Downloads\PubPab — ความคืบหน้าส่งทาง event pubpab:download
#[tauri::command]
pub async fn download_lan<R: Runtime>(
    app: AppHandle<R>,
    state: State<'_, AppState>,
    file_id: String,
    urls: Vec<String>,
    name: String,
    size: u64,
) -> Result<SavedFile, AppError> {
    let cancel = Arc::new(Cancel::new());
    {
        let mut downloads = state.downloads.lock().unwrap();
        if downloads.contains_key(&file_id) {
            return Err(AppError::new("already-downloading"));
        }
        downloads.insert(file_id.clone(), cancel.clone());
    }
    let result = match state.create_part() {
        Ok((part, file)) => {
            let dir = state.save_dir.clone();
            let id = file_id.clone();
            tauri::async_runtime::spawn_blocking(move || {
                let mut out = BufWriter::with_capacity(WRITE_BUFFER, file);
                let mut last = Instant::now();
                let fetched = lan::fetch(&id, &urls, size, &mut out, &cancel, |bytes| {
                    if last.elapsed() >= PROGRESS_EVERY {
                        last = Instant::now();
                        let _ = app.emit(EVENT_DOWNLOAD, DownloadPayload { file_id: &id, bytes });
                    }
                });
                drop(out);
                match fetched {
                    Ok(()) => finish_part(&dir, &part, &name),
                    Err(e) => {
                        let _ = fs::remove_file(&part);
                        Err(AppError::from(e))
                    }
                }
            })
            .await
            .unwrap_or_else(|e| Err(AppError::with("download-failed", e)))
        }
        Err(e) => Err(e),
    };
    state.downloads.lock().unwrap().remove(&file_id);
    result.map(|path| state.remember(path))
}

#[tauri::command]
pub fn download_cancel(file_id: String, state: State<'_, AppState>) {
    if let Some(cancel) = state.downloads.lock().unwrap().get(&file_id) {
        cancel.cancel();
    }
}

/// เริ่มบันทึกไฟล์ที่รับผ่าน WebRTC ลง Downloads\PubPab — คืน handle ให้ save_chunk/save_end
#[tauri::command]
pub async fn save_begin(name: String, state: State<'_, AppState>) -> Result<String, AppError> {
    let (part, file) = state.create_part()?;
    let handle = lan::random_id(16);
    let job = SaveJob { out: BufWriter::with_capacity(WRITE_BUFFER, file), part, name };
    state.saves.lock().unwrap().insert(handle.clone(), Arc::new(Mutex::new(job)));
    Ok(handle)
}

/// body = ข้อมูลก้อนถัดไป, header x-handle
#[tauri::command]
pub async fn save_chunk(request: Request<'_>, state: State<'_, AppState>) -> Result<(), AppError> {
    let bytes = raw_body(&request)?;
    let handle = header(&request, "x-handle").unwrap_or_default();
    let job = state.saves.lock().unwrap().get(handle).cloned().ok_or(AppError::new("save-canceled"))?;
    let mut job = job.lock().unwrap();
    job.out.write_all(bytes).map_err(|e| AppError::with("save-file", e))
}

#[tauri::command]
pub async fn save_end(handle: String, state: State<'_, AppState>) -> Result<SavedFile, AppError> {
    let job = state.saves.lock().unwrap().remove(&handle).ok_or(AppError::new("save-canceled"))?;
    let SaveJob { out, part, name } =
        Arc::try_unwrap(job).map_err(|_| AppError::new("save-busy"))?.into_inner().unwrap();
    out.into_inner().map_err(|e| {
        let _ = fs::remove_file(&part);
        AppError::with("save-file", e.error())
    })?;
    let path = finish_part(&state.save_dir, &part, &name)?;
    Ok(state.remember(path))
}

#[tauri::command]
pub async fn save_abort(handle: String, state: State<'_, AppState>) -> Result<(), AppError> {
    let job = state.saves.lock().unwrap().remove(&handle);
    if let Some(job) = job {
        let part = job.lock().unwrap().part.clone();
        drop(job);
        let _ = fs::remove_file(part);
    }
    Ok(())
}

/// เปิด File Explorer แล้วเลือกไฟล์ที่บันทึกไว้
#[tauri::command]
pub fn reveal<R: Runtime>(saved_id: String, app: AppHandle<R>, state: State<'_, AppState>) -> Result<(), AppError> {
    let path = state.saved.lock().unwrap().get(&saved_id).cloned().ok_or(AppError::new("file-gone"))?;
    if !path.exists() {
        return Err(AppError::new("file-moved"));
    }
    app.opener().reveal_item_in_dir(path).map_err(|e| AppError::with("open-folder", e))
}
