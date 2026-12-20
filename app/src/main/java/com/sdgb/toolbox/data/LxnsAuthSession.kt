package com.sdgb.toolbox.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.URI

/** 落雪授权的进度：界面只观察它，不再自己持有端口和协程。 */
sealed interface LxnsAuthState {
    data object Idle : LxnsAuthState
    data object Waiting : LxnsAuthState
    data class Imported(val result: ImportResult) : LxnsAuthState
    data class Failed(val message: String) : LxnsAuthState
}

/**
 * 落雪 OAuth 的一次完整授权流程。
 *
 * 放在全局单例里而不是 Composable 里，是因为浏览器接管的这几秒里
 * 界面随时可能被系统回收/重建；监听端口和等待回调必须活得更久。
 */
object LxnsAuthSession {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<LxnsAuthState>(LxnsAuthState.Idle)
    val state: StateFlow<LxnsAuthState> = _state.asStateFlow()

    private var job: Job? = null
    private var server: LxnsCallbackServer? = null

    val running: Boolean get() = job?.isActive == true

    fun start(context: Context, baseUrl: String, token: String) {
        if (running) return
        _state.value = LxnsAuthState.Waiting
        val app = context.applicationContext
        job = scope.launch {
            val auth = PcBridgeHolder.client.lxnsAuthStart(baseUrl, token).getOrElse {
                _state.value = LxnsAuthState.Failed(it.message ?: "发起授权失败")
                return@launch
            }
            val port = runCatching { URI(auth.redirectUri).port }.getOrDefault(-1)
                .let { if (it > 0) it else 8737 }
            val listener = LxnsCallbackServer(port)
            server = listener
            listener.bind().onFailure {
                _state.value = LxnsAuthState.Failed("本机 $port 端口被占用，接不到授权回调：${it.message}")
                server = null
                return@launch
            }
            try {
                runCatching {
                    app.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(auth.url))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.onFailure {
                    _state.value = LxnsAuthState.Failed("打不开浏览器：${it.message}")
                }
                if (_state.value is LxnsAuthState.Failed) return@launch

                val code = listener.awaitCode()
                val result = PcBridgeHolder.client
                    .lxnsAuthExchange(baseUrl, token, code, auth.state)
                    .getOrElse {
                        _state.value = LxnsAuthState.Failed(it.message ?: "导入失败")
                        return@launch
                    }
                _state.value = if (result.scores.isEmpty()) {
                    LxnsAuthState.Failed("落雪里没有成绩，先在落雪上传成绩再回来")
                } else {
                    LxnsAuthState.Imported(result)
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = LxnsAuthState.Failed(e.message ?: "等待授权失败")
            } finally {
                listener.close()
                server = null
            }
        }
    }

    /** 静默更新：不打开浏览器，直接用扫码内容和 refresh_token 找落雪要新数据。 */
    fun update(baseUrl: String, token: String, scan: String, refreshToken: String) {
        if (running) return
        _state.value = LxnsAuthState.Waiting
        job = scope.launch {
            PcBridgeHolder.client.lxnsUpdate(baseUrl, token, scan, refreshToken)
                .onSuccess { _state.value = LxnsAuthState.Imported(it) }
                .onFailure { _state.value = LxnsAuthState.Failed(it.message ?: "更新失败") }
        }
    }

    /** 用户点了「取消等待」，或者界面要重置时调用。 */
    fun cancel() {
        server?.close()
        job?.cancel()
        job = null
        _state.value = LxnsAuthState.Idle
    }

    /** 结果已经写进本地库，回到 Idle，避免下次进页面又弹一遍。 */
    fun consume() {
        _state.value = LxnsAuthState.Idle
    }
}
