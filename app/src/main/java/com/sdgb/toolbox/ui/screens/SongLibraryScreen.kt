package com.sdgb.toolbox.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.sdgb.toolbox.data.AppStore
import com.sdgb.toolbox.data.CatalogSong
import com.sdgb.toolbox.data.PcBridgeHolder
import com.sdgb.toolbox.data.PcConfig
import com.sdgb.toolbox.data.SongCatalogRepository
import com.sdgb.toolbox.data.versionRank
import com.sdgb.toolbox.theme.GlassSurface
import com.sdgb.toolbox.ui.components.EmptyHint
import com.sdgb.toolbox.ui.components.MaiButton
import com.sdgb.toolbox.ui.components.MaiButtonStyle
import com.sdgb.toolbox.ui.components.MaiDropdown
import com.sdgb.toolbox.ui.components.MaiScaffold
import com.sdgb.toolbox.ui.components.MaiSearchBar
import com.sdgb.toolbox.ui.components.MaiTopBar
import com.sdgb.toolbox.ui.components.rememberMaiSnack
import kotlinx.coroutines.launch

private val DIFF_SHORT = listOf("BAS", "ADV", "EXP", "MAS", "ReM")

/**
 * 屏幕：曲库。
 *
 * 数据是国服 maidata.json（maimai-net.cn 整理），由电脑端下载缓存后下发；
 * 封面同样走电脑端代理，手机不直连 GitHub。
 */
@Composable
fun SongLibraryScreen(store: AppStore, nav: NavController) {
    val context = LocalContext.current
    val config by store.pcConfig.collectAsState(initial = PcConfig())
    val token by store.desktopToken.collectAsState(initial = "")
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()
    val client = PcBridgeHolder.client

    var songs by remember { mutableStateOf<List<CatalogSong>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var typeFilter by remember { mutableIntStateOf(0) }
    var categoryIndex by remember { mutableIntStateOf(0) }
    var versionIndex by remember { mutableIntStateOf(0) }

    suspend fun load(force: Boolean) {
        loading = true
        SongCatalogRepository.load(context, client, config.baseUrl, token, force).fold(
            onSuccess = {
                songs = it
                error = ""
            },
            onFailure = {
                error = it.message ?: "曲库加载失败"
                snack.host.showSnackbar("曲库加载失败：$error")
            }
        )
        loading = false
    }

    LaunchedEffect(Unit) { load(false) }

    val categories = remember(songs) {
        listOf("全部") + songs.map { it.category }.filter { it.isNotBlank() }.distinct()
    }
    val versions = remember(songs) {
        listOf("全部") + songs.map { it.version }.filter { it.isNotBlank() }.distinct().sortedDescending()
    }
    val filtered = remember(songs, query, typeFilter, categoryIndex, versionIndex, categories, versions) {
        val q = query.trim().lowercase()
        val category = categories.getOrElse(categoryIndex) { "全部" }
        val version = versions.getOrElse(versionIndex) { "全部" }
        val base = songs.filter { song ->
            when (typeFilter) {
                1 -> song.hasStd
                2 -> song.hasDx
                else -> true
            } &&
                (category == "全部" || song.category == category) &&
                (version == "全部" || song.version == version)
        }
        if (q.isBlank()) {
            base
        } else {
            // 有搜索词时，越相似越靠前；同分按版本新旧
            base.mapNotNull { song ->
                val score = relevance(song, q)
                if (score > 0) song to score else null
            }.sortedWith(
                compareByDescending<Pair<CatalogSong, Int>> { it.second }
                    .thenByDescending { versionRank(it.first.version) }
                    .thenBy { it.first.title }
            ).map { it.first }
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
            MaiTopBar(onBack = { nav.popBackStack() }, title = "曲库")
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (songs.isEmpty()) {
                    "国服曲目数据 · 来自 maimai-net.cn"
                } else {
                    "国服 ${songs.size} 首 · 从新版本往旧版本排列"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            MaiSearchBar(
                value = query,
                onValueChange = { query = it },
                placeholder = "搜索曲名 / 艺术家"
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("全部", "标准", "DX").forEachIndexed { index, label ->
                    MaiButton(
                        text = label,
                        style = if (typeFilter == index) MaiButtonStyle.Filled else MaiButtonStyle.Glass,
                        height = 40.dp,
                        onClick = { typeFilter = index },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MaiDropdown(
                    label = "分类",
                    options = categories,
                    selectedIndex = categoryIndex.coerceIn(0, categories.lastIndex),
                    onSelect = { categoryIndex = it },
                    modifier = Modifier.weight(1f)
                )
                MaiDropdown(
                    label = "版本",
                    options = versions,
                    selectedIndex = versionIndex.coerceIn(0, versions.lastIndex),
                    onSelect = { versionIndex = it },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "共 ${filtered.size} 首",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { scope.launch { load(true) } }, enabled = !loading) {
                    Text(if (loading) "更新中…" else "刷新")
                }
            }

            when {
                loading && songs.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }

                songs.isEmpty() -> EmptyHint(
                    icon = Icons.Rounded.LibraryMusic,
                    title = "曲库还没加载",
                    body = error.ifBlank { "连上电脑端后会自动下载曲库" }
                )

                filtered.isEmpty() -> EmptyHint(
                    icon = Icons.Rounded.LibraryMusic,
                    title = "没有匹配的曲目",
                    body = "换个关键词，或者把筛选改回「全部」"
                )

                else -> LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered) { song -> SongRow(song = song, baseUrl = config.baseUrl) }
                }
            }
        }
    }
}

@Composable
private fun SongRow(song: CatalogSong, baseUrl: String) {
    GlassSurface(modifier = Modifier.fillMaxWidth(), corner = 18.dp) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val cover = SongCatalogRepository.coverUrl(baseUrl, song.imageFile)
            if (cover.isNotBlank()) {
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = song.artist.ifBlank { "未知艺术家" },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                if (song.hasStd) {
                    LevelChips(label = "STD", levels = song.std, accent = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(4.dp))
                }
                if (song.hasDx) {
                    LevelChips(label = "DX", levels = song.dx, accent = MaterialTheme.colorScheme.tertiary)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${song.category} · ${song.version}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LevelChips(label: String, levels: List<String>, accent: androidx.compose.ui.graphics.Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = accent,
            modifier = Modifier.width(24.dp)
        )
        DIFF_SHORT.forEachIndexed { index, short ->
            val value = levels.getOrElse(index) { "" }
            if (value.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(text = short, fontSize = 9.sp, color = accent.copy(alpha = 0.75f))
                    Spacer(Modifier.width(3.dp))
                    Text(text = value, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = accent)
                }
            }
        }
    }
}

/** 搜索相似度：完全相同 > 前缀 > 包含 > 字符按序出现；别名一起参与。 */
private fun relevance(song: CatalogSong, query: String): Int {
    if (query.isBlank()) return 0
    var best = 0
    (listOf(song.title) + song.aliases).forEach { name ->
        val text = name.lowercase()
        val score = when {
            text == query -> 100
            text.startsWith(query) -> 90
            text.contains(query) -> 75
            fuzzyContains(text, query) -> 50
            else -> 0
        }
        if (score > best) best = score
    }
    if (best == 0 && song.artist.lowercase().contains(query)) best = 30
    if (best == 0 && song.category.lowercase().contains(query)) best = 15
    return best
}

/** 字符按顺序出现就算命中，避免大小写和中间字符干扰。 */
private fun fuzzyContains(text: String, query: String): Boolean {
    var index = 0
    for (ch in text) {
        if (index < query.length && ch == query[index]) index++
        if (index == query.length) return true
    }
    return false
}
