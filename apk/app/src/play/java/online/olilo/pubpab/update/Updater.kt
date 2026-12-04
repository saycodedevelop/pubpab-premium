package online.olilo.pubpab.update

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.core.net.toUri
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.android.play.core.ktx.requestAppUpdateInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import online.olilo.pubpab.BuildConfig
import online.olilo.pubpab.R
import online.olilo.pubpab.UiText
import online.olilo.pubpab.uiText
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * แอปที่ลงจาก Google Play — Play เป็นคนโหลดและติดตั้งเวอร์ชันใหม่ (กฎของ Play ห้ามแอปอัปเดตตัวเอง)
 *
 * ใช้ In-app updates ของ Play ให้หน้าตาเหมือนแอปจาก GitHub: แถบ "มีเวอร์ชันใหม่" → หน้าต่างมีอะไรใหม่ → ปุ่มอัปเดต
 * กดแล้ว Play เปิดหน้าอัปเดตเต็มจอ โหลด ติดตั้ง แล้วเปิดแอปใหม่ให้ (แอปเล็ก ใช้เวลาไม่นาน)
 *
 * - มีเวอร์ชันใหม่ = Play บอกว่ามี (ไม่ใช่ GitHub — Play อาจปล่อยช้ากว่าเพราะต้องรอตรวจ)
 * - changelog อ่านจาก latest.json ของ GitHub เฉพาะเมื่อเลขเวอร์ชันตรงกับที่ Play มีให้ (อ่านข้อความอย่างเดียว ไม่โหลดแอปจากที่นั่น)
 * - Play ใช้ไม่ได้ (เช่น ลงแอปนี้มาจากที่อื่น) = เงียบ, ปุ่ม "ตรวจหาอัปเดต" บอกว่าตรวจไม่ได้
 */
class Updater(private val app: Application) {
    val supported = true

    private val scope = MainScope()
    private val manager: AppUpdateManager by lazy { AppUpdateManagerFactory.create(app) }
    private val http by lazy { OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build() }
    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** ข้อมูลล่าสุดจาก Play — Play ให้ใช้เริ่มอัปเดตได้ครั้งเดียวต่อชุด */
    private var info: AppUpdateInfo? = null

    /** หน้าจอที่เปิดหน้าอัปเดตของ Play ได้ — มีระหว่าง [attach] ถึง [detach] */
    private var activity: Activity? = null

    /** changelog ที่โหลดแล้ว แยกตาม versionCode (ไม่โหลดซ้ำทุกครั้งที่กลับเข้าแอป) */
    private val notesCache = mutableMapOf<Int, Map<String, String>>()

    fun attach(activity: Activity) {
        this.activity = activity
    }

    fun detach() {
        activity = null
    }

    /** ตอนเปิด/กลับเข้าแอป — ถาม Play ในเครื่อง (ไม่เปลืองเน็ต), error เงียบ */
    fun checkInBackground() {
        if (_state.value.checking || _state.value.phase != UpdatePhase.Idle) return
        scope.launch {
            try {
                fetch(resume = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Play ใช้ไม่ได้ / ไม่ได้ลงจาก Play — ไม่ต้องบอก
            }
        }
    }

    /** ปุ่ม "ตรวจหาอัปเดต" ในหน้าเกี่ยวกับ — เจอแล้วเปิดหน้าต่าง "มีอะไรใหม่" ทันที */
    fun checkNow() {
        if (_state.value.checking) return
        scope.launch {
            _state.update { it.copy(checking = true, checkResult = null) }
            try {
                if (fetch() == null) _state.update { it.copy(checkResult = uiText(R.string.update_up_to_date)) }
                else _state.update { it.copy(open = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(checkResult = uiText(R.string.update_check_failed)) }
            } finally {
                _state.update { it.copy(checking = false) }
            }
        }
    }

    fun show() = _state.update { it.copy(open = true) }

    fun hide() = _state.update { it.copy(open = false, error = null) }

    fun dismiss() = _state.update { it.copy(open = false, dismissed = true, error = null) }

    fun fail(text: UiText) = _state.update { it.copy(phase = UpdatePhase.Idle, progress = null, error = text) }

    /** Play ติดตั้งให้ แอปไม่ต้องขอสิทธิ์ติดตั้งแอป */
    fun installPermissionIntent(): Intent? = null

    /** ปุ่ม "อัปเดต" — เปิดหน้าอัปเดตของ Play (ถ้า Play ไม่ยอมเปิดในแอป ก็เปิดหน้าแอปใน Play Store แทน) */
    fun install() {
        val host = activity ?: return
        if (_state.value.phase != UpdatePhase.Idle) return
        val info = info?.takeIf { it.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) }
        if (info == null) openStore(host) else start(host, info)
    }

    private fun start(host: Activity, info: AppUpdateInfo) {
        this.info = null
        _state.update { it.copy(phase = UpdatePhase.Downloading, progress = null, error = null) }
        manager.startUpdateFlow(info, host, AppUpdateOptions.defaultOptions(AppUpdateType.IMMEDIATE))
            .addOnSuccessListener { result ->
                // RESULT_OK: Play ติดตั้งแล้วเปิดแอปใหม่ (ปกติแอปถูกปิดก่อนถึงตรงนี้), RESULT_CANCELED: ผู้ใช้กดยกเลิกในหน้าของ Play
                if (result == Activity.RESULT_OK || result == Activity.RESULT_CANCELED) idle()
                else fail(uiText(R.string.update_install_failed))
                checkInBackground() // ขอข้อมูลชุดใหม่ไว้ใช้ครั้งหน้า
            }
            .addOnFailureListener {
                fail(uiText(R.string.update_install_failed))
                checkInBackground()
            }
    }

    private fun openStore(host: Activity) {
        val market = Intent(Intent.ACTION_VIEW, "market://details?id=${app.packageName}".toUri()).setPackage(PLAY_STORE)
        val web = Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=${app.packageName}".toUri())
        try {
            host.startActivity(market)
        } catch (_: ActivityNotFoundException) {
            try {
                host.startActivity(web)
            } catch (_: ActivityNotFoundException) {
                fail(uiText(R.string.update_install_failed))
            }
        }
    }

    private fun idle() = _state.update { it.copy(phase = UpdatePhase.Idle, progress = null) }

    /**
     * เวอร์ชันใหม่กว่าที่ใช้อยู่ตามที่ Play บอก (null = ล่าสุดแล้ว) — throw ถ้าถาม Play ไม่ได้
     * [resume] = ผู้ใช้กดอัปเดตไว้แล้วแต่แอปถูกปิดกลางทาง → เปิดหน้าอัปเดตของ Play ต่อ (Play แนะนำให้ทำ)
     */
    private suspend fun fetch(resume: Boolean = false): AndroidRelease? {
        val info = manager.requestAppUpdateInfo()
        this.info = info
        val availability = info.updateAvailability()
        val inProgress = availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
        val code = info.availableVersionCode()
        val newer = if ((availability == UpdateAvailability.UPDATE_AVAILABLE || inProgress) && code > BuildConfig.VERSION_CODE) {
            // url/sha256 ว่าง: Play เป็นคนโหลด แอปไม่ได้ใช้
            AndroidRelease(ReleaseFeed.versionName(code), code, url = "", sha256 = "", notes = notesFor(code))
        } else {
            null
        }
        _state.update { s ->
            val same = newer != null && s.release?.versionCode == newer.versionCode
            s.copy(release = newer, dismissed = same && s.dismissed, open = newer != null && s.open)
        }
        val host = activity
        if (resume && inProgress && newer != null && host != null) start(host, info)
        return newer
    }

    /** changelog ของ versionCode นี้จาก latest.json ของ GitHub (ไม่ตรง/โหลดไม่ได้ = ว่าง หน้าต่างบอกว่าไม่มีรายละเอียด) */
    private suspend fun notesFor(code: Int): Map<String, String> {
        notesCache[code]?.let { return it }
        val notes = try {
            val json = withContext(Dispatchers.IO) {
                http.newCall(Request.Builder().url(ReleaseFeed.LATEST_JSON).build()).execute().use { res ->
                    if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
                    res.body?.string() ?: throw IOException("empty body")
                }
            }
            ReleaseFeed.parse(json)?.takeIf { it.versionCode == code }?.notes.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
        if (notes.isNotEmpty()) notesCache[code] = notes
        return notes
    }

    private companion object {
        const val PLAY_STORE = "com.android.vending"
    }
}
