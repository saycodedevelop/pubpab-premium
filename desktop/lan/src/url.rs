//! ลิงก์ไฟล์ในวง LAN มีสองแบบ (port เดียวกัน):
//!
//! - `http://<IPv4 ในวง>:<port>/f/<fileId>?k=<key>` — หน้าเว็บ (browser) และแอปรุ่น 0.6.0 ลงไป
//! - `https://<IPv4 ในวง>:<port>/f/<fileId>?k=<key>&c=<fingerprint>` — แอป 0.7.0 ขึ้นไป เข้ารหัสระหว่างเครื่อง
//!   `c` = SHA-256 ของใบรับรองของคนส่ง (base64url ไม่มี `=`, 43 ตัว) แอปที่โหลดยอมเฉพาะใบรับรองนี้
//!   ลิงก์มาทางห้องแชท (wss://) เครื่องอื่นในวง Wi-Fi จึงปลอมใบรับรองไม่ได้
//!
//! ต้องตรงกับ `shared/lan.ts` ใน repo pubpab และ `LanUrl.kt` ของแอป Android
//! server ห้องแชทตรวจแบบเดียวกัน และแอปตรวจซ้ำก่อนโหลด กันลิงก์ในห้องพาแอปไปเรียกที่อื่นนอกวง LAN

use std::net::{Ipv4Addr, SocketAddrV4};

/// ประกาศลิงก์ได้ไม่เกินเท่านี้ต่อไฟล์ (IP ละ 2 ลิงก์: https + http)
pub const MAX_URLS: usize = 8;
/// ใส่ IP ของเครื่องในลิงก์ได้ไม่เกินเท่านี้
pub const MAX_ADDRS: usize = 4;
/// ความยาวของ fingerprint (SHA-256 = 32 ไบต์ → base64url ไม่มี `=`)
pub const PIN_LEN: usize = 43;

/// ลิงก์ที่ผ่านการตรวจแล้ว
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct LanUrl {
    pub addr: SocketAddrV4,
    pub file_id: String,
    pub key: String,
    /// fingerprint ของใบรับรอง — มี = ลิงก์ https
    pub pin: Option<String>,
}

impl LanUrl {
    /// path + query สำหรับส่งใน request line (ไม่ต้องส่ง `c` ไปให้คนส่ง)
    pub fn target(&self) -> String {
        format!("/f/{}?k={}", self.file_id, self.key)
    }

    pub fn is_https(&self) -> bool {
        self.pin.is_some()
    }
}

/// ลิงก์ http (หน้าเว็บและแอปรุ่นเก่าใช้)
pub fn build(ip: Ipv4Addr, port: u16, file_id: &str, key: &str) -> String {
    format!("http://{ip}:{port}/f/{file_id}?k={key}")
}

/// ลิงก์ https ที่ยอมเฉพาะใบรับรองที่มี fingerprint = `pin`
pub fn build_https(ip: Ipv4Addr, port: u16, file_id: &str, key: &str, pin: &str) -> String {
    format!("https://{ip}:{port}/f/{file_id}?k={key}&c={pin}")
}

/// ลิงก์ที่ประกาศในห้องแชท: https ทุก IP ก่อน แล้วค่อย http ทุก IP
/// `pin` = None (เปิด TLS ไม่ได้) → มีแต่ http
pub fn offer(ips: &[Ipv4Addr], port: u16, file_id: &str, key: &str, pin: Option<&str>) -> Vec<String> {
    let ips = &ips[..ips.len().min(MAX_ADDRS)];
    let https = pin.into_iter().flat_map(|pin| ips.iter().map(move |ip| build_https(*ip, port, file_id, key, pin)));
    https.chain(ips.iter().map(|ip| build(*ip, port, file_id, key))).collect()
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
    let (https, rest) = match url.strip_prefix("https://") {
        Some(rest) => (true, rest),
        None => (false, url.strip_prefix("http://")?),
    };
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
    let query = query.strip_prefix("k=")?;
    // http: k อย่างเดียว / https: k แล้วตามด้วย c เท่านั้น
    let (key, pin) = if https {
        let (key, pin) = query.split_once("&c=")?;
        (key, Some(pin))
    } else {
        (query, None)
    };
    if !is_token(id, 8, 32) || id != file_id || !is_token(key, 16, 64) {
        return None;
    }
    if pin.is_some_and(|p| !is_token(p, PIN_LEN, PIN_LEN)) {
        return None;
    }
    Some(LanUrl {
        addr: SocketAddrV4::new(ip, port),
        file_id: id.to_owned(),
        key: key.to_owned(),
        pin: pin.map(str::to_owned),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    const ID: &str = "file-lan-0001";
    const KEY: &str = "abcdefghijklmnopqrstuvwx";
    const PIN: &str = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-abcde";

    fn ok(url: &str) -> bool {
        parse(url, ID).is_some()
    }

    #[test]
    fn accepts_private_lan_links() {
        assert_eq!(PIN.len(), PIN_LEN);
        for host in ["192.168.1.20", "10.0.0.7", "172.16.5.4", "172.31.255.254"] {
            let url = format!("http://{host}:47823/f/{ID}?k={KEY}");
            let parsed = parse(&url, ID).unwrap_or_else(|| panic!("{url}"));
            assert_eq!(parsed.addr.port(), 47823);
            assert_eq!(parsed.target(), format!("/f/{ID}?k={KEY}"));
            assert!(!parsed.is_https());

            let url = format!("https://{host}:47823/f/{ID}?k={KEY}&c={PIN}");
            let parsed = parse(&url, ID).unwrap_or_else(|| panic!("{url}"));
            assert_eq!(parsed.pin.as_deref(), Some(PIN));
            assert_eq!(parsed.target(), format!("/f/{ID}?k={KEY}"));
            assert!(parsed.is_https());
        }
        let ip = Ipv4Addr::new(192, 168, 1, 20);
        assert_eq!(build(ip, 47823, ID, KEY), format!("http://192.168.1.20:47823/f/{ID}?k={KEY}"));
        assert_eq!(build_https(ip, 47823, ID, KEY, PIN), format!("https://192.168.1.20:47823/f/{ID}?k={KEY}&c={PIN}"));
    }

    #[test]
    fn offer_lists_https_first_then_http() {
        let ips: Vec<Ipv4Addr> = (1..=6).map(|i| Ipv4Addr::new(192, 168, 1, i)).collect();
        let urls = offer(&ips, 47823, ID, KEY, Some(PIN));
        assert_eq!(urls.len(), MAX_URLS);
        assert!(urls[..4].iter().all(|u| u.starts_with("https://") && u.ends_with(PIN)), "{urls:?}");
        assert!(urls[4..].iter().all(|u| u.starts_with("http://")), "{urls:?}");
        assert!(urls.iter().all(|u| ok(u)), "{urls:?}");
        assert_eq!(urls[0], build_https(ips[0], 47823, ID, KEY, PIN));
        assert_eq!(urls[4], build(ips[0], 47823, ID, KEY));

        let plain = offer(&ips[..2], 47823, ID, KEY, None);
        assert_eq!(plain, vec![build(ips[0], 47823, ID, KEY), build(ips[1], 47823, ID, KEY)]);
        assert!(offer(&[], 47823, ID, KEY, Some(PIN)).is_empty());
    }

    #[test]
    fn rejects_everything_else() {
        let bad = [
            format!("https://192.168.1.20:47823/f/{ID}?k={KEY}"),
            format!("http://192.168.1.20:47823/f/{ID}?k={KEY}&c={PIN}"),
            format!("https://192.168.1.20:47823/f/{ID}?k={KEY}&c={}", &PIN[1..]),
            format!("https://192.168.1.20:47823/f/{ID}?k={KEY}&c={PIN}A"),
            format!("https://192.168.1.20:47823/f/{ID}?k={KEY}&c={}=", &PIN[1..]),
            format!("https://192.168.1.20:47823/f/{ID}?k={KEY}&c={}+", &PIN[1..]),
            format!("https://192.168.1.20:47823/f/{ID}?k={KEY}&c="),
            format!("https://192.168.1.20:47823/f/{ID}?c={PIN}&k={KEY}"),
            format!("https://192.168.1.20:47823/f/{ID}?k={KEY}&c={PIN}&x=1"),
            format!("https://192.168.1.20:47823/f/{ID}?k={KEY}&x=1&c={PIN}"),
            format!("https://8.8.8.8:47823/f/{ID}?k={KEY}&c={PIN}"),
            format!("https://127.0.0.1:47823/f/{ID}?k={KEY}&c={PIN}"),
            format!("ftp://192.168.1.20:47823/f/{ID}?k={KEY}"),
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
