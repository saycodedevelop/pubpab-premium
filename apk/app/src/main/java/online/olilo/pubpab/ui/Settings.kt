package online.olilo.pubpab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import online.olilo.pubpab.R
import online.olilo.pubpab.background.BackgroundState

/** หน้าตั้งค่า (ปุ่มเฟืองบนแถบด้านบน): ทำงานเบื้องหลัง + สถานะการแจ้งเตือน */
@Composable
fun SettingsDialog(state: BackgroundState, actions: ChatActions, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.settings_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .toggleable(value = state.enabled, role = Role.Switch, onValueChange = actions::setBackground)
                        .padding(vertical = 4.dp),
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        // AlertDialog ทำให้ข้อความในช่อง text เป็นสีเทา — หัวข้อต้องเข้มกว่าคำอธิบาย
                        Text(
                            stringResource(R.string.settings_background),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            stringResource(R.string.settings_background_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // ทั้งแถวกดได้ (toggleable) — สวิตช์แสดงอย่างเดียว
                    Switch(checked = state.enabled, onCheckedChange = null)
                }
                if (!state.notifications) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp)) {
                            Text(
                                stringResource(R.string.settings_notifications_off),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                            TextButton(onClick = actions::allowNotifications, modifier = Modifier.align(Alignment.End)) {
                                Text(stringResource(R.string.settings_notifications_allow))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
}
