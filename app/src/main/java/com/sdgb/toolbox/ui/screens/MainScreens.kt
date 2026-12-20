package com.sdgb.toolbox.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.sdgb.toolbox.data.AppStore
import com.sdgb.toolbox.data.CatalogSong
import com.sdgb.toolbox.data.MachineHall
import com.sdgb.toolbox.data.DIFFICULTY_NAMES
import com.sdgb.toolbox.data.NearbyShop
import com.sdgb.toolbox.data.PcBridgeHolder
import com.sdgb.toolbox.data.PcConfig
import com.sdgb.toolbox.data.SongCatalogRepository
import com.sdgb.toolbox.data.SongScore
import com.sdgb.toolbox.data.diffName
import com.sdgb.toolbox.data.versionRank
import com.sdgb.toolbox.nav.Routes
import com.sdgb.toolbox.nav.switchTab
import com.sdgb.toolbox.theme.GlassSurface
import com.sdgb.toolbox.ui.components.BarVisibility
import com.sdgb.toolbox.ui.components.EmptyHint
import com.sdgb.toolbox.ui.components.GlassBottomBar
import com.sdgb.toolbox.ui.components.MaiButton
import com.sdgb.toolbox.ui.components.MaiButtonStyle
import com.sdgb.toolbox.ui.components.MaiDropdown
import com.sdgb.toolbox.ui.components.MaiIconButton
import com.sdgb.toolbox.ui.components.MaiListItem
import com.sdgb.toolbox.ui.components.MaiScaffold
import com.sdgb.toolbox.ui.components.MaiSearchBar
import com.sdgb.toolbox.ui.components.MaiTextField
import com.sdgb.toolbox.ui.components.MainTab
import com.sdgb.toolbox.ui.components.SectionLabel
import com.sdgb.toolbox.ui.components.bouncyClickable
import com.sdgb.toolbox.ui.components.listShape
import com.sdgb.toolbox.ui.components.rememberBarVisibleFor
import com.sdgb.toolbox.ui.components.rememberMaiSnack
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/* ──────────────────────────── 屏幕 3：地图（Nearcade） ──────────────────────────── */

/** 没有定位权限时的兜底中心（上海人民广场）。 */
private const val FALLBACK_LAT = 31.2304
private const val FALLBACK_LNG = 121.4737

/** 取最近一次定位；没权限或没缓存时返回 null。 */
private fun lastKnownLocation(context: Context): Pair<Double, Double>? {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        != PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        != PackageManager.PERMISSION_GRANTED
    ) {
        return null
    }
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
    val location = providers.firstNotNullOfOrNull { provider ->
        runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
    } ?: return null
    return location.latitude to location.longitude
}

/** 屏幕 3：Nearcade 机厅地图。附近机厅 + 地图标记 + 店铺照片。 */
@Composable
fun MapScreen(store: AppStore, nav: NavController) {
    val context = LocalContext.current
    val config by store.pcConfig.collectAsState(initial = PcConfig())
    val token by store.desktopToken.collectAsState(initial = "")
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()

    var shops by remember { mutableStateOf<List<NearbyShop>>(emptyList()) }
    var photos by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var center by remember { mutableStateOf(FALLBACK_LAT to FALLBACK_LNG) }
    var selected by remember { mutableStateOf<NearbyShop?>(null) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var query by remember { mutableStateOf("") }
    var panelVisible by remember { mutableStateOf(true) }
    var permissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionGranted = result.values.any { it }
    }

    LaunchedEffect(Unit) {
        if (!permissionGranted) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            )
        }
    }

    LaunchedEffect(permissionGranted) {
        if (permissionGranted) {
            lastKnownLocation(context)?.let { center = it }
        }
    }

    suspend fun loadShops() {
        if (token.isBlank() || config.baseUrl.isBlank()) {
            error = "先登录电脑端，地图数据由电脑端代理 Nearcade"
            return
        }
        loading = true
        val searching = query.isNotBlank()
        val (lat, lng) = center
        // 搜索时改走店铺关键字接口，不依赖定位结果。
        PcBridgeHolder.client.nearbyShops(
            baseUrl = config.baseUrl,
            token = token,
            lat = if (searching) null else lat,
            lng = if (searching) null else lng,
            radiusKm = 10,
            limit = 30,
            query = query.trim()
        ).fold(
            onSuccess = {
                shops = it
                error = when {
                    it.isNotEmpty() -> ""
                    searching -> "没有搜到「${query.trim()}」"
                    else -> "附近 10km 没有找到机厅"
                }
                // 首图和列表并行加载，失败就留空，不阻塞地图
                it.take(12).forEach { shop ->
                    if (photos.containsKey(shop.id)) return@forEach
                    scope.launch {
                        PcBridgeHolder.client.shopPhoto(config.baseUrl, token, shop.id)
                            .onSuccess { url ->
                                if (url.isNotBlank()) photos = photos + (shop.id to url)
                            }
                    }
                }
            },
            onFailure = { error = it.message ?: "机厅数据加载失败" }
        )
        loading = false
    }

    LaunchedEffect(center, config.baseUrl, token) { loadShops() }

    // 输入框按关键字搜其他机厅，停手 600ms 再请求
    LaunchedEffect(query) {
        if (query.isBlank()) return@LaunchedEffect
        kotlinx.coroutines.delay(600)
        loadShops()
    }

    // 机厅变化后同步到地图标记
    LaunchedEffect(shops, center) {
        val view = webView ?: return@LaunchedEffect
        val (lat, lng) = center
        view.evaluateJavascript("setCenter($lat,$lng,13)", null)
        val json = JSONArray().also { arr ->
            shops.forEach { shop ->
                arr.put(
                    JSONObject()
                        .put("id", shop.id)
                        .put("name", shop.name)
                        .put("lat", shop.lat)
                        .put("lng", shop.lng)
                        .put("machines", shop.machines)
                )
            }
        }
        view.evaluateJavascript("setShops($json)", null)
        if (query.isNotBlank()) view.evaluateJavascript("fitShops()", null)
    }

    MaiScaffold(
        snack = snack,
        bottomBar = {
            GlassBottomBar(selected = MainTab.Map, onSelect = { nav.switchTab(it) })
        }
    ) {
        Box(Modifier.fillMaxSize()) {
            MapWebView(
                modifier = Modifier.fillMaxSize(),
                onReady = { view ->
                    webView = view
                },
                onMarkerClick = { id ->
                    selected = shops.firstOrNull { it.id == id }
                },
                onMapDrag = { panelVisible = false }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassSurface(
                        modifier = Modifier.weight(1f),
                        corner = 28.dp,
                        fillAlpha = 0.72f
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Place,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = when {
                                    loading && shops.isEmpty() -> "正在查找机厅…"
                                    query.isNotBlank() -> "搜索「${query.trim()}」· ${shops.size} 家"
                                    shops.isEmpty() -> "附近机厅"
                                    else -> "附近 ${shops.size} 家机厅 · 10km"
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .bouncyClickable { scope.launch { loadShops() } },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Explore,
                            contentDescription = "刷新附近机厅",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                MaiSearchBar(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索其他机厅 / 城市",
                    onMic = {
                        scope.launch { snack.host.showSnackbar("语音搜索会在接入服务后开放") }
                    }
                )

                Spacer(Modifier.weight(1f))

                if (panelVisible) {
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 112.dp),
                        corner = 28.dp,
                        fillAlpha = 0.88f
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (query.isBlank()) "附近的机厅" else "搜索结果",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "点条目看详情",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = "收起机厅列表",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .bouncyClickable { panelVisible = false }
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            when {
                                loading && shops.isEmpty() -> Text(
                                    text = "正在向 Nearcade 拉取店铺…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                shops.isEmpty() -> EmptyHint(
                                    icon = Icons.Rounded.Map,
                                    title = "没有机厅数据",
                                    body = error.ifBlank { "换个关键词，或点右上角刷新" }
                                )

                                else -> LazyColumn(
                                    modifier = Modifier.heightIn(max = 264.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(shops) { shop ->
                                        ShopRow(
                                            shop = shop,
                                            photo = photos[shop.id].orEmpty(),
                                            onClick = { selected = shop }
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 112.dp),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        GlassSurface(corner = 24.dp, fillAlpha = 0.9f) {
                            Row(
                                modifier = Modifier
                                    .bouncyClickable { panelVisible = true }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Place,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (query.isBlank()) "附近机厅 ${shops.size}" else "搜索结果 ${shops.size}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ExpandLess,
                                    contentDescription = "展开机厅列表",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selected?.let { shop ->
        ShopDetailDialog(
            shop = shop,
            photo = photos[shop.id].orEmpty(),
            onDismiss = { selected = null },
            onOpenMap = {
                val uri = Uri.parse("geo:${shop.lat},${shop.lng}?q=${shop.lat},${shop.lng}(${Uri.encode(shop.name)})")
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    .onFailure {
                        scope.launch { snack.host.showSnackbar("没有可用的地图应用") }
                    }
            }
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MapWebView(
    modifier: Modifier = Modifier,
    onReady: (WebView) -> Unit,
    onMarkerClick: (Int) -> Unit,
    onMapDrag: () -> Unit
) {
    val currentReady by rememberUpdatedState(onReady)
    val currentMarker by rememberUpdatedState(onMarkerClick)
    val currentDrag by rememberUpdatedState(onMapDrag)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = true
                @Suppress("DEPRECATION")
                settings.allowFileAccessFromFileURLs = true
                @Suppress("DEPRECATION")
                settings.allowUniversalAccessFromFileURLs = true
                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onMarker(id: String) {
                            Handler(Looper.getMainLooper()).post {
                                currentMarker(id.toIntOrNull() ?: 0)
                            }
                        }

                        @JavascriptInterface
                        fun onMapDrag() {
                            Handler(Looper.getMainLooper()).post { currentDrag() }
                        }
                    },
                    "MaiBridge"
                )
                webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                        android.util.Log.d("MaiMap", "${message.message()} @${message.lineNumber()}")
                        return true
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun onReceivedError(
                        view: WebView,
                        request: android.webkit.WebResourceRequest,
                        error: android.webkit.WebResourceError
                    ) {
                        android.util.Log.w("MaiMap", "load error ${request.url}: ${error.description}")
                    }
                }
                loadUrl("file:///android_asset/leaflet/map.html")
                post { currentReady(this) }
            }
        }
    )
}

@Composable
private fun ShopRow(shop: NearbyShop, photo: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(70.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.42f))
            .bouncyClickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            if (photo.isNotBlank()) {
                AsyncImage(
                    model = photo,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Place,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = shop.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = listOfNotNull(
                    if (shop.distanceKm >= 0) "%.1fkm".format(shop.distanceKm) else null,
                    if (shop.machines > 0) "舞萌 ${shop.machines} 台" else null,
                    if (shop.open) "营业中" else "已打烊"
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun ShopDetailDialog(
    shop: NearbyShop,
    photo: String,
    onDismiss: () -> Unit,
    onOpenMap: () -> Unit
) {
    AlertDialog(
        shape = RoundedCornerShape(28.dp),
        onDismissRequest = onDismiss,
        title = { Text(shop.name) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (photo.isNotBlank()) {
                    AsyncImage(
                        model = photo,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                }
                Text(
                    text = listOfNotNull(
                        shop.region.ifBlank { null },
                        if (shop.distanceKm >= 0) "%.1fkm".format(shop.distanceKm) else null,
                        if (shop.open) "营业中" else "已打烊"
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = shop.address.ifBlank { "地址未填写" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (shop.games.isNotEmpty()) {
                    Text(
                        text = shop.games.joinToString(" / "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (shop.comment.isNotBlank()) {
                    Text(
                        text = shop.comment,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onOpenMap) { Text("在地图打开") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

/* ──────────────────────────── 屏幕 4：我的 ──────────────────────────── */

@Composable
fun ProfileScreen(store: AppStore, nav: NavController) {
    val accounts by store.accounts.collectAsState(initial = emptyList())
    val currentId by store.currentAccountId.collectAsState(initial = "")
    val pcConfig by store.pcConfig.collectAsState(initial = com.sdgb.toolbox.data.PcConfig())
    val uploads by store.uploads.collectAsState(initial = emptyList())
    val scores by store.scores.collectAsState(initial = emptyList())
    val account = accounts.firstOrNull { it.localId == currentId } ?: accounts.firstOrNull()

    val listState = rememberLazyListState()
    val barVisible by rememberBarVisibleFor(listState)
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    MaiScaffold(
        snack = snack,
        bottomBar = {
            BarVisibility(barVisible) {
                GlassBottomBar(selected = MainTab.Profile, onSelect = { nav.switchTab(it) })
            }
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "我的",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            item {
                GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bouncyClickable { nav.navigate(Routes.ACCOUNT_SWITCH) }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = account?.name ?: "未绑定账号",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (account != null) {
                                    "Rating ${account.rating} · 共 ${accounts.size} 个账号"
                                } else {
                                    "点击添加或切换账号"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            item { DesktopConnectionCard(store, nav, snack, scope) }

            item { AppearanceCard(store, snack, scope) }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("上传历史", Modifier.weight(1f))
                    Text(
                        text = "${uploads.size} 条",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (uploads.isEmpty()) {
                item {
                    GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
                        EmptyHint(
                            icon = Icons.Rounded.CloudUpload,
                            title = "还没有上传记录",
                            body = "在电脑端服务里同步成绩后会显示在这里"
                        )
                    }
                }
            } else {
                itemsIndexed(uploads) { index, record ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(listShape(index, uploads.size))
                            .background(Color.White.copy(alpha = 0.42f))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (record.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = if (record.success) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${record.accountName} · ${record.trackCount} 条",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = record.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = fmt.format(Date(record.at)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                SectionLabel("本机数据")
            }

            item {
                GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
                    Column(Modifier.padding(16.dp)) {
                        ProfileStatRow("账号", "${accounts.size} 个")
                        ProfileStatRow("成绩条目", "${scores.size} 条")
                        ProfileStatRow("上传历史", "${uploads.size} 条")
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .bouncyClickable { nav.navigate(Routes.SCAN_ADD) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "更新 / 添加账号",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            item {
                GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "关于",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "MaiToolbox v1.0.0 · 本地优先的舞萌 DX 工具箱。所有数据保存在本机，只有你主动上传时才会发往电脑端。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileStatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/* ──────────────────────────── 屏幕 6：成绩 + 曲库 ──────────────────────────── */

/** 一行 = 一首曲库歌曲，可能带着本机成绩；曲库没加载时只由成绩组成。 */
private data class LibraryRow(
    val song: CatalogSong?,
    val score: SongScore?,
    val title: String,
    val version: String,
    val index: Int
)

/** 曲名归一化：忽略大小写、空格和全角空格，用来把成绩贴到曲库上。 */
private fun matchKey(raw: String): String =
    raw.lowercase().replace(" ", "").replace("\u3000", "").trim()

@Composable
fun SongsScreen(store: AppStore, nav: NavController) {
    val context = LocalContext.current
    val scores by store.scores.collectAsState(initial = emptyList())
    val config by store.pcConfig.collectAsState(initial = PcConfig())
    val token by store.desktopToken.collectAsState(initial = "")
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()

    var songs by remember { mutableStateOf<List<CatalogSong>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var typeFilter by remember { mutableIntStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    var addSeed by remember { mutableStateOf("") }
    var addLevel by remember { mutableIntStateOf(0) }

    suspend fun loadCatalog(force: Boolean) {
        loading = true
        SongCatalogRepository.load(context, PcBridgeHolder.client, config.baseUrl, token, force).fold(
            onSuccess = {
                songs = it
                loadError = ""
            },
            onFailure = { loadError = it.message ?: "曲库加载失败" }
        )
        loading = false
    }

    LaunchedEffect(config.baseUrl, token) { loadCatalog(false) }

    val scoreByName = remember(scores) {
        scores.groupBy { matchKey(it.name) }.mapValues { (_, list) ->
            list.maxByOrNull { it.achievement } ?: list.first()
        }
    }

    val rows = remember(songs, scores, query, typeFilter) {
        val q = query.trim().lowercase()
        val base = if (songs.isEmpty()) {
            scores.map { score ->
                LibraryRow(
                    song = null,
                    score = score,
                    title = score.name,
                    version = "",
                    index = 0
                )
            }
        } else {
            val catalogRows = songs.mapNotNull { song ->
                val matched = scoreByName[matchKey(song.title)]
                val passesType = when (typeFilter) {
                    1 -> song.hasStd
                    2 -> song.hasDx
                    else -> true
                }
                if (!passesType) null
                else LibraryRow(song, matched, song.title, song.version, 0)
            }
            // 成绩里有、曲库里没有的（旧曲/自定义录入）放到最后
            val catalogKeys = songs.map { matchKey(it.title) }.toHashSet()
            val extra = scores.filterNot { matchKey(it.name) in catalogKeys }.map { score ->
                LibraryRow(null, score, score.name, "", 1)
            }
            catalogRows + extra
        }
        if (q.isBlank()) {
            base.sortedWith(
                compareByDescending<LibraryRow> { versionRank(it.song?.version ?: "") }
                    .thenBy { it.title }
            )
        } else {
            base.mapNotNull { row ->
                val score = when {
                    row.song != null -> catalogRelevance(row.song, q)
                    else -> if (row.title.lowercase().contains(q)) 60 else 0
                }
                if (score > 0) row to score else null
            }.sortedWith(
                compareByDescending<Pair<LibraryRow, Int>> { it.second }
                    .thenByDescending { versionRank(it.first.song?.version ?: "") }
                    .thenBy { it.first.title }
            ).map { it.first }
        }
    }

    val listState = rememberLazyListState()
    val barVisible by rememberBarVisibleFor(listState)

    MaiScaffold(
        snack = snack,
        bottomBar = {
            BarVisibility(barVisible) {
                GlassBottomBar(selected = MainTab.Songs, onSelect = { nav.switchTab(it) })
            }
        }
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(Modifier.height(8.dp))
                MaiSearchBar(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索曲名 / 艺术家 / 别名",
                    onMic = {
                        scope.launch { snack.host.showSnackbar("语音搜索会在接入服务后开放") }
                    }
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("全部", "标准", "DX").forEachIndexed { index, label ->
                        MaiButton(
                            text = label,
                            style = if (typeFilter == index) MaiButtonStyle.Filled else MaiButtonStyle.Glass,
                            height = 38.dp,
                            onClick = { typeFilter = index },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = when {
                            loading && songs.isEmpty() -> "曲库加载中…"
                            songs.isEmpty() -> "本机成绩 ${scores.size} 条"
                            else -> "曲库 ${songs.size} 首 · 新版本在前"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { scope.launch { loadCatalog(true) } }, enabled = !loading) {
                        Text(if (loading) "更新中…" else "刷新曲库")
                    }
                }

                when {
                    loading && rows.isEmpty() -> Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }

                    rows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        EmptyHint(
                            modifier = Modifier.padding(top = 60.dp),
                            icon = Icons.Rounded.Search,
                            title = if (query.isBlank()) "还没有成绩" else "没有匹配的歌曲",
                            body = when {
                                query.isNotBlank() -> "换个关键词试试"
                                loadError.isNotBlank() -> loadError
                                else -> "录入一条成绩，或在电脑端同步曲库"
                            },
                            action = {
                                MaiButton(
                                    text = "录入成绩",
                                    icon = Icons.Rounded.Add,
                                    style = MaiButtonStyle.Filled,
                                    onClick = {
                                        addSeed = ""
                                        addLevel = 0
                                        showAdd = true
                                    }
                                )
                            }
                        )
                    }

                    else -> LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(bottom = 200.dp, top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(rows) { row ->
                            LibraryRowCard(
                                row = row,
                                baseUrl = config.baseUrl,
                                onClick = {
                                    // 点击只看详情，不再直接弹录入框；录入走右下角按钮。
                                    val song = row.song
                                    val type = if (song != null && song.hasStd && !song.hasDx) "SD" else "DX"
                                    nav.navigate(Routes.songInfo(row.title, type))
                                }
                            )
                        }
                    }
                }
            }

            MaiIconButton(
                icon = Icons.Rounded.Add,
                contentDescription = "录入成绩",
                size = 56.dp,
                style = MaiButtonStyle.Filled,
                onClick = {
                    addSeed = ""
                    addLevel = 0
                    showAdd = true
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 124.dp)
            )
        }
    }

    if (showAdd) {
        AddScoreDialog(
            initialName = addSeed,
            initialLevel = addLevel,
            onDismiss = { showAdd = false },
            onConfirm = { score ->
                showAdd = false
                scope.launch {
                    store.upsertScore(score)
                    snack.host.showSnackbar("已记录 ${score.name}")
                }
            }
        )
    }
}

/** 曲库行：封面 + 曲名 + 等级；有成绩时右侧显示达成率。 */
@Composable
private fun LibraryRowCard(row: LibraryRow, baseUrl: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .bouncyClickable(onClick = onClick),
        corner = 16.dp
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val cover = row.song?.let { SongCatalogRepository.coverUrl(baseUrl, it.imageFile) }.orEmpty()
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(cs.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (cover.isNotBlank()) {
                    AsyncImage(
                        model = cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.LibraryMusic,
                        contentDescription = null,
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = cs.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = row.song?.let { song ->
                        listOfNotNull(
                            song.artist.takeIf { it.isNotBlank() },
                            song.version.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                    } ?: "仅本机成绩",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = cs.onSurfaceVariant
                )
                val levels = row.song?.let { song ->
                    val src = if (song.hasDx) song.dx else song.std
                    listOf("BAS", "ADV", "EXP", "MAS", "ReM")
                        .mapIndexedNotNull { i, label ->
                            src.getOrNull(i)?.takeIf { it.isNotBlank() }?.let { "$label $it" }
                        }
                }.orEmpty()
                if (levels.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = levels.joinToString("  "),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = cs.onSurfaceVariant
                    )
                }
            }
            row.score?.let { score ->
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = score.achievementText,
                        style = MaterialTheme.typography.titleSmall,
                        color = cs.primary
                    )
                    Text(
                        text = "${diffName(score.level)} · ${score.rankText}",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** 搜索相似度：完全相同 > 前缀 > 包含 > 字符按序出现；别名一起参与。 */
private fun catalogRelevance(song: CatalogSong, query: String): Int {
    var best = 0
    (listOf(song.title) + song.aliases).forEach { name ->
        val text = name.lowercase()
        val score = when {
            text == query -> 100
            text.startsWith(query) -> 90
            text.contains(query) -> 75
            fuzzyMatch(text, query) -> 50
            else -> 0
        }
        if (score > best) best = score
    }
    if (best == 0 && song.artist.lowercase().contains(query)) best = 30
    return best
}

private fun fuzzyMatch(text: String, query: String): Boolean {
    var index = 0
    for (ch in text) {
        if (index < query.length && ch == query[index]) index++
        if (index == query.length) return true
    }
    return false
}

@Composable
private fun AddScoreDialog(
    initialName: String = "",
    initialLevel: Int = 0,
    onDismiss: () -> Unit,
    onConfirm: (SongScore) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var levelIndex by remember(initialLevel) { mutableIntStateOf(initialLevel.coerceIn(0, DIFFICULTY_NAMES.lastIndex)) }
    var rate by remember { mutableStateOf("") }
    val cleanName = name.trim()
    val rateValue = rate.toDoubleOrNull()
    val valid = cleanName.isNotBlank() && rateValue != null && rateValue in 0.0..101.5

    AlertDialog(
        shape = RoundedCornerShape(28.dp),
        onDismissRequest = onDismiss,
        title = { Text("录入成绩") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MaiTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = "歌曲名称"
                )
                MaiDropdown(
                    label = "难度",
                    options = DIFFICULTY_NAMES,
                    selectedIndex = levelIndex,
                    onSelect = { levelIndex = it }
                )
                MaiTextField(
                    value = rate,
                    onValueChange = { input ->
                        rate = input.filter { it.isDigit() || it == '.' }.take(7)
                    },
                    label = "达成率（%）",
                    placeholder = "100.5000"
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    onConfirm(
                        SongScore(
                            musicId = cleanName.hashCode() and 0x7FFFFFFF,
                            name = cleanName,
                            level = levelIndex,
                            achievement = ((rateValue ?: 0.0) * 10000).toInt()
                        )
                    )
                }
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
