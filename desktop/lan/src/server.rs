//! HTTP server เล็ก ๆ ให้เครื่องอื่นในวง Wi-Fi โหลดไฟล์ตรงจากเครื่องนี้ (เร็วเต็ม Wi-Fi)
//!
//! - โหลดได้เฉพาะไฟล์ที่แชร์ไว้ ผ่าน `/f/<id>?k=<key>` (key สุ่ม 24 ตัว เดาไม่ได้)
//! - port เดียวรับทั้ง http (หน้าเว็บ, แอปรุ่นเก่า) และ https (แอป 0.7.0 ขึ้นไป ดู [`crate::tls`])
//! - ใส่ CORS + Private Network Access ให้หน้าเว็บ PubPab (https) บน Chrome/Edge เรียกได้
//! - รองรับ Range (โหลดต่อ/แบ่งส่วนได้)
//! - แจ้ง [`ServeEvent`] ให้แอปแสดงว่าใครกำลังโหลดอะไร

use crate::http::{encode_filename, read_head, ByteRange, Request};
use crate::id::random_id;
use crate::tls;
use std::collections::HashMap;
use std::fs::File;
use std::io::{self, BufReader, BufWriter, Cursor, Read, Seek, SeekFrom, Write};
use std::net::{IpAddr, Shutdown, SocketAddr, TcpListener, TcpStream};
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};
use std::sync::{Arc, Mutex};
use std::thread;
use std::time::{Duration, Instant};

/// port เดียวกับแอป Android (จำง่ายเวลาดูปัญหา) ไม่ว่างค่อยให้ระบบเลือก
pub const DEFAULT_PORT: u16 = 47823;

const MAX_CONNECTIONS: usize = 32;
const IO_TIMEOUT: Duration = Duration::from_secs(30);
const BUFFER: usize = 256 * 1024;
const PROGRESS_EVERY: Duration = Duration::from_millis(200);

/// ที่มาของไฟล์ที่แชร์
pub trait Source: Send + Sync {
    fn name(&self) -> &str;
    fn size(&self) -> u64;
    fn mime(&self) -> &str;
    /// เปิดอ่านเริ่มที่ `offset`
    fn open(&self, offset: u64) -> io::Result<Box<dyn Read + Send>>;
}

/// ไฟล์บนดิสก์ — ขนาดนับตอนแชร์ ถ้าไฟล์เปลี่ยนทีหลังคนโหลดจะได้ไม่ครบแล้วแจ้งว่าขาดกลางทาง
pub struct PathSource {
    pub path: PathBuf,
    pub name: String,
    pub size: u64,
    pub mime: String,
}

impl Source for PathSource {
    fn name(&self) -> &str {
        &self.name
    }
    fn size(&self) -> u64 {
        self.size
    }
    fn mime(&self) -> &str {
        &self.mime
    }
    fn open(&self, offset: u64) -> io::Result<Box<dyn Read + Send>> {
        let mut file = File::open(&self.path)?;
        file.seek(SeekFrom::Start(offset))?;
        Ok(Box::new(file))
    }
}

/// ไฟล์ใน RAM (ใช้ในเทส)
pub struct BytesSource {
    pub name: String,
    pub mime: String,
    pub bytes: Arc<[u8]>,
}

impl Source for BytesSource {
    fn name(&self) -> &str {
        &self.name
    }
    fn size(&self) -> u64 {
        self.bytes.len() as u64
    }
    fn mime(&self) -> &str {
        &self.mime
    }
    fn open(&self, offset: u64) -> io::Result<Box<dyn Read + Send>> {
        let mut cursor = Cursor::new(self.bytes.clone());
        cursor.set_position(offset);
        Ok(Box::new(cursor))
    }
}

pub struct Shared {
    pub id: String,
    pub key: String,
    pub source: Arc<dyn Source>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ServeStatus {
    Start,
    Progress,
    Done,
    Failed,
}

/// มีเครื่องอื่นกำลังโหลดไฟล์จากเรา — `bytes` นับจากต้นไฟล์ (รวมช่วงที่ข้ามด้วย Range)
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ServeEvent {
    /// ไม่ซ้ำกันต่อการโหลดหนึ่งครั้ง
    pub tid: String,
    pub file_id: String,
    pub remote: IpAddr,
    pub size: u64,
    pub bytes: u64,
    pub status: ServeStatus,
}

type Listener = Box<dyn Fn(ServeEvent) + Send + Sync>;

struct Running {
    port: u16,
    stop: Arc<AtomicBool>,
}

struct Inner {
    bind: IpAddr,
    files: Mutex<HashMap<String, Arc<Shared>>>,
    running: Mutex<Option<Running>>,
    connections: AtomicUsize,
    on_event: Listener,
}

#[derive(Clone)]
pub struct LanServer {
    inner: Arc<Inner>,
}

impl LanServer {
    /// `bind` = 0.0.0.0 ในแอปจริง (ทุกวงที่เครื่องต่ออยู่), 127.0.0.1 ในเทส
    pub fn new(bind: IpAddr, on_event: impl Fn(ServeEvent) + Send + Sync + 'static) -> LanServer {
        LanServer {
            inner: Arc::new(Inner {
                bind,
                files: Mutex::new(HashMap::new()),
                running: Mutex::new(None),
                connections: AtomicUsize::new(0),
                on_event: Box::new(on_event),
            }),
        }
    }

    /// เปิด server (ถ้ายังไม่เปิด) คืน port — เปิดตอนแชร์ไฟล์แรก Windows จะถาม firewall ตอนนี้
    pub fn start(&self, preferred: u16) -> io::Result<u16> {
        let mut running = self.inner.running.lock().unwrap();
        if let Some(r) = running.as_ref() {
            return Ok(r.port);
        }
        // สร้างใบรับรองตอนเปิด server ครั้งแรก (ไม่ใช่ตอนมีคนต่อ https เข้ามา)
        let _ = tls::identity();
        let listener =
            TcpListener::bind((self.inner.bind, preferred)).or_else(|_| TcpListener::bind((self.inner.bind, 0)))?;
        let port = listener.local_addr()?.port();
        let stop = Arc::new(AtomicBool::new(false));
        let inner = self.inner.clone();
        let stop2 = stop.clone();
        thread::Builder::new().name("pubpab-lan-accept".into()).spawn(move || accept_loop(inner, listener, stop2))?;
        *running = Some(Running { port, stop });
        Ok(port)
    }

    pub fn port(&self) -> Option<u16> {
        self.inner.running.lock().unwrap().as_ref().map(|r| r.port)
    }

    /// fingerprint ของใบรับรอง TLS (ใส่ในลิงก์ https) — None = เปิด TLS ไม่ได้ ให้แชร์แค่ลิงก์ http
    /// ใบรับรองสร้างครั้งเดียวต่อการเปิดแอป และใช้ร่วมกันทุก server ในแอป
    pub fn fingerprint(&self) -> Option<String> {
        tls::identity().map(|i| i.fingerprint.clone())
    }

    /// ปิดรับการเชื่อมต่อใหม่ (การโหลดที่กำลังวิ่งอยู่จะวิ่งต่อจนจบ)
    pub fn stop(&self) {
        let Some(r) = self.inner.running.lock().unwrap().take() else { return };
        r.stop.store(true, Ordering::SeqCst);
        // ปลุก accept() ที่ค้างอยู่
        let wake = if self.inner.bind.is_unspecified() { IpAddr::from([127, 0, 0, 1]) } else { self.inner.bind };
        let _ = TcpStream::connect_timeout(&SocketAddr::new(wake, r.port), Duration::from_secs(1));
    }

    pub fn share(&self, source: Arc<dyn Source>) -> Arc<Shared> {
        let shared = Arc::new(Shared { id: random_id(12), key: random_id(24), source });
        self.inner.files.lock().unwrap().insert(shared.id.clone(), shared.clone());
        shared
    }

    pub fn get(&self, id: &str) -> Option<Arc<Shared>> {
        self.inner.files.lock().unwrap().get(id).cloned()
    }

    pub fn unshare(&self, id: &str) -> Option<Arc<Shared>> {
        self.inner.files.lock().unwrap().remove(id)
    }

    pub fn all(&self) -> Vec<Arc<Shared>> {
        self.inner.files.lock().unwrap().values().cloned().collect()
    }
}

fn accept_loop(inner: Arc<Inner>, listener: TcpListener, stop: Arc<AtomicBool>) {
    for stream in listener.incoming() {
        if stop.load(Ordering::SeqCst) {
            break;
        }
        let Ok(stream) = stream else { continue };
        // เต็ม — กันเครื่องอื่นเปิดค้างจนแอปหมดแรง
        if inner.connections.fetch_add(1, Ordering::SeqCst) >= MAX_CONNECTIONS {
            inner.connections.fetch_sub(1, Ordering::SeqCst);
            let _ = stream.shutdown(Shutdown::Both);
            continue;
        }
        let inner2 = inner.clone();
        let spawned = thread::Builder::new().name("pubpab-lan".into()).spawn(move || {
            let _ = handle(&inner2, stream);
            inner2.connections.fetch_sub(1, Ordering::SeqCst);
        });
        if spawned.is_err() {
            inner.connections.fetch_sub(1, Ordering::SeqCst);
        }
    }
}

const CORS: &[(&str, &str)] = &[
    ("Access-Control-Allow-Origin", "*"),
    ("Access-Control-Expose-Headers", "Content-Length, Content-Range, Content-Disposition"),
];

fn write_head(out: &mut impl Write, status: u16, reason: &str, headers: &[(&str, String)]) -> io::Result<()> {
    let mut head = format!("HTTP/1.1 {status} {reason}\r\n");
    for (k, v) in CORS {
        head.push_str(&format!("{k}: {v}\r\n"));
    }
    for (k, v) in headers {
        head.push_str(&format!("{k}: {v}\r\n"));
    }
    head.push_str("Connection: close\r\n\r\n");
    out.write_all(head.as_bytes())
}

fn write_text(out: &mut impl Write, status: u16, text: &str) -> io::Result<()> {
    write_head(
        out,
        status,
        text,
        &[("Content-Type", "text/plain; charset=utf-8".into()), ("Content-Length", text.len().to_string())],
    )?;
    out.write_all(text.as_bytes())
}

/// เทียบกุญแจโดยใช้เวลาเท่ากันทุกครั้ง (กันเดาทีละตัวจากเวลาตอบ)
pub(crate) fn same_key(a: &str, b: &str) -> bool {
    a.len() == b.len() && a.bytes().zip(b.bytes()).fold(0u8, |acc, (x, y)| acc | (x ^ y)) == 0
}

fn file_id(path: &str) -> Option<&str> {
    let id = path.strip_prefix("/f/")?;
    let valid = (8..=32).contains(&id.len()) && id.bytes().all(|c| c.is_ascii_alphanumeric() || c == b'_' || c == b'-');
    valid.then_some(id)
}

/// byte แรกของ TLS handshake (record type 22)
const TLS_HANDSHAKE: u8 = 0x16;

fn handle(inner: &Inner, mut stream: TcpStream) -> io::Result<()> {
    stream.set_read_timeout(Some(IO_TIMEOUT))?;
    stream.set_write_timeout(Some(IO_TIMEOUT))?;
    let _ = stream.set_nodelay(true);
    let remote = stream.peer_addr()?.ip();
    // http กับ https ใช้ port เดียวกัน — แอบดู byte แรก (ยังไม่อ่านออกจาก socket) ว่าเป็น TLS handshake ไหม
    let mut first = [0u8; 1];
    if stream.peek(&mut first)? == 0 {
        return Ok(());
    }
    if first[0] != TLS_HANDSHAKE {
        return serve(inner, &mut stream, remote);
    }
    let Some(identity) = tls::identity() else { return Ok(()) };
    let conn = rustls::ServerConnection::new(identity.server.clone()).map_err(io::Error::other)?;
    let mut stream = rustls::StreamOwned::new(conn, stream);
    serve(inner, &mut stream, remote)?;
    // บอกอีกฝั่งว่าส่งครบแล้ว (ไม่งั้นแยกไม่ออกว่าจบหรือสายขาด)
    stream.conn.send_close_notify();
    stream.flush()
}

/// อ่าน request หนึ่งอันแล้วตอบ — ใช้ได้ทั้ง socket ธรรมดาและ TLS
fn serve<S: Read + Write>(inner: &Inner, stream: &mut S, remote: IpAddr) -> io::Result<()> {
    let head = read_head(&mut BufReader::new(&mut *stream))?;
    let Some(head) = head else { return Ok(()) };
    let mut out = BufWriter::with_capacity(BUFFER, stream);
    let Some(req) = Request::parse(&head) else {
        return write_text(&mut out, 400, "Bad Request").and_then(|_| out.flush());
    };
    respond(inner, &req, remote, &mut out)?;
    out.flush()
}

fn respond(inner: &Inner, req: &Request, remote: IpAddr, out: &mut impl Write) -> io::Result<()> {
    if req.method == "OPTIONS" {
        // preflight ของ Private Network Access (Chrome รุ่นที่ยังถามผ่าน preflight)
        return write_head(
            out,
            204,
            "No Content",
            &[
                ("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS".into()),
                ("Access-Control-Allow-Headers", "Range".into()),
                ("Access-Control-Allow-Private-Network", "true".into()),
                ("Access-Control-Max-Age", "600".into()),
                ("Content-Length", "0".into()),
            ],
        );
    }
    if req.method != "GET" && req.method != "HEAD" {
        return write_text(out, 405, "Method Not Allowed");
    }

    let shared = file_id(&req.path).and_then(|id| inner.files.lock().unwrap().get(id).cloned());
    // ไม่บอกว่ามี id นี้ไหม ถ้า key ผิด
    let Some(shared) = shared.filter(|s| req.query("k").is_some_and(|k| same_key(k, &s.key))) else {
        return write_text(out, 404, "Not Found");
    };

    let size = shared.source.size();
    let mut headers = vec![
        ("Content-Type", shared.source.mime().to_owned()),
        ("Content-Disposition", format!("attachment; filename*=UTF-8''{}", encode_filename(shared.source.name()))),
        ("Accept-Ranges", "bytes".into()),
        ("Cache-Control", "no-store".into()),
    ];
    let (first, length) = match ByteRange::parse(req.header("range"), size) {
        ByteRange::Full => {
            headers.push(("Content-Length", size.to_string()));
            write_head(out, 200, "OK", &headers)?;
            (0, size)
        }
        ByteRange::Part { first, last } => {
            let length = last - first + 1;
            headers.push(("Content-Length", length.to_string()));
            headers.push(("Content-Range", format!("bytes {first}-{last}/{size}")));
            write_head(out, 206, "Partial Content", &headers)?;
            (first, length)
        }
        ByteRange::Unsatisfiable => {
            return write_head(
                out,
                416,
                "Range Not Satisfiable",
                &[("Content-Range", format!("bytes */{size}")), ("Content-Length", "0".into())],
            );
        }
    };
    if req.method == "HEAD" {
        return Ok(());
    }

    let event = |bytes: u64, status: ServeStatus, tid: &str| {
        (inner.on_event)(ServeEvent { tid: tid.to_owned(), file_id: shared.id.clone(), remote, size, bytes, status })
    };
    let tid = random_id(12);
    event(first, ServeStatus::Start, &tid);
    let result =
        send_body(&*shared.source, first, length, out, |sent| event(first + sent, ServeStatus::Progress, &tid));
    match result {
        Ok(()) => event(first + length, ServeStatus::Done, &tid),
        Err(_) => event(first, ServeStatus::Failed, &tid),
    }
    result
}

fn send_body(
    source: &dyn Source,
    first: u64,
    length: u64,
    out: &mut impl Write,
    mut progress: impl FnMut(u64),
) -> io::Result<()> {
    let mut input = source.open(first)?.take(length);
    let mut buf = vec![0u8; BUFFER];
    let mut sent = 0u64;
    let mut last = Instant::now();
    loop {
        let n = input.read(&mut buf)?;
        if n == 0 {
            break;
        }
        out.write_all(&buf[..n])?;
        sent += n as u64;
        if last.elapsed() >= PROGRESS_EVERY {
            last = Instant::now();
            progress(sent);
        }
    }
    out.flush()?;
    if sent != length {
        // ไฟล์ถูกแก้/ลบระหว่างแชร์
        return Err(io::ErrorKind::UnexpectedEof.into());
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn key_compare() {
        assert!(same_key("abc", "abc"));
        assert!(!same_key("abc", "abd"));
        assert!(!same_key("abc", "abcd"));
    }

    #[test]
    fn file_paths() {
        assert_eq!(file_id("/f/abcdefgh"), Some("abcdefgh"));
        assert_eq!(file_id("/f/abc"), None);
        assert_eq!(file_id("/f/abcdefgh/x"), None);
        assert_eq!(file_id("/x/abcdefgh"), None);
    }
}
