package online.olilo.pubpab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import online.olilo.pubpab.BlockedPeer
import online.olilo.pubpab.R
import online.olilo.pubpab.background.BackgroundState

/** หน้าตั้งค่า (ปุ่มเฟืองบนแถบด้านบน): ทำงานเบื้องหลัง + สถานะการแจ้งเตือน + คนที่บล็อก (มีเมื่อบล็อกใครไว้) */
@Composable
fun SettingsDialog(state: BackgroundState, blocked: List<BlockedPeer>, actions: ChatActions, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.settings_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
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
                if (blocked.isNotEmpty()) BlockedSection(blocked.asReversed(), actions)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
}

/** คนที่บล็อกไว้ (ล่าสุดก่อน) พร้อมปุ่มเลิกบล็อก */
@Composable
private fun BlockedSection(blocked: List<BlockedPeer>, actions: ChatActions) {
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(bottom = 12.dp))
        Text(
            stringResource(R.string.settings_blocked),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        for (peer in blocked) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    peer.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { actions.unblock(peer.id) }) { Text(stringResource(R.string.unblock)) }
            }
        }
    }
}
