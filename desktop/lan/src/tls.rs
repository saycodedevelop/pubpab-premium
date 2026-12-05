//! TLS ของการส่งไฟล์ในวง LAN (แอป 0.7.0 ขึ้นไป)
//!
//! - คนส่ง: สร้างใบรับรองแบบ self-signed (ECDSA P-256) ครั้งเดียวต่อการเปิดแอป เก็บใน RAM เท่านั้น
//!   แล้วใส่ fingerprint (SHA-256 ของใบรับรอง) ไว้ในลิงก์ `https://…&c=<fingerprint>`
//! - คนโหลด: ยอมเฉพาะใบรับรองที่ fingerprint ตรงกับในลิงก์ (ลิงก์มาทางห้องแชทที่เป็น wss://)
//!   ไม่สนชื่อเครื่อง (ต่อด้วย IP) แต่ยังตรวจลายเซ็นของ TLS handshake ตามปกติ
//!
//! ต้องตรงกับแอป Android (`LanTls.kt`) — fingerprint = base64url ไม่มี `=` ของ SHA-256 ทับ DER ของใบรับรอง

use crate::server::same_key;
use rustls::client::danger::{HandshakeSignatureValid, ServerCertVerified, ServerCertVerifier};
use rustls::crypto::{verify_tls12_signature, verify_tls13_signature, CryptoProvider};
use rustls::pki_types::{CertificateDer, PrivateKeyDer, PrivatePkcs8KeyDer, ServerName, UnixTime};
use rustls::{CertificateError, ClientConfig, DigitallySignedStruct, Error, ServerConfig, SignatureScheme};
use std::sync::{Arc, OnceLock};

/// ใบรับรองของแอปนี้ (สร้างครั้งแรกที่ต้องใช้)
pub(crate) struct Identity {
    pub fingerprint: String,
    pub server: Arc<ServerConfig>,
}

/// ใช้ *ring* ไม่ใช้ aws-lc-rs (ไม่ต้องมี cmake/NASM ตอน build ทุก OS และ build ซ้ำได้ง่าย)
/// rustls 0.23.48 ติดป้าย deprecated เพราะ ring ไม่มี key exchange แบบ post-quantum — ยังเป็น TLS 1.3 ปกติ
#[allow(deprecated)]
fn provider() -> Arc<CryptoProvider> {
    Arc::new(rustls::crypto::ring::default_provider())
}

/// SHA-256 ของใบรับรอง แบบ base64url ไม่มี `=` (43 ตัว)
pub fn fingerprint(cert_der: &[u8]) -> String {
    base64url(ring::digest::digest(&ring::digest::SHA256, cert_der).as_ref())
}

fn base64url(bytes: &[u8]) -> String {
    const ALPHABET: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    let mut out = String::with_capacity(bytes.len().div_ceil(3) * 4);
    for chunk in bytes.chunks(3) {
        let n = chunk.iter().enumerate().fold(0u32, |n, (i, b)| n | (u32::from(*b) << (16 - 8 * i)));
        for i in 0..=chunk.len() {
            out.push(ALPHABET[(n >> (18 - 6 * i) & 63) as usize] as char);
        }
    }
    out
}

fn create() -> Result<Identity, String> {
    let rcgen::CertifiedKey { cert, signing_key } =
        rcgen::generate_simple_self_signed(vec!["pubpab.local".to_owned()]).map_err(|e| e.to_string())?;
    let der = cert.der().clone();
    let key = PrivateKeyDer::Pkcs8(PrivatePkcs8KeyDer::from(signing_key.serialize_der()));
    let server = ServerConfig::builder_with_provider(provider())
        .with_safe_default_protocol_versions()
        .and_then(|b| b.with_no_client_auth().with_single_cert(vec![der.clone()], key))
        .map_err(|e| e.to_string())?;
    Ok(Identity { fingerprint: fingerprint(&der), server: Arc::new(server) })
}

/// ใบรับรองของแอปนี้ — None = สร้างไม่ได้ (ส่งได้แค่ http)
pub(crate) fn identity() -> Option<&'static Identity> {
    static IDENTITY: OnceLock<Option<Identity>> = OnceLock::new();
    IDENTITY.get_or_init(|| create().map_err(|e| eprintln!("pubpab-lan: TLS unavailable: {e}")).ok()).as_ref()
}

/// ตั้งค่าฝั่งโหลดที่ยอมเฉพาะใบรับรองที่ fingerprint = `pin`
pub(crate) fn client(pin: &str) -> Option<Arc<ClientConfig>> {
    let provider = provider();
    let verifier = Arc::new(PinVerifier { pin: pin.to_owned(), provider: provider.clone() });
    let config = ClientConfig::builder_with_provider(provider)
        .with_safe_default_protocol_versions()
        .ok()?
        .dangerous()
        .with_custom_certificate_verifier(verifier)
        .with_no_client_auth();
    Some(Arc::new(config))
}

#[derive(Debug)]
struct PinVerifier {
    pin: String,
    provider: Arc<CryptoProvider>,
}

impl ServerCertVerifier for PinVerifier {
    fn verify_server_cert(
        &self,
        end_entity: &CertificateDer<'_>,
        _intermediates: &[CertificateDer<'_>],
        _server_name: &ServerName<'_>,
        _ocsp_response: &[u8],
        _now: UnixTime,
    ) -> Result<ServerCertVerified, Error> {
        if same_key(&fingerprint(end_entity), &self.pin) {
            Ok(ServerCertVerified::assertion())
        } else {
            Err(Error::InvalidCertificate(CertificateError::ApplicationVerificationFailure))
        }
    }

    fn verify_tls12_signature(
        &self,
        message: &[u8],
        cert: &CertificateDer<'_>,
        dss: &DigitallySignedStruct,
    ) -> Result<HandshakeSignatureValid, Error> {
        verify_tls12_signature(message, cert, dss, &self.provider.signature_verification_algorithms)
    }

    fn verify_tls13_signature(
        &self,
        message: &[u8],
        cert: &CertificateDer<'_>,
        dss: &DigitallySignedStruct,
    ) -> Result<HandshakeSignatureValid, Error> {
        verify_tls13_signature(message, cert, dss, &self.provider.signature_verification_algorithms)
    }

    fn supported_verify_schemes(&self) -> Vec<SignatureScheme> {
        self.provider.signature_verification_algorithms.supported_schemes()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn base64url_without_padding() {
        // ตัวอย่างจาก RFC 4648 (แปลงเป็น base64url และตัด = ออก)
        let cases: [(&[u8], &str); 7] = [
            (b"", ""),
            (b"f", "Zg"),
            (b"fo", "Zm8"),
            (b"foo", "Zm9v"),
            (b"foob", "Zm9vYg"),
            (b"fooba", "Zm9vYmE"),
            (&[0xfb, 0xff, 0xfe], "-__-"),
        ];
        for (input, expected) in cases {
            assert_eq!(base64url(input), expected);
        }
        // SHA-256 ของ "abc" (FIPS 180-2)
        assert_eq!(fingerprint(b"abc"), "ungWv48Bz-pBQUDeXa4iI7ADYaOWF3qctBD_YfIAFa0");
        assert_eq!(fingerprint(b"anything").len(), crate::url::PIN_LEN);
    }

    #[test]
    fn identity_is_created_once() {
        let a = identity().expect("TLS identity");
        let b = identity().unwrap();
        assert!(std::ptr::eq(a, b));
        assert_eq!(a.fingerprint.len(), crate::url::PIN_LEN);
        assert!(client(&a.fingerprint).is_some());
    }
}
