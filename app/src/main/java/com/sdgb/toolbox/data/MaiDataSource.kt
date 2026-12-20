package com.sdgb.toolbox.data

import kotlinx.coroutines.flow.first

/**
 * 手机端的数据来源扩展点。
 *
 * 默认只有本机 DataStore 一份数据。你想从别的地方导入（你自己的导出文件、
 * 你自己的服务、某个 CSV），写一个实现注册进 [DataSources] 就行，
 * 界面和上传流程都不用改。
 *
 * 这里刻意只给"读"：不提供"替你登录/上传"的动作入口。
 */
interface MaiDataSource {
    val id: String
    val displayName: String

    suspend fun fetchAccounts(): List<MaiAccount>
    suspend fun fetchScores(): List<SongScore>
    suspend fun fetchFavorites(): List<FavoriteItem>
}

object DataSources {
    private val registry = linkedMapOf<String, MaiDataSource>()

    fun register(source: MaiDataSource) {
        registry[source.id] = source
    }

    fun all(): List<MaiDataSource> = registry.values.toList()

    fun get(id: String): MaiDataSource? = registry[id]

    /** 把某个数据源的内容合并进本机库。 */
    suspend fun importInto(store: AppStore, id: String): Result<Int> {
        val source = get(id) ?: return Result.failure(IllegalArgumentException("没有这个数据源：$id"))
        return runCatching {
            var count = 0
            source.fetchAccounts().forEach { store.upsertAccount(it); count++ }
            val scores = store.scores.first().toMutableList()
            source.fetchScores().forEach { incoming ->
                val idx = scores.indexOfFirst {
                    it.musicId == incoming.musicId && it.level == incoming.level
                }
                if (idx >= 0) scores[idx] = incoming else scores.add(incoming)
                count++
            }
            if (scores.isNotEmpty()) store.replaceScores(scores)
            val favorites = store.favorites.first().toMutableList()
            source.fetchFavorites().forEach { incoming ->
                val idx = favorites.indexOfFirst {
                    it.kind == incoming.kind && it.itemId == incoming.itemId
                }
                if (idx >= 0) favorites[idx] = incoming else favorites.add(incoming)
                count++
            }
            if (favorites.isNotEmpty()) store.replaceFavorites(favorites)
            count
        }
    }
}
