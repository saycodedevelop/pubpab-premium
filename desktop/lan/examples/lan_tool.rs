//! เครื่องมือทดสอบการส่งไฟล์ในวง LAN (http + https) กับแอป Android / แอปเครื่องอื่น
//!
//! ```text
//! cargo run -p pubpab-lan --example lan_tool -- serve <file> [--bind <IPv4>] [--ip <IPv4>]
//!     แชร์ไฟล์ แล้วพิมพ์ทีละบรรทัด: id=<fileId>, size=<bytes>, ลิงก์ https ทุกอัน, ลิงก์ http ทุกอัน
//!     ทำงานจนกด Ctrl+C
//!     --bind  IP ที่ server ฟัง (ค่าเริ่มต้น 127.0.0.1 — emulator Android ต่อมาทาง 10.0.2.2)
//!     --ip    IP ที่เขียนในลิงก์ (ค่าเริ่มต้น IP ในวง LAN ของเครื่องนี้) ต้องเป็น IP ในวง LAN ไม่งั้นแอปไม่ยอม
//!
//! cargo run -p pubpab-lan --example lan_tool -- fetch <url> <file-id> <size> <out> [--via <ip:port>]
//!     โหลดตามกติกาเดียวกับแอป (https ต้อง pin ตรง) แล้วพิมพ์ OK หรือ ERROR <เหตุผล>
//!     --via   ต่อไปที่ ip:port นี้แทนที่อยู่ในลิงก์ (เช่น 127.0.0.1:47823 ตอนเทส emulator ที่ forward port)
//! ```

use pubpab_lan::fetch::{fetch_from, Target};
use pubpab_lan::{local_addresses, url, Cancel, LanServer, PathSource, DEFAULT_PORT};
use std::fs::File;
use std::io::BufWriter;
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::path::PathBuf;
use std::process::ExitCode;
use std::sync::Arc;

const USAGE: &str = "usage:
  lan_tool serve <file> [--bind <IPv4>] [--ip <IPv4>]
  lan_tool fetch <url> <file-id> <size> <out> [--via <ip:port>]";

fn main() -> ExitCode {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let result = match args.first().map(String::as_str) {
        Some("serve") => serve(&args[1..]),
        Some("fetch") => fetch(&args[1..]),
        _ => Err(USAGE.to_owned()),
    };
    match result {
        Ok(()) => ExitCode::SUCCESS,
        Err(e) => {
            eprintln!("{e}");
            ExitCode::FAILURE
        }
    }
}

/// `--ชื่อ ค่า` ตามลำดับที่พิมพ์
type Options = Vec<(String, String)>;

/// แยก argument ตามตำแหน่ง กับ `--ชื่อ ค่า`
fn split(args: &[String], flags: &[&str]) -> Result<(Vec<String>, Options), String> {
    let (mut positional, mut options) = (Vec::new(), Vec::new());
    let mut it = args.iter();
    while let Some(arg) = it.next() {
        if let Some(name) = arg.strip_prefix("--") {
            if !flags.contains(&name) {
                return Err(format!("unknown option --{name}\n{USAGE}"));
            }
            let value = it.next().ok_or_else(|| format!("--{name} needs a value\n{USAGE}"))?;
            options.push((name.to_owned(), value.clone()));
        } else {
            positional.push(arg.clone());
        }
    }
    Ok((positional, options))
}

fn option<'a>(options: &'a [(String, String)], name: &str) -> Option<&'a str> {
    options.iter().rev().find(|(n, _)| n == name).map(|(_, v)| v.as_str())
}

fn serve(args: &[String]) -> Result<(), String> {
    let (positional, options) = split(args, &["bind", "ip"])?;
    let [file] = positional.as_slice() else { return Err(USAGE.to_owned()) };
    let bind: Ipv4Addr = option(&options, "bind").unwrap_or("127.0.0.1").parse().map_err(|_| "bad --bind IPv4")?;
    let ips: Vec<Ipv4Addr> = match option(&options, "ip") {
        Some(ip) => vec![ip.parse().map_err(|_| "bad --ip IPv4")?],
        None => local_addresses(),
    };

    let path = PathBuf::from(file);
    let meta = std::fs::metadata(&path).map_err(|e| format!("cannot open {file}: {e}"))?;
    if !meta.is_file() {
        return Err(format!("{file} is not a file"));
    }
    let name = path.file_name().map_or_else(|| "file".into(), |n| n.to_string_lossy().into_owned());
    let size = meta.len();
    let source = PathSource { path, name, size, mime: "application/octet-stream".into() };

    let server = LanServer::new(IpAddr::V4(bind), |e| eprintln!("{e:?}"));
    let port = server.start(DEFAULT_PORT).map_err(|e| format!("cannot start server on {bind}: {e}"))?;
    let shared = server.share(Arc::new(source));
    println!("id={}", shared.id);
    println!("size={size}");
    for link in url::offer(&ips, port, &shared.id, &shared.key, server.fingerprint().as_deref()) {
        println!("{link}");
    }
    eprintln!("listening on {bind}:{port} (Ctrl+C to stop)");
    loop {
        std::thread::park();
    }
}

fn fetch(args: &[String]) -> Result<(), String> {
    let (positional, options) = split(args, &["via"])?;
    let [link, file_id, size, out] = positional.as_slice() else { return Err(USAGE.to_owned()) };
    let size: u64 = size.parse().map_err(|_| "bad size")?;
    // กติกาเดียวกับแอป: ลิงก์ต้องผ่านการตรวจ (IP ในวง, id ตรง, https ต้องมี c)
    let parsed = url::parse(link, file_id).ok_or("link rejected by the LAN link rules")?;
    let mut target = Target::from(parsed);
    if let Some(via) = option(&options, "via") {
        target.addr = via.parse::<SocketAddr>().map_err(|_| "bad --via ip:port")?;
    }
    let mode = if target.pin.is_some() { "https (pinned)" } else { "http" };
    eprintln!("fetching {size} bytes over {mode} from {}", target.addr);

    let file = File::create(out).map_err(|e| format!("cannot create {out}: {e}"))?;
    let mut writer = BufWriter::new(file);
    let result = fetch_from(vec![target], size, &mut writer, &Cancel::new(), |_| {});
    drop(writer);
    match result {
        Ok(()) => {
            println!("OK");
            Ok(())
        }
        Err(e) => {
            let _ = std::fs::remove_file(out);
            println!("ERROR {e}");
            Err(format!("{e:?}"))
        }
    }
}
