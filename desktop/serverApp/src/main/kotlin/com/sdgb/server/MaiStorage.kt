package com.sdgb.server

import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * 存储适配层。
 *
 * 现在的实现是 [JsonFileStorage]（单个 store.json）。
 * 你把库给我的时候，只需要另写一个类实现 [load] / [save] 两个方法，
 * 然后在 `Main.kt` 里把 `JsonFileStorage()` 换掉即可，业务代码一行都不用动。
 *
 * 之所以只暴露这两个方法：整套状态本来就以 [StoreData] 为单位读写，
 * 拆成细粒度 SQL 反而会让"把库换成你的"这件事变复杂。
 */
interface MaiStorage {
    fun load(): StoreData
    fun save(data: StoreData)
}

/** 默认实现：`%APPDATA%/MaiDesktop/store.json`。 */
class JsonFileStorage(
    private val dir: File = File(
        System.getenv("APPDATA") ?: System.getProperty("user.home"),
        "MaiDesktop"
    )
) : MaiStorage {

    private val file = File(dir, "store.json")

    override fun load(): StoreData {
        dir.mkdirs()
        return runCatching {
            if (file.exists()) StoreData.from(JSONObject(file.readText(Charsets.UTF_8))) else null
        }.getOrNull() ?: StoreData()
    }

    override fun save(data: StoreData) {
        dir.mkdirs()
        val tmp = File(dir, "store.json.tmp")
        val bak = File(dir, "store.json.bak")
        tmp.writeText(data.toJson().toString(2), Charsets.UTF_8)
        // 先留一份上一版，再原子替换；避免进程被杀时留下半截 JSON
        if (file.exists()) runCatching {
            Files.copy(file.toPath(), bak.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        runCatching {
            Files.move(
                tmp.toPath(), file.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE
            )
        }.recoverCatching {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
