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
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.sdgb.toolbox.data.MaiAccount
import com.sdgb.toolbox.data.PcBridgeHolder
import com.sdgb.toolbox.data.PcConfig
import com.sdgb.toolbox.nav.Routes
import com.sdgb.toolbox.theme.GlassSurface
import com.sdgb.toolbox.ui.components.ConnectedButtons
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

/* ──────────────────────────── 屏幕 14b：从查分器导入账号 ──────────────────────────── */

/**
 * 更新 / 添加账号：直接套用查分器，不再自己申请账号去网关取数。
 *
 * - 水鱼：公开查询，填用户名（一般是 QQ 号）就能拉全部成绩。
 * - 落雪：要个人 API token，用户在落雪网站「个人 API」生成后填一次。
 *
 * 两家的成绩都由电脑端代理请求，手机端只负责把结果写进本地库。
 */
@Composable
fun ImportAccountScreen(store: AppStore, nav: NavController) {
    val config by store.pcConfig.collectAsState(initial = PcConfig())
    val desktopToken by store.desktopToken.collectAsState(initial = "")
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()
    var source by remember { mutableIntStateOf(0) }
    var dfUser by remember { mutableStateOf("") }
    var lxnsToken by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    val connected = config.baseUrl.isNotBlank() && desktopToken.isNotBlank()

    fun runImport() {
        if (busy) return
        if (!connected) {
            status = "先连接电脑端，成绩由电脑端去查分器取"
            failed = true
            return
        }
        val key = if (source == 0) dfUser.trim() else lxnsToken.trim()
        if (key.isBlank()) {
            status = if (source == 0) "请填水鱼用户名（QQ 号）" else "请填落雪个人 API token"
            failed = true
            return
        }
        busy = true
        failed = false
        status = "正在从查分器拉成绩，成绩多的账号要等十几秒…"
        scope.launch {
            val result = if (source == 0) {
                PcBridgeHolder.client.importFromDivingFish(config.baseUrl, desktopToken, key)
            } else {
                PcBridgeHolder.client.importFromLxns(config.baseUrl, desktopToken, key)
            }
            busy = false
            result.fold(
                onSuccess = { data ->
                    if (data.scores.isEmpty()) {
                        failed = true
                        status = "查分器里没有成绩，检查用户名是不是填错了"
                    } else {
                        store.replaceScores(data.scores)
                        val name = nickname.trim().ifBlank { data.name.ifBlank { key } }
                        store.upsertAccount(
                            MaiAccount(
                                userId = (if (source == 0) "divingfish:" else "lxns:") + key,
                                name = name,
                                rating = data.rating,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                        scope.showSnackThen(snack, "已导入 ${data.scores.size} 条成绩") {
                            nav.popBackStack()
                        }
                    }
                },
                onFailure = {
                    failed = true
                    status = it.message ?: "导入失败"
                }
            )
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
            MaiTopBar(onBack = { nav.popBackStack() }, title = "更新 / 添加账号")
            Spacer(Modifier.height(4.dp))
            Text(
                text = "从查分器直接拉成绩，不用再扫码。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            ConnectedButtons(
                items = listOf(
                    "水鱼" to { source = 0 },
                    "落雪" to { source = 1 }
                ),
                style = MaiButtonStyle.Tonal,
                height = 44.dp
            )

            Spacer(Modifier.height(12.dp))

            GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
                Column(Modifier.padding(16.dp)) {
                    if (source == 0) {
                        MaiTextField(
                            value = dfUser,
                            onValueChange = { dfUser = it },
                            label = "水鱼用户名",
                            placeholder = "一般就是 QQ 号",
                            leadingIcon = Icons.Rounded.Person
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "水鱼查分器是公开查询：填用户名就能拉到全部成绩，不需要密码。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        MaiTextField(
                            value = lxnsToken,
                            onValueChange = { lxnsToken = it },
                            label = "落雪个人 API Token",
                            placeholder = "在落雪网站「个人 API」里生成",
                            leadingIcon = Icons.Rounded.Key
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "登录 maimai.lxns.net → 个人 API → 生成 token，粘贴到这里即可。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    MaiTextField(
                        value = nickname,
                        onValueChange = { nickname = it },
                        label = "账号备注名（可留空）",
                        placeholder = "留空就用查分器里的名字"
                    )

                    Spacer(Modifier.height(16.dp))
                    MaiButton(
                        text = if (busy) "正在导入…" else "开始导入",
                        icon = Icons.Rounded.CloudDownload,
                        style = MaiButtonStyle.Filled,
                        height = 48.dp,
                        enabled = !busy,
                        onClick = { runImport() },
                        modifier = Modifier.fillMaxWidth()
                    )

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

            Spacer(Modifier.height(12.dp))
            MaiButton(
                text = "没有查分器账号，改用扫码添加",
                icon = Icons.Rounded.QrCodeScanner,
                style = MaiButtonStyle.Glass,
                height = 48.dp,
                onClick = { nav.navigate(Routes.SCAN_ADD) },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ──────────────────────────── 屏幕 14：扫码 / 添加账号 ──────────────────────────── */

@Composable
fun ScanAddScreen(store: AppStore, nav: NavController) {
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()
    val qrFromCamera = nav.currentBackStackEntry
        ?.savedStateHandle
        ?.getStateFlow("qr_result", "")
        ?.collectAsState(initial = "")
    var qrText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("等待扫码或粘贴二维码内容") }

    LaunchedEffect(qrFromCamera?.value) {
        val value = qrFromCamera?.value.orEmpty()
        if (value.isNotBlank()) {
            qrText = value
            status = "已从相机读取二维码内容"
            nav.currentBackStackEntry?.savedStateHandle?.set("qr_result", "")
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
            MaiTopBar(onBack = { nav.popBackStack() })
            Spacer(Modifier.height(8.dp))

            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(476.dp),
                corner = 28.dp,
                fillAlpha = 0.55f
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MaiTextField(
                        value = qrText,
                        onValueChange = {
                            qrText = it
                            status = "已手动输入二维码内容"
                        },
                        label = "二维码扫描结果",
                        leadingIcon = Icons.Rounded.Search
                    )

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.weight(1f))

                    MaiButton(
                        text = "扫码 / 上传图片",
                        icon = Icons.Rounded.QrCodeScanner,
                        style = MaiButtonStyle.Tonal,
                        onClick = { nav.navigate(Routes.CAMERA) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.weight(1f))

                    MaiButton(
                        text = "更新 / 添加",
                        icon = Icons.Rounded.Add,
                        style = MaiButtonStyle.Filled,
                        onClick = {
                            val parsed = parseAccount(qrText)
                            if (parsed == null) {
                                scope.launch {
                                    snack.host.showSnackbar("二维码内容无法识别，请重新扫描")
                                }
                            } else {
                                scope.launch {
                                    store.upsertAccount(parsed)
                                    scope.showSnackThen(snack, "已保存账号 ${parsed.name}") {
                                        nav.popBackStack()
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 从二维码文本里解析出账号。舞萌二维码里包含一串数字 ID。 */
private fun parseAccount(raw: String): MaiAccount? {
    val text = raw.trim()
    if (text.isBlank()) return null
    val digits = text.filter { it.isDigit() }
    if (digits.length < 6) return null
    return MaiAccount(
        userId = digits.takeLast(11),
        name = "舞萌账号 ${digits.takeLast(4)}",
        accessCode = text
    )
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
                    icon = Icons.Rounded.QrCodeScanner,
                    title = "还没有账号",
                    body = "先去扫码添加一个舞萌账号",
                    action = {
                        MaiButton(
                            text = "去添加",
                            icon = Icons.Rounded.Add,
                            style = MaiButtonStyle.Filled,
                            onClick = { nav.navigate(Routes.SCAN_ADD) }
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
                    text = "更新 / 添加账号",
                    icon = Icons.Rounded.Add,
                    style = MaiButtonStyle.Tonal,
                    onClick = { nav.navigate(Routes.IMPORT) },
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
