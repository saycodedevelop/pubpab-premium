use crate::url::{is_private, MAX_ADDRS};
use std::net::{IpAddr, Ipv4Addr, UdpSocket};

/// adapter เสมือนที่เครื่องอื่นในบ้านต่อไม่ถึง (Hyper-V/WSL, VirtualBox, VMware, Docker, VPN)
const SKIP: &[&str] = &[
    "vethernet",
    "hyper-v",
    "wsl",
    "virtualbox",
    "vbox",
    "vmware",
    "vmnet",
    "docker",
    "loopback",
    "npcap",
    "tailscale",
    "zerotier",
    "hamachi",
    "wireguard",
    "openvpn",
    "tap-windows",
];

/// ชื่อ interface เสมือน เทียบเฉพาะต้นชื่อ
/// - Linux: docker, libvirt, LXC, VPN
/// - macOS: utun (VPN) และ bridge100 ขึ้นไป (แชร์เน็ต/VM; bridge0 = Thunderbolt Bridge ยังใช้ได้)
const SKIP_PREFIX: &[&str] = &[
    "docker", "br-", "virbr", "veth", "lxcbr", "lxdbr", "cni", "flannel", "podman", "tun", "tap", "wg", "zt", "vmnet",
    "utun", "bridge1",
];

/// IP ของวงที่ใช้ออกเน็ต — เปิด UDP socket แล้ว "connect" (ไม่มีข้อมูลออกจากเครื่องจริง)
fn primary() -> Option<Ipv4Addr> {
    let socket = UdpSocket::bind((Ipv4Addr::UNSPECIFIED, 0)).ok()?;
    socket.connect((Ipv4Addr::new(192, 0, 2, 1), 9)).ok()?;
    match socket.local_addr().ok()?.ip() {
        IpAddr::V4(ip) if is_private(ip) => Some(ip),
        _ => None,
    }
}

/// IP ในวง LAN ของเครื่องนี้ สำหรับใส่ในลิงก์ — วงที่ใช้ออกเน็ตก่อน แล้วค่อยวงอื่น (สูงสุด 4)
pub fn local_addresses() -> Vec<Ipv4Addr> {
    let mut out: Vec<Ipv4Addr> = primary().into_iter().collect();
    let interfaces = if_addrs::get_if_addrs().unwrap_or_default();
    for iface in interfaces {
        let IpAddr::V4(ip) = iface.ip() else { continue };
        let name = iface.name.to_ascii_lowercase();
        // "lo" = loopback ของ Linux/WSL ที่บางทีมี IP วงส่วนตัวติดมา (เช่น 10.255.255.254)
        let skipped =
            name == "lo" || SKIP.iter().any(|s| name.contains(s)) || SKIP_PREFIX.iter().any(|p| name.starts_with(p));
        if iface.is_loopback() || skipped || !is_private(ip) || out.contains(&ip) {
            continue;
        }
        out.push(ip);
    }
    out.truncate(MAX_ADDRS);
    out
}
