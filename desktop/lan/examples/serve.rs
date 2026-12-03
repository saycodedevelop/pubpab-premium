//! แชร์ไฟล์ทดสอบผ่าน LAN server แล้วพิมพ์ลิงก์ — ใช้ลองกับหน้าเว็บ/แอปเครื่องอื่น
//!
//! ```text
//! cargo run -p pubpab-lan --example serve -- 40          # ไฟล์ 40 MB (ไบต์ที่ i = i % 251)
//! cargo run -p pubpab-lan --example serve -- รูป.jpg     # ไฟล์จริง
//! cargo run -p pubpab-lan --example serve -- 40 127.0.0.1   # เปิดเฉพาะในเครื่อง
//! ```

use pubpab_lan::{local_addresses, url, BytesSource, LanServer, PathSource, Source, DEFAULT_PORT};
use std::net::{IpAddr, Ipv4Addr};
use std::path::PathBuf;
use std::sync::Arc;

fn main() {
    let arg = std::env::args().nth(1).unwrap_or_else(|| "10".into());
    let source: Arc<dyn Source> = match arg.parse::<usize>() {
        Ok(mb) => Arc::new(BytesSource {
            name: format!("ทดสอบ-{mb}MB.bin"),
            mime: "application/octet-stream".into(),
            bytes: (0..mb * 1024 * 1024).map(|i| (i % 251) as u8).collect(),
        }),
        Err(_) => {
            let path = PathBuf::from(&arg);
            let size = std::fs::metadata(&path).expect("เปิดไฟล์ไม่ได้").len();
            let name = path.file_name().unwrap().to_string_lossy().into_owned();
            Arc::new(PathSource { path, name, size, mime: "application/octet-stream".into() })
        }
    };
    let bind: IpAddr = std::env::args().nth(2).map_or(IpAddr::V4(Ipv4Addr::UNSPECIFIED), |s| s.parse().expect("IP"));
    let server = LanServer::new(bind, |e| eprintln!("{e:?}"));
    let port = server.start(DEFAULT_PORT).expect("เปิด server ไม่ได้");
    let shared = server.share(source);
    println!("READY {port} {} {} {}", shared.id, shared.key, shared.source.size());
    for ip in local_addresses() {
        println!("{}", url::build(ip, port, &shared.id, &shared.key));
    }
    loop {
        std::thread::park();
    }
}
