package com.sdgb.toolbox.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "mai_toolbox")

/**
 * 全部本地状态。账号、成绩、收藏、上传历史、电脑端配置都落在这里，
 * 应用重启后原样恢复。
 */
class AppStore(private val context: Context) {

    private object Keys {
        val accounts = stringPreferencesKey("accounts")
        val currentAccount = stringPreferencesKey("current_account")
        val pcConfig = stringPreferencesKey("pc_config")
        val scores = stringPreferencesKey("scores")
        val uploads = stringPreferencesKey("uploads")
        val favorites = stringPreferencesKey("favorites")
        val machines = stringPreferencesKey("machines")
        val renderAlgorithm = stringPreferencesKey("render_algorithm")
        val desktopToken = stringPreferencesKey("desktop_token")
        val themeMode = stringPreferencesKey("theme_mode")
        val themeSeed = stringPreferencesKey("theme_seed")
        val lastCommandId = stringPreferencesKey("last_command_id")
        val desktopUser = stringPreferencesKey("desktop_user")
    }

    // ---------------- 账号 ----------------

    val accounts: Flow<List<MaiAccount>> = context.dataStore.data.map { p ->
        parseArray(p[Keys.accounts]) { MaiAccount.fromJson(it) }
    }

    val currentAccountId: Flow<String> = context.dataStore.data.map { it[Keys.currentAccount] ?: "" }

    suspend fun currentAccount(): MaiAccount? {
        val id = currentAccountId.first()
        return accounts.first().firstOrNull { it.localId == id }
            ?: accounts.first().firstOrNull()
    }

    suspend fun upsertAccount(account: MaiAccount) {
        val list = accounts.first().toMutableList()
        val idx = list.indexOfFirst { it.localId == account.localId || it.userId == account.userId }
        if (idx >= 0) list[idx] = account.copy(localId = list[idx].localId) else list.add(account)
        writeAccounts(list)
        if (currentAccountId.first().isBlank() || idx < 0) {
            setCurrentAccount(if (idx >= 0) list[idx].localId else account.localId)
        }
    }

    suspend fun removeAccount(localId: String) {
        val list = accounts.first().filterNot { it.localId == localId }
        writeAccounts(list)
        if (currentAccountId.first() == localId) {
            setCurrentAccount(list.firstOrNull()?.localId ?: "")
        }
    }

    suspend fun setCurrentAccount(localId: String) {
        context.dataStore.edit { it[Keys.currentAccount] = localId }
    }

    private suspend fun writeAccounts(list: List<MaiAccount>) {
        val arr = list.toJsonArray { it.toJson() }
        context.dataStore.edit { it[Keys.accounts] = arr.toString() }
    }

    // ---------------- 成绩 ----------------

    val scores: Flow<List<SongScore>> = context.dataStore.data.map { p ->
        parseArray(p[Keys.scores]) { SongScore.fromJson(it) }
    }

    suspend fun replaceScores(list: List<SongScore>) {
        val arr = list.toJsonArray { it.toJson() }
        context.dataStore.edit { it[Keys.scores] = arr.toString() }
    }

    suspend fun upsertScore(score: SongScore) {
        val list = scores.first().toMutableList()
        val idx = list.indexOfFirst { it.musicId == score.musicId && it.level == score.level }
        if (idx >= 0) list[idx] = score else list.add(score)
        replaceScores(list)
    }

    // ---------------- 收藏 ----------------

    val favorites: Flow<List<FavoriteItem>> = context.dataStore.data.map { p ->
        parseArray(p[Keys.favorites]) { FavoriteItem.fromJson(it) }
    }

    suspend fun replaceFavorites(list: List<FavoriteItem>) {
        val arr = list.toJsonArray { it.toJson() }
        context.dataStore.edit { it[Keys.favorites] = arr.toString() }
    }

    // ---------------- 机厅 ----------------

    val machines: Flow<List<MachineHall>> = context.dataStore.data.map { p ->
        parseArray(p[Keys.machines]) { MachineHall.fromJson(it) }
    }

    suspend fun upsertMachine(machine: MachineHall) {
        val list = machines.first().toMutableList()
        val idx = list.indexOfFirst { it.id == machine.id }
        if (idx >= 0) list[idx] = machine else list.add(0, machine)
        val arr = list.toJsonArray { it.toJson() }
        context.dataStore.edit { it[Keys.machines] = arr.toString() }
    }

    suspend fun removeMachine(id: String) {
        val list = machines.first().filterNot { it.id == id }
        val arr = list.toJsonArray { it.toJson() }
        context.dataStore.edit { it[Keys.machines] = arr.toString() }
    }

    // ---------------- 上传历史 ----------------

    val uploads: Flow<List<UploadRecord>> = context.dataStore.data.map { p ->
        parseArray(p[Keys.uploads]) { UploadRecord.fromJson(it) }
    }

    suspend fun addUpload(record: UploadRecord) {
        val list = (listOf(record) + uploads.first()).take(50)
        val arr = list.toJsonArray { it.toJson() }
        context.dataStore.edit { it[Keys.uploads] = arr.toString() }
    }

    // ---------------- 电脑端配置 ----------------

    val pcConfig: Flow<PcConfig> = context.dataStore.data.map { p ->
        val cfg = p[Keys.pcConfig]?.let {
            runCatching { PcConfig.fromJson(JSONObject(it)) }.getOrDefault(PcConfig())
        } ?: PcConfig()
        if (cfg.baseUrl.isBlank()) cfg.copy(baseUrl = DESKTOP_SERVER_URL) else cfg
    }

    suspend fun savePcConfig(config: PcConfig) {
        context.dataStore.edit { it[Keys.pcConfig] = config.toJson().toString() }
    }

    /** 把服务器地址钉死到内网穿透入口；旧版本留下的局域网 IP 会被替换掉，令牌保留。 */
    suspend fun pinServerUrl() {
        val cfg = pcConfig.first()
        val normalized = normalizeServerUrl(cfg.baseUrl)
        if (normalized != DESKTOP_SERVER_URL) {
            savePcConfig(cfg.copy(baseUrl = DESKTOP_SERVER_URL))
        }
    }

    // ---------------- 渲染算法 ----------------

    val renderAlgorithm: Flow<String> = context.dataStore.data.map {
        it[Keys.renderAlgorithm] ?: "B50(B35+B15)"
    }

    suspend fun setRenderAlgorithm(value: String) {
        context.dataStore.edit { it[Keys.renderAlgorithm] = value }
    }

    // ---------------- 外观与电脑端 ----------------

    val desktopToken: Flow<String> = context.dataStore.data.map { it[Keys.desktopToken] ?: "" }

    suspend fun setDesktopToken(token: String) {
        context.dataStore.edit { it[Keys.desktopToken] = token }
    }

    val desktopUser: Flow<String> = context.dataStore.data.map { it[Keys.desktopUser] ?: "" }

    suspend fun setDesktopUser(name: String) {
        context.dataStore.edit { it[Keys.desktopUser] = name }
    }

    val themeMode: Flow<String> = context.dataStore.data.map { it[Keys.themeMode] ?: "system" }

    val themeSeed: Flow<String> = context.dataStore.data.map { it[Keys.themeSeed] ?: "#6750A4" }

    suspend fun setThemeSetting(mode: String, seed: String) {
        context.dataStore.edit {
            it[Keys.themeMode] = mode
            it[Keys.themeSeed] = seed
        }
    }

    val lastCommandId: Flow<Long> = context.dataStore.data.map {
        it[Keys.lastCommandId]?.toLongOrNull() ?: 0L
    }

    suspend fun setLastCommandId(id: Long) {
        context.dataStore.edit { it[Keys.lastCommandId] = id.toString() }
    }

    // ---------------- 工具 ----------------

    private fun <T> parseArray(raw: String?, conv: (JSONObject) -> T): List<T> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { conv(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }
}
