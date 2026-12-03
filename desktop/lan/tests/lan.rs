//! เทส LAN server + ตัวโหลดด้วย socket จริงบน 127.0.0.1

use pubpab_lan::fetch::{fetch_from, targets, Target};
use pubpab_lan::http::{read_head, ResponseHead};
use pubpab_lan::{fetch, random_id, BytesSource, Cancel, FetchError, LanServer, ServeEvent, ServeStatus, Source};
use std::io::{self, BufReader, Read, Write};
use std::net::{IpAddr, Ipv4Addr, SocketAddr, TcpListener, TcpStream};
use std::sync::{Arc, Mutex};
use std::thread;
use std::time::Duration;

const LOCAL: IpAddr = IpAddr::V4(Ipv4Addr::LOCALHOST);

fn bytes(len: usize) -> Arc<[u8]> {
    (0..len).map(|i| (i * 31 % 251) as u8).collect()
}

fn server() -> (LanServer, u16, Arc<Mutex<Vec<ServeEvent>>>) {
    let events = Arc::new(Mutex::new(Vec::new()));
    let sink = events.clone();
    let server = LanServer::new(LOCAL, move |e| sink.lock().unwrap().push(e));
    let port = server.start(0).unwrap();
    (server, port, events)
}

fn share(server: &LanServer, name: &str, data: Arc<[u8]>) -> Arc<pubpab_lan::Shared> {
    server.share(Arc::new(BytesSource { name: name.into(), mime: "application/octet-stream".into(), bytes: data }))
}

/// ส่ง request ดิบแล้วคืน (head, body)
fn raw(port: u16, request: &str) -> (ResponseHead, Vec<u8>) {
    let mut s = TcpStream::connect((LOCAL, port)).unwrap();
    s.write_all(request.as_bytes()).unwrap();
    let mut r = BufReader::new(s);
    let head = ResponseHead::parse(&read_head(&mut r).unwrap().unwrap()).unwrap();
    let mut body = Vec::new();
    r.read_to_end(&mut body).unwrap();
    (head, body)
}

fn target(port: u16, shared: &pubpab_lan::Shared) -> Target {
    Target { addr: SocketAddr::new(LOCAL, port), path: format!("/f/{}?k={}", shared.id, shared.key) }
}

#[test]
fn serves_full_file_with_cors_and_events() {
    let (server, port, events) = server();
    let data = bytes(3 * 1024 * 1024 + 7);
    let f = share(&server, "วิดีโอ ทดสอบ.mp4", data.clone());

    let (head, body) = raw(port, &format!("GET /f/{}?k={} HTTP/1.1\r\nHost: x\r\n\r\n", f.id, f.key));
    assert_eq!(head.status, 200);
    assert_eq!(head.content_length(), Some(data.len() as u64));
    assert_eq!(head.header("access-control-allow-origin"), Some("*"));
    assert_eq!(head.header("accept-ranges"), Some("bytes"));
    assert!(head.header("content-disposition").unwrap().contains("UTF-8''%E0%B8%A7"));
    assert_eq!(&body[..], &data[..]);

    thread::sleep(Duration::from_millis(50));
    let events = events.lock().unwrap();
    assert_eq!(events.first().unwrap().status, ServeStatus::Start);
    let last = events.last().unwrap();
    assert_eq!((last.status, last.bytes, last.size), (ServeStatus::Done, data.len() as u64, data.len() as u64));
    assert_eq!(last.file_id, f.id);
    assert_eq!(last.remote, LOCAL);
    assert!(events.iter().all(|e| e.tid == last.tid));
}

#[test]
fn ranges_head_and_preflight() {
    let (server, port, _) = server();
    let data = bytes(1000);
    let f = share(&server, "a.bin", data.clone());
    let path = format!("/f/{}?k={}", f.id, f.key);

    let (head, body) = raw(port, &format!("GET {path} HTTP/1.1\r\nRange: bytes=100-199\r\n\r\n"));
    assert_eq!(head.status, 206);
    assert_eq!(head.header("content-range"), Some("bytes 100-199/1000"));
    assert_eq!(&body[..], &data[100..200]);

    let (head, _) = raw(port, &format!("GET {path} HTTP/1.1\r\nRange: bytes=1000-\r\n\r\n"));
    assert_eq!((head.status, head.header("content-range")), (416, Some("bytes */1000")));

    let (head, body) = raw(port, &format!("HEAD {path} HTTP/1.1\r\n\r\n"));
    assert_eq!((head.status, head.content_length(), body.len()), (200, Some(1000), 0));

    let (head, _) =
        raw(port, &format!("OPTIONS {path} HTTP/1.1\r\nAccess-Control-Request-Private-Network: true\r\n\r\n"));
    assert_eq!(head.status, 204);
    assert_eq!(head.header("access-control-allow-private-network"), Some("true"));
    assert_eq!(head.header("access-control-allow-headers"), Some("Range"));

    let (head, _) = raw(port, &format!("POST {path} HTTP/1.1\r\n\r\n"));
    assert_eq!(head.status, 405);
}

#[test]
fn wrong_key_or_unshared_is_not_found() {
    let (server, port, events) = server();
    let f = share(&server, "a.bin", bytes(10));
    let wrong = random_id(24);
    assert_eq!(raw(port, &format!("GET /f/{}?k={wrong} HTTP/1.1\r\n\r\n", f.id)).0.status, 404);
    assert_eq!(raw(port, &format!("GET /f/{} HTTP/1.1\r\n\r\n", f.id)).0.status, 404);
    assert_eq!(raw(port, "GET /etc/passwd HTTP/1.1\r\n\r\n").0.status, 404);
    assert_eq!(raw(port, "garbage\r\n\r\n").0.status, 400);
    server.unshare(&f.id);
    assert_eq!(raw(port, &format!("GET /f/{}?k={} HTTP/1.1\r\n\r\n", f.id, f.key)).0.status, 404);
    assert!(events.lock().unwrap().is_empty());
}

#[test]
fn fetch_races_links_and_checks_size() {
    let (server, port, _) = server();
    let data = bytes(5 * 1024 * 1024 + 3);
    let f = share(&server, "big.bin", data.clone());

    // port ที่ไม่มีใครฟัง + ลิงก์จริง → ใช้อันที่ตอบ
    let dead = TcpListener::bind((LOCAL, 0)).unwrap().local_addr().unwrap();
    let mut out = Vec::new();
    let mut seen = 0;
    let targets = vec![Target { addr: dead, path: "/f/x".into() }, target(port, &f)];
    fetch_from(targets, data.len() as u64, &mut out, &Cancel::new(), |n| seen = n).unwrap();
    assert_eq!(&out[..], &data[..]);
    assert_eq!(seen, data.len() as u64);

    // ขนาดที่ประกาศไม่ตรงกับไฟล์จริง → ไม่ยอมโหลด
    let err = fetch_from(vec![target(port, &f)], 10, &mut Vec::new(), &Cancel::new(), |_| {}).unwrap_err();
    assert!(matches!(err, FetchError::Unreachable), "{err}");

    // key ผิด → 404 → ต่อไม่ได้
    let bad = Target { addr: SocketAddr::new(LOCAL, port), path: format!("/f/{}?k={}", f.id, random_id(24)) };
    let err = fetch_from(vec![bad], data.len() as u64, &mut Vec::new(), &Cancel::new(), |_| {}).unwrap_err();
    assert!(matches!(err, FetchError::Unreachable));
}

#[test]
fn fetch_rejects_links_outside_lan() {
    let urls = vec![
        "http://127.0.0.1:47823/f/abcdefgh12?k=abcdefghijklmnopqrstuvwx".to_string(),
        "http://8.8.8.8:47823/f/abcdefgh12?k=abcdefghijklmnopqrstuvwx".to_string(),
        "http://192.168.1.2:47823/f/otherfile1?k=abcdefghijklmnopqrstuvwx".to_string(),
    ];
    assert!(targets("abcdefgh12", &urls).is_empty());
    let err = fetch("abcdefgh12", &urls, 10, &mut Vec::new(), &Cancel::new(), |_| {}).unwrap_err();
    assert!(matches!(err, FetchError::Unreachable));
    let ok = vec!["http://192.168.1.2:47823/f/abcdefgh12?k=abcdefghijklmnopqrstuvwx".to_string(); 6];
    assert_eq!(targets("abcdefgh12", &ok).len(), 4);
}

/// server ปลอมที่ตอบ header ถูกแต่ส่ง body ตามที่กำหนด
fn fake(len: u64, body: Vec<u8>, hold: bool) -> SocketAddr {
    let l = TcpListener::bind((LOCAL, 0)).unwrap();
    let addr = l.local_addr().unwrap();
    thread::spawn(move || {
        let (mut s, _) = l.accept().unwrap();
        let mut r = BufReader::new(s.try_clone().unwrap());
        read_head(&mut r).unwrap();
        let _ = write!(s, "HTTP/1.1 200 OK\r\nContent-Length: {len}\r\nConnection: close\r\n\r\n");
        let _ = s.write_all(&body);
        if hold {
            thread::sleep(Duration::from_secs(20));
        }
    });
    addr
}

#[test]
fn truncated_stream_is_an_error() {
    let addr = fake(100, vec![1; 40], false);
    let err = fetch_from(vec![Target { addr, path: "/f/x".into() }], 100, &mut Vec::new(), &Cancel::new(), |_| {})
        .unwrap_err();
    assert!(matches!(err, FetchError::Truncated), "{err}");
}

#[test]
fn too_long_stream_is_an_error() {
    // ไม่บอกความยาวไว้ตรง ๆ: ประกาศ 100 แต่ส่งมา 150
    let l = TcpListener::bind((LOCAL, 0)).unwrap();
    let addr = l.local_addr().unwrap();
    thread::spawn(move || {
        let (mut s, _) = l.accept().unwrap();
        read_head(&mut BufReader::new(s.try_clone().unwrap())).unwrap();
        let _ = s.write_all(b"HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n");
        let _ = s.write_all(&[7; 150]);
    });
    let err = fetch_from(vec![Target { addr, path: "/f/x".into() }], 100, &mut Vec::new(), &Cancel::new(), |_| {})
        .unwrap_err();
    assert!(matches!(err, FetchError::TooLong), "{err}");
}

#[test]
fn cancel_stops_a_stalled_download_quickly() {
    let addr = fake(1_000_000, vec![1; 1000], true);
    let cancel = Arc::new(Cancel::new());
    let c2 = cancel.clone();
    let started = std::time::Instant::now();
    let worker = thread::spawn(move || {
        fetch_from(vec![Target { addr, path: "/f/x".into() }], 1_000_000, &mut Vec::new(), &c2, |_| {})
    });
    thread::sleep(Duration::from_millis(300));
    cancel.cancel();
    let err = worker.join().unwrap().unwrap_err();
    assert!(matches!(err, FetchError::Canceled), "{err}");
    assert!(started.elapsed() < Duration::from_secs(3));
}

#[test]
fn disk_errors_are_reported() {
    struct Full;
    impl Write for Full {
        fn write(&mut self, _: &[u8]) -> io::Result<usize> {
            Err(io::Error::other("disk full"))
        }
        fn flush(&mut self) -> io::Result<()> {
            Ok(())
        }
    }
    let (server, port, events) = server();
    // ใหญ่กว่า buffer ของ socket loopback มาก ๆ ฝั่งส่งจะได้เขียนไม่หมดก่อนอีกฝั่งปิด
    let data = bytes(64 * 1024 * 1024);
    let f = share(&server, "a.bin", data.clone());
    let err = fetch_from(vec![target(port, &f)], data.len() as u64, &mut Full, &Cancel::new(), |_| {}).unwrap_err();
    assert!(matches!(err, FetchError::Disk(_)), "{err}");
    // ฝั่งส่งเห็นว่าอีกเครื่องหยุดโหลด
    let failed = || events.lock().unwrap().iter().any(|e| e.status == ServeStatus::Failed);
    for _ in 0..50 {
        if failed() {
            break;
        }
        thread::sleep(Duration::from_millis(100));
    }
    assert!(failed(), "server never noticed: {:?}", events.lock().unwrap().last());
}

#[test]
fn server_restarts_and_stops() {
    let (server, port, _) = server();
    assert_eq!(server.start(0).unwrap(), port, "start ซ้ำคืน port เดิม");
    server.stop();
    thread::sleep(Duration::from_millis(100));
    assert!(TcpStream::connect_timeout(&SocketAddr::new(LOCAL, port), Duration::from_millis(500)).is_err());
    let again = server.start(0).unwrap();
    let f = share(&server, "a.bin", bytes(10));
    assert_eq!(raw(again, &format!("GET /f/{}?k={} HTTP/1.1\r\n\r\n", f.id, f.key)).1.len(), 10);
}

#[test]
fn source_reports_metadata() {
    let s = BytesSource { name: "x".into(), mime: "text/plain".into(), bytes: bytes(5) };
    assert_eq!((s.name(), s.size(), s.mime()), ("x", 5, "text/plain"));
    let mut tail = Vec::new();
    s.open(3).unwrap().read_to_end(&mut tail).unwrap();
    assert_eq!(tail.len(), 2);
}
