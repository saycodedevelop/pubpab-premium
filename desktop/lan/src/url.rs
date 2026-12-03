//! ลิงก์ไฟล์ในวง LAN: `http://<IPv4 ในวง>:<port>/f/<fileId>?k=<key>`
//!
//! ต้องตรงกับ `shared/lan.ts` ใน repo pubpab และ `LanUrl.kt` ของแอป Android
//! server ห้องแชทตรวจแบบเดียวกัน และแอปตรวจซ้ำก่อนโหลด กันลิงก์ในห้องพาแอปไปเรียกที่อื่นนอกวง LAN

use std::net::{Ipv4Addr, SocketAddrV4};

/// ประกาศลิงก์ได้ไม่เกินเท่านี้ต่อไฟล์
pub const MAX_URLS: usize = 4;

/// ลิงก์ที่ผ่านการตรวจแล้ว
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct LanUrl {
    pub addr: SocketAddrV4,
    pub file_id: String,
    pub key: String,
}

impl LanUrl {
    /// path + query สำหรับส่งใน request line
    pub fn target(&self) -> String {
        format!("/f/{}?k={}", self.file_id, self.key)
    }
}

pub fn build(ip: Ipv4Addr, port: u16, file_id: &str, key: &str) -> String {
    format!("http://{ip}:{port}/f/{file_id}?k={key}")
}

/// 10/8, 172.16/12, 192.168/16
pub fn is_private(ip: Ipv4Addr) -> bool {
    let [a, b, ..] = ip.octets();
    a == 10 || (a == 172 && (16..=31).contains(&b)) || (a == 192 && b == 168)
}

fn is_id_char(c: u8) -> bool {
    c.is_ascii_alphanumeric() || c == b'_' || c == b'-'
}

fn is_token(s: &str, min: usize, max: usize) -> bool {
    (min..=max).contains(&s.len()) && s.bytes().all(is_id_char)
}

fn digits(s: &str, min: usize, max: usize) -> Option<u32> {
    if !(min..=max).contains(&s.len()) || !s.bytes().all(|c| c.is_ascii_digit()) {
        return None;
    }
    s.parse().ok()
}

/// ตรวจลิงก์ตามกติกาเดียวกับ regex ใน `shared/lan.ts` และต้องเป็นของไฟล์ `file_id`
pub fn parse(url: &str, file_id: &str) -> Option<LanUrl> {
    let rest = url.strip_prefix("http://")?;
    let (authority, path) = rest.split_at(rest.find('/')?);
    let (host, port) = authority.split_once(':')?;

    let mut octets = [0u8; 4];
    let mut parts = host.split('.');
    for octet in &mut octets {
        *octet = u8::try_from(digits(parts.next()?, 1, 3)?).ok()?;
    }
    if parts.next().is_some() {
        return None;
    }
    let port = u16::try_from(digits(port, 2, 5)?).ok()?;
    let ip = Ipv4Addr::from(octets);
    if port < 1024 || !is_private(ip) {
        return None;
    }

    let (id, query) = path.strip_prefix("/f/")?.split_once('?')?;
    let key = query.strip_prefix("k=")?;
    if !is_token(id, 8, 32) || id != file_id || !is_token(key, 16, 64) {
        return None;
    }
    Some(LanUrl { addr: SocketAddrV4::new(ip, port), file_id: id.to_owned(), key: key.to_owned() })
}

#[cfg(test)]
mod tests {
    use super::*;

    const ID: &str = "file-lan-0001";
    const KEY: &str = "abcdefghijklmnopqrstuvwx";

    fn ok(url: &str) -> bool {
        parse(url, ID).is_some()
    }

    #[test]
    fn accepts_private_lan_links() {
        for host in ["192.168.1.20", "10.0.0.7", "172.16.5.4", "172.31.255.254"] {
            let url = format!("http://{host}:47823/f/{ID}?k={KEY}");
            let parsed = parse(&url, ID).unwrap_or_else(|| panic!("{url}"));
            assert_eq!(parsed.addr.port(), 47823);
            assert_eq!(parsed.target(), format!("/f/{ID}?k={KEY}"));
        }
        assert_eq!(
            build(Ipv4Addr::new(192, 168, 1, 20), 47823, ID, KEY),
            format!("http://192.168.1.20:47823/f/{ID}?k={KEY}")
        );
    }

    #[test]
    fn rejects_everything_else() {
        let bad = [
            format!("https://192.168.1.20:47823/f/{ID}?k={KEY}"),
            format!("http://8.8.8.8:47823/f/{ID}?k={KEY}"),
            format!("http://127.0.0.1:47823/f/{ID}?k={KEY}"),
            format!("http://169.254.1.1:47823/f/{ID}?k={KEY}"),
            format!("http://172.32.0.1:47823/f/{ID}?k={KEY}"),
            format!("http://192.168.1.256:47823/f/{ID}?k={KEY}"),
            format!("http://192.168.1:47823/f/{ID}?k={KEY}"),
            format!("http://192.168.1.2.3:47823/f/{ID}?k={KEY}"),
            format!("http://192.168.1.20:80/f/{ID}?k={KEY}"),
            format!("http://192.168.1.20:70000/f/{ID}?k={KEY}"),
            format!("http://192.168.1.20/f/{ID}?k={KEY}"),
            format!("http://router.local:47823/f/{ID}?k={KEY}"),
            format!("http://192.168.1.20:47823/f/other-file-01?k={KEY}"),
            format!("http://192.168.1.20:47823/f/{ID}?k=short"),
            format!("http://192.168.1.20:47823/f/{ID}?k={KEY}&x=1"),
            format!("http://192.168.1.20:47823/f/{ID}?k={KEY}#x"),
            format!("http://192.168.1.20:47823/admin?k={KEY}"),
            format!("http://user@192.168.1.20:47823/f/{ID}?k={KEY}"),
            format!("http://192.168.1.20:47823/f/{ID}/../x?k={KEY}"),
        ];
        for url in bad {
            assert!(!ok(&url), "{url}");
        }
    }
}
