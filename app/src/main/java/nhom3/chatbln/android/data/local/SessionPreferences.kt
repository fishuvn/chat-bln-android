package nhom3.chatbln.android.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import nhom3.chatbln.android.data.model.CachedUser
import nhom3.chatbln.android.data.model.ComposerCache

enum class UserPresenceMode(val rawValue: String, val title: String, val shortTitle: String) {
    ONLINE("ONLINE", "Trực tuyến (Online)", "Trực tuyến"),
    IDLE("IDLE", "Tạm vắng (Idle)", "Tạm vắng"),
    SLEEP("SLEEP", "Chế độ ngủ (Sleep)", "Chế độ ngủ"),
    DND("DND", "Không làm phiền (DND)", "Không làm phiền"),
    OFFLINE("OFFLINE", "Ẩn trạng thái (Offline)", "Ẩn trạng thái");

    companion object {
        fun fromRaw(raw: String?): UserPresenceMode {
            return when (raw?.trim()?.uppercase()) {
                "IDLE", "AWAY" -> IDLE
                "SLEEP" -> SLEEP
                "DND", "BUSY" -> DND
                "OFFLINE", "INVISIBLE" -> OFFLINE
                else -> ONLINE
            }
        }
    }
}

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "chat_bln_session_prefs"
)

class SessionPreferences(context: Context) {

    private val appContext = context.applicationContext
    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val composers = PreferenceDataStoreFactory.create {
        appContext.noBackupFilesDir.resolve("chat-composers.preferences_pb")
    }

    suspend fun readComposers(owner: String): ComposerCache {
        val raw = composers.data.first()[stringPreferencesKey(owner)] ?: return ComposerCache()
        return gson.fromJson(raw, ComposerCache::class.java).restored()
    }

    suspend fun saveComposers(owner: String, cache: ComposerCache) {
        val key = stringPreferencesKey(owner)
        composers.edit {
            if (cache.drafts.isEmpty() && cache.pending.isEmpty()) it.remove(key)
            else it[key] = gson.toJson(cache)
        }
    }

    @Volatile
    var currentToken: String? = null
        private set

    @Volatile
    var currentBaseUrl: String = DEFAULT_PRODUCTION_BASE_URL
        private set

    init {
        scope.launch {
            appContext.sessionDataStore.data.collectLatest { prefs ->
                currentToken = prefs[KEY_AUTH_TOKEN]?.takeIf { it.isNotBlank() }
                currentBaseUrl = normalizeServerUrl(prefs[KEY_SERVER_BASE_URL])
            }
        }
    }

    val tokenFlow: Flow<String?> = appContext.sessionDataStore.data.map { prefs ->
        prefs[KEY_AUTH_TOKEN]?.takeIf { it.isNotBlank() }
    }

    val chatSessionFlow = appContext.sessionDataStore.data.map { prefs ->
        val user = prefs[KEY_CACHED_USER]?.takeIf { !prefs[KEY_AUTH_TOKEN].isNullOrBlank() }?.let { raw ->
            runCatching { gson.fromJson(raw, CachedUser::class.java) }.getOrNull()
        }
        user to normalizeServerUrl(prefs[KEY_SERVER_BASE_URL])
    }

    val darkModeFlow: Flow<Boolean?> = appContext.sessionDataStore.data.map { prefs ->
        prefs[KEY_DARK_MODE]
    }

    val dynamicColorFlow: Flow<Boolean> = appContext.sessionDataStore.data.map { prefs ->
        prefs[KEY_DYNAMIC_COLOR] ?: false
    }

    val presenceModeFlow: Flow<UserPresenceMode> = appContext.sessionDataStore.data.map { prefs ->
        UserPresenceMode.fromRaw(prefs[KEY_PRESENCE_MODE])
    }

    val serverBaseUrlFlow: Flow<String> = appContext.sessionDataStore.data.map { prefs ->
        normalizeServerUrl(prefs[KEY_SERVER_BASE_URL])
    }

    suspend fun awaitInitialSession(): Pair<String?, CachedUser?> {
        val prefs = appContext.sessionDataStore.data.first()
        val token = prefs[KEY_AUTH_TOKEN]?.takeIf { it.isNotBlank() }
        val baseUrl = normalizeServerUrl(prefs[KEY_SERVER_BASE_URL])
        currentToken = token
        currentBaseUrl = baseUrl
        val user = prefs[KEY_CACHED_USER]?.let { raw ->
            runCatching { gson.fromJson(raw, CachedUser::class.java) }.getOrNull()
        }
        return token to user
    }

    suspend fun saveAuthSession(token: String, user: CachedUser, server: String) {
        val cleanToken = token.trim()
        appContext.sessionDataStore.edit { prefs ->
            check(normalizeServerUrl(prefs[KEY_SERVER_BASE_URL]) == server) { "Máy chủ đã thay đổi. Vui lòng đăng nhập lại." }
            currentToken = cleanToken
            prefs[KEY_AUTH_TOKEN] = cleanToken
            prefs[KEY_CACHED_USER] = gson.toJson(user)
        }
    }

    suspend fun updateCachedUser(user: CachedUser) {
        appContext.sessionDataStore.edit { prefs ->
            val cached = prefs[KEY_CACHED_USER] ?: return@edit
            if (gson.fromJson(cached, CachedUser::class.java).id == user.id) prefs[KEY_CACHED_USER] = gson.toJson(user)
        }
    }

    suspend fun clearAuthSession() {
        currentToken = null
        appContext.sessionDataStore.edit { prefs ->
            prefs.remove(KEY_AUTH_TOKEN)
            prefs.remove(KEY_CACHED_USER)
        }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        appContext.sessionDataStore.edit { prefs ->
            prefs[KEY_DARK_MODE] = enabled
        }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        appContext.sessionDataStore.edit { prefs ->
            prefs[KEY_DYNAMIC_COLOR] = enabled
        }
    }

    suspend fun setPresenceMode(mode: UserPresenceMode) {
        appContext.sessionDataStore.edit { prefs ->
            prefs[KEY_PRESENCE_MODE] = mode.rawValue
        }
    }

    suspend fun setServerBaseUrl(rawUrl: String): String {
        val normalized = validServerUrl(rawUrl) ?: return currentBaseUrl
        if (normalized == currentBaseUrl) return normalized
        appContext.sessionDataStore.edit { prefs ->
            prefs.remove(KEY_AUTH_TOKEN)
            prefs.remove(KEY_CACHED_USER)
            prefs[KEY_SERVER_BASE_URL] = normalized
        }
        currentToken = null
        currentBaseUrl = normalized
        return normalized
    }

    fun buildWebSocketUrl(baseUrl: String = currentBaseUrl): String {
        val clean = normalizeServerUrl(baseUrl)
        val wsBase = when {
            clean.startsWith("https://", ignoreCase = true) ->
                "wss://" + clean.removePrefix("https://").removePrefix("HTTPS://")
            clean.startsWith("http://", ignoreCase = true) ->
                "ws://" + clean.removePrefix("http://").removePrefix("HTTP://")
            else -> "ws://$clean"
        }
        return "${wsBase.trimEnd('/')}/ws-native"
    }

    companion object {
        const val DEFAULT_PRODUCTION_BASE_URL = "https://chat-bln.fishu.io.vn"
        const val DEFAULT_EMULATOR_BASE_URL = "http://10.0.2.2:8088"
        const val RETROFIT_PLACEHOLDER_API_URL = "http://10.0.2.2:8088/api/"

        private val KEY_AUTH_TOKEN = stringPreferencesKey("auth_token")
        private val KEY_CACHED_USER = stringPreferencesKey("cached_user_json")
        private val KEY_DARK_MODE = booleanPreferencesKey("dark_mode")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val KEY_PRESENCE_MODE = stringPreferencesKey("presence_mode")
        private val KEY_SERVER_BASE_URL = stringPreferencesKey("server_base_url")

        fun validServerUrl(input: String): String? {
            val base = normalizeServerUrl(input)
            val url = base.toHttpUrlOrNull() ?: return null
            if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null ||
                url.fragment != null || "://" in base.substringAfter("://")) return null
            return base
        }

        fun normalizeServerUrl(input: String?): String {
            val trimmed = input?.trim().orEmpty()
            if (trimmed.isEmpty()) return DEFAULT_PRODUCTION_BASE_URL

            val withScheme = if (
                trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                val scheme = if (shouldDefaultToCleartextHttp(trimmed)) "http" else "https"
                "$scheme://$trimmed"
            }

            val cleaned = withScheme
                .trimEnd('/')
                .removeSuffix("/api")
                .removeSuffix("/ws-native")
                .trimEnd('/')
                .ifEmpty { DEFAULT_PRODUCTION_BASE_URL }

            return if (cleaned.equals("http://chat-bln.fishu.io.vn", ignoreCase = true)) {
                DEFAULT_PRODUCTION_BASE_URL
            } else {
                cleaned
            }
        }

        private fun shouldDefaultToCleartextHttp(rawHostPort: String): Boolean {
            val hostPort = rawHostPort.substringBefore('/').lowercase()
            if (hostPort.contains(":8088") || hostPort.contains(":8080") || hostPort.contains(":4200")) {
                return true
            }
            val hostOnly = hostPort.substringBefore(':')
            if (hostOnly == "localhost" || hostOnly.endsWith(".local")) {
                return true
            }
            val octets = hostOnly.split('.')
            if (octets.size == 4 && octets.all { it.toIntOrNull() != null }) {
                return true
            }
            return false
        }
    }
}
