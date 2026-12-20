package com.sdgb.toolbox.ui.screens

import android.Manifest
import android.content.Context
import android.net.Uri
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.sdgb.toolbox.data.AppStore
import com.sdgb.toolbox.data.LxnsAuthSession
import com.sdgb.toolbox.data.LxnsAuthState
import com.sdgb.toolbox.data.MaiAccount
import com.sdgb.toolbox.data.PcBridgeHolder
import com.sdgb.toolbox.data.PcConfig
import com.sdgb.toolbox.nav.Routes
import com.sdgb.toolbox.theme.GlassSurface
import com.sdgb.toolbox.ui.components.EmptyHint
import com.sdgb.toolbox.ui.components.MaiButton
import com.sdgb.toolbox.ui.components.MaiButtonStyle
import com.sdgb.toolbox.ui.components.MaiIconButton
import com.sdgb.toolbox.ui.components.MaiScaffold
import com.sdgb.toolbox.ui.components.MaiTextField
import com.sdgb.toolbox.ui.components.MaiTopBar
import com.sdgb.toolbox.ui.components.PlaceholderImage
import com.sdgb.toolbox.ui.components.bouncyClickable
import com.sdgb.toolbox.ui.components.rememberMaiSnack
import com.sdgb.toolbox.ui.components.showSnackThen
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/* ──────────────────────────── 屏幕 14b：添加账号（落雪 OAuth） ──────────────────────────── */

/**
 * 添加账号：只走落雪 OAuth 授权，不再提供扫码入口。
 *
 * 电脑端拼授权链接并保管 client_secret；手机端用浏览器打开授权页，
 * 同时在本机 8737 端口等回调，拿到 code 后交给电脑端换令牌、拉全量成绩，
 * 最后把结果写进本地库。全程不需要用户填密码或 token。
 */
@Composable
fun AddAccountScreen(store: AppStore, nav: NavController) {
    val context = LocalContext.current
    val config by store.pcConfig.collectAsState(initial = PcConfig())
    val desktopToken by store.desktopToken.collectAsState(initial = "")
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()
    val authState by LxnsAuthSession.state.collectAsState()
    var nickname by rememberSaveable { mutableStateOf("") }

    val connected = config.baseUrl.isNotBlank() && desktopToken.isNotBlank()
    val busy = authState is LxnsAuthState.Waiting

    // 授权结果由全局会话带回来：界面这期间被系统重建也不影响。
    LaunchedEffect(authState) {
        val data = (authState as? LxnsAuthState.Imported)?.result ?: return@LaunchedEffect
        store.replaceScores(data.scores)
        store.upsertAccount(
            MaiAccount(
                userId = "lxns:" + data.name.ifBlank { System.currentTimeMillis().toString() },
                name = nickname.trim().ifBlank { data.name },
                rating = data.rating,
                iconId = data.iconId,
                plateId = data.plateId,
                refreshToken = data.refreshToken,
                updatedAt = System.currentTimeMillis()
            )
        )
        LxnsAuthSession.consume()
        scope.showSnackThen(snack, "已导入 ${data.scores.size} 条成绩") {
            nav.popBackStack()
        }
    }

    fun runOAuth() {
        if (!connected) return
        LxnsAuthSession.start(context, config.baseUrl, desktopToken)
    }

    val status = when (val s = authState) {
        LxnsAuthState.Idle -> ""
        LxnsAuthState.Waiting -> "已打开落雪授权页，登录并同意后会自动导入"
        is LxnsAuthState.Failed -> s.message
        is LxnsAuthState.Imported -> "导入完成"
    }
    val failed = authState is LxnsAuthState.Failed || !connected

    MaiScaffold(snack = snack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(8.dp))
            MaiTopBar(onBack = { nav.popBackStack() }, title = "添加账号")
            Spacer(Modifier.height(4.dp))
            Text(
                text = "用落雪账号授权一次，成绩直接导入本机。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = "点下面的按钮会用浏览器打开落雪授权页；登录并同意后，成绩自动拉回，" +
                            "不需要在这里输密码。应用密钥只留在电脑端。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(Modifier.height(12.dp))
                    MaiTextField(
                        value = nickname,
                        onValueChange = { nickname = it },
                        label = "账号备注名（可留空）",
                        placeholder = "留空就用落雪里的名字"
                    )

                    Spacer(Modifier.height(16.dp))
                    MaiButton(
                        text = if (busy) "等待授权…" else "用落雪账号登录",
                        icon = Icons.Rounded.Key,
                        style = MaiButtonStyle.Filled,
                        height = 48.dp,
                        enabled = !busy && connected,
                        onClick = { runOAuth() },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (busy) {
                        Spacer(Modifier.height(8.dp))
                        MaiButton(
                            text = "取消等待",
                            style = MaiButtonStyle.Glass,
                            height = 40.dp,
                            onClick = { LxnsAuthSession.cancel() },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (status.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (failed) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    if (!connected) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "当前没有连上电脑端，导入会失败。",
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

/* ──────────────────────────── 屏幕 14c：更新账号 ──────────────────────────── */

/**
 * 更新账号：先挑一个本机账号，再确认身份——现场扫码，或者直接用这个账号
 * 上次识别出来的二维码内容；确认后走落雪 OAuth 把全量成绩重新拉一遍写回该账号。
 */
@Composable
fun UpdateAccountScreen(store: AppStore, nav: NavController) {
    val context = LocalContext.current
    val config by store.pcConfig.collectAsState(initial = PcConfig())
    val desktopToken by store.desktopToken.collectAsState(initial = "")
    val accounts by store.accounts.collectAsState(initial = emptyList())
    val currentId by store.currentAccountId.collectAsState(initial = "")
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()
    val authState by LxnsAuthSession.state.collectAsState()

    var targetId by rememberSaveable { mutableStateOf("") }
    var qrText by rememberSaveable { mutableStateOf("") }
    var hint by rememberSaveable { mutableStateOf("") }
    var hintError by rememberSaveable { mutableStateOf(false) }

    val connected = config.baseUrl.isNotBlank() && desktopToken.isNotBlank()
    val target = accounts.firstOrNull { it.localId == targetId }
        ?: accounts.firstOrNull { it.localId == currentId }
        ?: accounts.firstOrNull()
    val busy = authState is LxnsAuthState.Waiting

    fun applyQr(raw: String) {
        if (raw.isBlank()) return
        qrText = raw
        val digits = raw.filter { it.isDigit() }
        val userId = if (digits.length >= 6) digits.takeLast(11) else ""
        val matched = accounts.firstOrNull { it.accessCode.trim() == raw.trim() }
            ?: accounts.firstOrNull { userId.isNotBlank() && it.userId == userId }
        if (matched != null) {
            targetId = matched.localId
            hint = "已识别到「${matched.name}」的二维码"
            hintError = false
        } else {
            hint = "这个二维码不属于本机已有账号，可以改用「添加账号」"
            hintError = true
        }
    }

    // 相机页扫完把内容塞回来。
    val qrFromCamera = nav.currentBackStackEntry
        ?.savedStateHandle
        ?.getStateFlow("qr_result", "")
        ?.collectAsState(initial = "")

    LaunchedEffect(qrFromCamera?.value) {
        val value = qrFromCamera?.value.orEmpty()
        if (value.isBlank()) return@LaunchedEffect
        nav.currentBackStackEntry?.savedStateHandle?.set("qr_result", "")
        applyQr(value)
    }

    LaunchedEffect(authState) {
        val data = (authState as? LxnsAuthState.Imported)?.result ?: return@LaunchedEffect
        val account = target
        if (account == null) {
            LxnsAuthSession.consume()
            return@LaunchedEffect
        }
        // 扫码走开发者接口时拿到的可能是别人的资料，名字对不上就不写，避免串号
        if (data.source == "scan" &&
            data.name.isNotBlank() &&
            account.name.isNotBlank() &&
            data.name.trim() != account.name.trim()
        ) {
            LxnsAuthSession.consume()
            hint = "扫到的是「${data.name}」，和所选账号「${account.name}」不一致，换一个账号或重新扫码"
            hintError = true
            return@LaunchedEffect
        }
        val fresh = data.scores.isNotEmpty()
        if (fresh) store.replaceScores(data.scores)
        store.upsertAccount(
            account.copy(
                name = data.name.trim().ifBlank { account.name },
                rating = if (data.rating > 0) data.rating else account.rating,
                iconId = if (data.iconId > 0) data.iconId else account.iconId,
                plateId = if (data.plateId > 0) data.plateId else account.plateId,
                refreshToken = data.refreshToken.ifBlank { account.refreshToken },
                updatedAt = System.currentTimeMillis()
            )
        )
        LxnsAuthSession.consume()
        val message = if (fresh) {
            "已更新 ${account.name}：${data.scores.size} 条成绩"
        } else {
            "已更新 ${account.name} 的资料（这次没拿到成绩）"
        }
        scope.showSnackThen(snack, message) {
            nav.popBackStack()
        }
    }

    val sessionText = when (val s = authState) {
        LxnsAuthState.Idle -> ""
        LxnsAuthState.Waiting -> "正在向落雪拉取最新数据…"
        is LxnsAuthState.Failed -> s.message
        is LxnsAuthState.Imported -> "更新完成"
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
            MaiTopBar(onBack = { nav.popBackStack() }, title = "更新账号")
            Spacer(Modifier.height(4.dp))
            Text(
                text = "先选要更新的账号，再扫码确认身份；确认后直接向落雪拉最新资料和成绩，不会再打开授权页。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            if (accounts.isEmpty()) {
                EmptyHint(
                    icon = Icons.Rounded.Person,
                    title = "还没有账号",
                    body = "先去「添加账号」用落雪授权导入一个",
                    action = {
                        MaiButton(
                            text = "去添加",
                            icon = Icons.Rounded.Add,
                            style = MaiButtonStyle.Filled,
                            onClick = { nav.navigate(Routes.ADD_ACCOUNT) }
                        )
                    }
                )
            }

            if (accounts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    accounts.forEach { account ->
                        MaiButton(
                            text = if (account.localId == target?.localId) {
                                "${account.name}（已选）"
                            } else {
                                account.name
                            },
                            icon = Icons.Rounded.Person,
                            style = if (account.localId == target?.localId) {
                                MaiButtonStyle.Filled
                            } else {
                                MaiButtonStyle.Glass
                            },
                            enabled = !busy,
                            onClick = {
                                targetId = account.localId
                                qrText = ""
                                hint = ""
                                hintError = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = "识别方式",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(10.dp))
                        MaiButton(
                            text = "扫码识别",
                            icon = Icons.Rounded.QrCodeScanner,
                            style = MaiButtonStyle.Tonal,
                            height = 44.dp,
                            enabled = !busy,
                            onClick = { nav.navigate(Routes.CAMERA) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        MaiButton(
                            text = "用上次识别的内容",
                            icon = Icons.Rounded.Key,
                            style = MaiButtonStyle.Glass,
                            height = 44.dp,
                            enabled = !busy && target?.accessCode?.isNotBlank() == true,
                            onClick = { applyQr(target?.accessCode.orEmpty()) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (target?.accessCode.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "这个账号还没有保存过二维码内容，只能用扫码识别。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (qrText.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "已识别：" + qrText.take(48) + if (qrText.length > 48) "…" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                MaiButton(
                    text = if (busy) "正在更新…" else "开始更新",
                    icon = Icons.Rounded.Refresh,
                    style = MaiButtonStyle.Filled,
                    height = 48.dp,
                    enabled = !busy && connected,
                    onClick = {
                        when {
                            target == null -> {
                                hint = "先选一个要更新的账号"
                                hintError = true
                            }

                            qrText.isBlank() -> {
                                hint = "先扫码识别，或用该账号上次识别的内容"
                                hintError = true
                            }

                            hintError -> {
                                hint = "这个二维码不属于本机已有账号，先换一个账号，或去「添加账号」"
                            }

                            else -> {
                                hint = ""
                                hintError = false
                                LxnsAuthSession.update(
                                    config.baseUrl,
                                    desktopToken,
                                    qrText,
                                    target.refreshToken
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (busy) {
                    Spacer(Modifier.height(8.dp))
                    MaiButton(
                        text = "取消等待",
                        style = MaiButtonStyle.Glass,
                        height = 40.dp,
                        onClick = { LxnsAuthSession.cancel() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (hint.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hintError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                if (sessionText.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = sessionText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (authState is LxnsAuthState.Failed) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                if (!connected) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "当前没有连上电脑端，更新会失败。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ──────────────────────────── 屏幕 15：更换账号 ──────────────────────────── */

@Composable
fun AccountSwitchScreen(store: AppStore, nav: NavController) {
    val accounts by store.accounts.collectAsState(initial = emptyList())
    val currentId by store.currentAccountId.collectAsState(initial = "")
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()
    var pendingDelete by remember { mutableStateOf<MaiAccount?>(null) }

    MaiScaffold(snack = snack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            MaiTopBar(onBack = { nav.popBackStack() }, title = "更换账号")
            Spacer(Modifier.height(8.dp))

            if (accounts.isEmpty()) {
                EmptyHint(
                    icon = Icons.Rounded.Person,
                    title = "还没有账号",
                    body = "先去「添加账号」用落雪授权导入一个",
                    action = {
                        MaiButton(
                            text = "去添加",
                            icon = Icons.Rounded.Add,
                            style = MaiButtonStyle.Filled,
                            onClick = { nav.navigate(Routes.ADD_ACCOUNT) }
                        )
                    }
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    accounts.forEach { account ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MaiButton(
                                text = if (account.localId == currentId) {
                                    "${account.name}（当前）"
                                } else {
                                    account.name
                                },
                                icon = Icons.Rounded.Person,
                                style = if (account.localId == currentId) {
                                    MaiButtonStyle.Filled
                                } else {
                                    MaiButtonStyle.Glass
                                },
                                onClick = {
                                    scope.launch {
                                        store.setCurrentAccount(account.localId)
                                        scope.showSnackThen(snack, "已切换到 ${account.name}") {
                                            nav.popBackStack()
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            MaiIconButton(
                                icon = Icons.Rounded.Delete,
                                contentDescription = "删除账号",
                                size = 40.dp,
                                style = MaiButtonStyle.Outline,
                                tint = MaterialTheme.colorScheme.error,
                                onClick = { pendingDelete = account }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                MaiButton(
                    text = "添加账号",
                    icon = Icons.Rounded.Add,
                    style = MaiButtonStyle.Tonal,
                    onClick = { nav.navigate(Routes.ADD_ACCOUNT) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    pendingDelete?.let { account ->
        androidx.compose.material3.AlertDialog(
            shape = RoundedCornerShape(28.dp),
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除账号") },
            text = { Text("删除「${account.name}」后本机不再保留它的资料，确定继续吗？") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    scope.launch {
                        store.removeAccount(account.localId)
                        snack.host.showSnackbar("已删除 ${account.name}")
                    }
                    pendingDelete = null
                }) { Text("删除") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            }
        )
    }
}

/* ──────────────────────────── 屏幕 16：相机扫码 ──────────────────────────── */

@Composable
fun CameraScreen(nav: NavController) {
    val context = LocalContext.current
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(hasCameraPermission(context)) }
    var galleryMode by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { ok -> granted = ok }

    LaunchedEffect(Unit) {
        if (!granted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val value = scanFromUri(context, uri)
            if (value == null) {
                snack.host.showSnackbar("图片里没有识别到二维码")
            } else {
                found = value
            }
        }
        galleryMode = false
    }

    LaunchedEffect(found) {
        val value = found
        if (value != null) {
            nav.previousBackStackEntry?.savedStateHandle?.set("qr_result", value)
            nav.popBackStack()
        }
    }

    MaiScaffold(snack = snack) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.inverseSurface)
        ) {
            if (granted) {
                CameraPreview(
                    onCode = { value -> found = value },
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(20.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.inverseSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.inverseOnSurface,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "需要相机权限才能扫码",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.inverseOnSurface
                        )
                        Spacer(Modifier.height(16.dp))
                        MaiButton(
                            text = "授予权限",
                            style = MaiButtonStyle.Filled,
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                MaiTopBar(onBack = { nav.popBackStack() })
                Spacer(Modifier.weight(1f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MaiIconButton(
                        icon = Icons.Rounded.PhotoLibrary,
                        contentDescription = "从相册选择",
                        style = MaiButtonStyle.Glass,
                        active = galleryMode,
                        onClick = {
                            galleryMode = !galleryMode
                            galleryLauncher.launch("image/*")
                        }
                    )
                    Spacer(Modifier.weight(1f))
                    GlassSurface(corner = 20.dp, fillAlpha = 0.55f) {
                        Text(
                            text = "对准舞萌账号二维码",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraPreview(onCode: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scanner = remember { BarcodeScanning.getClient() }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val providerRef = remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var handled by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            providerRef.value?.unbindAll()
            providerRef.value = null
            scanner.close()
            executor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )

    LaunchedEffect(Unit) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            providerRef.value = provider
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val analysis = ImageAnalysis.Builder()
                .setTargetResolution(Size(1280, 720))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor) { proxy ->
                val media = proxy.image
                if (media == null) {
                    proxy.close()
                    return@setAnalyzer
                }
                val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                scanner.process(image)
                    .addOnSuccessListener { codes ->
                        if (!handled) {
                            codes.firstOrNull()?.rawValue?.let { value ->
                                handled = true
                                onCode(value)
                            }
                        }
                    }
                    .addOnCompleteListener { proxy.close() }
            }
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            }
        }, ContextCompat.getMainExecutor(context))
    }
}

private fun hasCameraPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

private suspend fun scanFromUri(context: Context, uri: Uri): String? =
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val scanner = BarcodeScanning.getClient()
        val image = InputImage.fromFilePath(context, uri)
        try {
            val codes = com.google.android.gms.tasks.Tasks.await(scanner.process(image))
            codes.firstOrNull()?.rawValue
        } catch (t: Throwable) {
            null
        } finally {
            scanner.close()
        }
    }
