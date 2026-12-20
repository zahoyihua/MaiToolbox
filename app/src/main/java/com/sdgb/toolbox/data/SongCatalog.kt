package com.sdgb.toolbox.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

/**
 * 曲库里的一首歌。
 *
 * 等级各 5 档：BAS / ADV / EXP / MAS / Re:MAS，空串表示没有这一档。
 */
data class CatalogSong(
    val title: String,
    val artist: String,
    val category: String,
    val version: String,
    val imageFile: String,
    val std: List<String>,
    val dx: List<String>,
    /** 别名（数据源以后补上 aliases 字段时自动生效）。 */
    val aliases: List<String> = emptyList()
) {
    val hasStd: Boolean get() = std.any { it.isNotBlank() }
    val hasDx: Boolean get() = dx.any { it.isNotBlank() }
}

/**
 * 版本从新到旧。曲库默认按这个顺序排；数据源出现新版本时在这里补一行。
 */
private val VERSION_ORDER = listOf(
    "舞萌DX 2027", "舞萌DX 2026", "舞萌DX 2025", "舞萌DX 2024", "舞萌DX 2023",
    "舞萌DX 2022", "舞萌DX 2021", "舞萌DX",
    "FiNALE", "MiLK PLUS", "MiLK", "MURASAKi PLUS", "MURASAKi",
    "PiNK PLUS", "PiNK", "ORANGE PLUS", "ORANGE", "GreeN PLUS", "GreeN",
    "maimai PLUS", "maimai"
)

/** 越大越新；没列出的版本按年份兜底。 */
fun versionRank(version: String): Int {
    val v = version.trim()
    val index = VERSION_ORDER.indexOfFirst { it.equals(v, ignoreCase = true) }
    if (index >= 0) return 1000 - index
    val year = Regex("(20\\d{2})").find(v)?.groupValues?.get(1)?.toIntOrNull()
    if (year != null) return 500 + year % 100
    return 0
}

/**
 * 国服曲库（maidata.json）。
 *
 * 数据由电脑端下载并缓存，这里再存一份到应用私有目录：
 * 断网/连不上电脑端时用旧缓存，点刷新才强制拉取。
 */
object SongCatalogRepository {

    private const val CACHE = "song-catalog.json"
    private const val TTL_MS = 12 * 3600_000L

    suspend fun load(
        context: Context,
        client: PcClient,
        baseUrl: String,
        token: String,
        force: Boolean = false
    ): Result<List<CatalogSong>> = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, CACHE)
        val cached = runCatching {
            if (file.isFile) parse(JSONArray(file.readText(Charsets.UTF_8))) else null
        }.getOrNull()
        val fresh = file.isFile && System.currentTimeMillis() - file.lastModified() < TTL_MS
        if (!force && cached != null && fresh) return@withContext Result.success(cached)
        if (baseUrl.isBlank() || token.isBlank()) {
            return@withContext cached?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("先连上电脑端再加载曲库"))
        }
        client.songs(baseUrl, token, force).fold(
            onSuccess = { arr ->
                runCatching {
                    val tmp = File(context.filesDir, "$CACHE.tmp")
                    tmp.writeText(arr.toString(), Charsets.UTF_8)
                    if (!tmp.renameTo(file)) {
                        file.delete()
                        tmp.renameTo(file)
                    }
                }
                Result.success(parse(arr))
            },
            onFailure = { e -> cached?.let { Result.success(it) } ?: Result.failure(e) }
        )
    }

    /** 封面走电脑端代理，手机不用直连 GitHub。 */
    fun coverUrl(baseUrl: String, imageFile: String): String {
        if (imageFile.isBlank()) return ""
        val base = normalizeServerUrl(baseUrl).trimEnd('/')
        if (base.isBlank()) return ""
        return base + "/api/songs/cover?file=" + java.net.URLEncoder.encode(imageFile, "UTF-8")
    }

    private fun parse(arr: JSONArray): List<CatalogSong> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        val aliases = o.optJSONArray("aliases")?.let { list ->
            (0 until list.length()).mapNotNull { list.optString(it).takeIf(String::isNotBlank) }
        } ?: listOfNotNull(o.optString("alias").takeIf { it.isNotBlank() })
        CatalogSong(
            title = o.optString("title"),
            artist = o.optString("artist"),
            category = o.optString("category"),
            version = o.optString("version"),
            imageFile = o.optString("image_file"),
            std = listOf("lev_bas", "lev_adv", "lev_exp", "lev_mas", "lev_remas")
                .map { o.optString(it) },
            dx = listOf("dx_lev_bas", "dx_lev_adv", "dx_lev_exp", "dx_lev_mas", "dx_lev_remas")
                .map { o.optString(it) },
            aliases = aliases
        )
    }.sortedWith(
        compareByDescending<CatalogSong> { versionRank(it.version) }.thenBy { it.title }
    )
}
