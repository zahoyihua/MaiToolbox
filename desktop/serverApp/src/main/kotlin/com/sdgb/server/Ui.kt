package com.sdgb.server

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sdgb.shared.CmdType
import com.sdgb.shared.SenderConfig
import com.sdgb.shared.ThemeDto
import com.sdgb.shared.maskEmail
import com.sdgb.shared.maskPhone
import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SEEDS = listOf(
    "#6750A4", "#0062A3", "#00696D", "#3F6B3A",
    "#8B5000", "#984061", "#7C4DFF", "#B3261E"
)

@Composable
fun DesktopRoot(store: DesktopStore, server: ApiServer) {
    val theme = Hub.data.theme
    val systemDark = isSystemInDarkTheme()
    val dark = when (theme.mode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }
    val scheme = remember(theme.seed, dark) { schemeFromSeed(parseSeed(theme.seed), dark) }

    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            PageContent(store, server)
        }
    }
}

@Composable
private fun PageContent(store: DesktopStore, server: ApiServer) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { HeaderBar() }
        item { ServerCard(store, server) }
        item { ExternalToolCard() }
        item { UsersCard(store) }
        item { CodesCard() }
        item { SenderCard(store) }
        item { AccountsCard(store) }
        item { ScoresCard() }
        item { FavoritesCard() }
        item { CommandsCard(store) }
        item { TransfersCard() }
        item { AppearanceCard(store) }
        item { LogsCard() }
    }
}

@Composable
private fun HeaderBar() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                "手机服务端",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "注册、登录、同步与指令都在这里；手机走内网穿透域名访问",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(
                    if (Hub.running) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.errorContainer
                )
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Text(
                if (Hub.running) "运行中 · ${Hub.port}" else "已停止",
                style = MaterialTheme.typography.labelLarge,
                color = if (Hub.running) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
private fun ServerCard(store: DesktopStore, server: ApiServer) {
    var portText by remember { mutableStateOf(Hub.data.port.toString()) }
    SectionCard("服务") {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f)) {
                Label("本机地址（局域网 / 穿透后请用外部域名）")
                localAddresses().forEach { addr ->
                    Text(
                        "${server.scheme}://$addr:${Hub.port}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "公网访问把这台机器的 ${Hub.port} 端口映射出去，手机端「服务器地址」填 https://域名 或局域网 IP:端口。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(Modifier.width(220.dp)) {
                Label("端口")
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (Hub.running) {
                        OutlinedButton(onClick = {
                            server.stop()
                            Hub.running = false
                        }) { Text("停止") }
                    } else {
                        Button(onClick = {
                            val port = portText.toIntOrNull() ?: 8737
                            server.start(port).onSuccess {
                                store.update { it.copy(port = port) }
                                Hub.port = port
                                Hub.running = true
                                Hub.pushLog("监听 0.0.0.0:$port")
                            }.onFailure { Hub.pushLog("启动失败：${it.message}") }
                        }) { Text("启动") }
                    }
                    FilledTonalButton(onClick = {
                        val port = portText.toIntOrNull() ?: 8737
                        server.stop()
                        server.start(port).onSuccess {
                            store.update { it.copy(port = port) }
                            Hub.port = port
                            Hub.running = true
                            Hub.pushLog("已切换到端口 $port")
                        }.onFailure { Hub.pushLog("启动失败：${it.message}") }
                    }) { Text("重启") }
                }
            }
        }
    }
}

@Composable
private fun UsersCard(store: DesktopStore) {
    val users = Hub.data.users
    SectionCard("用户（${users.size}）") {
        if (users.isEmpty()) {
            Hint("还没有注册用户。手机端用手机号或邮箱注册后会自动出现在这里。")
        } else {
            users.forEachIndexed { index, user ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (user.localId == Hub.selectedUserId) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.primaryContainer
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            user.nickname.take(1).ifBlank { "?" },
                            color = if (user.localId == Hub.selectedUserId) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            user.nickname,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            listOf(
                                user.phone.takeIf { it.isNotBlank() }?.let { maskPhone(it) },
                                user.email.takeIf { it.isNotBlank() }?.let { maskEmail(it) }
                            ).filterNotNull().joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        "账号 ${store.dataOf(user.localId).accounts.size} · 成绩 ${store.dataOf(user.localId).scores.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(8.dp))
                    if (user.localId != Hub.selectedUserId) {
                        OutlinedButton(onClick = {
                            Hub.selectedUserId = user.localId
                        }) { Text("查看") }
                    }
                    IconButton(onClick = {
                        store.update { current ->
                            current.copy(
                                users = current.users.filterNot { it.localId == user.localId },
                                sessions = current.sessions.filterNot { it.userId == user.localId },
                                userData = current.userData - user.localId
                            )
                        }
                        if (Hub.selectedUserId == user.localId) Hub.selectedUserId = ""
                        Hub.data = store.data
                    }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "删除用户")
                    }
                }
                if (index != users.lastIndex) HorizontalDivider()
            }
        }
    }
}

@Composable
private fun CodesCard() {
    SectionCard("验证码（${Hub.data.codes.size}）") {
        val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
        if (Hub.data.codes.isEmpty()) {
            Hint("手机上点「获取验证码」后，这里会显示最近发出的验证码。")
        } else {
            Hub.data.codes.take(6).forEach { code ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        "${code.target} · ${code.channel}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        if (code.used) "已使用" else code.code,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (code.used) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        fmt.format(Date(code.expiresAt)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SenderCard(store: DesktopStore) {
    val sender = Hub.data.sender
    var dev by remember(sender.devMode) { mutableStateOf(sender.devMode) }
    var host by remember(sender.smtpHost) { mutableStateOf(sender.smtpHost) }
    var port by remember(sender.smtpPort) { mutableStateOf(sender.smtpPort.toString()) }
    var user by remember(sender.smtpUser) { mutableStateOf(sender.smtpUser) }
    var pass by remember(sender.smtpPassword) { mutableStateOf(sender.smtpPassword) }
    var from by remember(sender.smtpFrom) { mutableStateOf(sender.smtpFrom) }
    var keyId by remember(sender.smsKeyId) { mutableStateOf(sender.smsKeyId) }
    var keySecret by remember(sender.smsKeySecret) { mutableStateOf(sender.smsKeySecret) }
    var sign by remember(sender.smsSignName) { mutableStateOf(sender.smsSignName) }
    var template by remember(sender.smsTemplateCode) { mutableStateOf(sender.smsTemplateCode) }

    SectionCard("验证码投递") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = dev, onCheckedChange = { dev = it })
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    "开发模式（不发真实短信/邮件，验证码直接显示在本页）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "关掉后才会走下面的 SMTP 与阿里云短信配置",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Label("邮件（SMTP）")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = host,
                onValueChange = { host = it },
                singleLine = true,
                label = { Text("SMTP 服务器") },
                placeholder = { Text("smtp.qq.com") },
                modifier = Modifier.weight(2f)
            )
            OutlinedTextField(
                value = port,
                onValueChange = { port = it.filter { c -> c.isDigit() }.take(5) },
                singleLine = true,
                label = { Text("端口") },
                modifier = Modifier.width(110.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = user,
                onValueChange = { user = it },
                singleLine = true,
                label = { Text("邮箱账号") },
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = pass,
                onValueChange = { pass = it },
                singleLine = true,
                label = { Text("授权码 / 密码") },
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = from,
                onValueChange = { from = it },
                singleLine = true,
                label = { Text("发件人（可空）") },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(14.dp))
        Label("短信（阿里云）")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = keyId,
                onValueChange = { keyId = it },
                singleLine = true,
                label = { Text("AccessKeyId") },
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = keySecret,
                onValueChange = { keySecret = it },
                singleLine = true,
                label = { Text("AccessKeySecret") },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = sign,
                onValueChange = { sign = it },
                singleLine = true,
                label = { Text("短信签名") },
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = template,
                onValueChange = { template = it },
                singleLine = true,
                label = { Text("模板 CODE") },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = {
            val next = SenderConfig(
                devMode = dev,
                smtpHost = host.trim(),
                smtpPort = port.toIntOrNull() ?: 465,
                smtpUser = user.trim(),
                smtpPassword = pass,
                smtpFrom = from.trim(),
                smsKeyId = keyId.trim(),
                smsKeySecret = keySecret,
                smsSignName = sign.trim(),
                smsTemplateCode = template.trim()
            )
            store.update { it.copy(sender = next) }
            Hub.data = store.data
            Hub.pushLog("验证码投递配置已保存（开发模式：${if (dev) "开" else "关"}）")
        }) { Text("保存配置") }
    }
}

@Composable
private fun selectedUserData(): UserData {
    val id = Hub.selectedUserId
    return Hub.data.userData[id] ?: UserData()
}

@Composable
private fun AccountsCard(store: DesktopStore) {
    val data = selectedUserData()
    val user = Hub.data.users.firstOrNull { it.localId == Hub.selectedUserId }
    SectionCard("账号（${data.accounts.size}）· ${user?.nickname ?: "未选择用户"}") {
        if (data.accounts.isEmpty()) {
            Hint("这个用户名下还没有舞萌账号。")
        } else {
            data.accounts.forEach { account ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            account.name.ifBlank { "未命名账号" },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "UID ${account.userId.ifBlank { "—" }} · Rating ${account.rating}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (account.localId == data.currentAccountId) {
                        Text(
                            "当前",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    FilledTonalButton(onClick = {
                        val id = Hub.selectedUserId
                        if (id.isNotBlank()) {
                            store.addCommand(id, CmdType.SWITCH_ACCOUNT, account.localId)
                            Hub.data = store.data
                            Hub.pushLog("下发切换账号：${account.name}")
                        }
                    }) { Text("下发切换") }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ScoresCard() {
    val scores = selectedUserData().scores
    SectionCard("成绩（${scores.size}）") {
        if (scores.isEmpty()) {
            Hint("手机端上传后会出现在这里。")
        } else {
            scores.sortedByDescending { it.achievement }.take(12).forEach { score ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        score.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "Lv${score.level + 1} · ${String.format("%.4f", score.achievement / 10000.0)}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoritesCard() {
    val favorites = selectedUserData().favorites
    SectionCard("收藏品（${favorites.size}）") {
        if (favorites.isEmpty()) {
            Hint("还没有收到收藏品数据。")
        } else {
            favorites.groupBy { it.kind }.toSortedMap().forEach { (kind, items) ->
                Text(
                    "${kindLabel(kind)} · ${items.size} 件",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun CommandsCard(store: DesktopStore) {
    val data = selectedUserData()
    var typeIndex by remember { mutableStateOf(0) }
    val types = listOf(
        CmdType.SWITCH_ACCOUNT to "切换账号",
        CmdType.REFRESH_ACCOUNT to "刷新账号资料",
        CmdType.UPLOAD_SCORES to "上传成绩",
        CmdType.UPLOAD_FAVORITES to "上传收藏品",
        CmdType.SYNC_ALL to "全量同步"
    )
    SectionCard("指令（${data.commands.size}）") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { typeIndex = (typeIndex + 1) % types.size }) {
                Text(types[typeIndex].second)
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                val id = Hub.selectedUserId
                if (id.isBlank()) return@Button
                store.addCommand(id, types[typeIndex].first, data.currentAccountId)
                Hub.data = store.data
                Hub.pushLog("手动下发：${types[typeIndex].second}")
            }) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("下发")
            }
            Spacer(Modifier.width(16.dp))
            Text(
                "手机端每 4 秒拉一次待执行指令",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(8.dp))
        if (data.commands.isEmpty()) {
            Hint("还没有下发过指令。")
        } else {
            val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }
            data.commands.take(10).forEach { cmd ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        "#${cmd.id} ${cmd.type}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        (if (cmd.done) "已完成" else "待执行") + " · " + fmt.format(Date(cmd.createdAt)),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (cmd.done) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun TransfersCard() {
    val records = selectedUserData().transfers
    SectionCard("记录（${records.size}）") {
        if (records.isEmpty()) {
            Hint("还没有同步记录。")
        } else {
            val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
            records.take(12).forEach { r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        "${r.kind} · ${r.account} · ${r.count}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        fmt.format(Date(r.at)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun AppearanceCard(store: DesktopStore) {
    var hex by remember(Hub.data.theme.seed) { mutableStateOf(Hub.data.theme.seed) }
    SectionCard("外观") {
        Text(
            "手机端「我的 → 外观」的改动会实时推到这里；也可以在这里直接调整。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Label("明暗")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (mode, label) ->
                if (Hub.data.theme.mode == mode) {
                    Button(onClick = {}) { Text(label) }
                } else {
                    OutlinedButton(onClick = {
                        store.update { it.copy(theme = it.theme.copy(mode = mode)) }
                        Hub.data = store.data
                        Hub.pushLog("外观：$label")
                    }) { Text(label) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Label("配色种子")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SEEDS.forEach { seed ->
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(parseSeed(seed))
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = hex,
                onValueChange = { hex = it.take(9) },
                singleLine = true,
                label = { Text("自定义 HEX") },
                modifier = Modifier.width(200.dp)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                val applied = if (hex.startsWith("#")) hex else "#$hex"
                val theme: ThemeDto = Hub.data.theme.copy(seed = applied)
                store.update { it.copy(theme = theme) }
                Hub.data = store.data
                Hub.pushLog("配色：$applied")
            }) { Text("应用") }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("主色", "主色容器", "次色容器", "表面").forEach { name ->
                val color = when (name) {
                    "主色" -> MaterialTheme.colorScheme.primary
                    "主色容器" -> MaterialTheme.colorScheme.primaryContainer
                    "次色容器" -> MaterialTheme.colorScheme.secondaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .size(width = 72.dp, height = 40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(color)
                    )
                    Text(
                        name,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun LogsCard() {
    SectionCard("日志") {
        if (Hub.logs.isEmpty()) {
            Hint("暂无日志。")
        } else {
            Column(Modifier.height(220.dp).verticalScroll(rememberScrollState())) {
                Hub.logs.take(80).forEach { line ->
                    Text(
                        line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 1.dp)
                    )
                }
            }
        }
    }
}

/* ─────────────────────────── 小组件 ─────────────────────────── */

@Composable
private fun ExternalToolCard() {
    val tool = Hub.tool
    var status by remember { mutableStateOf(tool?.status()) }
    var items by remember { mutableStateOf<List<String>>(emptyList()) }
    var message by remember { mutableStateOf("") }

    fun refresh() {
        status = tool?.status()
        items = runCatching<List<String>> {
            val raw = tool?.read(12)?.getOrThrow().orEmpty()
            val list = org.json.JSONObject(raw).optJSONArray("list") ?: return@runCatching emptyList()
            (0 until list.length()).map { i ->
                val o = list.getJSONObject(i)
                "${o.optString("method")} ${o.optString("path")}"
            }
        }.getOrDefault(emptyList())
    }

    androidx.compose.runtime.LaunchedEffect(Unit) { refresh() }

    SectionCard("外部程序") {
        if (tool == null) {
            Hint("没找到 gateway.js。启动时加 -Dmai.gateway.path=<路径> 指定位置，重启后这里会出现。")
            return@SectionCard
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    tool.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    status?.detail ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (message.isNotBlank()) {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            OutlinedButton(onClick = { refresh() }) { Text("刷新") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                val result = tool.start()
                message = result.getOrElse { it.message ?: "启动失败" }
                status = tool.status()
            }) { Text("启动") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = {
                val result = tool.stop()
                message = result.getOrElse { it.message ?: "停止失败" }
                status = tool.status()
            }) { Text("停止") }
        }
        if (items.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "最近抓到的请求",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            items.take(6).forEach { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 4.dp)
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private fun kindLabel(kind: Int): String = listOf("头像", "名牌", "称号", "边框", "票券")
    .getOrElse(kind) { "其他" }

private fun localAddresses(): List<String> = runCatching {
    NetworkInterface.getNetworkInterfaces()
        .toList()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .mapNotNull { it.hostAddress }
        .filter { !it.startsWith("169.254") }
        .ifEmpty { listOf("127.0.0.1") }
}.getOrDefault(listOf("127.0.0.1"))
