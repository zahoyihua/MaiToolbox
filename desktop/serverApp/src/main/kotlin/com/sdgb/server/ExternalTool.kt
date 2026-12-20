package com.sdgb.server

data class ToolStatus(val running: Boolean, val detail: String)

/**
 * 外部程序接入点。
 *
 * 只做三件事：启停、看状态、拉只读结果。
 * 想接别的程序，实现这个接口再在入口里换成你的实现即可。
 */
interface ExternalTool {
    val id: String
    val displayName: String
    fun status(): ToolStatus
    fun start(): Result<String>
    fun stop(): Result<String>

    /** 拉取工具自己的只读数据（JSON 文本）。 */
    fun read(limit: Int): Result<String>
}

/**
 * 把 mai-gateway 包装成 ExternalTool：
 * 启停交给 [GatewayProcess]，只读抓包走管理口。
 */
class GatewayTool(
    private val client: GatewayClient,
    private val process: GatewayProcess
) : ExternalTool {
    override val id: String = "gateway"
    override val displayName: String = "Mai Gateway"

    override fun status(): ToolStatus {
        if (process.ownedRunning) return ToolStatus(true, "运行中（本服务启动）")
        val probe = client.status()
        return if (probe.optBoolean("running")) {
            ToolStatus(true, "运行中（外部启动）")
        } else {
            ToolStatus(false, probe.optString("detail", "已停止"))
        }
    }

    override fun start(): Result<String> = process.startIfNeeded()

    override fun stop(): Result<String> = process.stop()

    override fun read(limit: Int): Result<String> = client.entries(limit).map { it.toString() }
}
