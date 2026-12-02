const ALPHABET: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-";

/// id/กุญแจสุ่มแบบ base64url จาก CSPRNG ของระบบ (64 ตัวอักษร → ทุกตัวมีโอกาสเท่ากัน)
pub fn random_id(len: usize) -> String {
    let mut bytes = vec![0u8; len];
    getrandom::fill(&mut bytes).expect("ระบบสุ่มตัวเลขของเครื่องใช้ไม่ได้");
    bytes.iter().map(|b| ALPHABET[(b & 63) as usize] as char).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn length_and_alphabet() {
        let id = random_id(24);
        assert_eq!(id.len(), 24);
        assert!(id.bytes().all(|c| ALPHABET.contains(&c)));
        assert_ne!(random_id(24), id);
    }
}
