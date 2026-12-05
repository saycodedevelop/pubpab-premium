//! เทสคำสั่งของแอปผ่าน IPC จริงของ Tauri (mock runtime) พร้อม capability จริงจาก capabilities/
//!
//! สิ่งที่ต้องแน่ใจ: หน้าเว็บ https://pubpab.olilo.online เรียกได้ทุกคำสั่ง แต่เว็บอื่น (และหน้าเริ่มต้นในแอป) เรียกไม่ได้

use pubpab_lib::commands::AppState;
use serde_json::{json, Value};
use std::net::{IpAddr, Ipv4Addr};
use std::path::PathBuf;
use tauri::http::{HeaderMap, HeaderName, HeaderValue};
use tauri::ipc::{CallbackFn, InvokeBody, InvokeResponseBody};
use tauri::test::{get_ipc_response, mock_builder, MockRuntime, INVOKE_KEY};
use tauri::webview::InvokeRequest;
use tauri::{App, Manager, WebviewUrl, WebviewWindow, WebviewWindowBuilder};

const WEB: &str = "https://pubpab.olilo.online/r/123456";

struct Harness {
    _app: App<MockRuntime>,
    window: WebviewWindow<MockRuntime>,
    root: PathBuf,
}

impl Drop for Harness {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.root);
    }
}

fn harness() -> Harness {
    let root = std::env::temp_dir().join(format!("pubpab-ipc-{}", pubpab_lan::random_id(8)));
    let (shares, saves) = (root.join("shared"), root.join("PubPab"));
    let app = pubpab_lib::builder(mock_builder()).build(pubpab_lib::context()).expect("build app");
    let localhost = IpAddr::V4(Ipv4Addr::LOCALHOST);
    app.manage(AppState::with_options(app.handle(), localhost, shares, saves));
    let window = WebviewWindowBuilder::new(&app, "main", WebviewUrl::External(WEB.parse().unwrap())).build().unwrap();
    Harness { _app: app, window, root }
}

fn invoke(
    h: &Harness,
    from: &str,
    cmd: &str,
    body: InvokeBody,
    headers: &[(&'static str, &str)],
) -> Result<InvokeResponseBody, Value> {
    let mut map = HeaderMap::new();
    for (k, v) in headers {
        map.insert(HeaderName::from_static(k), HeaderValue::from_str(v).unwrap());
    }
    get_ipc_response(
        &h.window,
        InvokeRequest {
            cmd: cmd.into(),
            callback: CallbackFn(0),
            error: CallbackFn(1),
            url: from.parse().unwrap(),
            body,
            headers: map,
            invoke_key: INVOKE_KEY.into(),
        },
    )
}

fn json_of(r: InvokeResponseBody) -> Value {
    r.deserialize().unwrap()
}

#[test]
fn web_page_can_share_read_and_save() {
    let h = harness();
    let data: Vec<u8> = (0..300_000u32).map(|i| (i % 251) as u8).collect();

    // วางรูปจากคลิปบอร์ด → แชร์ (body ดิบ + ชื่อภาษาไทยแบบ encodeURIComponent)
    let shared = json_of(
        invoke(
            &h,
            WEB,
            "share_bytes",
            InvokeBody::Raw(data.clone()),
            &[("x-name", "%E0%B8%A3%E0%B8%B9%E0%B8%9B.png"), ("x-mime", "image/png")],
        )
        .expect("share_bytes"),
    );
    assert_eq!(shared["name"], "รูป.png");
    assert_eq!(shared["mime"], "image/png");
    assert_eq!(shared["size"], data.len());
    let id = shared["id"].as_str().unwrap().to_owned();
    let links: Vec<&str> = shared["lan"].as_array().unwrap().iter().map(|l| l.as_str().unwrap()).collect();
    for link in &links {
        assert!(pubpab_lan::url::parse(link, &id).is_some(), "{link}");
    }
    // https ทุก IP ก่อน แล้วค่อย http ทุก IP (เครื่อง CI อาจไม่มี IP ในวง LAN = ไม่มีลิงก์)
    let https = links.iter().take_while(|l| l.starts_with("https://")).count();
    assert_eq!(https * 2, links.len(), "{links:?}");

    // อ่านทีละก้อน (ส่งผ่าน WebRTC) → ได้ไบต์ดิบ = ArrayBuffer ในหน้าเว็บ
    let chunk = invoke(&h, WEB, "read_chunk", json!({ "id": id, "offset": 1000, "len": 5000 }).into(), &[]).unwrap();
    match chunk {
        InvokeResponseBody::Raw(bytes) => assert_eq!(bytes, data[1000..6000]),
        other => panic!("read_chunk must return raw bytes, got {other:?}"),
    }
    let missing = invoke(&h, WEB, "read_chunk", json!({ "id": "nope-nope", "offset": 0, "len": 1 }).into(), &[]);
    // error เป็น { code } ให้หน้าเว็บแปลเป็นภาษาที่ผู้ใช้เลือก
    assert_eq!(missing.unwrap_err(), json!({ "code": "not-shared" }));

    // รับไฟล์ผ่าน WebRTC → บันทึกลงโฟลเดอร์ PubPab
    let handle = json_of(invoke(&h, WEB, "save_begin", json!({ "name": "a/b:c.bin" }).into(), &[]).unwrap());
    let handle = handle.as_str().unwrap().to_owned();
    for part in data.chunks(100_000) {
        invoke(&h, WEB, "save_chunk", InvokeBody::Raw(part.to_vec()), &[("x-handle", &handle)]).expect("save_chunk");
    }
    let saved = json_of(invoke(&h, WEB, "save_end", json!({ "handle": handle }).into(), &[]).unwrap());
    assert_eq!(saved["name"], "a_b_c.bin");
    let path = h.root.join("PubPab").join("a_b_c.bin");
    assert_eq!(std::fs::read(&path).unwrap(), data);
    let leftovers: Vec<_> =
        std::fs::read_dir(h.root.join("PubPab")).unwrap().flatten().map(|e| e.file_name()).collect();
    assert_eq!(leftovers.len(), 1, "no .pubpab-part left: {leftovers:?}");

    // ยกเลิกกลางทาง → ไม่มีไฟล์ค้าง
    let handle = json_of(invoke(&h, WEB, "save_begin", json!({ "name": "x.bin" }).into(), &[]).unwrap());
    let handle = handle.as_str().unwrap().to_owned();
    invoke(&h, WEB, "save_chunk", InvokeBody::Raw(vec![1; 10]), &[("x-handle", &handle)]).unwrap();
    invoke(&h, WEB, "save_abort", json!({ "handle": handle }).into(), &[]).unwrap();
    assert!(invoke(&h, WEB, "save_chunk", InvokeBody::Raw(vec![1]), &[("x-handle", &handle)]).is_err());
    assert_eq!(std::fs::read_dir(h.root.join("PubPab")).unwrap().count(), 1);

    // ลิงก์นอกวง LAN → ไม่โหลด ไม่มีไฟล์ค้าง
    let bad = invoke(
        &h,
        WEB,
        "download_lan",
        json!({ "fileId": "abcdefgh12", "urls": ["http://8.8.8.8:47823/f/abcdefgh12?k=abcdefghijklmnopqrstuvwx"], "name": "x", "size": 1 }).into(),
        &[],
    );
    assert_eq!(bad.unwrap_err(), json!({ "code": "lan-unreachable" }));
    assert_eq!(std::fs::read_dir(h.root.join("PubPab")).unwrap().count(), 1);
    invoke(&h, WEB, "download_cancel", json!({ "fileId": "abcdefgh12" }).into(), &[]).unwrap();

    assert_eq!(
        invoke(&h, WEB, "reveal", json!({ "savedId": "unknown" }).into(), &[]).unwrap_err(),
        json!({ "code": "file-gone" })
    );
    let listen = json!({ "event": "pubpab:serve", "target": { "kind": "Any" }, "handler": 3 });
    invoke(&h, WEB, "plugin:event|listen", listen.into(), &[]).expect("web page may listen to app events");

    // อัปเดต: หน้าเว็บเรียกได้ (ในเทสไม่มี plugin updater → error เป็น code ให้หน้าเว็บแปล)
    let check = invoke(&h, WEB, "check_update", json!({}).into(), &[]).unwrap_err();
    assert_eq!(check["code"], "update-check");
    let install = invoke(&h, WEB, "install_update", json!({}).into(), &[]).unwrap_err();
    let code = install["code"].as_str().unwrap();
    assert!(code == "update-none" || code == "update-manual", "{install}");
}

#[test]
fn web_page_controls_background_mode() {
    let h = harness();
    // ค่าเริ่มต้น: ทำงานเบื้องหลัง (เหมือนแอป Android)
    assert_eq!(
        json_of(invoke(&h, WEB, "background_state", json!({}).into(), &[]).unwrap()),
        json!({ "enabled": true })
    );
    let off = invoke(&h, WEB, "set_background", json!({ "enabled": false }).into(), &[]).unwrap();
    assert_eq!(json_of(off), json!({ "enabled": false }));
    assert_eq!(
        json_of(invoke(&h, WEB, "background_state", json!({}).into(), &[]).unwrap()),
        json!({ "enabled": false })
    );

    let labels = json!({ "labels": { "open": "เปิด PubPab", "quit": "ออกจาก PubPab", "hidden": "ยังทำงานอยู่" } });
    invoke(&h, WEB, "set_labels", labels.into(), &[]).unwrap();
    // เทสไม่มี plugin แจ้งเตือน → ไม่เด้ง แต่เรียกได้
    let shown = invoke(&h, WEB, "notify", json!({ "title": "แมวสีฟ้า", "body": "สวัสดี" }).into(), &[]).unwrap();
    assert_eq!(json_of(shown), json!(false));
}

#[test]
fn other_pages_cannot_call_the_app() {
    let h = harness();
    let others = [
        "https://evil.example.com/",
        "https://pubpab.olilo.online.evil.com/",
        "http://pubpab.olilo.online/",
        "http://192.168.1.5:47823/",
        // หน้าเริ่มต้นในแอป (Windows ใช้ http://tauri.localhost, Linux/macOS ใช้ tauri://localhost)
        "http://tauri.localhost/index.html",
        "tauri://localhost/index.html",
    ];
    for from in others {
        let calls: [(&str, InvokeBody); 11] = [
            ("read_chunk", json!({ "id": "x", "offset": 0, "len": 1 }).into()),
            ("save_begin", json!({ "name": "x" }).into()),
            ("share_bytes", InvokeBody::Raw(vec![1, 2, 3])),
            ("check_update", json!({}).into()),
            ("install_update", json!({}).into()),
            ("background_state", json!({}).into()),
            ("set_background", json!({ "enabled": false }).into()),
            ("notify", json!({ "title": "x", "body": "y" }).into()),
            ("set_labels", json!({ "labels": { "open": "a", "quit": "b", "hidden": "c" } }).into()),
            ("quit_app", json!({}).into()),
            (
                "plugin:event|listen",
                json!({ "event": "pubpab:serve", "target": { "kind": "Any" }, "handler": 3 }).into(),
            ),
        ];
        for (cmd, body) in calls {
            let err = invoke(&h, from, cmd, body, &[]).expect_err(&format!("{from} must not call {cmd}"));
            let text = err.to_string();
            // ถึงคำสั่งจริง = ได้ error ของแอป (not-shared / update-*) แทนที่จะถูกปฏิเสธสิทธิ์
            assert!(!text.contains("not-shared") && !text.contains("update-"), "{from} reached {cmd}: {text}");
        }
    }
    assert_eq!(std::fs::read_dir(&h.root).map(|d| d.count()).unwrap_or(0), 0, "nothing written");
}
