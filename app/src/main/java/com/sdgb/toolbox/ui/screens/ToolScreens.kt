package com.sdgb.toolbox.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.sdgb.toolbox.data.AppStore
import com.sdgb.toolbox.data.AreaRepository
import com.sdgb.toolbox.data.AreaTreasure
import com.sdgb.toolbox.data.CollectionItem
import com.sdgb.toolbox.data.CollectionRepository
import com.sdgb.toolbox.data.FavoriteItem
import com.sdgb.toolbox.data.MaiArea
import com.sdgb.toolbox.data.thumbAsset
import com.sdgb.toolbox.data.treasureTypeName
import com.sdgb.toolbox.nav.Routes
import com.sdgb.toolbox.theme.GlassSurface
import com.sdgb.toolbox.ui.components.EmptyHint
import com.sdgb.toolbox.ui.components.IdChip
import com.sdgb.toolbox.ui.components.MaiButton
import com.sdgb.toolbox.ui.components.MaiButtonStyle
import com.sdgb.toolbox.ui.components.MaiListItem
import com.sdgb.toolbox.ui.components.MaiScaffold
import com.sdgb.toolbox.ui.components.MaiSnack
import com.sdgb.toolbox.ui.components.MaiSearchBar
import com.sdgb.toolbox.ui.components.MaiTextField
import com.sdgb.toolbox.ui.components.MaiTopBar
import com.sdgb.toolbox.ui.components.bouncyClickable
import com.sdgb.toolbox.ui.components.listShape
import com.sdgb.toolbox.ui.components.rememberMaiSnack
import kotlinx.coroutines.launch

val FAVORITE_KINDS = listOf("头像", "名牌", "称号", "边框", "票券")

/* ──────────────────────────── 屏幕 17：收藏品查询 ──────────────────────────── */

/** 收藏品查询：查机台全量目录，不依赖本机是否拥有。 */
@Composable
fun FavoritesScreen(store: AppStore, nav: NavController) {
    val context = LocalContext.current
    val snack = rememberMaiSnack()
    var items by remember { mutableStateOf<List<CollectionItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var kindIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        items = CollectionRepository.load(context)
        loading = false
    }

    val filtered = remember(items, query, kindIndex) {
        val kindName = CollectionRepository.kinds.getOrNull(kindIndex - 1)
        val q = query.trim().lowercase()
        items.filter { item ->
            (kindName == null || item.kind == kindName) &&
                (q.isBlank() ||
                    item.name.lowercase().contains(q) ||
                    item.genre.lowercase().contains(q) ||
                    item.version.lowercase().contains(q) ||
                    item.detail.lowercase().contains(q))
        }
    }

    MaiScaffold(snack = snack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            MaiTopBar(onBack = { nav.popBackStack() }, title = "收藏品查询")
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (loading) "正在加载机台收藏品目录…" else "机台全量 ${items.size} 件 · 不需要自己拥有",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            MaiSearchBar(
                value = query,
                onValueChange = { query = it },
                placeholder = "搜索收藏品名称 / 分类"
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("全部").plus(CollectionRepository.kinds).forEachIndexed { index, label ->
                    MaiButton(
                        text = label,
                        style = if (kindIndex == index) MaiButtonStyle.Filled else MaiButtonStyle.Glass,
                        height = 38.dp,
                        onClick = { kindIndex = index }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "共 ${filtered.size} 件",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))

            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Text(
                        text = "读取中…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 40.dp)
                    )
                }

                filtered.isEmpty() -> EmptyHint(
                    icon = Icons.Rounded.Storefront,
                    title = "没有匹配的收藏品",
                    body = "换个关键词，或把分类切回「全部」"
                )

                else -> LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered) { item ->
                        GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 14.dp) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CollectionThumb(item)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = item.kind,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val sub = listOfNotNull(
                                        item.genre.takeIf { it.isNotBlank() && it != "デフォルト" },
                                        item.rare.takeIf { it.isNotBlank() && it != "Normal" },
                                        item.version.takeIf { it.isNotBlank() },
                                        item.detail.takeIf { it.isNotBlank() }
                                    ).joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IdChip(label = "编号", value = item.id.toString(), snack = snack)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 收藏品缩略图：头像方图、边框/名牌宽图；称号与票券没有官方图，用文字徽章。 */
@Composable
private fun CollectionThumb(item: CollectionItem) {
    val cs = MaterialTheme.colorScheme
    val asset = item.thumbAsset()
    val wide = item.kind == "边框" || item.kind == "名牌"
    Box(
        modifier = (if (wide) Modifier.size(width = 64.dp, height = 28.dp) else Modifier.size(40.dp))
            .clip(RoundedCornerShape(8.dp))
            .background(cs.surfaceVariant.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center
    ) {
        when {
            asset != null -> AsyncImage(
                model = "file:///android_asset/$asset",
                contentDescription = item.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )

            item.kind == "票券" -> Icon(
                imageVector = Icons.Rounded.ConfirmationNumber,
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(22.dp)
            )

            else -> Text(
                text = item.name.take(1),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = cs.primary,
                maxLines = 1
            )
        }
    }
}

/* ──────────────────────────── 屏幕 18：区域查询 ──────────────────────────── */

@Composable
fun AreaScreen(store: AppStore, nav: NavController) {
    val context = LocalContext.current
    val snack = rememberMaiSnack()
    var areas by remember { mutableStateOf<List<MaiArea>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var expandedId by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) { areas = AreaRepository.load(context) }

    val filtered = remember(areas, query) {
        val q = query.trim().lowercase()
        if (q.isBlank()) {
            areas
        } else {
            areas.filter { area ->
                area.name.lowercase().contains(q) ||
                    area.island.lowercase().contains(q) ||
                    area.treasures.any { it.name.lowercase().contains(q) }
            }
        }
    }

    MaiScaffold(snack = snack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            MaiTopBar(onBack = { nav.popBackStack() }, title = "区域查询")
            Spacer(Modifier.height(4.dp))
            Text(
                text = "每个区域能拿到的收藏品，新版本在前",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            MaiSearchBar(
                value = query,
                onValueChange = { query = it },
                placeholder = "搜索区域 / 收藏品"
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "共 ${filtered.size} 个区域",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))

            when {
                areas.isEmpty() -> EmptyHint(
                    icon = Icons.Rounded.Explore,
                    title = "区域数据没有加载",
                    body = "安装包里缺少 areas.json"
                )

                filtered.isEmpty() -> EmptyHint(
                    icon = Icons.Rounded.Search,
                    title = "没有匹配的区域",
                    body = "换个区域名或收藏品名试试"
                )

                else -> LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { area ->
                        AreaCard(
                            area = area,
                            query = query,
                            expanded = expandedId == area.id,
                            snack = snack,
                            onToggle = { expandedId = if (expandedId == area.id) 0 else area.id }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AreaCard(
    area: MaiArea,
    query: String,
    expanded: Boolean,
    snack: MaiSnack?,
    onToggle: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 18.dp) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .bouncyClickable(onClick = onToggle)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    AreaThumb(code = area.code)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = area.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = cs.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = listOfNotNull(
                            area.island.ifBlank { null },
                            area.color.ifBlank { null },
                            "${area.treasures.size} 件收藏品"
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    IdChip(label = "区域编号", value = area.id.toString(), snack = snack)
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant
                )
            }
            if (expanded) {
                val q = query.trim().lowercase()
                val treasureList = if (q.isBlank()) {
                    area.treasures
                } else {
                    area.treasures.filter { it.name.lowercase().contains(q) }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                ) {
                    treasureList.forEach { treasure -> AreaTreasureRow(treasure) }
                    if (treasureList.isEmpty()) {
                        Text(
                            text = "这个区域没有匹配的收藏品",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** 区域缩略图：从安装包 assets/area_thumbs 里直接解码，缺图时退回图标。 */
@Composable
private fun AreaThumb(code: String) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val bitmap = remember(code) {
        runCatching {
            context.assets.open("area_thumbs/$code.jpg").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(cs.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Explore,
                contentDescription = null,
                tint = cs.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun AreaTreasureRow(treasure: AreaTreasure) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = treasureTypeName(treasure.type),
            fontSize = 10.sp,
            color = cs.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(cs.primary.copy(alpha = 0.12f))
                .padding(horizontal = 5.dp, vertical = 1.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = treasure.name,
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = if (treasure.distance >= 1000) {
                "%.1fkm".format(treasure.distance / 1000.0)
            } else {
                "${treasure.distance}m"
            },
            style = MaterialTheme.typography.labelSmall,
            color = cs.onSurfaceVariant
        )
    }
}

/* ──────────────────────────── 屏幕 19：妙妙小工具 ──────────────────────────── */

data class ToolItem(
    val id: String,
    val name: String,
    val desc: String,
    val icon: ImageVector
)

val TOOL_ITEMS = listOf(
    ToolItem("rating", "Rating 计算器", "根据已记录的成绩估算 Rating 参考值", Icons.Rounded.Calculate),
    ToolItem("insight", "成绩洞察", "统计已记录成绩的数量与完成度", Icons.Rounded.Insights),
    ToolItem("ticket", "票券统计", "查看收藏品里记录的票券数量", Icons.Rounded.ConfirmationNumber),
    ToolItem("export", "导出成绩", "把本机成绩导出为可复制文本", Icons.Rounded.CloudUpload),
    ToolItem("style", "收藏品归类", "按类型统计本机收藏品", Icons.Rounded.Style)
)

@Composable
fun ToolsScreen(store: AppStore, nav: NavController) {
    var query by remember { mutableStateOf("") }
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()
    val filtered = remember(query) {
        if (query.isBlank()) TOOL_ITEMS
        else TOOL_ITEMS.filter { it.name.contains(query, ignoreCase = true) }
    }

    MaiScaffold(snack = snack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            MaiTopBar(onBack = { nav.popBackStack() }, title = "妙妙小工具")
            Spacer(Modifier.height(8.dp))
            MaiSearchBar(
                value = query,
                onValueChange = { query = it },
                placeholder = "搜索",
                onMic = { scope.launch { snack.host.showSnackbar("语音搜索会在接入服务后开放") } }
            )
            Spacer(Modifier.height(12.dp))

            if (filtered.isEmpty()) {
                EmptyHint(
                    icon = Icons.Rounded.Search,
                    title = "没有匹配的工具",
                    body = "换个关键词试试"
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    itemsIndexed(filtered) { index, tool ->
                        MaiListItem(
                            title = tool.name,
                            subtitle = tool.desc,
                            leadingIcon = tool.icon,
                            shape = listShape(index, filtered.size),
                            onClick = { nav.navigate(Routes.tool(tool.id)) }
                        )
                    }
                }
            }
        }
    }
}

/* ──────────────────────────── 屏幕 20：工具详情 ──────────────────────────── */

@Composable
fun ToolDetailScreen(store: AppStore, nav: NavController, toolId: String) {
    val tool = TOOL_ITEMS.firstOrNull { it.id == toolId } ?: TOOL_ITEMS.first()
    val scores by store.scores.collectAsState(initial = emptyList())
    val favorites by store.favorites.collectAsState(initial = emptyList())
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()
    var output by remember { mutableStateOf("") }

    MaiScaffold(snack = snack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(8.dp))
            MaiTopBar(onBack = { nav.popBackStack() }, title = tool.name)
            Spacer(Modifier.height(8.dp))

            GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = tool.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        Text(
                            text = tool.desc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "本机成绩 ${scores.size} 条 · 收藏品 ${favorites.size} 件",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            MaiButton(
                text = "执行",
                icon = Icons.Rounded.Add,
                style = MaiButtonStyle.Filled,
                onClick = {
                    output = runTool(tool.id, scores, favorites)
                    scope.launch { snack.host.showSnackbar("${tool.name} 已执行") }
                },
                modifier = Modifier.fillMaxWidth()
            )

            if (output.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 20.dp) {
                    Text(
                        text = output,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp)
                            .padding(16.dp)
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun runTool(
    id: String,
    scores: List<com.sdgb.toolbox.data.SongScore>,
    favorites: List<FavoriteItem>
): String = when (id) {
    "rating" -> {
        val top = scores.sortedByDescending { it.achievement }.take(35)
        val avg = if (top.isEmpty()) 0 else top.map { it.achievement }.average().toInt()
        "参考 Rating：${avg / 100}\n按成绩最高的 ${top.size} 条计算，达成率均值 ${avg / 10000.0}%。"
    }
    "insight" -> {
        val played = scores.count { it.achievement > 0 }
        "已记录 ${scores.size} 条成绩，其中 ${played} 条有达成率。\n" +
            "最高达成率：${scores.maxOfOrNull { it.achievement }?.div(10000.0) ?: 0.0}%"
    }
    "ticket" -> "票券收藏 ${favorites.count { it.kind == 4 }} 件。"
    "export" -> scores.take(50).joinToString("\n") {
        "${it.name} · ${it.achievementText} · ${it.rankText}"
    }.ifBlank { "本机还没有成绩可以导出。" }
    "style" -> FAVORITE_KINDS.mapIndexed { index, label ->
        "$label：${favorites.count { it.kind == index }} 件"
    }.joinToString("\n")
    else -> "这个工具还没有可执行的动作。"
}
