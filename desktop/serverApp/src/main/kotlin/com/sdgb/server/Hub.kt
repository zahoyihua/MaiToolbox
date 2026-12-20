package com.sdgb.server

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 全局可观察状态：HTTP 线程写、Compose 读。 */
object Hub {
    val logs = mutableStateListOf<String>()
    var data by mutableStateOf(StoreData())
    var running by mutableStateOf(false)
    var port by mutableStateOf(8737)

    /** 界面上正在查看的用户。 */
    var selectedUserId by mutableStateOf("")

    /** 外部程序（可空：没配置就是 null）。 */
    var tool: ExternalTool? = null

    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    fun pushLog(line: String) {
        logs.add(0, "[${fmt.format(Date())}] $line")
        if (logs.size > 400) {
            logs.removeRange(300, logs.size)
        }
    }
}
