package com.sdgb.server

import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * mai-gateway 的进程生命周期。
 *
 * 服务端启动时顺带拉起网关，退出时关掉；已经有人在跑（管理口能应答）就不重复启动。
 * 网关的管理端口、抓包目录都从 gateway.ini 读，不写死。
 */
class GatewayProcess(
    private val client: GatewayClient,
    private val nodeExe: String,
    private val log: (String) -> Unit
) {
    private val lock = Any()

    @Volatile
    private var process: Process? = null

    /** 是否由本服务启动且仍然存活。 */
    val ownedRunning: Boolean get() = process?.isAlive == true

    /**
     * 确保网关在跑。
     * @param waitSeconds 启动后等管理口就绪的最长时间
     */
    fun startIfNeeded(waitSeconds: Int = 15): Result<String> = synchronized(lock) {
        runCatching {
            if (client.adminReachable()) return@runCatching "网关已在运行（外部启动）"
            if (process?.isAlive == true) return@runCatching "网关已在运行"

            val script = client.script
            require(script.isFile) {
                "找不到网关脚本：${script.path}（用 MAI_GATEWAY_PATH 或 server.ini [gateway] Script 指定）"
            }
            val output = File(script.parentFile, "gateway.out.log")
            val started = ProcessBuilder(nodeExe, script.name)
                .directory(script.parentFile)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(output))
                .start()
            process = started
            log("正在启动网关 ${script.name}（PID ${started.pid()}，node=$nodeExe）")

            val deadline = System.currentTimeMillis() + waitSeconds * 1000L
            while (System.currentTimeMillis() < deadline) {
                if (!started.isAlive) {
                    process = null
                    error("网关启动后立刻退出：${tail(output)}")
                }
                if (client.adminReachable()) {
                    log("网关已就绪：${client.adminBase}")
                    return@runCatching "已启动 gateway.js（PID ${started.pid()}）"
                }
                Thread.sleep(400)
            }
            error("网关 ${waitSeconds}s 内没能在 ${client.adminBase} 响应，看 ${output.path}：${tail(output)}")
        }
    }

    /** 关掉由本服务启动的网关；外部启动的不动。 */
    fun stop(): Result<String> = synchronized(lock) {
        runCatching {
            val running = process
            if (running == null || !running.isAlive) {
                process = null
                return@runCatching "当前没有由本服务启动的网关"
            }
            running.destroy()
            if (!running.waitFor(5, TimeUnit.SECONDS)) running.destroyForcibly()
            process = null
            // Windows 上 destroy 不会触发 Node 的 SIGTERM 处理，hosts 可能没还原
            log("网关已停止；如 hosts 仍指向本机，运行 mai-gateway\\restore.ps1 还原")
            "已停止网关"
        }
    }

    fun stopSilently() {
        runCatching { stop() }
    }

    private fun tail(file: File, maxLines: Int = 6): String = runCatching {
        if (!file.isFile) return@runCatching ""
        RandomAccessFile(file, "r").use { raf ->
            val length = raf.length()
            val start = (length - 8000).coerceAtLeast(0)
            raf.seek(start)
            val bytes = ByteArray((length - start).toInt())
            raf.readFully(bytes)
            String(bytes, Charsets.UTF_8).split('\n')
                .filter { it.isNotBlank() }
                .takeLast(maxLines)
                .joinToString(" | ")
        }
    }.getOrDefault("")
}
