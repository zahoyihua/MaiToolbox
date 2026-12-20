package com.sdgb.toolbox.data

/**
 * 手机端"外部程序"的只读视图。
 *
 * 只拿状态，不给启停、不读请求内容。后续要接别的东西，
 * 在这里加一个数据类 + 一个实现 [RemoteTool] 的类即可。
 */
data class ToolSnapshot(
    val configured: Boolean,
    val name: String,
    val running: Boolean,
    val detail: String
)

interface RemoteTool {
    val id: String
    val displayName: String
    suspend fun snapshot(baseUrl: String, token: String): Result<ToolSnapshot>
}

object RemoteTools {
    private val registry = linkedMapOf<String, RemoteTool>()

    fun register(tool: RemoteTool) {
        registry[tool.id] = tool
    }

    fun all(): List<RemoteTool> = registry.values.toList()
}
