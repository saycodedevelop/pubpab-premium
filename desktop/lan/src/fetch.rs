//! โหลดไฟล์จากแอป PubPab เครื่องอื่นในวง LAN

use crate::http::{read_head, ResponseHead};
use crate::url::{self, LanUrl, MAX_URLS};
use std::fmt;
use std::io::{self, BufReader, Read, Write};
use std::net::{Shutdown, SocketAddr, TcpStream};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{mpsc, Mutex};
use std::thread;
use std::time::{Duration, Instant};

const CONNECT_TIMEOUT: Duration = Duration::from_secs(4);
/// รอ header จากคนส่ง
const HEAD_TIMEOUT: Duration = Duration::from_secs(10);
/// ข้อมูลหยุดไหลนานเท่านี้ถือว่าขาด (Wi-Fi หลุด / อีกเครื่องปิดแอป)
const STALL_TIMEOUT: Duration = Duration::from_secs(30);
/// ตื่นมาดูปุ่มยกเลิกทุกเท่านี้ — บน Windows การปิด socket จาก thread อื่นไม่ปลุก recv() ที่ค้างอยู่เสมอไป
const POLL: Duration = Duration::from_millis(500);
const BUFFER: usize = 256 * 1024;

#[derive(Debug)]
pub enum FetchError {
    /// ไม่มีลิงก์ไหนต่อได้ / ไม่มีลิงก์ที่ถูกต้อง
    Unreachable,
    Canceled,
    /// การเชื่อมต่อขาดก่อนได้ครบ
    Truncated,
    /// คนส่งส่งมาเกินขนาดที่ประกาศ
    TooLong,
    /// เขียนลงดิสก์ไม่ได้
    Disk(io::Error),
}

/// ข้อความสำหรับ log — ข้อความที่ผู้ใช้เห็น หน้าเว็บแปลจากชนิดของ error เอง (แอปส่งเป็น code)
impl fmt::Display for FetchError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            FetchError::Unreachable => f.write_str("no LAN link to the sender could be reached"),
            FetchError::Canceled => f.write_str("canceled"),
            FetchError::Truncated => f.write_str("the LAN download was cut off"),
            FetchError::TooLong => f.write_str("received more bytes than the file size"),
            FetchError::Disk(e) => write!(f, "could not write the file: {e}"),
        }
    }
}

impl std::error::Error for FetchError {}

/// ยกเลิกการโหลดจาก thread อื่น — ปิด socket ทันทีไม่ต้องรอ timeout
#[derive(Default)]
pub struct Cancel {
    flag: AtomicBool,
    socket: Mutex<Option<TcpStream>>,
}

impl Cancel {
    pub fn new() -> Cancel {
        Cancel::default()
    }

    pub fn cancel(&self) {
        self.flag.store(true, Ordering::SeqCst);
        if let Some(s) = self.socket.lock().unwrap().as_ref() {
            let _ = s.shutdown(Shutdown::Both);
        }
    }

    pub fn is_canceled(&self) -> bool {
        self.flag.load(Ordering::SeqCst)
    }

    fn attach(&self, stream: &TcpStream) {
        *self.socket.lock().unwrap() = stream.try_clone().ok();
        // กดยกเลิกระหว่างกำลังต่อ
        if self.is_canceled() {
            let _ = stream.shutdown(Shutdown::Both);
        }
    }
}

/// ลิงก์ที่จะลองโหลด (ผ่านการตรวจแล้ว หรือ 127.0.0.1 ในเทส)
#[derive(Debug, Clone)]
pub struct Target {
    pub addr: SocketAddr,
    /// path + query เช่น `/f/<id>?k=<key>`
    pub path: String,
}

impl From<LanUrl> for Target {
    fn from(u: LanUrl) -> Target {
        Target { addr: u.addr.into(), path: u.target() }
    }
}

/// ตรวจลิงก์ทั้งหมดตามกติกาเดียวกับห้องแชท (ไม่ยอมไปที่อื่นนอกวง LAN)
pub fn targets(file_id: &str, urls: &[String]) -> Vec<Target> {
    urls.iter().filter_map(|u| url::parse(u, file_id)).take(MAX_URLS).map(Target::from).collect()
}

/// ลองทุกลิงก์พร้อมกัน (คนส่งอาจมีหลาย IP) ใช้อันแรกที่ตอบ แล้วเขียนลง `out`
/// เช็กว่าได้ครบ `size` ไบต์พอดี — ไม่งั้นคืน error (ผู้เรียกต้องลบไฟล์ที่เขียนไม่ครบ)
pub fn fetch(
    file_id: &str,
    urls: &[String],
    size: u64,
    out: &mut impl Write,
    cancel: &Cancel,
    progress: impl FnMut(u64),
) -> Result<(), FetchError> {
    let targets = targets(file_id, urls);
    if targets.is_empty() {
        return Err(FetchError::Unreachable);
    }
    fetch_from(targets, size, out, cancel, progress)
}

/// เหมือน [`fetch`] แต่ไม่ตรวจลิงก์ — ให้เทสใช้กับ server บน 127.0.0.1 ได้
pub fn fetch_from(
    targets: Vec<Target>,
    size: u64,
    out: &mut impl Write,
    cancel: &Cancel,
    mut progress: impl FnMut(u64),
) -> Result<(), FetchError> {
    let mut body = connect(targets, size, cancel)?;
    let mut buf = vec![0u8; BUFFER];
    let mut total = 0u64;
    let mut last_data = Instant::now();
    loop {
        if cancel.is_canceled() {
            return Err(FetchError::Canceled);
        }
        let n = match body.read(&mut buf) {
            Ok(n) => n,
            Err(e) if e.kind() == io::ErrorKind::Interrupted => continue,
            Err(_) if cancel.is_canceled() => return Err(FetchError::Canceled),
            Err(e) if matches!(e.kind(), io::ErrorKind::WouldBlock | io::ErrorKind::TimedOut) => {
                if last_data.elapsed() >= STALL_TIMEOUT {
                    return Err(FetchError::Truncated);
                }
                continue;
            }
            Err(_) => return Err(FetchError::Truncated),
        };
        if n == 0 {
            break;
        }
        last_data = Instant::now();
        total += n as u64;
        if total > size {
            return Err(FetchError::TooLong);
        }
        out.write_all(&buf[..n]).map_err(FetchError::Disk)?;
        progress(total);
    }
    if cancel.is_canceled() {
        return Err(FetchError::Canceled);
    }
    if total != size {
        return Err(FetchError::Truncated);
    }
    out.flush().map_err(FetchError::Disk)
}

/// ต่อทุกลิงก์พร้อมกัน คืน body ของอันแรกที่ตอบ 200 พร้อมขนาดถูกต้อง
fn connect(targets: Vec<Target>, size: u64, cancel: &Cancel) -> Result<BufReader<TcpStream>, FetchError> {
    let (tx, rx) = mpsc::channel();
    let count = targets.len();
    for target in targets {
        let tx = tx.clone();
        let _ = thread::Builder::new().name("pubpab-lan-fetch".into()).spawn(move || {
            // ส่งผลลัพธ์ไม่ได้ = มีอันอื่นชนะไปแล้ว → stream ถูกปิดเมื่อหลุด scope
            let _ = tx.send(try_target(&target, size));
        });
    }
    drop(tx);
    let mut failed = 0;
    while failed < count {
        if cancel.is_canceled() {
            return Err(FetchError::Canceled);
        }
        match rx.recv_timeout(Duration::from_millis(100)) {
            Ok(Some(body)) => {
                cancel.attach(body.get_ref());
                if cancel.is_canceled() {
                    return Err(FetchError::Canceled);
                }
                return Ok(body);
            }
            Ok(None) => failed += 1,
            Err(mpsc::RecvTimeoutError::Timeout) => {}
            Err(mpsc::RecvTimeoutError::Disconnected) => break,
        }
    }
    Err(FetchError::Unreachable)
}

fn try_target(target: &Target, size: u64) -> Option<BufReader<TcpStream>> {
    let stream = TcpStream::connect_timeout(&target.addr, CONNECT_TIMEOUT).ok()?;
    stream.set_read_timeout(Some(HEAD_TIMEOUT)).ok()?;
    stream.set_write_timeout(Some(HEAD_TIMEOUT)).ok()?;
    let _ = stream.set_nodelay(true);
    let request = format!(
        "GET {} HTTP/1.1\r\nHost: {}\r\nUser-Agent: PubPab-Desktop/{}\r\nAccept: */*\r\nConnection: close\r\n\r\n",
        target.path,
        target.addr,
        env!("CARGO_PKG_VERSION"),
    );
    (&stream).write_all(request.as_bytes()).ok()?;
    let mut reader = BufReader::with_capacity(BUFFER, stream);
    let head = ResponseHead::parse(&read_head(&mut reader).ok()??)?;
    let chunked = head.header("transfer-encoding").is_some_and(|v| !v.eq_ignore_ascii_case("identity"));
    if head.status != 200 || chunked || head.content_length().is_some_and(|len| len != size) {
        return None;
    }
    reader.get_ref().set_read_timeout(Some(POLL)).ok()?;
    Some(reader)
}
