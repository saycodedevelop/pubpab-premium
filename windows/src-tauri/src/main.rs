// ไม่เปิดหน้าต่าง console ตอนรันแอปจริงบน Windows
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

fn main() {
    pubpab_lib::run()
}
