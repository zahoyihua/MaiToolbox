package com.sdgb.toolbox.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** 一件机台收藏品（头像 / 名牌 / 称号 / 边框 / 票券）。 */
data class CollectionItem(
    val kind: String,
    val id: Int,
    val name: String,
    val genre: String,
    val rare: String,
    val version: String,
    val detail: String
)

/**
 * 缩略图在 assets 里的路径；称号没有官方图，返回 null 由界面自己画文字徽章。
 *
 * 图片由机台 AssetBundle 批量导出后缩成 96px（头像）与 128×56（边框 / 名牌）的 JPEG。
 */
fun CollectionItem.thumbAsset(): String? {
    val code = when (kind) {
        "头像" -> "icon"
        "边框" -> "frame"
        "名牌" -> "plate"
        else -> return null
    }
    return "collection_thumbs/${code}_$id.jpg"
}

/**
 * 全量收藏品目录。
 *
 * `assets/collections.json` 由机台 HDD 的 `A000/{icon,plate,title,frame,ticket}` 生成，
 * 和本机有没有这件收藏品无关，只用于查询。
 */
object CollectionRepository {

    val kinds = listOf("头像", "名牌", "称号", "边框", "票券")

    private var cache: List<CollectionItem>? = null

    suspend fun load(context: Context): List<CollectionItem> = withContext(Dispatchers.IO) {
        cache ?: runCatching {
            val text = context.assets.open("collections.json").bufferedReader().use { it.readText() }
            parse(JSONArray(text)).also { cache = it }
        }.getOrDefault(emptyList())
    }

    private fun parse(arr: JSONArray): List<CollectionItem> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        CollectionItem(
            kind = o.optString("kind"),
            id = o.optInt("id"),
            name = o.optString("name"),
            genre = o.optString("genre"),
            rare = o.optString("rare"),
            version = o.optString("version"),
            detail = o.optString("detail")
        )
    }.sortedWith(compareBy<CollectionItem> { kinds.indexOf(it.kind).let { k -> if (k < 0) 99 else k } }.thenBy { it.id })
}
