package com.sdgb.toolbox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.sdgb.toolbox.data.AppStore
import com.sdgb.toolbox.data.MaiAccount
import com.sdgb.toolbox.data.PcBridgeHolder
import com.sdgb.toolbox.data.PcClient
import com.sdgb.toolbox.data.PcConfig
import com.sdgb.toolbox.data.ToolSnapshot
import com.sdgb.toolbox.data.normalizeServerUrl
import com.sdgb.toolbox.nav.Routes
import com.sdgb.toolbox.theme.GlassSurface
import com.sdgb.toolbox.ui.components.EmptyHint
import com.sdgb.toolbox.ui.components.MaiButton
import com.sdgb.toolbox.ui.components.MaiButtonStyle
import com.sdgb.toolbox.ui.components.MaiScaffold
import com.sdgb.toolbox.ui.components.MaiSnack
import com.sdgb.toolbox.ui.components.MaiTextField
import com.sdgb.toolbox.ui.components.MaiTopBar
import com.sdgb.toolbox.ui.components.QrCodeImage
import com.sdgb.toolbox.ui.components.bouncyClickable
import com.sdgb.toolbox.ui.components.rememberMaiSnack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val THEME_SEEDS = listOf(
    "#6750A4", "#0062A3", "#00696D", "#3F6B3A",
    "#8B5000", "#984061", "#7C4DFF", "#B3261E"
)

/** 我的页：账号卡（服务器地址、登录状态、同步、退出）。 */
@Composable
fun DesktopConnectionCard(
    store: AppStore,
    nav: NavController,
    snack: MaiSnack,
    scope: CoroutineScope
) {
    val config by store.pcConfig.collectAsState(initial = PcConfig())
    val token by store.desktopToken.collectAsState(initial = "")
    val userName by store.desktopUser.collectAsState(initial = "")
    var busy by remember { mutableStateOf(false) }

    GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "账号",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (token.isNotBlank()) "已登录" else "未登录",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (token.isNotBlank()) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (token.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = userName.ifBlank { "已登录" },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "已连接电脑端",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(12.dp))
            if (token.isBlank()) {
                MaiButton(
                    text = "登录 / 注册",
                    icon = Icons.Rounded.Person,
                    style = MaiButtonStyle.Filled,
                    height = 48.dp,
                    onClick = { nav.navigate(Routes.LOGIN) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MaiButton(
                        text = "同步数据",
                        icon = Icons.Rounded.Refresh,
                        style = MaiButtonStyle.Tonal,
                        height = 48.dp,
                        enabled = !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                val accounts = store.accounts.first()
                                val current = accounts.firstOrNull() ?: MaiAccount(
                                    userId = "",
                                    name = "未命名账号"
                                )
                                val scores = store.scores.first()
                                val favorites = store.favorites.first()
                                val client = PcBridgeHolder.client
                                accounts.forEach { client.pushAccount(config.baseUrl, token, it) }
                                val scoresResult =
                                    client.pushScores(config.baseUrl, token, current.name, scores)
                                val favResult =
                                    client.pushFavorites(config.baseUrl, token, current.name, favorites)
                                busy = false
                                val ok = scoresResult.isSuccess && favResult.isSuccess
                                snack.host.showSnackbar(
                                    if (ok) "已上传 ${accounts.size} 个账号、${scores.size} 条成绩、${favorites.size} 件收藏品"
                                    else (scoresResult.exceptionOrNull()
                                        ?: favResult.exceptionOrNull())?.message ?: "同步失败"
                                )
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    MaiButton(
                        text = "退出登录",
                        icon = Icons.Rounded.Logout,
                        style = MaiButtonStyle.Outline,
                        height = 48.dp,
                        enabled = !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                PcBridgeHolder.client.logout(config.baseUrl, token)
                                store.setDesktopToken("")
                                store.setDesktopUser("")
                                store.savePcConfig(config.copy(token = ""))
                                busy = false
                                snack.host.showSnackbar("已退出登录")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "手机与电脑不需要连线，走网络即可；电脑端用内网穿透把这台机器暴露到外网。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 我的页：外观卡，改完立即推给电脑端。 */
@Composable
fun AppearanceCard(store: AppStore, snack: MaiSnack, scope: CoroutineScope) {
    val mode by store.themeMode.collectAsState(initial = "system")
    val seed by store.themeSeed.collectAsState(initial = "#6750A4")
    val config by store.pcConfig.collectAsState(initial = PcConfig())
    val token by store.desktopToken.collectAsState(initial = "")
    var hex by remember(seed) { mutableStateOf(seed) }

    fun apply(nextMode: String, nextSeed: String) {
        scope.launch {
            store.setThemeSetting(nextMode, nextSeed)
            if (token.isNotBlank() && config.baseUrl.isNotBlank()) {
                PcBridgeHolder.client.pushTheme(config.baseUrl, token, nextMode, nextSeed)
            }
            snack.host.showSnackbar("外观已保存并同步到电脑端")
        }
    }

    GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Palette,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "外观（同步到电脑端）",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "手机与电脑端共用同一套配色，改完立即生效；已登录时会同时推给电脑端。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { pair ->
                    val active = mode == pair.first
                    MaiButton(
                        text = pair.second,
                        style = if (active) MaiButtonStyle.Filled else MaiButtonStyle.Outline,
                        height = 40.dp,
                        onClick = { apply(pair.first, seed) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "配色种子",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                THEME_SEEDS.forEach { item ->
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(parseHex(item))
                            .bouncyClickable { apply(mode, item) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (item.equals(seed, ignoreCase = true)) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                MaiTextField(
                    value = hex,
                    onValueChange = { hex = it.take(9) },
                    label = "自定义 HEX",
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                MaiButton(
                    text = "应用",
                    style = MaiButtonStyle.Tonal,
                    height = 56.dp,
                    onClick = {
                        val value = if (hex.startsWith("#")) hex else "#$hex"
                        apply(mode, value)
                    }
                )
            }
        }
    }
}

/** 妙妙小工具 → 账号更改。 */
@Composable
fun AccountChangeScreen(store: AppStore, nav: NavController) {
    val accounts by store.accounts.collectAsState(initial = emptyList())
    val currentId by store.currentAccountId.collectAsState(initial = "")
    val config by store.pcConfig.collectAsState(initial = PcConfig())
    val token by store.desktopToken.collectAsState(initial = "")
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var gateway by remember { mutableStateOf<ToolSnapshot?>(null) }
    val client = PcBridgeHolder.client

    LaunchedEffect(config.baseUrl, token) {
        if (token.isNotBlank() && config.baseUrl.isNotBlank()) {
            gateway = client.gatewayStatus(config.baseUrl, token).getOrNull()
        }
    }

    /** 从网关抓包里读这个账号的详情；userId 为空时让网关自己找最新一条。 */
    suspend fun refreshFromGateway(account: MaiAccount?): String {
        if (token.isBlank() || config.baseUrl.isBlank()) return "先连上电脑端再读取"
        val result = client.gatewayProfile(config.baseUrl, token, account?.userId.orEmpty())
        return result.fold(
            onSuccess = { fetched ->
                val merged = fetched.copy(
                    localId = account?.localId?.takeIf { it.isNotBlank() } ?: fetched.localId,
                    name = fetched.name.ifBlank { account?.name.orEmpty() },
                    userId = fetched.userId.ifBlank { account?.userId.orEmpty() }
                )
                store.upsertAccount(merged)
                "网关已更新：${merged.name} R${merged.rating}・游玩 ${merged.playCount}"
            },
            onFailure = { "网关读取失败：${it.message}" }
        )
    }

    var chimeCode by remember { mutableStateOf("") }
    var chimeName by remember { mutableStateOf("") }
    var deadline by remember { mutableStateOf(0L) }
    var remainSeconds by remember { mutableLongStateOf(0L) }
    var expired by remember { mutableStateOf(false) }

    /** 让电脑端生成二维码：机台摄像头扫码后由网关兑换成这个账号。 */
    suspend fun newQr() {
        if (busy) return
        if (token.isBlank() || config.baseUrl.isBlank()) {
            snack.host.showSnackbar("先连上电脑端再生成二维码")
            return
        }
        val current = accounts.firstOrNull { it.localId == currentId } ?: accounts.firstOrNull()
        busy = true
        val result = client.chimeQr(config.baseUrl, token, current?.localId.orEmpty())
        busy = false
        result.fold(
            onSuccess = { qr ->
                chimeCode = qr.code
                chimeName = qr.name
                expired = false
                deadline = if (qr.expiresAt > 0L) {
                    qr.expiresAt
                } else {
                    System.currentTimeMillis() + qr.ttlSeconds * 1000L
                }
            },
            onFailure = { e ->
                chimeCode = ""
                deadline = 0L
                snack.host.showSnackbar("生成二维码失败：${e.message}")
            }
        )
    }

    // 15 分钟倒计时；到点清掉二维码并提示重新生成
    LaunchedEffect(deadline) {
        if (deadline <= 0L) {
            remainSeconds = 0L
            return@LaunchedEffect
        }
        while (true) {
            val left = deadline - System.currentTimeMillis()
            remainSeconds = (left / 1000).coerceAtLeast(0L)
            if (left <= 0L) {
                chimeCode = ""
                deadline = 0L
                expired = true
                snack.host.showSnackbar("二维码已过期，请重新生成")
                break
            }
            delay(1000)
        }
    }

    MaiScaffold(snack = snack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(8.dp))
            MaiTopBar(onBack = { nav.popBackStack() }, title = "账号更改")
            Spacer(Modifier.height(8.dp))

            if (accounts.isEmpty()) {
                EmptyHint(
                    icon = Icons.Rounded.Person,
                    title = "还没有账号",
                    body = "先在首页用落雪授权添加一个账号，再回来切换",
                    action = {
                        MaiButton(
                            text = "去添加",
                            icon = Icons.Rounded.Person,
                            style = MaiButtonStyle.Filled,
                            onClick = { nav.navigate(Routes.ADD_ACCOUNT) }
                        )
                    }
                )
            } else {
                accounts.forEach { account ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MaiButton(
                            text = if (account.localId == currentId) {
                                "${account.name}（当前）"
                            } else {
                                account.name
                            },
                            icon = Icons.Rounded.Person,
                            style = if (account.localId == currentId) MaiButtonStyle.Filled
                            else MaiButtonStyle.Glass,
                            enabled = !busy,
                            onClick = {
                                busy = true
                                scope.launch {
                                    store.setCurrentAccount(account.localId)
                                    var message = "已在本机切换为 ${account.name}"
                                    if (token.isNotBlank() && config.baseUrl.isNotBlank()) {
                                        client.pushAccount(config.baseUrl, token, account)
                                        val result = client.sendCommand(
                                            config.baseUrl,
                                            token,
                                            "switch_account",
                                            account.localId
                                        )
                                        message = result.fold(
                                            onSuccess = { "已下发「账号更改」指令：${account.name}" },
                                            onFailure = { "本机已切换，但指令下发失败：${it.message}" }
                                        )
                                    }
                                    busy = false
                                    snack.host.showSnackbar(message)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        IconButton(
                            enabled = !busy && token.isNotBlank(),
                            onClick = {
                                busy = true
                                scope.launch {
                                    val message = refreshFromGateway(account)
                                    busy = false
                                    snack.host.showSnackbar(message)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "从网关刷新 ${account.name}",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                Spacer(Modifier.height(8.dp))
                MaiButton(
                    text = when {
                        busy -> "生成中…"
                        chimeCode.isNotBlank() -> "重新生成二维码"
                        else -> "生成登号二维码（15 分钟有效）"
                    },
                    icon = Icons.Rounded.QrCodeScanner,
                    style = MaiButtonStyle.Filled,
                    enabled = !busy && token.isNotBlank() && config.baseUrl.isNotBlank(),
                    onClick = { scope.launch { newQr() } },
                    modifier = Modifier.fillMaxWidth()
                )
                if (chimeCode.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            QrCodeImage(chimeCode)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = if (chimeName.isBlank()) {
                                    "让机台摄像头对准二维码"
                                } else {
                                    "机台扫码登录：$chimeName"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "剩余 %d:%02d".format(remainSeconds / 60, remainSeconds % 60),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                } else if (expired) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "二维码已过期，点上面的按钮重新生成",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(Modifier.height(8.dp))
                MaiButton(
                    text = "从网关读取当前账号详情",
                    icon = Icons.Rounded.Refresh,
                    style = MaiButtonStyle.Tonal,
                    enabled = !busy && token.isNotBlank(),
                    onClick = {
                        busy = true
                        scope.launch {
                            val current = accounts.firstOrNull { it.localId == currentId }
                                ?: accounts.firstOrNull()
                            val message = refreshFromGateway(current)
                            busy = false
                            snack.host.showSnackbar(message)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))
                Text(
                    text = when {
                        gateway == null -> "网关状态：未查询（连上电脑端后自动刷新）"
                        gateway!!.configured && gateway!!.running -> "网关状态：运行中，可直接读取抓包"
                        gateway!!.configured -> "网关状态：未运行，先在电脑端启动 Mai Gateway"
                        else -> "网关状态：没找到 gateway.js"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(16.dp))
            GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = "工作方式",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "扫码登号：点「生成登号二维码」后，把手机屏幕对准机台扫码器即可用当前账号登录；" +
                            "二维码 15 分钟有效，超时会提示重新生成。账号详情从网关抓包里读取。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (token.isBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "当前未登录，指令只会保存在本机。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun parseHex(hex: String): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex))
}.getOrDefault(Color(0xFF6750A4))

/**
 * 我的页：外部程序（只读）。
 *
 * 只显示电脑端那个程序在不在跑，不提供启停，也不读它抓到的内容。
 */
@Composable
fun RemoteToolsCard(store: AppStore, snack: MaiSnack, scope: CoroutineScope) {
    val config by store.pcConfig.collectAsState(initial = PcConfig())
    val token by store.desktopToken.collectAsState(initial = "")
    var snapshot by remember { mutableStateOf<ToolSnapshot?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val client = remember { PcClient() }

    suspend fun load() {
        if (config.baseUrl.isBlank() || token.isBlank()) return
        busy = true
        client.toolStatus(config.baseUrl, token)
            .onSuccess { snapshot = it; error = "" }
            .onFailure { error = it.message ?: "读取失败" }
        busy = false
    }

    LaunchedEffect(config.baseUrl, token) { load() }

    GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Extension,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "外部程序",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = { scope.launch { load() } },
                    enabled = !busy && token.isNotBlank()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            val current = snapshot
            when {
                token.isBlank() -> Text(
                    text = "登录电脑端后可查看",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                error.isNotBlank() -> Text(
                    text = error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                current == null -> Text(
                    text = if (busy) "读取中…" else "尚未读取",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                !current.configured -> Text(
                    text = "电脑端还没有配置外部程序",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(
                                if (current.running) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline
                            )
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = current.name.ifBlank { "外部程序" },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = current.detail.ifBlank {
                                if (current.running) "运行中" else "已停止"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = "只读视图，启停请在电脑端「外部程序」卡片操作",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
