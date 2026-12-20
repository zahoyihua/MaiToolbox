package com.sdgb.server

import org.json.JSONObject

/**
 * 服务端事件出口。
 *
 * 注册、登录、上传、下发指令这些"发生了什么"会通过这里抛出来，
 * 你自己接一个实现就能把事件转给任意系统（写自己的库、发 webhook、打日志）。
 *
 * 注意：这里**只有通知**，没有"帮你执行动作"的入口。
 */
interface EventSink {
    fun emit(event: MaiEvent)
}

data class MaiEvent(
    val type: String,
    val userId: String,
    val at: Long = System.currentTimeMillis(),
    val data: Map<String, Any?> = emptyMap()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("type", type)
        put("userId", userId)
        put("at", at)
        put("data", JSONObject(data))
    }
}

/** 默认：什么都不做。 */
object NoopEventSink : EventSink {
    override fun emit(event: MaiEvent) = Unit
}

/** 方便调试：同时写进界面日志。 */
class LoggingEventSink(private val log: (String) -> Unit) : EventSink {
    override fun emit(event: MaiEvent) {
        log("事件 ${event.type} · ${event.userId.take(8)}")
    }
}
