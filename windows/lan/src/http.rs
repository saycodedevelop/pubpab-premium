//! HTTP/1.1 แบบย่อเท่าที่ LAN server และตัวโหลดใช้ (ไม่มี keep-alive, ไม่มี chunked)

use std::io::{self, BufRead, Read};

/// header ยาวกว่านี้ถือว่าไม่ใช่ request/response ของ PubPab
pub const MAX_HEAD: usize = 8 * 1024;

/// อ่านส่วนหัวจนถึงบรรทัดว่าง — `None` = อีกฝั่งปิดก่อนส่งอะไรมา
pub fn read_head<R: BufRead>(reader: &mut R) -> io::Result<Option<String>> {
    let mut head = Vec::with_capacity(512);
    loop {
        let start = head.len();
        let limit = (MAX_HEAD + 1 - head.len()) as u64;
        let n = reader.by_ref().take(limit).read_until(b'\n', &mut head)?;
        if n == 0 {
            return if head.is_empty() { Ok(None) } else { Err(io::ErrorKind::UnexpectedEof.into()) };
        }
        if head.len() > MAX_HEAD {
            return Err(io::Error::new(io::ErrorKind::InvalidData, "header too large"));
        }
        let line = &head[start..];
        if line == b"\r\n" || line == b"\n" {
            break;
        }
    }
    // header ต้องเป็น ASCII — ตัวอื่นแทนด้วย � ไม่ทำให้ล้ม
    Ok(Some(String::from_utf8_lossy(&head).into_owned()))
}

fn parse_headers<'a>(lines: impl Iterator<Item = &'a str>) -> Vec<(String, String)> {
    lines
        .filter_map(|line| {
            let (name, value) = line.split_once(':')?;
            let name = name.trim();
            (!name.is_empty()).then(|| (name.to_ascii_lowercase(), value.trim().to_owned()))
        })
        .collect()
}

fn find<'a>(headers: &'a [(String, String)], name: &str) -> Option<&'a str> {
    headers.iter().find(|(k, _)| k.eq_ignore_ascii_case(name)).map(|(_, v)| v.as_str())
}

/// request ที่ LAN server ต้องใช้ (GET/HEAD/OPTIONS ไม่มี body)
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Request {
    pub method: String,
    pub path: String,
    pub query: Vec<(String, String)>,
    pub headers: Vec<(String, String)>,
}

impl Request {
    pub fn parse(head: &str) -> Option<Request> {
        let mut lines = head.split("\r\n").flat_map(|l| l.split('\n')).filter(|l| !l.is_empty());
        let mut parts = lines.next()?.split(' ');
        let (method, target, version) = (parts.next()?, parts.next()?, parts.next()?);
        if parts.next().is_some() || !version.starts_with("HTTP/1.") {
            return None;
        }
        let (path, query) = target.split_once('?').unwrap_or((target, ""));
        let query = query
            .split('&')
            .filter_map(|kv| {
                let (k, v) = kv.split_once('=')?;
                (!k.is_empty()).then(|| (k.to_owned(), v.to_owned()))
            })
            .collect();
        Some(Request { method: method.to_owned(), path: path.to_owned(), query, headers: parse_headers(lines) })
    }

    pub fn header(&self, name: &str) -> Option<&str> {
        find(&self.headers, name)
    }

    pub fn query(&self, key: &str) -> Option<&str> {
        self.query.iter().find(|(k, _)| k == key).map(|(_, v)| v.as_str())
    }
}

/// ส่วนหัวของ response ที่ตัวโหลดได้รับ
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ResponseHead {
    pub status: u16,
    pub headers: Vec<(String, String)>,
}

impl ResponseHead {
    pub fn parse(head: &str) -> Option<ResponseHead> {
        let mut lines = head.split("\r\n").flat_map(|l| l.split('\n')).filter(|l| !l.is_empty());
        let mut parts = lines.next()?.splitn(3, ' ');
        if !parts.next()?.starts_with("HTTP/1.") {
            return None;
        }
        let status = parts.next()?.parse().ok()?;
        Some(ResponseHead { status, headers: parse_headers(lines) })
    }

    pub fn header(&self, name: &str) -> Option<&str> {
        find(&self.headers, name)
    }

    pub fn content_length(&self) -> Option<u64> {
        self.header("content-length")?.parse().ok()
    }
}

/// ช่วงไบต์จาก header Range (ช่วงเดียว) — แบบเดียวกับ `ByteRange` ของแอป Android
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ByteRange {
    /// ทั้งไฟล์ (ไม่มี Range หรืออ่านไม่ออก)
    Full,
    /// `last` รวมตัวมันเอง (ตาม HTTP)
    Part {
        first: u64,
        last: u64,
    },
    Unsatisfiable,
}

impl ByteRange {
    /// รองรับ `bytes=100-`, `bytes=100-199`, `bytes=-500` — หลายช่วงถือว่าขอทั้งไฟล์
    pub fn parse(header: Option<&str>, size: u64) -> ByteRange {
        let Some(spec) = header.map(str::trim) else { return ByteRange::Full };
        let Some(spec) = spec.strip_prefix("bytes=") else { return ByteRange::Full };
        if spec.contains(',') {
            return ByteRange::Full;
        }
        let Some((a, b)) = spec.split_once('-') else { return ByteRange::Full };
        let (a, b) = (a.trim(), b.trim());
        let (first, last) = if a.is_empty() {
            let Ok(suffix) = b.parse::<u64>() else { return ByteRange::Full };
            if suffix == 0 || size == 0 {
                return ByteRange::Unsatisfiable;
            }
            (size.saturating_sub(suffix), size - 1)
        } else {
            let Ok(first) = a.parse::<u64>() else { return ByteRange::Full };
            let last = if b.is_empty() {
                size.saturating_sub(1)
            } else {
                match b.parse::<u64>() {
                    Ok(last) => last.min(size.saturating_sub(1)),
                    Err(_) => return ByteRange::Full,
                }
            };
            (first, last)
        };
        if first >= size || last < first {
            return ByteRange::Unsatisfiable;
        }
        ByteRange::Part { first, last }
    }
}

/// ชื่อไฟล์ภาษาไทยใน Content-Disposition (RFC 5987)
pub fn encode_filename(name: &str) -> String {
    let mut out = String::with_capacity(name.len() * 3);
    for b in name.bytes() {
        if b.is_ascii_alphanumeric() || b"-._~".contains(&b) {
            out.push(b as char);
        } else {
            out.push_str(&format!("%{b:02X}"));
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::BufReader;

    #[test]
    fn parses_request() {
        let head = "GET /f/abcdefgh12?k=key123&x HTTP/1.1\r\nHost: 192.168.1.2:47823\r\nRange:  bytes=10-\r\n\r\n";
        let req = Request::parse(head).unwrap();
        assert_eq!(req.method, "GET");
        assert_eq!(req.path, "/f/abcdefgh12");
        assert_eq!(req.query("k"), Some("key123"));
        assert_eq!(req.query("x"), None);
        assert_eq!(req.header("RANGE"), Some("bytes=10-"));
        assert!(Request::parse("GET /\r\n\r\n").is_none());
        assert!(Request::parse("GET / SPDY/3\r\n\r\n").is_none());
    }

    #[test]
    fn reads_head_then_leaves_body() {
        let mut r = BufReader::new(&b"HTTP/1.1 206 Partial Content\r\nContent-Length: 3\r\n\r\nabc"[..]);
        let head = ResponseHead::parse(&read_head(&mut r).unwrap().unwrap()).unwrap();
        assert_eq!((head.status, head.content_length()), (206, Some(3)));
        let mut body = String::new();
        r.read_to_string(&mut body).unwrap();
        assert_eq!(body, "abc");
        assert_eq!(read_head(&mut BufReader::new(&b""[..])).unwrap(), None);
    }

    #[test]
    fn rejects_huge_or_cut_heads() {
        let huge = format!("GET / HTTP/1.1\r\nX: {}\r\n\r\n", "a".repeat(MAX_HEAD));
        assert!(read_head(&mut BufReader::new(huge.as_bytes())).is_err());
        assert!(read_head(&mut BufReader::new(&b"GET / HTTP/1.1\r\nHost: x\r\n"[..])).is_err());
    }

    #[test]
    fn ranges() {
        use ByteRange::*;
        assert_eq!(ByteRange::parse(None, 100), Full);
        assert_eq!(ByteRange::parse(Some("bytes=10-"), 100), Part { first: 10, last: 99 });
        assert_eq!(ByteRange::parse(Some("bytes=10-19"), 100), Part { first: 10, last: 19 });
        assert_eq!(ByteRange::parse(Some("bytes=10-1000"), 100), Part { first: 10, last: 99 });
        assert_eq!(ByteRange::parse(Some("bytes=-30"), 100), Part { first: 70, last: 99 });
        assert_eq!(ByteRange::parse(Some("bytes=-300"), 100), Part { first: 0, last: 99 });
        assert_eq!(ByteRange::parse(Some("bytes=100-"), 100), Unsatisfiable);
        assert_eq!(ByteRange::parse(Some("bytes=20-10"), 100), Unsatisfiable);
        assert_eq!(ByteRange::parse(Some("bytes=0-"), 0), Unsatisfiable);
        assert_eq!(ByteRange::parse(Some("bytes=0-1,5-6"), 100), Full);
        assert_eq!(ByteRange::parse(Some("items=0-1"), 100), Full);
        assert_eq!(ByteRange::parse(Some("bytes=x-1"), 100), Full);
    }

    #[test]
    fn filename_encoding() {
        assert_eq!(encode_filename("a b.txt"), "a%20b.txt");
        assert_eq!(encode_filename("รูป.jpg"), "%E0%B8%A3%E0%B8%B9%E0%B8%9B.jpg");
    }
}
