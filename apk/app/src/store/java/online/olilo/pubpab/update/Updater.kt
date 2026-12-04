package online.olilo.pubpab.update

import android.app.Application
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import online.olilo.pubpab.UiText

/**
 * แอปที่ลงจาก store (F-Droid ฯลฯ) — store อัปเดตให้เอง แอปไม่โหลดหรือติดตั้งอะไรเอง
 * (API เดียวกับ Updater ของ flavor "github" แต่ไม่ทำอะไร และไม่มีสิทธิ์ REQUEST_INSTALL_PACKAGES)
 */
@Suppress("UNUSED_PARAMETER", "unused")
class Updater(app: Application) {
    val supported = false
    val state: StateFlow<UpdateState> = MutableStateFlow(UpdateState())
    var launcher: ((Intent) -> Unit)? = null

    fun checkInBackground() = Unit
    fun checkNow() = Unit
    fun show() = Unit
    fun hide() = Unit
    fun dismiss() = Unit
    fun installPermissionIntent(): Intent? = null
    fun install() = Unit
    fun fail(text: UiText) = Unit
}
