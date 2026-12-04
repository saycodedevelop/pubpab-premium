fn main() {
    // คำสั่งที่หน้าเว็บเรียกได้ → สร้าง permission allow-<คำสั่ง> ให้ capabilities/web.json อ้างถึง
    let manifest = tauri_build::AppManifest::new().commands(&[
        "pick_files",
        "share_bytes",
        "read_chunk",
        "download_lan",
        "download_cancel",
        "save_begin",
        "save_chunk",
        "save_end",
        "save_abort",
        "reveal",
        "check_update",
        "install_update",
        "background_state",
        "set_background",
        "notify",
        "set_labels",
        "quit_app",
    ]);
    tauri_build::try_build(tauri_build::Attributes::new().app_manifest(manifest)).expect("tauri build");
}
