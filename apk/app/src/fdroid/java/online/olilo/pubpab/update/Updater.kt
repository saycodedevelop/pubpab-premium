package online.olilo.pubpab.update

import android.app.Activity
import android.app.Application
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import online.olilo.pubpab.UiText

/**
 * แอปที่ลงจาก F-Droid — แอป F-Droid อัปเดตให้เอง แอปไม่โหลด ติดตั้ง หรือถามหาเวอร์ชันใหม่จากที่ไหนเลย
 * (API เดียวกับ Updater ของ flavor "github" แต่ไม่ทำอะไร ไม่มีสิทธิ์ REQUEST_INSTALL_PACKAGES และไม่มีไลบรารีของ Google)
 */
@Suppress("UNUSED_PARAMETER", "unused")
class Updater(app: Application) {
    val supported = false
    val state: StateFlow<UpdateState> = MutableStateFlow(UpdateState())

    fun attach(activity: Activity) = Unit
    fun detach() = Unit
    fun checkInBackground() = Unit
    fun checkNow() = Unit
    fun show() = Unit
    fun hide() = Unit
    fun dismiss() = Unit
    fun installPermissionIntent(): Intent? = null
    fun install() = Unit
    fun fail(text: UiText) = Unit
}
