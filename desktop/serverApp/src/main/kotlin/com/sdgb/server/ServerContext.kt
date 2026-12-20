package com.sdgb.server

import com.sdgb.shared.UserDto
import org.json.JSONObject

/**
 * 路由之间共享的依赖。
 * 所有路由只拿这一份，新增路由不必再改构造函数列表。
 */
class ServerContext(
    val store: DesktopStore,
    val config: ServerConfig,
    val log: (String) -> Unit,
    val onChanged: (StoreData) -> Unit,
    val events: EventSink,
    val tool: ExternalTool?,
    val gateway: GatewayClient?,
    val http: HttpResponder
) {
    /** 给 /api/auth/me 用的数据概览。 */
    fun dataScopeJson(userId: String): JSONObject {
        val data = store.dataOf(userId)
        return JSONObject()
            .put("accountCount", data.accounts.size)
            .put("scoreCount", data.scores.size)
            .put("favoriteCount", data.favorites.size)
            .put("currentAccountId", data.currentAccountId)
    }

    fun userOf(token: String): UserDto? = store.userOfToken(token)
}
