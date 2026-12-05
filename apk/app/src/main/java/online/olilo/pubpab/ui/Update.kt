package online.olilo.pubpab.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import online.olilo.pubpab.BuildConfig
import online.olilo.pubpab.R
import online.olilo.pubpab.update.AndroidRelease
import online.olilo.pubpab.update.NoteLine
import online.olilo.pubpab.update.ReleaseFeed
import online.olilo.pubpab.update.UpdatePhase
import online.olilo.pubpab.update.UpdateState
import java.text.Bidi

/** สิ่งที่หน้าจอสั่งเรื่องอัปเดตได้ — ไม่มี (null) ในแอปจาก F-Droid */
interface UpdateActions {
    fun checkUpdate()
    fun installUpdate()
    fun showUpdate()
    fun hideUpdate()
    fun dismissUpdate()
}

/** แถบใต้แถบด้านบน: "PubPab x.y.z มาแล้ว · ดูว่ามีอะไรใหม่" */
@Composable
fun UpdateBanner(release: AndroidRelease, actions: UpdateActions) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.update_available, release.version),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = actions::showUpdate) { Text(stringResource(R.string.update_whats_new), fontWeight = FontWeight.Bold) }
            IconButton(onClick = actions::dismissUpdate, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.Close, stringResource(R.string.update_later), Modifier.size(18.dp))
            }
        }
    }
}

/** หน้าต่าง "มีอะไรใหม่" + ปุ่มอัปเดต (ระหว่างโหลด/ติดตั้งปิดไม่ได้) */
@Composable
fun UpdateDialog(state: UpdateState, release: AndroidRelease, actions: UpdateActions) {
    val busy = state.phase != UpdatePhase.Idle
    val tag = LocalConfiguration.current.locales[0].toLanguageTag()
    val notes = remember(release, tag) { ReleaseFeed.pickNotes(release.notes, tag) }
    val lines = remember(notes) { ReleaseFeed.noteLines(notes) }
    val direction = remember(notes) { notesDirection(notes) }

    AlertDialog(
        onDismissRequest = { if (!busy) actions.hideUpdate() },
        properties = DialogProperties(dismissOnBackPress = !busy, dismissOnClickOutside = !busy),
        title = { Text(stringResource(R.string.update_title, release.version)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.update_current, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        Column(
                            Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (lines.isEmpty()) {
                                Text(stringResource(R.string.update_no_notes), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            NoteLines(lines)
                        }
                    }
                }
                state.error?.let { error ->
                    Text(
                        error.resolve(LocalContext.current.resources),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (busy) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val label = if (state.phase == UpdatePhase.Installing) R.string.update_installing else R.string.update_downloading
                        Row {
                            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            state.progress?.let {
                                Text("${(it * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        val progress = state.progress
                        if (progress == null || state.phase == UpdatePhase.Installing) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = actions::installUpdate, enabled = !busy) { Text(stringResource(R.string.update_install)) }
        },
        dismissButton = {
            TextButton(onClick = actions::dismissUpdate, enabled = !busy) { Text(stringResource(R.string.update_later)) }
        },
    )
}

/** changelog อาจเป็นคนละภาษากับแอป (เช่นแอปภาษาอาหรับได้ changelog อังกฤษ) → วางตามทิศของตัวข้อความ */
fun notesDirection(notes: String): LayoutDirection =
    if (notes.isEmpty() || Bidi(notes, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseIsLeftToRight()) LayoutDirection.Ltr
    else LayoutDirection.Rtl

/** บรรทัดของ changelog: ย่อหน้าธรรมดาเป็นตัวหนา หัวข้อย่อยมี "•" และเยื้องตามชั้น (ใช้ใน Column ของคนเรียก) */
@Composable
fun NoteLines(lines: List<NoteLine>) {
    for (line in lines) {
        if (line.depth == 0) {
            Text(line.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        } else {
            Row(Modifier.padding(start = (16 * (line.depth - 1)).dp)) {
                Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                Text(line.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
