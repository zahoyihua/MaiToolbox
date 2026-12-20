package com.sdgb.toolbox.data

import java.io.Closeable
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLDecoder

/**
 * 落雪 OAuth 回调的本地接收器。
 *
 * 应用后台登记的回调地址是 `http://127.0.0.1:8737/oauth/lxns/callback`，
 * 授权页在手机浏览器里打开，回调自然落到手机自己身上，所以由 App 在
 * 127.0.0.1:8737 起一个极简 HTTP 服务把 `code` 接住（Android 上没有
 * `com.sun.net.httpserver`，只能手写）。
 */
class LxnsCallbackServer(private val port: Int) : Closeable {

    private val server = ServerSocket()

    fun bind(): Result<Unit> = runCatching {
        server.reuseAddress = true
        server.bind(InetSocketAddress("127.0.0.1", port))
    }

    /**
     * 阻塞等待回调，返回授权码。要放到 IO 线程调用；
     * 超时或 [close] 之后会抛异常。
     */
    fun awaitCode(timeoutMs: Long = 300_000): String {
        server.soTimeout = 1_000
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val client = try {
                server.accept()
            } catch (e: SocketTimeoutException) {
                continue
            }
            client.use { socket ->
                socket.soTimeout = 3_000
                val reader = socket.getInputStream().bufferedReader()
                val requestLine = reader.readLine().orEmpty()
                // 请求头读到空行为止，回调参数都在请求行里。
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                }
                val target = requestLine.split(' ').getOrNull(1).orEmpty()
                val path = target.substringBefore('?')
                val params = parseParams(target.substringAfter('?', ""))
                val code = params["code"].orEmpty()
                val error = params["error"]
                val ok = path == CALLBACK_PATH && code.isNotBlank()
                respond(socket, ok, error)
                if (ok) return code
                if (!error.isNullOrBlank()) throw IllegalStateException("落雪授权失败：$error")
            }
        }
        throw IllegalStateException("等待落雪授权超时，请重新发起登录")
    }

    override fun close() {
        runCatching { server.close() }
    }

    private fun respond(socket: java.net.Socket, ok: Boolean, error: String?) {
        val title = if (ok) "授权完成" else "授权没有完成"
        val detail = if (ok) {
            "正在返回 MaiToolbox，没反应就点下面的按钮。"
        } else {
            (error ?: "没有拿到授权码，请回 App 重试。")
        }
        // 浏览器停在本机回调页上，主动用 intent:// 把用户带回 App
        val jump = if (ok) """
            <a class="btn" href="$DEEP_LINK">返回 MaiToolbox</a>
            <script>
              setTimeout(function () {
                location.href = "$INTENT_LINK";
              }, 300);
            </script>
        """.trimIndent() else ""
        val html = """
            <!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>$title</title>
            <style>body{margin:0;height:100vh;display:flex;align-items:center;justify-content:center;
            background:#121317;color:#e8e8ec;font-family:system-ui,-apple-system,sans-serif;text-align:center}
            div{padding:24px}h1{font-size:20px;margin:0 0 10px}p{margin:0 0 18px;color:#9aa0ad;font-size:14px;line-height:1.6}
            .btn{display:inline-block;padding:12px 22px;border-radius:999px;background:#4f7cff;color:#fff;
            text-decoration:none;font-size:15px}</style>
            </head><body><div><h1>$title</h1><p>$detail</p>$jump</div></body></html>
        """.trimIndent()
        val bytes = html.toByteArray(Charsets.UTF_8)
        socket.getOutputStream().apply {
            write(
                (
                    "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: text/html; charset=utf-8\r\n" +
                        "Content-Length: ${bytes.size}\r\n" +
                        "Connection: close\r\n\r\n"
                    ).toByteArray(Charsets.UTF_8)
            )
            write(bytes)
            flush()
        }
    }

    private fun parseParams(query: String): Map<String, String> =
        query.split('&').mapNotNull { pair ->
            if (pair.isBlank()) return@mapNotNull null
            val key = pair.substringBefore('=')
            val value = runCatching {
                URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
            }.getOrDefault(pair.substringAfter('=', ""))
            key to value
        }.toMap()

    private companion object {
        const val CALLBACK_PATH = "/oauth/lxns/callback"
        const val DEEP_LINK = "maitoolbox://oauth/lxns/callback"
        const val INTENT_LINK =
            "intent://oauth/lxns/callback#Intent;scheme=maitoolbox;package=com.sdgb.toolbox;end"
    }
}
