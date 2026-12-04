// หน้าเริ่มต้นในแอป: แอป (Rust) จะพาไปหน้าเว็บ PubPab เองเมื่อต่อเน็ตได้
// ถ้ายังต่อไม่ได้ แอปจะเรียก pubpabOffline() ทุก ๆ 3 วินาทีระหว่างลองใหม่
// ข้อความตามภาษาของเครื่อง (หน้าเว็บจริงมีตัวเลือกภาษาของมันเอง — ภาษาเดียวกับใน client/src/lib/i18n.ts ของ repo pubpab)

const TEXT = {
  th: ["ปุ๊บปั๊บ", "กำลังเชื่อมต่อ...", "ต่ออินเทอร์เน็ตไม่ได้ — แอปจะลองใหม่ให้เองเรื่อย ๆ"],
  en: ["PubPab", "Connecting...", "No internet connection — the app keeps retrying on its own"],
  "zh-CN": ["PubPab", "正在连接...", "无法连接互联网 — 应用会自动重试"],
  "zh-TW": ["PubPab", "連線中...", "無法連上網際網路 — App 會自動重試"],
  ja: ["PubPab", "接続中...", "インターネットに接続できません — アプリが自動で再試行します"],
  ko: ["PubPab", "연결 중...", "인터넷에 연결할 수 없습니다 — 앱이 자동으로 다시 시도합니다"],
  vi: ["PubPab", "Đang kết nối...", "Không có kết nối internet — ứng dụng sẽ tự thử lại"],
  id: ["PubPab", "Menghubungkan...", "Tidak ada koneksi internet — aplikasi akan terus mencoba lagi"],
  es: ["PubPab", "Conectando...", "Sin conexión a internet — la app lo seguirá intentando sola"],
  fr: ["PubPab", "Connexion...", "Pas de connexion Internet — l'appli réessaie automatiquement"],
  de: ["PubPab", "Verbinden...", "Keine Internetverbindung — die App versucht es automatisch weiter"],
  "pt-BR": ["PubPab", "Conectando...", "Sem conexão com a internet — o app vai tentar de novo sozinho"],
  ru: ["PubPab", "Подключение...", "Нет подключения к интернету — приложение повторит попытку само"],
  hi: ["PubPab", "कनेक्ट हो रहा है...", "इंटरनेट कनेक्शन नहीं है — ऐप अपने-आप फिर से कोशिश करता रहेगा"],
  ar: ["PubPab", "جارٍ الاتصال...", "لا يوجد اتصال بالإنترنت — سيعيد التطبيق المحاولة تلقائيًا"],
};

function pickLanguage() {
  for (const tag of navigator.languages || [navigator.language]) {
    const t = String(tag).toLowerCase();
    if (t.startsWith("zh")) return /hant|-tw|-hk|-mo/.test(t) ? "zh-TW" : "zh-CN";
    const base = t.split(/[-_]/)[0];
    const lang = base === "pt" ? "pt-BR" : base === "in" ? "id" : base;
    if (lang in TEXT) return lang === "en" && thaiTimeZone() ? "th" : lang;
  }
  return thaiTimeZone() ? "th" : "en";
}

function thaiTimeZone() {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone === "Asia/Bangkok";
  } catch {
    return false;
  }
}

const lang = pickLanguage();
const [title, connecting, offline] = TEXT[lang];
document.documentElement.lang = lang;
document.documentElement.dir = lang === "ar" ? "rtl" : "ltr";
document.querySelector("h1").textContent = title;
document.getElementById("status").textContent = connecting;

window.pubpabOffline = () => {
  document.getElementById("status").textContent = offline;
};
