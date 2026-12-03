// หน้าเริ่มต้นในแอป: แอป (Rust) จะพาไปหน้าเว็บ PubPab เองเมื่อต่อเน็ตได้
// ถ้ายังต่อไม่ได้ แอปจะเรียก pubpabOffline() ทุก ๆ 3 วินาทีระหว่างลองใหม่
window.pubpabOffline = () => {
  document.getElementById("status").textContent = "ต่ออินเทอร์เน็ตไม่ได้ — แอปจะลองใหม่ให้เองเรื่อย ๆ";
};
