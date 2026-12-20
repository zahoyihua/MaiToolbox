package com.sdgb.toolbox.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** 区域里的一件收藏品。 */
data class AreaTreasure(
    val id: Int,
    val name: String,
    val type: String,
    val count: Int,
    val distance: Int
)

/** 一个跑区用的区域。 */
data class MaiArea(
    val id: Int,
    val code: String,
    val name: String,
    val island: String,
    val color: String,
    val open: String,
    val treasures: List<AreaTreasure>
)

/**
 * 区域数据（跑区查询）。
 *
 * `assets/areas.json` 由机台 HDD 的 `StreamingAssets/A000/map` 与 `mapTreasure` 生成，
 * 包含每个区域的收藏品、类型与距离；新版本在前。
 */
object AreaRepository {

    private var cache: List<MaiArea>? = null

    suspend fun load(context: Context): List<MaiArea> = withContext(Dispatchers.IO) {
        cache ?: runCatching {
            val text = context.assets.open("areas.json").bufferedReader().use { it.readText() }
            parse(JSONArray(text)).also { cache = it }
        }.getOrDefault(emptyList())
    }

    private fun parse(arr: JSONArray): List<MaiArea> = (0 until arr.length()).mapNotNull { index ->
        val o = arr.optJSONObject(index) ?: return@mapNotNull null
        val treasures = o.optJSONArray("treasures")?.let { list ->
            (0 until list.length()).mapNotNull { i ->
                val t = list.optJSONObject(i) ?: return@mapNotNull null
                AreaTreasure(
                    id = t.optInt("id"),
                    name = t.optString("name"),
                    type = t.optString("type"),
                    count = t.optInt("count", 1),
                    distance = t.optInt("distance")
                )
            }
        } ?: emptyList()
        MaiArea(
            id = o.optInt("id"),
            code = o.optString("code"),
            name = o.optString("name"),
            island = o.optString("island"),
            color = o.optString("color"),
            open = o.optString("open"),
            treasures = treasures
        )
    }
}

/** 收藏品类型的中文名。 */
fun treasureTypeName(type: String): String = when (type) {
    "Character" -> "角色"
    "MapTaskMusic", "Music" -> "乐曲"
    "NamePlate" -> "名牌"
    "Frame" -> "边框"
    "Title" -> "称号"
    "Icon" -> "头像"
    "Plate" -> "底板"
    "Partner" -> "旅行伙伴"
    "Ticket" -> "票券"
    else -> type.ifBlank { "收藏品" }
}
