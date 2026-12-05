package online.olilo.pubpab.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import online.olilo.pubpab.BuildConfig
import online.olilo.pubpab.R

/** ผู้พัฒนาและช่องทางติดต่อ — ไม่ต้องแปล (ชุดเดียวกับ client/src/components/AboutDialog.tsx ของ repo pubpab) */
const val COMPANY = "Saycode Development"
const val CONTACT_EMAIL = "saycode.develop@gmail.com"

/** นโยบายความเป็นส่วนตัว (หน้าเว็บ — Google Play กำหนดให้มีลิงก์ในแอปด้วย) */
const val PRIVACY_URL = "https://pubpab.olilo.online/privacy"

/** ข้อกำหนดการใช้งาน (หน้าเว็บ — ต้องกดยอมรับก่อนส่งข้อความ/ไฟล์ครั้งแรก ดู online.olilo.pubpab.Terms) */
const val TERMS_URL = "https://pubpab.olilo.online/terms"

/** โลโก้สายฟ้าบนสี่เหลี่ยมมุมมน (เหมือน favicon เว็บ) */
@Composable
fun AppLogo(size: Dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        Icon(PubPabIcons.Bolt, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(size * 0.66f))
    }
}

/**
 * หน้า "เกี่ยวกับ" — เปิดจากการแตะโลโก้บนแถบด้านบน
 * [onCheckUpdate] = ปุ่มตรวจหาอัปเดต (null ในแอปจาก F-Droid — F-Droid อัปเดตให้เอง)
 */
@Composable
fun AboutDialog(
    onEmail: () -> Unit,
    onPrivacy: () -> Unit,
    onTerms: () -> Unit,
    onClose: () -> Unit,
    onCheckUpdate: (() -> Unit)? = null,
    checking: Boolean = false,
    /** ผลการตรวจล่าสุด (ล่าสุดแล้ว / ตรวจไม่ได้) */
    checkResult: String? = null,
) {
    // แสดงผลเฉพาะการตรวจที่กดในหน้านี้ครั้งนี้ (เปิดหน้าใหม่ = ไม่เห็นผลเก่า)
    var asked by remember { mutableStateOf(false) }
    var showChangelog by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        icon = { AppLogo(52.dp) },
        title = { Text(stringResource(R.string.about_title), textAlign = TextAlign.Center) },
        text = {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.about_tagline), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        // ป้ายอยู่บน ค่าอยู่ล่าง — จอแคบหรือภาษาที่คำยาวก็ไม่ต้องตัดอีเมล
                        InfoRow(stringResource(R.string.about_made_by)) {
                            Text(COMPANY, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        InfoRow(stringResource(R.string.about_contact)) {
                            TextButton(onClick = onEmail, contentPadding = PaddingValues(horizontal = 0.dp)) {
                                Icon(Icons.Outlined.Email, null, Modifier.padding(end = 6.dp).size(18.dp))
                                Text(CONTACT_EMAIL, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        InfoRow(stringResource(R.string.about_version_label)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    BuildConfig.VERSION_NAME,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { showChangelog = true }) {
                                    Text(stringResource(R.string.about_changelog))
                                }
                            }
                        }
                    }
                }
                if (onCheckUpdate != null) {
                    OutlinedButton(
                        onClick = {
                            asked = true
                            onCheckUpdate()
                        },
                        enabled = !checking,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Refresh, null, Modifier.padding(end = 8.dp).size(18.dp))
                        Text(stringResource(if (checking) R.string.update_checking else R.string.update_check))
                    }
                    if (asked && !checking && checkResult != null) {
                        Text(
                            checkResult,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TextButton(onClick = onTerms) {
                        Icon(PubPabIcons.Terms, null, Modifier.padding(end = 6.dp).size(16.dp))
                        Text(stringResource(R.string.about_terms))
                    }
                    TextButton(onClick = onPrivacy) {
                        Icon(Icons.Outlined.Lock, null, Modifier.padding(end = 6.dp).size(16.dp))
                        Text(stringResource(R.string.about_privacy))
                    }
                }
                Text(
                    "© 2026 $COMPANY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
    // ซ้อนบนหน้าเกี่ยวกับ — ปิดแล้วกลับมาหน้าเดิม
    if (showChangelog) ChangelogDialog(onClose = { showChangelog = false })
}

@Composable
private fun InfoRow(label: String, value: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        value()
    }
}
