package online.olilo.pubpab.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.SharedFlow
import online.olilo.pubpab.ChatState
import online.olilo.pubpab.Connection
import online.olilo.pubpab.Identity
import online.olilo.pubpab.Incoming
import online.olilo.pubpab.Outgoing
import online.olilo.pubpab.R
import online.olilo.pubpab.TransferStatus
import online.olilo.pubpab.UiText
import online.olilo.pubpab.protocol.ChatMessage
import online.olilo.pubpab.protocol.FileMessage
import online.olilo.pubpab.protocol.Peer
import online.olilo.pubpab.protocol.ReportReason
import online.olilo.pubpab.protocol.TextMessage
import online.olilo.pubpab.background.BackgroundState
import online.olilo.pubpab.update.UpdateState

/** สิ่งที่หน้าจอสั่งได้ (MainActivity เป็นคนทำ) */
interface ChatActions {
    fun sendText(text: String): Boolean
    fun rename(name: String)
    fun joinRoom(code: String?)
    fun retry()
    fun pickFiles()
    fun receive(message: FileMessage)
    fun cancel(fileId: String)
    fun open(uri: Uri, mime: String)
    fun openWeb()
    fun shareRoomLink()
    fun isShared(fileId: String): Boolean
    /** เปิดแอปอีเมลส่งหาผู้พัฒนา (หน้า "เกี่ยวกับ") */
    fun contactEmail()
    /** เปิดนโยบายความเป็นส่วนตัว / ข้อกำหนดการใช้งานในเบราว์เซอร์ (หน้า "เกี่ยวกับ" และหน้าต่างข้อกำหนด) */
    fun openPrivacy()
    fun openTerms()

    /** หน้าต่างข้อกำหนด: ยอมรับ (ทำสิ่งที่ค้างไว้ต่อ) / ไว้ก่อน (ทิ้ง) */
    fun acceptTerms()
    fun declineTerms()

    /** หน้าตั้งค่า: เปิด/ปิดทำงานเบื้องหลัง */
    fun setBackground(on: Boolean)

    /** หน้าตั้งค่า: ขอสิทธิ์แจ้งเตือน / เปิดหน้าตั้งค่าการแจ้งเตือนของระบบ */
    fun allowNotifications()

    /** คัดลอกข้อความของคนอื่น (กดค้างที่ข้อความ) */
    fun copyText(text: String)

    /** รายงานข้อความให้ทีมงานตรวจ — [alsoBlock] = บล็อกคนส่งด้วย */
    fun report(message: ChatMessage, reason: ReportReason, alsoBlock: Boolean)

    /** บล็อก / เลิกบล็อก (มีผลเฉพาะเครื่องนี้) */
    fun block(peer: Peer)
    fun unblock(id: String)
}

private enum class Dialog { Room, Name, About, Settings }

/** ข้อความติดกันจากคนเดียวในช่วงนี้ รวมเป็นกลุ่ม (ไม่ซ้ำชื่อ/เวลา) */
private const val GROUP_MS = 5 * 60 * 1000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: ChatState,
    incoming: Map<String, Incoming>,
    outgoing: Map<String, Outgoing>,
    draft: String,
    onDraft: (String) -> Unit,
    notices: SharedFlow<UiText>,
    actions: ChatActions,
    update: UpdateState = UpdateState(),
    /** null = แอปจาก store (ไม่มีอัปเดตในแอป) */
    updates: UpdateActions? = null,
    background: BackgroundState = BackgroundState(),
    /** ถามให้ยอมรับข้อกำหนดก่อนส่งข้อความ/ไฟล์ หรือเปลี่ยนชื่อครั้งแรก */
    askTerms: Boolean = false,
) {
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalContext.current.resources
    LaunchedEffect(notices) { notices.collect { snackbar.showSnackbar(it.resolve(resources)) } }
    var dialog by rememberSaveable { mutableStateOf<Dialog?>(null) }
    // หน้าต่างรายงาน / บล็อก จากเมนูกดค้างที่ข้อความ — เก็บ id ของข้อความ (หมุนจอแล้วยังเปิดอยู่)
    var reportId by rememberSaveable { mutableStateOf<String?>(null) }
    var blockId by rememberSaveable { mutableStateOf<String?>(null) }
    // ตรวจจากหน้าเกี่ยวกับแล้วเจอ → ปิดหน้าเกี่ยวกับ ให้หน้าต่าง "มีอะไรใหม่" ขึ้นแทน
    LaunchedEffect(update.open) { if (update.open && dialog == Dialog.About) dialog = null }

    Scaffold(
        topBar = {
            TopBar(
                state,
                onRoom = { dialog = Dialog.Room },
                onName = { dialog = Dialog.Name },
                onAbout = { dialog = Dialog.About },
                onSettings = { dialog = Dialog.Settings },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding(),
        ) {
            state.fatal?.let { FatalBanner(it, state.roomCode != null, actions) }
            val release = update.release
            if (updates != null && release != null && !update.dismissed && !update.open) UpdateBanner(release, updates)
            PeerStrip(state)
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            MessageList(Modifier.weight(1f), state, incoming, outgoing, actions, onReport = { reportId = it.id }, onBlock = { blockId = it.id })
            InputBar(
                text = draft,
                onText = onDraft,
                online = state.connection == Connection.Online,
                onSend = { if (actions.sendText(draft)) onDraft("") },
                onAttach = actions::pickFiles,
            )
        }
    }

    when (dialog) {
        Dialog.Room -> RoomDialog(state.roomCode, actions, onClose = { dialog = null })
        Dialog.Name -> NameDialog(state.you?.name.orEmpty(), state.config.maxNameLength, actions::rename, onClose = { dialog = null })
        Dialog.About -> AboutDialog(
            onEmail = actions::contactEmail,
            onPrivacy = actions::openPrivacy,
            onTerms = actions::openTerms,
            onClose = { dialog = null },
            onCheckUpdate = updates?.let { it::checkUpdate },
            checking = update.checking,
            checkResult = update.checkResult?.resolve(resources),
        )
        Dialog.Settings -> SettingsDialog(background, state.blocked, actions, onClose = { dialog = null })
        null -> Unit
    }
    state.messages.find { it.id == reportId }?.let { m ->
        ReportDialog(m, onSend = { reason, alsoBlock -> actions.report(m, reason, alsoBlock) }, onClose = { reportId = null })
    }
    state.messages.find { it.id == blockId }?.let { m ->
        BlockDialog(m.from, onBlock = { actions.block(m.from) }, onClose = { blockId = null })
    }
    if (askTerms) TermsDialog(actions)
    val release = update.release
    if (updates != null && release != null && update.open) UpdateDialog(update, release, updates)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopBar(state: ChatState, onRoom: () -> Unit, onName: () -> Unit, onAbout: () -> Unit, onSettings: () -> Unit) {
    val sub = when (state.connection) {
        Connection.Online -> state.roomCode?.let { stringResource(R.string.status_room, formatRoomCode(it)) }
            ?: stringResource(R.string.status_auto_room)
        Connection.Connecting -> stringResource(R.string.status_connecting)
        Connection.Offline -> stringResource(R.string.status_offline)
    }
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        title = {
            // แตะโลโก้/ชื่อแอป = หน้า "เกี่ยวกับ" (เหมือนเว็บ)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = stringResource(R.string.about_title), role = Role.Button, onClick = onAbout)
                    .padding(4.dp),
            ) {
                AppLogo(36.dp)
                Column(Modifier.padding(start = 10.dp)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        actions = {
            IconButton(onClick = onSettings, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Outlined.Settings, stringResource(R.string.settings_title), Modifier.size(22.dp))
            }
            TextButton(onClick = onRoom, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(stringResource(R.string.room)) }
            OutlinedButton(
                onClick = onName,
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier.padding(end = 8.dp).height(36.dp),
            ) {
                Text(
                    state.you?.name ?: "…",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 110.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
                Icon(Icons.Default.Edit, stringResource(R.string.edit_name), Modifier.padding(start = 4.dp).size(14.dp))
            }
        },
    )
}

@Composable
private fun FatalBanner(text: UiText, inCodeRoom: Boolean, actions: ChatActions) {
    Surface(color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(text.text(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                OutlinedButton(onClick = actions::retry) { Text(stringResource(R.string.retry)) }
                if (inCodeRoom) TextButton(onClick = { actions.joinRoom(null) }) { Text(stringResource(R.string.go_auto_room)) }
            }
        }
    }
}

@Composable
private fun PeerStrip(state: ChatState) {
    val others = state.peers.filter { it.id != state.you?.id }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            if (state.connection == Connection.Online) pluralStringResource(R.plurals.peers_online, others.size + 1, others.size + 1)
            else stringResource(R.string.peers_not_joined),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (others.isEmpty()) {
            if (state.connection == Connection.Online) {
                Text(
                    if (state.roomCode == null) stringResource(R.string.peers_empty_auto)
                    else stringResource(R.string.peers_empty_code, stringResource(R.string.room)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                val blocked = state.blockedIds
                items(others, key = { it.id }) { PeerChip(it, blocked = it.id in blocked) }
            }
        }
    }
}

@Composable
private fun PeerChip(peer: Peer, blocked: Boolean) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(deviceIcon(peer), null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(peer.name, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 5.dp), maxLines = 1)
            if (blocked) {
                Text(
                    " · " + stringResource(R.string.peer_blocked),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun deviceIcon(peer: Peer): ImageVector = if (peer.device.type == "desktop") PubPabIcons.Monitor else PubPabIcons.Phone

@Composable
private fun MessageList(
    modifier: Modifier,
    state: ChatState,
    incoming: Map<String, Incoming>,
    outgoing: Map<String, Outgoing>,
    actions: ChatActions,
    onReport: (ChatMessage) -> Unit,
    onBlock: (ChatMessage) -> Unit,
) {
    // ข้อความจากคนที่บล็อกไว้ไม่แสดง (เลิกบล็อกแล้วกลับมาเห็น — ยังอยู่ใน state.messages)
    val blocked = state.blockedIds
    val shown = if (blocked.isEmpty()) state.messages else state.messages.filter { it.from.id !in blocked }
    if (shown.isEmpty()) {
        Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.chat_empty_title) + "\n" + stringResource(R.string.chat_empty_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        return
    }
    val list = shown.asReversed() // ใหม่สุดอยู่ล่าง (reverseLayout)
    val listState = rememberLazyListState()
    val newest = list.first()
    LaunchedEffect(newest.id) {
        // มีข้อความใหม่: เลื่อนลงถ้าอยู่ล่างสุดอยู่แล้ว หรือเป็นข้อความของเราเอง
        if (listState.firstVisibleItemIndex <= 2 || newest.from.id == state.you?.id) listState.animateScrollToItem(0)
    }
    val online = state.peers.map { it.id }.toSet() + listOfNotNull(state.you?.id)

    LazyColumn(modifier.fillMaxWidth(), state = listState, reverseLayout = true, contentPadding = PaddingValues(12.dp)) {
        itemsIndexed(list, key = { _, m -> m.id }) { i, m ->
            val older = list.getOrNull(i + 1)
            val newer = list.getOrNull(i - 1)
            val grouped = older != null && older.from.id == m.from.id && m.ts - older.ts < GROUP_MS
            val showTime = newer == null || newer.from.id != m.from.id || newer.ts - m.ts >= GROUP_MS
            val mine = m.from.id == state.you?.id
            MessageRow(m, mine, grouped, showTime) {
                // ข้อความของคนอื่น: กดค้าง = เมนูคัดลอก / รายงาน / บล็อก
                val bubble: @Composable (Modifier) -> Unit = { menu ->
                    when (m) {
                        is TextMessage -> TextBubble(m.text, mine, menu)
                        is FileMessage -> FileCard(m, mine, incoming[m.file.id], outgoing[m.file.id], m.from.id in online, actions, menu)
                    }
                }
                if (mine) bubble(Modifier) else MessageMenu(m, actions, onReport, onBlock, bubble)
            }
        }
    }
}

@Composable
private fun MessageRow(m: ChatMessage, mine: Boolean, grouped: Boolean, showTime: Boolean, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = if (grouped) 2.dp else 10.dp),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        if (!grouped && !mine) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, bottom = 3.dp)) {
                Icon(deviceIcon(m.from), null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(m.from.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
            }
        }
        content()
        if (showTime) {
            Text(
                formatTime(m.ts),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

private val URL = Regex("""https?://[^\s<>"]+""")

/**
 * ข้อความของเรา: ลากเลือกข้อความได้ (SelectionContainer)
 * ข้อความของคนอื่น: กดค้างเปิดเมนูแทน ([MessageMenu] มี "คัดลอก") — สองอย่างใช้การกดค้างเหมือนกัน
 */
@Composable
private fun TextBubble(text: String, mine: Boolean, modifier: Modifier = Modifier) {
    val color = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val linked = remember(text) {
        buildAnnotatedString {
            var at = 0
            for (m in URL.findAll(text)) {
                append(text.substring(at, m.range.first))
                val url = m.value.trimEnd('.', ',', ')', '!', '?')
                pushLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))))
                append(url)
                pop()
                at = m.range.first + url.length
            }
            append(text.substring(at))
        }
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.widthIn(max = 300.dp),
    ) {
        val body = @Composable {
            Text(linked, color = color, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
        }
        if (mine) SelectionContainer { body() } else body()
    }
}

@Composable
private fun FileCard(
    message: FileMessage,
    mine: Boolean,
    incoming: Incoming?,
    outgoing: Outgoing?,
    senderOnline: Boolean,
    actions: ChatActions,
    modifier: Modifier = Modifier,
) {
    val file = message.file
    val sub = if (mine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
    var status = ""
    var error = false
    var progress: Float? = null
    var indeterminate = false
    var showSize = true
    var action: @Composable () -> Unit = {}

    if (mine) {
        when {
            !actions.isShared(file.id) -> status = stringResource(R.string.file_not_in_app)
            outgoing != null && outgoing.active > 0 -> {
                status = pluralStringResource(R.plurals.file_sending_to, outgoing.active, outgoing.active) + rate(outgoing.speed)
                action = { CircularProgressIndicator(Modifier.padding(8.dp).size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) }
            }
            outgoing != null && outgoing.completed > 0 ->
                status = pluralStringResource(R.plurals.file_sent_times, outgoing.completed, outgoing.completed)
            else -> status = stringResource(R.string.file_waiting)
        }
    } else if (!message.receivableInApp) {
        status = stringResource(
            when {
                message.fromOutdatedApp -> R.string.file_sender_outdated
                file.transport == "p2p" -> R.string.file_from_web
                else -> R.string.file_not_receivable
            },
        )
        if (file.transport == "p2p" && senderOnline) action = { TextButton(onClick = actions::openWeb) { Text(stringResource(R.string.open_website)) } }
    } else {
        /** description = คำอ่านของปุ่มสำหรับ screen reader (มีชื่อไฟล์) */
        val receive: @Composable (Int, ImageVector) -> Unit = { description, icon ->
            FilledIconButton(onClick = { actions.receive(message) }) { Icon(icon, stringResource(description, file.name)) }
        }
        val cancel: @Composable () -> Unit = {
            IconButton(onClick = { actions.cancel(file.id) }) { Icon(Icons.Default.Close, stringResource(R.string.file_cancel_receive, file.name)) }
        }
        when (incoming?.status) {
            TransferStatus.Connecting -> {
                status = stringResource(R.string.status_connecting)
                indeterminate = true
                action = cancel
            }
            TransferStatus.Transferring -> {
                val p = if (incoming.size > 0) incoming.bytes.toFloat() / incoming.size else 1f
                progress = p
                showSize = false
                status = "${formatBytes(incoming.bytes)} / ${formatBytes(incoming.size)} · ${(p * 100).toInt()}%${rate(incoming.speed)}"
                action = cancel
            }
            TransferStatus.Done -> {
                status = stringResource(R.string.file_saved) + rate(incoming.speed)
                val uri = incoming.uri
                if (uri != null) {
                    action = {
                        FilledTonalIconButton(onClick = { actions.open(uri, file.mime) }) {
                            Icon(PubPabIcons.Open, stringResource(R.string.file_open, file.name))
                        }
                    }
                }
            }
            TransferStatus.Failed -> {
                status = incoming.error?.text() ?: stringResource(R.string.file_receive_failed)
                error = true
                if (senderOnline) action = { receive(R.string.file_retry, Icons.Default.Refresh) }
            }
            TransferStatus.Canceled, null -> {
                if (senderOnline) {
                    status = stringResource(R.string.file_tap_to_receive)
                    action = { receive(R.string.file_receive, PubPabIcons.Download) }
                } else {
                    status = stringResource(R.string.file_sender_offline)
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.width(290.dp),
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(sub.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(PubPabIcons.File, null, Modifier.size(22.dp)) }
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(file.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        (if (showSize) formatBytes(file.size) + " · " else "") + status,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (error) MaterialTheme.colorScheme.error else sub,
                    )
                }
                action()
            }
            val shown = progress
            when {
                indeterminate -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp).clip(CircleShape))
                shown != null -> LinearProgressIndicator(progress = { shown }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(CircleShape))
            }
        }
    }
}

/** กดค้างที่ข้อความของคนอื่น → เมนู คัดลอก (เฉพาะข้อความ) / รายงาน / บล็อก */
@Composable
private fun MessageMenu(
    message: ChatMessage,
    actions: ChatActions,
    onReport: (ChatMessage) -> Unit,
    onBlock: (ChatMessage) -> Unit,
    bubble: @Composable (Modifier) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val label = stringResource(R.string.message_actions)
    Box {
        bubble(
            Modifier
                .pointerInput(message.id) {
                    detectTapGestures(onLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        open = true
                    })
                }
                .semantics { onLongClick(label) { open = true; true } },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (message is TextMessage) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.message_copy)) },
                    onClick = { open = false; actions.copyText(message.text) },
                )
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.report)) }, onClick = { open = false; onReport(message) })
            DropdownMenuItem(
                text = { Text(stringResource(R.string.block_menu, message.from.name)) },
                onClick = { open = false; onBlock(message) },
            )
        }
    }
}

private val ReportReason.label: Int
    get() = when (this) {
        ReportReason.Spam -> R.string.report_reason_spam
        ReportReason.Abuse -> R.string.report_reason_abuse
        ReportReason.Sexual -> R.string.report_reason_sexual
        ReportReason.Child -> R.string.report_reason_child
        ReportReason.Violence -> R.string.report_reason_violence
        ReportReason.Illegal -> R.string.report_reason_illegal
        ReportReason.Other -> R.string.report_reason_other
    }

/** เลือกเหตุผล (ต้องเลือกก่อนส่ง) + บล็อกคนส่งด้วยไหม (ค่าเริ่มต้น: บล็อก) */
@Composable
private fun ReportDialog(message: ChatMessage, onSend: (ReportReason, Boolean) -> Unit, onClose: () -> Unit) {
    var reason by rememberSaveable { mutableStateOf<ReportReason?>(null) }
    var alsoBlock by rememberSaveable { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.report_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.report_desc), style = MaterialTheme.typography.bodySmall)
                Column(Modifier.padding(top = 8.dp).selectableGroup()) {
                    ReportReason.entries.forEach { r ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .selectable(selected = reason == r, role = Role.RadioButton, onClick = { reason = r }),
                        ) {
                            RadioButton(selected = reason == r, onClick = null, modifier = Modifier.padding(8.dp))
                            Text(stringResource(r.label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outline)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .toggleable(value = alsoBlock, role = Role.Checkbox, onValueChange = { alsoBlock = it }),
                ) {
                    Checkbox(checked = alsoBlock, onCheckedChange = null, modifier = Modifier.padding(8.dp))
                    Text(
                        stringResource(R.string.report_also_block, message.from.name),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { reason?.let { onSend(it, alsoBlock) }; onClose() }, enabled = reason != null) {
                Text(stringResource(R.string.report_send))
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

/** ก่อนสร้างเนื้อหาครั้งแรก: กฎสั้น ๆ + ลิงก์ข้อกำหนดและนโยบายความเป็นส่วนตัว (หน้าตาเดียวกับหน้าต่างรายงาน) */
@Composable
private fun TermsDialog(actions: ChatActions) {
    AlertDialog(
        onDismissRequest = actions::declineTerms,
        title = { Text(stringResource(R.string.terms_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.terms_desc), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.terms_rules), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.terms_accept), style = MaterialTheme.typography.bodySmall)
                Column {
                    TextButton(onClick = actions::openTerms, contentPadding = PaddingValues(horizontal = 0.dp)) {
                        Icon(PubPabIcons.Terms, null, Modifier.padding(end = 6.dp).size(16.dp))
                        Text(stringResource(R.string.about_terms))
                    }
                    TextButton(onClick = actions::openPrivacy, contentPadding = PaddingValues(horizontal = 0.dp)) {
                        Icon(Icons.Outlined.Lock, null, Modifier.padding(end = 6.dp).size(16.dp))
                        Text(stringResource(R.string.about_privacy))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = actions::acceptTerms) { Text(stringResource(R.string.terms_agree)) } },
        dismissButton = { TextButton(onClick = actions::declineTerms) { Text(stringResource(R.string.terms_cancel)) } },
    )
}

@Composable
private fun BlockDialog(peer: Peer, onBlock: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.block_title, peer.name)) },
        text = { Text(stringResource(R.string.block_desc)) },
        confirmButton = { TextButton(onClick = { onBlock(); onClose() }) { Text(stringResource(R.string.block_confirm)) } },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun InputBar(text: String, onText: (String) -> Unit, online: Boolean, onSend: () -> Unit, onAttach: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
        IconButton(onClick = onAttach) { Icon(PubPabIcons.Attach, stringResource(R.string.attach_files)) }
        TextField(
            value = text,
            onValueChange = onText,
            placeholder = { Text(stringResource(R.string.message_placeholder)) },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(24.dp),
            maxLines = 5,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        )
        Spacer(Modifier.width(6.dp))
        FilledIconButton(onClick = onSend, enabled = online && text.isNotBlank(), modifier = Modifier.padding(bottom = 4.dp)) {
            Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.send_message))
        }
    }
}

@Composable
private fun RoomDialog(current: String?, actions: ChatActions, onClose: () -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    val go = { c: String? -> actions.joinRoom(c); onClose() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.room)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    current?.let { stringResource(R.string.room_current_code, formatRoomCode(it)) }
                        ?: stringResource(R.string.room_current_auto),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(R.string.room_code_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { go(code) }, enabled = code.length == 6, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.room_join)) }
                OutlinedButton(onClick = { go(Identity.randomRoomCode()) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.room_create)) }
                if (current != null) {
                    OutlinedButton(onClick = { actions.shareRoomLink(); onClose() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.room_share_link))
                    }
                    TextButton(onClick = { go(null) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.room_back_to_auto)) }
                }
                TextButton(onClick = { actions.openWeb(); onClose() }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.room_open_in_browser))
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun NameDialog(current: String, maxLength: Int, onSave: (String) -> Unit, onClose: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    val locale = LocalConfiguration.current.locales[0]
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.name_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(maxLength) },
                singleLine = true,
                trailingIcon = { TextButton(onClick = { name = Identity.randomName(locale) }) { Text(stringResource(R.string.name_random)) } },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(name); onClose() }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

/** แปลง [UiText] ตามภาษาปัจจุบัน (อ่าน LocalConfiguration ให้วาดใหม่เมื่อเปลี่ยนภาษา เหมือน stringResource) */
@Composable
private fun UiText.text(): String {
    LocalConfiguration.current
    return resolve(LocalContext.current.resources)
}
