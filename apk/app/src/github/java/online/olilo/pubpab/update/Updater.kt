package online.olilo.pubpab.update

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import online.olilo.pubpab.AppPrefs
import online.olilo.pubpab.BuildConfig
import online.olilo.pubpab.PubPabApplication
import online.olilo.pubpab.R
import online.olilo.pubpab.UiText
import online.olilo.pubpab.uiText
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * อัปเดตตัวเองจาก GitHub release (เฉพาะแอปที่โหลดจาก GitHub — แอปจาก Google Play / F-Droid ให้ store อัปเดตให้ ไม่มีโค้ดนี้)
 *
 * 1. อ่าน latest.json ของ release ล่าสุด → versionCode ใหม่กว่าที่ใช้อยู่ = มีอัปเดต
 * 2. โหลด APK ลง cache แล้วตรวจ SHA-256 ตาม latest.json + ชื่อแพ็กเกจ/versionCode ในไฟล์
 * 3. ติดตั้งผ่าน PackageInstaller — ระบบถามยืนยัน และยอมเฉพาะ APK ที่เซ็นด้วยกุญแจเดียวกับแอปเดิม
 */
class Updater(private val app: Application) {
    val supported = true

    private val scope = MainScope()
    private val http = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()
    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var lastCheck = 0L

    /** หน้ายืนยันการติดตั้งของระบบที่รอเปิด (แอปอยู่เบื้องหลังตอนระบบส่งมา) */
    private var pendingConfirm: Intent? = null

    /** หน้าจอที่เปิดหน้ายืนยันของระบบได้ — มีระหว่าง [attach] ถึง [detach] */
    private var launcher: ((Intent) -> Unit)? = null

    /** MainActivity เรียกตอน onStart — เปิดหน้ายืนยันการติดตั้งที่ค้างไว้ตอนแอปอยู่เบื้องหลัง */
    fun attach(activity: Activity) {
        launcher = { activity.startActivity(it) }
        pendingConfirm?.let { pendingConfirm = null; activity.startActivity(it) }
    }

    /** MainActivity เรียกตอน onStop */
    fun detach() {
        launcher = null
    }

    /** ตอนเปิด/กลับเข้าแอป — ไม่เกินทุก 6 ชั่วโมง, error เงียบ (เน็ตหลุด, release ยังไม่มี latest.json) */
    fun checkInBackground() {
        val now = SystemClock.elapsedRealtime()
        if (_state.value.checking || (lastCheck != 0L && now - lastCheck < RECHECK_MS)) return
        lastCheck = now
        scope.launch { runCatching { fetch() } }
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

    /** บอกในหน้าต่าง "มีอะไรใหม่" ว่าอัปเดตไม่สำเร็จเพราะอะไร */
    fun fail(text: UiText) = _state.update { it.copy(phase = UpdatePhase.Idle, progress = null, error = text) }

    /** null = ติดตั้งได้เลย, ไม่ null = ต้องให้ผู้ใช้เปิด "อนุญาตให้ติดตั้งแอป" ให้ PubPab ก่อน (หน้าตั้งค่าของระบบ) */
    fun installPermissionIntent(): Intent? =
        if (app.packageManager.canRequestPackageInstalls()) null
        else Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${app.packageName}".toUri())

    fun install() {
        val release = _state.value.release ?: return
        if (_state.value.phase != UpdatePhase.Idle) return
        scope.launch {
            _state.update { it.copy(phase = UpdatePhase.Downloading, progress = null, error = null) }
            try {
                val apk = download(release)
                _state.update { it.copy(phase = UpdatePhase.Installing) }
                // ระบบปิดแอปตอนติดตั้ง — เวอร์ชันใหม่เห็นค่านี้แล้วเด้ง "อัปเดตแล้ว แตะเพื่อเปิด" (background/StartReceiver)
                AppPrefs(app).updatingTo = release.versionCode.toLong()
                withContext(Dispatchers.IO) { commit(apk) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: BadUpdateException) {
                fail(uiText(R.string.update_bad_file))
            } catch (_: Exception) {
                fail(uiText(R.string.update_download_failed))
            }
        }
    }

    /** ผลจาก PackageInstaller (ผ่าน [InstallReceiver]) */
    fun onInstallStatus(status: Int, confirm: Intent?) {
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> confirm?.let { intent ->
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                launcher?.invoke(intent) ?: run { pendingConfirm = intent }
            }
            // สำเร็จ: ระบบปิดแอปนี้แล้วแทนที่ด้วยเวอร์ชันใหม่ / ผู้ใช้กดยกเลิก: ไม่ต้องบอกอะไร
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> idle()
            else -> fail(uiText(R.string.update_install_failed))
        }
    }

    private fun idle() = _state.update { it.copy(phase = UpdatePhase.Idle, progress = null) }

    /** เวอร์ชันใหม่กว่าที่ใช้อยู่ (null = ล่าสุดแล้ว) — throw ถ้าโหลด/อ่าน latest.json ไม่ได้ */
    private suspend fun fetch(): AndroidRelease? {
        val json = withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url(BuildConfig.UPDATE_FEED).build()).execute().use { res ->
                if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
                res.body?.string() ?: throw IOException("empty body")
            }
        }
        val latest = ReleaseFeed.parse(json, BuildConfig.UPDATE_FEED) ?: throw IOException("no android release in latest.json")
        val newer = latest.takeIf { it.versionCode > BuildConfig.VERSION_CODE }
        _state.update { s ->
            val same = newer != null && s.release?.versionCode == newer.versionCode
            s.copy(release = newer, dismissed = same && s.dismissed, open = newer != null && s.open)
        }
        return newer
    }

    private suspend fun download(release: AndroidRelease): File = withContext(Dispatchers.IO) {
        val dir = File(app.cacheDir, "updates").apply {
            deleteRecursively()
            mkdirs()
        }
        val file = File(dir, "PubPab-${release.versionCode}.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        http.newCall(Request.Builder().url(release.url).build()).execute().use { res ->
            if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
            val body = res.body ?: throw IOException("empty body")
            val total = body.contentLength().takeIf { it > 0 }
            var done = 0L
            var shown = 0L
            body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (total != null && done - shown >= PROGRESS_STEP) {
                            shown = done
                            _state.update { it.copy(progress = (done.toFloat() / total).coerceAtMost(1f)) }
                        }
                    }
                }
            }
        }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        val info = archiveInfo(file)
        if (hex != release.sha256 || info?.packageName != app.packageName || info.longVersionCode != release.versionCode.toLong()) {
            file.delete()
            throw BadUpdateException()
        }
        _state.update { it.copy(progress = 1f) }
        file
    }

    private fun archiveInfo(file: File): PackageInfo? =
        if (Build.VERSION.SDK_INT >= 33) app.packageManager.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(0))
        else @Suppress("DEPRECATION") app.packageManager.getPackageArchiveInfo(file.path, 0)

    /** ส่ง APK ให้ PackageInstaller — ผลกลับมาที่ [InstallReceiver] */
    private fun commit(apk: File) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setSize(apk.length())
            // Android 12+: ถ้าแอปนี้เป็นคนติดตั้งตัวเองครั้งก่อน ระบบอัปเดตได้โดยไม่ต้องถาม
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val intent = Intent(app, InstallReceiver::class.java).setPackage(app.packageName)
                // FLAG_MUTABLE: ระบบต้องเติมผลการติดตั้งลงใน intent นี้
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                session.commit(PendingIntent.getBroadcast(app, id, intent, flags).intentSender)
            }
        } catch (e: Exception) {
            installer.abandonSession(id)
            throw e
        } finally {
            apk.delete() // ระบบคัดลอกไปไว้ใน session แล้ว
        }
    }

    private class BadUpdateException : IOException("update file failed verification")

    private companion object {
        const val RECHECK_MS = 6 * 60 * 60 * 1000L
        const val PROGRESS_STEP = 256 * 1024L
    }
}

/** รับผลการติดตั้งจาก PackageInstaller (ไม่ export — มีแต่ระบบที่ส่งมาผ่าน PendingIntent ของเรา) */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
        (context.applicationContext as PubPabApplication).updater.onInstallStatus(status, confirm)
    }
}
