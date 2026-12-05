package online.olilo.pubpab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import online.olilo.pubpab.BuildConfig
import online.olilo.pubpab.R
import online.olilo.pubpab.update.Changelog
import online.olilo.pubpab.update.ChangelogEntry
import online.olilo.pubpab.update.ReleaseFeed

/**
 * "มีอะไรใหม่" จากหน้าเกี่ยวกับ — ทุกเวอร์ชันใน CHANGELOG.md ที่ฝังในแอป (ใหม่สุดก่อน)
 * เวอร์ชันที่ติดตั้งอยู่มีป้าย "เวอร์ชันที่ใช้อยู่" — ไฟล์หาย/อ่านไม่ได้ = หน้าต่างว่าง ไม่ crash
 */
@Composable
fun ChangelogDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val entries by produceState(initialValue = emptyList<ChangelogEntry>()) {
        value = withContext(Dispatchers.IO) { Changelog.load(context) }
    }
    val tag = LocalConfiguration.current.locales[0].toLanguageTag()
    // รายการยาว — ให้หน้าต่างสูงไม่เกินราวครึ่งจอ ที่เหลือเลื่อนดู
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val maxListHeight = windowHeight * 0.55f

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.changelog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.changelog_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(
                    Modifier.fillMaxWidth().heightIn(max = maxListHeight).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    for (entry in entries) VersionNotes(entry, tag)
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun VersionNotes(entry: ChangelogEntry, languageTag: String) {
    val notes = remember(entry, languageTag) { ReleaseFeed.pickNotes(entry.notes, languageTag) }
    val lines = remember(notes) { ReleaseFeed.noteLines(notes) }
    val direction = remember(notes) { notesDirection(notes) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                listOfNotNull(entry.version, entry.date).joinToString(" · "),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            if (entry.version == BuildConfig.VERSION_NAME) {
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(
                        stringResource(R.string.changelog_current),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
        // changelog มีแค่ไทยกับอังกฤษ — แอปภาษาอาหรับได้อังกฤษ จึงวางตามทิศของตัวข้อความ
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { NoteLines(lines) }
        }
    }
}
