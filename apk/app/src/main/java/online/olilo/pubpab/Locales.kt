package online.olilo.pubpab

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build

/**
 * context ตามภาษาที่เลือกให้แอปนี้ (Android 13+: ตั้งค่า > แอป > PubPab > ภาษา)
 *
 * ระบบใส่ภาษานี้ให้เฉพาะตอนมีหน้าแอปเปิดอยู่ — ตอนทำงานเบื้องหลังล้วน ๆ (หลังปิดแอป, หลังเปิดเครื่อง)
 * application context เป็นภาษาของเครื่อง แจ้งเตือนและชื่ออุปกรณ์ที่คนอื่นเห็นจึงต้องอ่านผ่านตัวนี้
 */
fun Context.localized(): Context {
    if (Build.VERSION.SDK_INT < 33) return this
    val locales = getSystemService(LocaleManager::class.java)?.applicationLocales ?: return this
    if (locales.isEmpty || resources.configuration.locales == locales) return this
    return createConfigurationContext(Configuration(resources.configuration).apply { setLocales(locales) })
}
