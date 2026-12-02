package online.olilo.pubpab.ui

import android.net.Uri
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import online.olilo.pubpab.TransferStatus
import online.olilo.pubpab.protocol.ChatMessage
import online.olilo.pubpab.protocol.FileMessage
import online.olilo.pubpab.protocol.Peer
import online.olilo.pubpab.protocol.TextMessage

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
}

private enum class Dialog { Room, Name }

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
    notices: SharedFlow<String>,
    actions: ChatActions,
) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(notices) { notices.collect { snackbar.showSnackbar(it) } }
    var dialog by rememberSaveable { mutableStateOf<Dialog?>(null) }

    Scaffold(
        topBar = { TopBar(state, onRoom = { dialog = Dialog.Room }, onName = { dialog = Dialog.Name }) },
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
            PeerStrip(state)
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            MessageList(Modifier.weight(1f), state, incoming, outgoing, actions)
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
        null -> Unit
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopBar(state: ChatState, onRoom: () -> Unit, onName: () -> Unit) {
    val sub = when (state.connection) {
        Connection.Online -> state.roomCode?.let { "ห้อง ${formatRoomCode(it)}" } ?: "ห้องอัตโนมัติ · Wi-Fi เดียวกัน"
        Connection.Connecting -> "กำลังเชื่อมต่อ..."
        Connection.Offline -> "ออฟไลน์"
    }
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(PubPabIcons.Bolt, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(24.dp))
                }
                Column(Modifier.padding(start = 10.dp)) {
                    Text("ปุ๊บปั๊บ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        actions = {
            TextButton(onClick = onRoom) { Text("ห้อง") }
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
                Icon(Icons.Default.Edit, "เปลี่ยนชื่อ", Modifier.padding(start = 4.dp).size(14.dp))
            }
        },
    )
}

@Composable
private fun FatalBanner(text: String, inCodeRoom: Boolean, actions: ChatActions) {
    Surface(color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                OutlinedButton(onClick = actions::retry) { Text("ลองใหม่") }
                if (inCodeRoom) TextButton(onClick = { actions.joinRoom(null) }) { Text("ไปห้องอัตโนมัติ") }
            }
        }
    }
}

@Composable
private fun PeerStrip(state: ChatState) {
    val others = state.peers.filter { it.id != state.you?.id }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            if (state.connection == Connection.Online) "ออนไลน์ ${others.size + 1} เครื่อง" else "ยังไม่ได้เข้าห้อง",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (others.isEmpty()) {
            if (state.connection == Connection.Online) {
                Text(
                    if (state.roomCode == null) "เปิด PubPab บนเครื่องอื่นที่ใช้ Wi-Fi เดียวกัน แล้วจะเห็นกันเอง"
                    else "ส่งรหัสห้องให้เพื่อน (ปุ่ม \"ห้อง\") แล้วเข้าห้องเดียวกัน",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                items(others, key = { it.id }) { PeerChip(it) }
            }
        }
    }
}

@Composable
private fun PeerChip(peer: Peer) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(deviceIcon(peer), null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(peer.name, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 5.dp), maxLines = 1)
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
) {
    if (state.messages.isEmpty()) {
        Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                "ยังไม่มีข้อความ\nพิมพ์คุย หรือกด + เพื่อส่งไฟล์",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        return
    }
    val list = state.messages.asReversed() // ใหม่สุดอยู่ล่าง (reverseLayout)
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
                when (m) {
                    is TextMessage -> TextBubble(m.text, mine)
                    is FileMessage -> FileCard(m, mine, incoming[m.file.id], outgoing[m.file.id], m.from.id in online, actions)
                }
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

@Composable
private fun TextBubble(text: String, mine: Boolean) {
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
        modifier = Modifier.widthIn(max = 300.dp),
    ) {
        SelectionContainer {
            Text(linked, color = color, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
        }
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
            !actions.isShared(file.id) -> status = "ไฟล์ไม่อยู่ในแอปแล้ว"
            outgoing != null && outgoing.active > 0 -> {
                status = "กำลังส่งให้ ${outgoing.active} เครื่อง${rate(outgoing.speed)}"
                action = { CircularProgressIndicator(Modifier.padding(8.dp).size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) }
            }
            outgoing != null && outgoing.completed > 0 -> status = "ส่งแล้ว ${outgoing.completed} ครั้ง · ยังรับได้"
            else -> status = "รอคนกดรับ · เปิดแอปค้างไว้"
        }
    } else if (!message.receivableInApp) {
        status = if (file.transport == "p2p") "ส่งจากเว็บ · รับในเบราว์เซอร์" else "รับในแอปไม่ได้"
        if (file.transport == "p2p" && senderOnline) action = { TextButton(onClick = actions::openWeb) { Text("เปิดเว็บ") } }
    } else {
        val receive: @Composable (String, ImageVector) -> Unit = { label, icon ->
            FilledIconButton(onClick = { actions.receive(message) }) { Icon(icon, "$label ${file.name}") }
        }
        val cancel: @Composable () -> Unit = {
            IconButton(onClick = { actions.cancel(file.id) }) { Icon(Icons.Default.Close, "ยกเลิกการรับ ${file.name}") }
        }
        when (incoming?.status) {
            TransferStatus.Connecting -> {
                status = "กำลังเชื่อมต่อ..."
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
                status = "บันทึกใน Download/PubPab แล้ว${rate(incoming.speed)}"
                val uri = incoming.uri
                if (uri != null) action = { FilledTonalIconButton(onClick = { actions.open(uri, file.mime) }) { Icon(PubPabIcons.Open, "เปิด ${file.name}") } }
            }
            TransferStatus.Failed -> {
                status = incoming.error ?: "รับไม่สำเร็จ"
                error = true
                if (senderOnline) action = { receive("ลองใหม่", Icons.Default.Refresh) }
            }
            TransferStatus.Canceled, null -> {
                if (senderOnline) {
                    status = "แตะเพื่อรับผ่าน Wi-Fi"
                    action = { receive("รับไฟล์", PubPabIcons.Download) }
                } else {
                    status = "คนส่งออฟไลน์แล้ว รับไม่ได้"
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.width(290.dp),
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

@Composable
private fun InputBar(text: String, onText: (String) -> Unit, online: Boolean, onSend: () -> Unit, onAttach: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
        IconButton(onClick = onAttach) { Icon(PubPabIcons.Attach, "แนบไฟล์") }
        TextField(
            value = text,
            onValueChange = onText,
            placeholder = { Text("พิมพ์ข้อความ") },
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
            Icon(Icons.AutoMirrored.Filled.Send, "ส่งข้อความ")
        }
    }
}

@Composable
private fun RoomDialog(current: String?, actions: ChatActions, onClose: () -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    val go = { c: String? -> actions.joinRoom(c); onClose() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("ห้อง") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    current?.let { "ตอนนี้อยู่ห้อง ${formatRoomCode(it)}" }
                        ?: "ตอนนี้อยู่ห้องอัตโนมัติ — เครื่องที่ใช้ Wi-Fi/เน็ตบ้านเดียวกันจะเห็นกันเอง",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit).take(6) },
                    label = { Text("รหัสห้อง 6 หลัก") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { go(code) }, enabled = code.length == 6, modifier = Modifier.fillMaxWidth()) { Text("เข้าห้องนี้") }
                OutlinedButton(onClick = { go(Identity.randomRoomCode()) }, modifier = Modifier.fillMaxWidth()) { Text("สร้างห้องใหม่") }
                if (current != null) {
                    OutlinedButton(onClick = { actions.shareRoomLink(); onClose() }, modifier = Modifier.fillMaxWidth()) { Text("ส่งลิงก์ห้องให้เพื่อน") }
                    TextButton(onClick = { go(null) }, modifier = Modifier.fillMaxWidth()) { Text("กลับห้องอัตโนมัติ") }
                }
                TextButton(onClick = { actions.openWeb(); onClose() }, modifier = Modifier.fillMaxWidth()) { Text("เปิดห้องนี้ในเบราว์เซอร์ (รับไฟล์จากเว็บ)") }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("ปิด") } },
    )
}

@Composable
private fun NameDialog(current: String, maxLength: Int, onSave: (String) -> Unit, onClose: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("ชื่อที่คนอื่นเห็น") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(maxLength) },
                singleLine = true,
                trailingIcon = { TextButton(onClick = { name = Identity.randomName() }) { Text("สุ่ม") } },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(name); onClose() }, enabled = name.isNotBlank()) { Text("บันทึก") } },
        dismissButton = { TextButton(onClick = onClose) { Text("ยกเลิก") } },
    )
}
