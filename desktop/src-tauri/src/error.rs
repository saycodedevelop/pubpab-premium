//! error ที่ส่งให้หน้าเว็บ: `{ code, detail? }` — หน้าเว็บแปล code เป็นภาษาที่ผู้ใช้เลือก
//! (ข้อความของแต่ละ code อยู่ใน `client/src/locales/*.ts` ของ repo pubpab ที่ key `native`)
//! detail = ข้อความจากระบบปฏิบัติการ เช่น "Permission denied (os error 13)" ต่อท้ายให้ดูสาเหตุ

use pubpab_lan::FetchError;
use serde::Serialize;
use std::fmt;

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct AppError {
    pub code: &'static str,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub detail: Option<String>,
}

impl AppError {
    pub fn new(code: &'static str) -> AppError {
        AppError { code, detail: None }
    }

    pub fn with(code: &'static str, detail: impl fmt::Display) -> AppError {
        AppError { code, detail: Some(detail.to_string()) }
    }
}

impl fmt::Display for AppError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match &self.detail {
            Some(detail) => write!(f, "{}: {detail}", self.code),
            None => f.write_str(self.code),
        }
    }
}

impl std::error::Error for AppError {}

impl From<FetchError> for AppError {
    fn from(e: FetchError) -> AppError {
        match e {
            FetchError::Unreachable => AppError::new("lan-unreachable"),
            FetchError::Canceled => AppError::new("canceled"),
            FetchError::Truncated => AppError::new("lan-truncated"),
            FetchError::TooLong => AppError::new("too-much-data"),
            FetchError::Disk(e) => AppError::with("save-file", e),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn serializes_code_and_optional_detail() {
        assert_eq!(
            serde_json::to_value(AppError::new("file-gone")).unwrap(),
            serde_json::json!({ "code": "file-gone" })
        );
        assert_eq!(
            serde_json::to_value(AppError::with("open-file", "denied")).unwrap(),
            serde_json::json!({ "code": "open-file", "detail": "denied" })
        );
    }

    #[test]
    fn fetch_errors_map_to_codes() {
        assert_eq!(AppError::from(FetchError::Unreachable).code, "lan-unreachable");
        assert_eq!(AppError::from(FetchError::Canceled).code, "canceled");
        assert_eq!(AppError::from(FetchError::Truncated).code, "lan-truncated");
        assert_eq!(AppError::from(FetchError::TooLong).code, "too-much-data");
        let disk = AppError::from(FetchError::Disk(std::io::Error::other("full")));
        assert_eq!((disk.code, disk.detail.as_deref()), ("save-file", Some("full")));
    }
}
