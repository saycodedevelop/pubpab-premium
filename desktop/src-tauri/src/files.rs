//! ชื่อไฟล์และที่เก็บไฟล์ — ตั้งชื่อตามกฎของ Windows ที่เข้มที่สุด ชื่อเดียวกันจึงใช้ได้ทุกระบบ

use std::fs::{self, OpenOptions};
use std::io;
use std::path::{Path, PathBuf};

/// ไฟล์ที่ยังโหลดไม่เสร็จ — ลบทิ้งตอนเปิดแอปครั้งถัดไปถ้าค้าง
pub const PART_SUFFIX: &str = ".pubpab-part";
const MAX_NAME_CHARS: usize = 150;
const RESERVED: &[&str] = &[
    "CON", "PRN", "AUX", "NUL", "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9", "LPT1", "LPT2",
    "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
];

/// ชื่อไฟล์ที่คนอื่นส่งมา → ชื่อที่ใช้บน Windows ได้แน่ ๆ และไม่หลุดออกนอกโฟลเดอร์
pub fn sanitize(name: &str) -> String {
    let cleaned: String = name.chars().map(|c| if c < ' ' || "<>:\"/\\|?*".contains(c) { '_' } else { c }).collect();
    let mut cleaned = cleaned.trim().trim_end_matches(['.', ' ']).to_owned();
    if cleaned.is_empty() || cleaned.chars().all(|c| c == '.') {
        cleaned = "file".into();
    }
    let stem_upper = cleaned.split('.').next().unwrap_or("").trim_end().to_ascii_uppercase();
    if RESERVED.contains(&stem_upper.as_str()) {
        cleaned.insert(0, '_');
    }
    if cleaned.chars().count() > MAX_NAME_CHARS {
        let (stem, ext) = split_ext(&cleaned);
        let keep = MAX_NAME_CHARS.saturating_sub(ext.chars().count()).max(1);
        cleaned = stem.chars().take(keep).collect::<String>() + ext;
    }
    cleaned
}

/// "รูป.tar.gz" → ("รูป.tar", ".gz"), ".env" → (".env", "")
pub fn split_ext(name: &str) -> (&str, &str) {
    match name.rfind('.') {
        Some(i) if i > 0 && i < name.len() - 1 => name.split_at(i),
        _ => (name, ""),
    }
}

/// ย้ายไฟล์ที่เขียนเสร็จไปเป็นชื่อจริง ชื่อซ้ำจะเติม " (1)", " (2)" แบบ Windows
pub fn finish(part: &Path, dir: &Path, name: &str) -> io::Result<PathBuf> {
    let (stem, ext) = split_ext(name);
    for i in 0..10_000 {
        let candidate = dir.join(if i == 0 { name.to_owned() } else { format!("{stem} ({i}){ext}") });
        // จองชื่อก่อน (กันสองไฟล์ชื่อเดียวกันเสร็จพร้อมกัน) แล้วย้ายทับ
        match OpenOptions::new().write(true).create_new(true).open(&candidate) {
            Ok(reserved) => {
                drop(reserved);
                if let Err(e) = fs::rename(part, &candidate) {
                    let _ = fs::remove_file(&candidate);
                    return Err(e);
                }
                return Ok(candidate);
            }
            Err(e) if e.kind() == io::ErrorKind::AlreadyExists => continue,
            Err(e) => return Err(e),
        }
    }
    Err(io::Error::new(io::ErrorKind::AlreadyExists, "มีไฟล์ชื่อนี้อยู่แล้วเยอะเกินไป"))
}

/// ลบไฟล์ที่โหลดค้างจากครั้งก่อน (แอปปิดกลางทาง)
pub fn remove_stale_parts(dir: &Path) {
    let Ok(entries) = fs::read_dir(dir) else { return };
    for entry in entries.flatten() {
        if entry.file_name().to_string_lossy().ends_with(PART_SUFFIX) {
            let _ = fs::remove_file(entry.path());
        }
    }
}

/// ค่าจาก encodeURIComponent ของหน้าเว็บ
pub fn percent_decode(s: &str) -> String {
    let bytes = s.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        let hex = |b: u8| (b as char).to_digit(16);
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            if let (Some(h), Some(l)) = (hex(bytes[i + 1]), hex(bytes[i + 2])) {
                out.push((h * 16 + l) as u8);
                i += 3;
                continue;
            }
        }
        out.push(bytes[i]);
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}

/// ประเภทไฟล์จากนามสกุล — ให้หน้าเว็บเลือกไอคอนและคนรับรู้ว่าเป็นอะไร
pub fn mime_of(name: &str) -> &'static str {
    let ext = split_ext(name).1.trim_start_matches('.').to_ascii_lowercase();
    match ext.as_str() {
        "jpg" | "jpeg" => "image/jpeg",
        "png" => "image/png",
        "gif" => "image/gif",
        "webp" => "image/webp",
        "heic" => "image/heic",
        "bmp" => "image/bmp",
        "svg" => "image/svg+xml",
        "mp4" | "m4v" => "video/mp4",
        "mov" => "video/quicktime",
        "mkv" => "video/x-matroska",
        "webm" => "video/webm",
        "avi" => "video/x-msvideo",
        "mp3" => "audio/mpeg",
        "m4a" => "audio/mp4",
        "wav" => "audio/wav",
        "flac" => "audio/flac",
        "ogg" => "audio/ogg",
        "pdf" => "application/pdf",
        "zip" => "application/zip",
        "rar" => "application/vnd.rar",
        "7z" => "application/x-7z-compressed",
        "txt" | "log" => "text/plain",
        "csv" => "text/csv",
        "json" => "application/json",
        "doc" => "application/msword",
        "docx" => "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" => "application/vnd.ms-excel",
        "xlsx" => "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" => "application/vnd.ms-powerpoint",
        "pptx" => "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "apk" => "application/vnd.android.package-archive",
        "exe" | "msi" => "application/x-msdownload",
        _ => "application/octet-stream",
    }
}

/// mime ที่หน้าเว็บบอกมา ต้องหน้าตาเป็น type/subtype ธรรมดา
pub fn valid_mime(mime: &str) -> bool {
    let ok = |s: &str| !s.is_empty() && s.bytes().all(|c| c.is_ascii_alphanumeric() || b"!#$&^_.+-".contains(&c));
    mime.len() <= 100 && mime.split_once('/').is_some_and(|(a, b)| ok(a) && ok(b))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sanitizes_names() {
        assert_eq!(sanitize("รูป ทะเล.jpg"), "รูป ทะเล.jpg");
        assert_eq!(sanitize("..\\..\\Windows\\win.ini"), ".._.._Windows_win.ini");
        assert_eq!(sanitize("a/b:c*d?.txt"), "a_b_c_d_.txt");
        assert_eq!(sanitize("CON.txt"), "_CON.txt");
        assert_eq!(sanitize("con"), "_con");
        assert_eq!(sanitize("name. . "), "name");
        assert_eq!(sanitize("..."), "file");
        assert_eq!(sanitize(""), "file");
        assert_eq!(sanitize("tab\there"), "tab_here");
        let long = sanitize(&format!("{}.mp4", "ก".repeat(400)));
        assert_eq!(long.chars().count(), MAX_NAME_CHARS);
        assert!(long.ends_with(".mp4"));
    }

    #[test]
    fn extensions() {
        assert_eq!(split_ext("a.tar.gz"), ("a.tar", ".gz"));
        assert_eq!(split_ext(".env"), (".env", ""));
        assert_eq!(split_ext("noext"), ("noext", ""));
        assert_eq!(split_ext("dot."), ("dot.", ""));
        assert_eq!(mime_of("IMG_1.JPG"), "image/jpeg");
        assert_eq!(mime_of("x.unknown"), "application/octet-stream");
        assert!(valid_mime("image/png"));
        assert!(valid_mime("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        assert!(!valid_mime("text/html; charset=utf-8"));
        assert!(!valid_mime("image"));
    }

    #[test]
    fn decodes_uri_components() {
        assert_eq!(percent_decode("%E0%B8%A3%E0%B8%B9%E0%B8%9B%20a.png"), "รูป a.png");
        assert_eq!(percent_decode("100%"), "100%");
        assert_eq!(percent_decode("%zz%4"), "%zz%4");
    }

    #[test]
    fn unique_names() {
        let dir = std::env::temp_dir().join(format!("pubpab-test-{}", pubpab_lan::random_id(8)));
        fs::create_dir_all(&dir).unwrap();
        let mut made = Vec::new();
        for _ in 0..3 {
            let part = dir.join(format!("x{PART_SUFFIX}"));
            fs::write(&part, b"data").unwrap();
            made.push(finish(&part, &dir, "รูป.jpg").unwrap());
        }
        let names: Vec<_> = made.iter().map(|p| p.file_name().unwrap().to_string_lossy().into_owned()).collect();
        assert_eq!(names, ["รูป.jpg", "รูป (1).jpg", "รูป (2).jpg"]);
        assert_eq!(fs::read(&made[2]).unwrap(), b"data");
        fs::write(dir.join(format!("old{PART_SUFFIX}")), b"").unwrap();
        remove_stale_parts(&dir);
        assert_eq!(fs::read_dir(&dir).unwrap().count(), 3);
        fs::remove_dir_all(&dir).unwrap();
    }
}
