//! ส่งไฟล์ในวง LAN ของ PubPab ให้ตรงกับแอป Android และหน้าเว็บ
//!
//! - [`LanServer`]: server เล็ก ๆ ให้เครื่องอื่นโหลดไฟล์ที่แชร์ผ่าน `/f/<id>?k=<key>` (http และ https port เดียวกัน)
//! - [`fetch`]: โหลดไฟล์จากแอป PubPab เครื่องอื่น (ลองทุกลิงก์พร้อมกัน ใช้อันแรกที่ตอบ)
//! - [`url`]: สร้าง/ตรวจลิงก์ LAN แบบเดียวกับ `shared/lan.ts` ใน repo pubpab
//! - [`local_addresses`]: IP ในวง LAN ของเครื่องนี้ สำหรับใส่ในลิงก์

mod addrs;
pub mod fetch;
pub mod http;
mod id;
mod server;
mod tls;
pub mod url;

pub use addrs::local_addresses;
pub use fetch::{fetch, Cancel, FetchError};
pub use id::random_id;
pub use server::{BytesSource, LanServer, PathSource, ServeEvent, ServeStatus, Shared, Source, DEFAULT_PORT};
