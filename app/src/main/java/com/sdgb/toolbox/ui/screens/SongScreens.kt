package com.sdgb.toolbox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.sdgb.toolbox.data.AppStore
import com.sdgb.toolbox.data.CatalogSong
import com.sdgb.toolbox.data.DIFFICULTY_NAMES
import com.sdgb.toolbox.data.PcBridgeHolder
import com.sdgb.toolbox.data.PcConfig
import com.sdgb.toolbox.data.SongCatalogRepository
import com.sdgb.toolbox.data.SongInfo
import com.sdgb.toolbox.data.SongScore
import com.sdgb.toolbox.data.diffLetter
import com.sdgb.toolbox.data.diffName
import com.sdgb.toolbox.data.normalizeServerUrl
import com.sdgb.toolbox.nav.Routes
import com.sdgb.toolbox.theme.GlassSurface
import com.sdgb.toolbox.ui.components.MaiButton
import com.sdgb.toolbox.ui.components.MaiButtonStyle
import com.sdgb.toolbox.ui.components.MaiDropdown
import com.sdgb.toolbox.ui.components.MaiScaffold
import com.sdgb.toolbox.ui.components.MaiTopBar
import com.sdgb.toolbox.ui.components.IdChip
import com.sdgb.toolbox.ui.components.EmptyHint
import com.sdgb.toolbox.ui.components.PlaceholderImage
import com.sdgb.toolbox.ui.components.SectionLabel
import com.sdgb.toolbox.ui.components.bouncyClickable
import com.sdgb.toolbox.ui.components.rememberMaiSnack
import kotlinx.coroutines.launch

private val RENDER_ALGOS = listOf("B50(B35+B15)", "B50(B50)", "PC50", "FC50", "AP50")

/* ──────────────────────────── 屏幕 5：成绩渲染 ──────────────────────────── */

@Composable
fun RenderScreen(store: AppStore, nav: NavController) {
    val accounts by store.accounts.collectAsState(initial = emptyList())
    val currentId by store.currentAccountId.collectAsState(initial = "")
    val savedAlgo by store.renderAlgorithm.collectAsState(initial = RENDER_ALGOS.first())
    var algoIndex by remember(savedAlgo) { mutableIntStateOf(RENDER_ALGOS.indexOf(savedAlgo).coerceAtLeast(0)) }
    val accountIndex = accounts.indexOfFirst { it.localId == currentId }.coerceAtLeast(0)
    val account = accounts.getOrNull(accountIndex)
    val scope = rememberCoroutineScope()
    val snack = rememberMaiSnack()

    MaiScaffold(snack = snack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(8.dp))
            MaiTopBar(
                onBack = { nav.popBackStack() },
                buttonStyle = MaiButtonStyle.Filled,
                buttonSize = 60.dp
            )
            Spacer(Modifier.height(8.dp))

            if (accounts.isEmpty()) {
                MaiDropdown(
                    label = "账号",
                    options = listOf("暂无账号"),
                    selectedIndex = 0,
                    onSelect = {},
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                MaiDropdown(
                    label = "账号",
                    options = accounts.map { it.name },
                    selectedIndex = accountIndex,
                    onSelect = { index ->
                        scope.launch { store.setCurrentAccount(accounts[index].localId) }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(12.dp))

            MaiDropdown(
                label = "渲染算法",
                options = RENDER_ALGOS,
                selectedIndex = algoIndex,
                onSelect = { index ->
                    algoIndex = index
                    scope.launch {
                        store.setRenderAlgorithm(RENDER_ALGOS[index])
                        snack.host.showSnackbar("已切换为 ${RENDER_ALGOS[index]}")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(16.dp))

            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(580.dp),
                corner = 20.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "成绩渲染图",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${account?.name ?: "未绑定账号"} · ${RENDER_ALGOS[algoIndex]}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    PlaceholderImage(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        corner = 16.dp,
                        icon = Icons.Rounded.MusicNote,
                        label = "渲染结果占位"
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        MaiButton(
                            text = "保存图片",
                            icon = Icons.Rounded.Add,
                            style = MaiButtonStyle.Tonal,
                            height = 48.dp,
                            onClick = {
                                scope.launch { snack.host.showSnackbar("渲染图生成后会保存到相册") }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        MaiButton(
                            text = "重新渲染",
                            icon = Icons.Rounded.Refresh,
                            style = MaiButtonStyle.Filled,
                            height = 48.dp,
                            onClick = {
                                scope.launch { snack.host.showSnackbar("已重新渲染 ${RENDER_ALGOS[algoIndex]}") }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ──────────────────────────── 屏幕 7：歌曲详情 ──────────────────────────── */

@Composable
fun SongDetailScreen(store: AppStore, nav: NavController, songId: Int) {
    val scores by store.scores.collectAsState(initial = emptyList())
    val songScores = remember(scores, songId) { scores.filter { it.musicId == songId } }
    val name = songScores.firstOrNull()?.name ?: "未知曲目"
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()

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
                    .height(296.dp),
                corner = 28.dp,
                fillAlpha = 0.55f
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlaceholderImage(
                            modifier = Modifier.size(128.dp),
                            corner = 20.dp,
                            icon = Icons.Rounded.MusicNote
                        )
                        Spacer(Modifier.width(16.dp))
                        Text(
                            text = name,
                            fontSize = 28.sp,
                            lineHeight = 36.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "歌手信息 · 待电脑端同步",
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "BPM",
                            fontSize = 22.sp,
                            lineHeight = 28.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "—",
                            fontSize = 22.sp,
                            lineHeight = 28.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "出自舞萌 · 待电脑端同步",
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Start
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            DIFFICULTY_NAMES.forEachIndexed { level, label ->
                val score = songScores.firstOrNull { it.level == level }
                MaiButton(
                    text = if (score != null) "$label · ${score.achievementText}" else label,
                    icon = Icons.Rounded.Add,
                    style = MaiButtonStyle.Glass,
                    onClick = { nav.navigate(Routes.diff(songId, level)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
            }

            SectionLabel("小提示")
            Text(
                text = "点击难度可以查看该难度的详细成绩，并确认谱面。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(4.dp)
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/* ──────────────────────────── 屏幕 8-12：难度详情 ──────────────────────────── */

@Composable
fun DifficultyScreen(store: AppStore, nav: NavController, songId: Int, level: Int) {
    val scores by store.scores.collectAsState(initial = emptyList())
    val score: SongScore? = remember(scores, songId, level) {
        scores.firstOrNull { it.musicId == songId && it.level == level }
    }
    val name = scores.firstOrNull { it.musicId == songId }?.name ?: "未知曲目"
    val snack = rememberMaiSnack()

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

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${diffLetter(level)} 难度 · ${diffName(level)}",
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "定数 —",
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = "谱师 · 待电脑端同步",
                fontSize = 22.sp,
                lineHeight = 28.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(20.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))

            Text(
                text = score?.achievementText ?: "尚未游玩",
                fontSize = 28.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (score != null) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    InfoPill("评级", score.rankText)
                    InfoPill("DX 分数", score.dxScore.toString())
                }
            }

            Spacer(Modifier.height(24.dp))

            MaiButton(
                text = "查看谱面确认",
                icon = Icons.Rounded.Add,
                style = MaiButtonStyle.Filled,
                onClick = { nav.navigate(Routes.chart(songId, level)) },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun InfoPill(label: String, value: String) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

/* ──────────────────────────── 屏幕 13：谱面确认 ──────────────────────────── */

@Composable
fun ChartScreen(nav: NavController, songId: Int, level: Int) {
    MaiScaffold {
        Box(Modifier.fillMaxSize()) {
            PlaceholderImage(
                modifier = Modifier.fillMaxSize(),
                corner = 20.dp,
                icon = Icons.Rounded.PlayArrow,
                label = "谱面视频占位"
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                MaiTopBar(onBack = { nav.popBackStack() })
                Spacer(Modifier.weight(1f))
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    corner = 20.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${diffName(level)} 谱面确认",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "谱面视频会在接入电脑端后加载",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/* ──────────────────────────── 屏幕 13b：谱面预览（外接 AWMC） ──────────────────────────── */

/**
 * 谱面预览：内嵌 AWMC 的预览页（v.awmc.cc），按落雪曲目 ID 取谱。
 *
 * AWMC 的 diff 从 2 开始：2..6 对应 BASIC / ADVANCED / EXPERT / MASTER / Re:MASTER。
 * 页面要自己播放音源，所以关掉「必须有用户手势才播放」的限制。
 *
 * 卡顿优化：WebView 只建一次并常驻，页面资源走磁盘缓存；再次打开同一首
 * 或另一首都不用重新拉整套 JS 和音源，只换 URL 重绘。
 */
@Composable
fun ChartPreviewScreen(nav: NavController, song: Int, kind: String, diff: Int) {
    val context = LocalContext.current
    val chartKind = if (kind.equals("SD", true)) "standard" else "dx"
    val url = "https://v.awmc.cc/?song=$song&kind=$chartKind&diff=${diff.coerceIn(0, 4) + 2}"

    var web by remember { mutableStateOf<android.webkit.WebView?>(null) }
    val progress by ChartWebViewHolder.progress

    DisposableEffect(Unit) {
        onDispose {
            // 只停加载 + 暂停页面，不销毁：下次进来还能复用同一份已缓存的页面
            runCatching {
                web?.onPause()
                web?.stopLoading()
            }
            web = null
        }
    }

    MaiScaffold {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            MaiTopBar(onBack = { nav.popBackStack() }, title = "谱面预览")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "谱面数据来源 AWMC",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                MaiButton(
                    text = "刷新",
                    icon = Icons.Rounded.Refresh,
                    style = MaiButtonStyle.Glass,
                    height = 36.dp,
                    onClick = { web?.reload() }
                )
                MaiButton(
                    text = "浏览器打开",
                    style = MaiButtonStyle.Glass,
                    height = 36.dp,
                    onClick = {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(url)
                                )
                            )
                        }
                    }
                )
            }
            // 细进度条：加载时不再像卡死一样白屏
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((progress / 100f).coerceIn(0f, 1f))
                        .height(2.dp)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            if (song <= 0) {
                EmptyHint(
                    icon = Icons.Rounded.MusicNote,
                    title = "没对上落雪曲目编号",
                    body = "曲库里没找到对应的落雪编号，暂时打不开谱面预览"
                )
            } else {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        ChartWebViewHolder.obtain(ctx).also { view ->
                            ChartWebViewHolder.progress.intValue = 0
                            view.onResume()
                            view.loadUrl(url)
                            web = view
                        }
                    }
                )
            }
        }
    }
}

/**
 * 常驻的谱面 WebView。
 *
 * 每开一次就新建 WebView 会重新解析 JS、重新拉音源，切换曲目时明显发卡；
 * 这里只保留一个实例，用 applicationContext，页面资源交给磁盘缓存。
 */
private object ChartWebViewHolder {
    /** 加载进度：页面回调里写，界面上读。 */
    val progress = androidx.compose.runtime.mutableIntStateOf(0)

    private var cached: android.webkit.WebView? = null

    fun obtain(context: android.content.Context): android.webkit.WebView {
        val view = cached ?: create(context).also { cached = it }
        // 从上一个界面摘下来再挂到当前界面，避免 child already has a parent
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        return view
    }

    private fun create(context: android.content.Context): android.webkit.WebView =
        android.webkit.WebView(context.applicationContext).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            // 静态资源优先走磁盘缓存，第二次打开基本秒进
            settings.cacheMode = android.webkit.WebSettings.LOAD_CACHE_ELSE_NETWORK
            settings.userAgentString = settings.userAgentString.replace("; wv", "")
            android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = android.webkit.WebViewClient()
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onProgressChanged(view: android.webkit.WebView?, newProgress: Int) {
                    ChartWebViewHolder.progress.intValue = newProgress
                }
            }
        }
}

/* ──────────────────────────── 屏幕 7b：曲目详情（落雪谱面数据） ──────────────────────────── */

private val DIFF_ACCENTS = listOf(
    Color(0xFF43A047),
    Color(0xFFFB8C00),
    Color(0xFFE53935),
    Color(0xFF8E24AA),
    Color(0xFFD81B60)
)

private val NOTE_LABELS = listOf("TAP", "HOLD", "SLIDE", "TOUCH", "BREAK")

private val NOTE_COLORS = listOf(
    Color(0xFF1E88E5),
    Color(0xFF26A69A),
    Color(0xFF7E57C2),
    Color(0xFFFFA726),
    Color(0xFFEF5350)
)

/** 单曲 Rating 参考值：定数 × 达成率系数（游戏内公式的常用近似）。 */
private fun songRating(ds: Double, achievement: Double): Int {
    if (ds <= 0 || achievement < 50.0) return 0
    val factor = when {
        achievement >= 100.5 -> 22.4
        achievement >= 100.0 -> 21.6
        achievement >= 99.5 -> 21.1
        achievement >= 99.0 -> 20.8
        achievement >= 98.0 -> 20.3
        achievement >= 97.0 -> 20.0
        achievement >= 94.0 -> 16.8
        achievement >= 90.0 -> 15.2
        achievement >= 80.0 -> 13.6
        achievement >= 75.0 -> 12.0
        achievement >= 70.0 -> 11.2
        achievement >= 60.0 -> 9.6
        else -> 8.0
    }
    return (ds * factor).toInt()
}

/** 曲名归一化：忽略大小写、空格与全角空格。 */
private fun songKey(raw: String): String =
    raw.lowercase().replace(" ", "").replace("\u3000", "").trim()

/**
 * 屏幕 7b：曲目详情。
 *
 * 曲名 / 分类 / 等级来自国服曲库，BPM、曲师、谱师、定数、音符构成来自电脑端代理的水鱼数据。
 * 点击曲库任意一行都会进这里，不再直接弹录入框。
 */
@Composable
fun SongInfoScreen(store: AppStore, nav: NavController, title: String, type: String) {
    val context = LocalContext.current
    val config by store.pcConfig.collectAsState(initial = PcConfig())
    val token by store.desktopToken.collectAsState(initial = "")
    val scores by store.scores.collectAsState(initial = emptyList())
    val snack = rememberMaiSnack()

    var catalog by remember { mutableStateOf<CatalogSong?>(null) }
    var info by remember { mutableStateOf<SongInfo?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var currentType by remember(title) { mutableStateOf(type.ifBlank { "DX" }) }
    var diffIndex by remember { mutableIntStateOf(3) }

    LaunchedEffect(title, config.baseUrl, token) {
        catalog = SongCatalogRepository
            .load(context, PcBridgeHolder.client, config.baseUrl, token)
            .getOrNull()
            ?.firstOrNull { songKey(it.title) == songKey(title) }
    }

    LaunchedEffect(title, currentType, config.baseUrl, token) {
        if (config.baseUrl.isBlank() || token.isBlank()) {
            error = "连接电脑端后才能取谱面详情"
            loading = false
            return@LaunchedEffect
        }
        loading = true
        info = null
        PcBridgeHolder.client.songInfo(config.baseUrl, token, title, currentType).fold(
            onSuccess = {
                info = it
                error = if (it.found) "" else "落雪曲库里没有这首曲子的谱面数据"
            },
            onFailure = { error = it.message ?: "谱面详情加载失败" }
        )
        loading = false
    }

    // 默认选中最高难度；数据刷新后重算。
    LaunchedEffect(info) {
        val count = info?.levels?.size ?: 0
        if (count > 0) diffIndex = (count - 1).coerceAtMost(DIFF_ACCENTS.lastIndex)
    }

    val hasStd = catalog?.hasStd ?: (currentType == "SD")
    val hasDx = catalog?.hasDx ?: (currentType == "DX")
    val levelTexts = remember(info, catalog, currentType) {
        val fromInfo = info?.levels.orEmpty()
        if (fromInfo.isNotEmpty()) {
            fromInfo
        } else {
            val raw = when (currentType) {
                "SD" -> catalog?.std.orEmpty()
                else -> catalog?.dx.orEmpty()
            }
            (if (raw.isEmpty()) catalog?.std.orEmpty() else raw)
                .dropLastWhile { it.isBlank() }
                .ifEmpty { listOf("", "", "", "") }
        }
    }

    val selectedScore = remember(scores, title, diffIndex) {
        scores.firstOrNull { songKey(it.name) == songKey(title) && it.level == diffIndex }
    }
    val ds = info?.ds?.getOrNull(diffIndex) ?: 0.0
    val chart = info?.charts?.getOrNull(diffIndex)
    // 曲库封面优先（稳定），落雪封面只做兜底：曾经因为它加载失败把封面刷没了。
    val coverUrl = when {
        catalog != null && catalog!!.imageFile.isNotBlank() ->
            SongCatalogRepository.coverUrl(config.baseUrl, catalog!!.imageFile)
        info?.coverPath?.isNotBlank() == true ->
            normalizeServerUrl(config.baseUrl).trimEnd('/') + info!!.coverPath
        else -> ""
    }
    val artist = info?.artist?.takeIf { it.isNotBlank() } ?: catalog?.artist.orEmpty()

    MaiScaffold(snack = snack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(8.dp))
            MaiTopBar(onBack = { nav.popBackStack() }, title = "曲目详情")
            Spacer(Modifier.height(8.dp))

            // 曲目头：封面 + 曲名 + BPM / 初出 / 发行日
            GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 22.dp) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            if (coverUrl.isNotBlank()) {
                                AsyncImage(
                                    model = coverUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 3
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = artist.ifBlank { "未知艺术家" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (info != null && info!!.bpm > 0) {
                            MetaItem("BPM", info!!.bpm.toString())
                            Spacer(Modifier.width(18.dp))
                        }
                        val from = info?.from?.takeIf { it.isNotBlank() } ?: catalog?.version.orEmpty()
                        if (from.isNotBlank()) {
                            MetaItem("初出", from)
                            Spacer(Modifier.width(18.dp))
                        }
                        val release = info?.releaseDate.orEmpty()
                        if (release.isNotBlank()) MetaItem("发行", release)
                    }
                    val category = catalog?.category.orEmpty()
                    if (category.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = category,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    val songId = info?.id?.takeIf { it.isNotBlank() }
                    if (songId != null) {
                        Spacer(Modifier.height(10.dp))
                        IdChip(label = "歌曲编号", value = songId, snack = snack)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 标准 / DX 切换
            if (hasStd && hasDx) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("SD" to "标准", "DX" to "DX").forEach { (code, label) ->
                        MaiButton(
                            text = label,
                            style = if (currentType == code) MaiButtonStyle.Filled else MaiButtonStyle.Glass,
                            height = 38.dp,
                            onClick = { currentType = code },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            // 难度 Tab
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                levelTexts.forEachIndexed { index, level ->
                    val accent = DIFF_ACCENTS.getOrElse(index) { DIFF_ACCENTS.last() }
                    val selected = index == diffIndex
                    val name = DIFFICULTY_NAMES.getOrElse(index) { "难度 ${index + 1}" }
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) accent.copy(alpha = 0.22f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            )
                            .bouncyClickable { diffIndex = index }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = level.ifBlank { "—" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) accent else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // BEST SCORE
            GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 18.dp) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "BEST SCORE",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${currentType}-${levelTexts.getOrElse(diffIndex) { "—" }}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    if (selectedScore != null && selectedScore.achievement > 0) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = selectedScore.achievementText,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = selectedScore.rankText,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(bottom = 3.dp)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "DX 分数 ${selectedScore.dxScore}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(14.dp))
                            Text(
                                text = "单曲 Rating ${songRating(ds, selectedScore.achievement / 10000.0)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Text(
                            text = if (loading) "读取中…" else "尚未游玩",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 谱面信息：谱师 / 定数
            GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 18.dp) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "谱面",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "定数 ${if (ds > 0) ds.toString() else levelTexts.getOrElse(diffIndex) { "—" }}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "谱师　" + (chart?.charter?.takeIf { it.isNotBlank() } ?: "—"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "难度　" + DIFFICULTY_NAMES.getOrElse(diffIndex) { "—" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val previewId = info?.lxnsId ?: 0
                    if (previewId > 0) {
                        Spacer(Modifier.height(10.dp))
                        MaiButton(
                            text = "查看谱面",
                            icon = Icons.Rounded.PlayArrow,
                            style = MaiButtonStyle.Tonal,
                            height = 44.dp,
                            onClick = {
                                nav.navigate(
                                    Routes.chartPreview(previewId, currentType, diffIndex)
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (error.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 音符构成
            val notes = chart?.notes.orEmpty()
            if (notes.any { it > 0 }) {
                GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 18.dp) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = "音符构成",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(10.dp))
                        NoteBar(notes)
                        Spacer(Modifier.height(10.dp))
                        notes.forEachIndexed { index, count ->
                            if (count <= 0) return@forEachIndexed
                            Row(
                                modifier = Modifier.padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            NOTE_COLORS.getOrElse(index) { MaterialTheme.colorScheme.primary }
                                        )
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = NOTE_LABELS.getOrElse(index) { "NOTE" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = count.toString(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "总物量 ${notes.sum()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            // 目标达成率 → 预计 Rating
            GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 18.dp) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = "目标达成率 → 预计 Rating",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(10.dp))
                    if (ds > 0) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(99.0, 99.5, 100.0, 100.3, 100.5).forEach { target ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                        .padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = String.format("%.1f%%", target),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = songRating(ds, target).toString(),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "拿到定数后才能估算",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

/** BPM / 初出 / 发行日 这类小字段。 */
@Composable
private fun MetaItem(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** 音符构成条：按数量比例分段。 */
@Composable
private fun NoteBar(notes: List<Int>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        horizontalArrangement = Arrangement.Start
    ) {
        notes.forEachIndexed { index, count ->
            if (count <= 0) return@forEachIndexed
            Box(
                Modifier
                    .weight(count.toFloat())
                    .fillMaxSize()
                    .background(NOTE_COLORS.getOrElse(index) { MaterialTheme.colorScheme.primary })
            )
        }
    }
}
