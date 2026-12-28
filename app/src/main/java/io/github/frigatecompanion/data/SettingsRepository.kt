package io.github.frigatecompanion.data

import io.github.frigatecompanion.R
import androidx.annotation.StringRes
import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException

private val Context.dataStore by preferencesDataStore(name = "connection")

@Serializable
data class ConnectionSettings(
    val baseUrl: String = "",
    val username: String = "",
    /** Senhas nunca entram no arquivo de backup (@Transient): não saem do aparelho em texto puro. */
    @Transient val password: String = "",
    val rtspPort: Int = DEFAULT_RTSP_PORT,
    val rtspUsername: String = "",
    @Transient val rtspPassword: String = "",
    val liveMode: LiveMode = LiveMode.AUTO,
    /** SHA-256 (hex) do certificado autoassinado em que o usuário escolheu confiar. */
    val pinnedCertificate: String = "",
    /**
     * Endereço local opcional (ex.: http://192.168.1.10:5000). Quando o celular alcança esse
     * endereço (Wi-Fi de casa), o app usa ele no lugar do [baseUrl]; vazio = só o [baseUrl].
     */
    val localUrl: String = "",
    /** Certificado autoassinado confiado para o endereço local (se for https). */
    val localPinnedCertificate: String = "",
    /** true = [baseUrl] já foi trocado pelo endereço local (não é salvo, só em memória). */
    @Transient val usingLocal: Boolean = false,
) {
    val hasLocalAddress: Boolean get() = localUrl.isNotBlank()

    /** Certificados confiados, do endereço principal e do local. */
    val pinnedCertificates: Set<String>
        get() = setOf(pinnedCertificate, localPinnedCertificate).filterTo(mutableSetOf()) { it.isNotBlank() }

    /** A mesma conexão, mas apontando para o endereço local. */
    fun withLocalAddress(): ConnectionSettings =
        if (hasLocalAddress) copy(baseUrl = localUrl, usingLocal = true) else this

    val isConfigured: Boolean get() = baseUrl.isNotBlank()
    val hasCredentials: Boolean get() = username.isNotBlank()
    val host: String? get() = baseUrl.toHttpUrlOrNull()?.host
    val isHttps: Boolean get() = baseUrl.startsWith("https://", ignoreCase = true)

    /** Se o ao vivo vai pelo WebSocket do servidor (true) ou pelo RTSP direto (false). */
    val liveOverServer: Boolean
        get() = when (liveMode) {
            LiveMode.AUTO -> isHttps
            LiveMode.RTSP -> false
            LiveMode.SERVER -> true
        }

    companion object {
        const val DEFAULT_RTSP_PORT = 8554

        /**
         * "192.168.1.10:5000" -> "http://192.168.1.10:5000"
         * "192.168.1.10:8971" -> "https://192.168.1.10:8971" (a 8971 do Frigate usa TLS)
         */
        fun normalizeUrl(raw: String): String {
            var url = raw.trim().trimEnd('/')
            if (url.isEmpty()) return url
            if (!url.contains("://")) {
                val scheme = if (url.substringBefore('/').endsWith(":8971")) "https" else "http"
                url = "$scheme://$url"
            }
            return url
        }
    }
}

/** Por onde o vídeo ao vivo chega. */
@Serializable
enum class LiveMode(@StringRes val label: Int, @StringRes val description: Int) {
    AUTO(R.string.live_mode_auto, R.string.live_mode_auto_desc),
    RTSP(R.string.live_mode_rtsp, R.string.live_mode_rtsp_desc),
    SERVER(R.string.live_mode_server, R.string.live_mode_server_desc),
}

class SettingsRepository(private val context: Context, scope: CoroutineScope) {

    private object Keys {
        val BASE_URL = stringPreferencesKey("base_url")
        val USERNAME = stringPreferencesKey("username")
        val PASSWORD_ENC = stringPreferencesKey("password_encrypted")
        val RTSP_PORT = intPreferencesKey("rtsp_port")
        val RTSP_USERNAME = stringPreferencesKey("rtsp_username")
        val RTSP_PASSWORD_ENC = stringPreferencesKey("rtsp_password_encrypted")

        // Versões antigas guardavam as senhas em texto puro: só para migrar e apagar.
        val OLD_PASSWORD = stringPreferencesKey("password")
        val OLD_RTSP_PASSWORD = stringPreferencesKey("rtsp_password")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        val MULTI_LAYOUT = stringPreferencesKey("multi_view_layout")
        val MULTI_FILL = booleanPreferencesKey("multi_view_fill")
        val CAMERA_ORDER = stringPreferencesKey("camera_order")
        val LIVE_MODE = stringPreferencesKey("live_mode")
        val PINNED_CERT = stringPreferencesKey("pinned_certificate")
        val LOCAL_URL = stringPreferencesKey("local_url")
        val LOCAL_PINNED_CERT = stringPreferencesKey("local_pinned_certificate")
        val APP_LOCK = booleanPreferencesKey("app_lock")
        val APP_LOCK_TIMEOUT = intPreferencesKey("app_lock_timeout")
    }

    private val secrets = SecretBox()

    // null = ainda carregando do disco
    private val _state = MutableStateFlow<ConnectionSettings?>(null)
    val state: StateFlow<ConnectionSettings?> = _state.asStateFlow()

    val current: ConnectionSettings get() = _state.value ?: ConnectionSettings()

    val gridColumns: Flow<Int> = context.dataStore.data.map { it[Keys.GRID_COLUMNS] ?: 1 }

    /** Layout da grade ao vivo com várias câmeras. */
    val gridLayout: Flow<GridLayout> = context.dataStore.data.map { p ->
        GridLayout.entries.firstOrNull { it.name == p[Keys.MULTI_LAYOUT] } ?: GridLayout.FOUR
    }

    suspend fun setGridLayout(layout: GridLayout) {
        context.dataStore.edit { it[Keys.MULTI_LAYOUT] = layout.name }
    }

    /** Grade ao vivo: estica as câmeras para ocupar toda a tela, ignorando a proporção. */
    val gridFill: Flow<Boolean> = context.dataStore.data.map { it[Keys.MULTI_FILL] ?: false }

    suspend fun setGridFill(fill: Boolean) {
        context.dataStore.edit { it[Keys.MULTI_FILL] = fill }
    }

    init {
        scope.launch {
            val saved = context.dataStore.data.first()
            _state.value = withContext(Dispatchers.IO) { saved.toSettings() }
            if (Keys.OLD_PASSWORD in saved || Keys.OLD_RTSP_PASSWORD in saved) encryptOldPasswords()
        }
    }

    /** Cifra as senhas que uma versão antiga salvou em texto puro. */
    private suspend fun encryptOldPasswords() {
        try {
            withContext(Dispatchers.IO) {
                context.dataStore.edit { p ->
                    p.migratePassword(Keys.OLD_PASSWORD, Keys.PASSWORD_ENC)
                    p.migratePassword(Keys.OLD_RTSP_PASSWORD, Keys.RTSP_PASSWORD_ENC)
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Senhas antigas não migradas; tenta de novo na próxima abertura", e)
        } catch (e: GeneralSecurityException) {
            Log.w(TAG, "Senhas antigas não migradas; tenta de novo na próxima abertura", e)
        } catch (e: ProviderException) {
            Log.w(TAG, "Senhas antigas não migradas; tenta de novo na próxima abertura", e)
        }
    }

    private fun MutablePreferences.migratePassword(old: Preferences.Key<String>, new: Preferences.Key<String>) {
        val plain = this[old] ?: return
        if (plain.isNotEmpty()) this[new] = secrets.encrypt(plain)
        remove(old)
    }

    /** Lança exceção, sem mudar nada, se o Keystore não conseguir cifrar as senhas. */
    suspend fun save(settings: ConnectionSettings) {
        val (password, rtspPassword) = withContext(Dispatchers.IO) {
            listOf(settings.password, settings.rtspPassword)
                .map { if (it.isEmpty()) null else secrets.encrypt(it) }
        }
        // Atualiza a memória antes do disco, para a próxima requisição já usar os dados novos.
        _state.value = settings
        context.dataStore.edit { p ->
            p[Keys.BASE_URL] = settings.baseUrl
            p[Keys.USERNAME] = settings.username
            p.setOrRemove(Keys.PASSWORD_ENC, password)
            p.remove(Keys.OLD_PASSWORD)
            p[Keys.RTSP_PORT] = settings.rtspPort
            p[Keys.RTSP_USERNAME] = settings.rtspUsername
            p.setOrRemove(Keys.RTSP_PASSWORD_ENC, rtspPassword)
            p.remove(Keys.OLD_RTSP_PASSWORD)
            p[Keys.LIVE_MODE] = settings.liveMode.name
            p[Keys.PINNED_CERT] = settings.pinnedCertificate
            p[Keys.LOCAL_URL] = settings.localUrl
            p[Keys.LOCAL_PINNED_CERT] = settings.localPinnedCertificate
        }
    }

    private fun MutablePreferences.setOrRemove(key: Preferences.Key<String>, value: String?) {
        if (value == null) remove(key) else this[key] = value
    }

    /** Últimas buscas por texto, da mais recente para a mais antiga. */
    val recentSearches: Flow<List<String>> = context.dataStore.data.map { p ->
        p[Keys.RECENT_SEARCHES]?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
    }

    suspend fun addRecentSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        context.dataStore.edit { p ->
            val current = p[Keys.RECENT_SEARCHES]?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
            p[Keys.RECENT_SEARCHES] = (listOf(q) + current.filterNot { it.equals(q, ignoreCase = true) })
                .take(8).joinToString("\n")
        }
    }

    suspend fun clearRecentSearches() {
        context.dataStore.edit { it.remove(Keys.RECENT_SEARCHES) }
    }

    /** Ordem das câmeras escolhida pelo usuário (nomes); vazia = a ordem do Frigate. */
    val cameraOrder: Flow<List<String>> = context.dataStore.data.map { p ->
        p[Keys.CAMERA_ORDER]?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
    }

    suspend fun setCameraOrder(names: List<String>) {
        context.dataStore.edit { p ->
            if (names.isEmpty()) p.remove(Keys.CAMERA_ORDER) else p[Keys.CAMERA_ORDER] = names.joinToString("\n")
        }
    }

    /** Bloqueio do app com digital / bloqueio de tela. */
    val appLock: Flow<AppLockPrefs> = context.dataStore.data.map { p ->
        AppLockPrefs(
            enabled = p[Keys.APP_LOCK] ?: false,
            timeoutSeconds = p[Keys.APP_LOCK_TIMEOUT] ?: AppLockPrefs.DEFAULT_TIMEOUT,
        )
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.APP_LOCK] = enabled }
    }

    suspend fun setAppLockTimeout(seconds: Int) {
        context.dataStore.edit { it[Keys.APP_LOCK_TIMEOUT] = seconds }
    }

    suspend fun setGridColumns(columns: Int) {
        context.dataStore.edit { it[Keys.GRID_COLUMNS] = columns }
    }

    /** Preferências gerais do DataStore que entram no backup (idioma e atualizações ficam a cargo do gerenciador). */
    suspend fun exportGeneral(): GeneralSettings {
        val p = context.dataStore.data.first()
        return GeneralSettings(
            gridColumns = (p[Keys.GRID_COLUMNS] ?: 1).coerceIn(1, 2),
            gridLayout = GridLayout.entries.firstOrNull { it.name == p[Keys.MULTI_LAYOUT] } ?: GridLayout.FOUR,
            gridFill = p[Keys.MULTI_FILL] ?: false,
            cameraOrder = p[Keys.CAMERA_ORDER]?.split('\n')?.filter { it.isNotBlank() } ?: emptyList(),
        )
    }

    suspend fun importGeneral(general: GeneralSettings) {
        context.dataStore.edit { p ->
            p[Keys.GRID_COLUMNS] = general.gridColumns.coerceIn(1, 2)
            p[Keys.MULTI_LAYOUT] = general.gridLayout.name
            p[Keys.MULTI_FILL] = general.gridFill
            val order = general.cameraOrder.filter { it.isNotBlank() }
            if (order.isEmpty()) p.remove(Keys.CAMERA_ORDER) else p[Keys.CAMERA_ORDER] = order.joinToString("\n")
        }
    }

    /** Vazia se não houver senha ou se ela não puder ser decifrada (o usuário digita de novo). */
    private fun Preferences.readPassword(key: Preferences.Key<String>, old: Preferences.Key<String>): String =
        this[old] ?: this[key]?.let(secrets::decrypt) ?: ""

    private fun Preferences.toSettings() = ConnectionSettings(
        baseUrl = this[Keys.BASE_URL] ?: "",
        username = this[Keys.USERNAME] ?: "",
        password = readPassword(Keys.PASSWORD_ENC, Keys.OLD_PASSWORD),
        rtspPort = this[Keys.RTSP_PORT] ?: ConnectionSettings.DEFAULT_RTSP_PORT,
        rtspUsername = this[Keys.RTSP_USERNAME] ?: "",
        rtspPassword = readPassword(Keys.RTSP_PASSWORD_ENC, Keys.OLD_RTSP_PASSWORD),
        liveMode = LiveMode.entries.firstOrNull { it.name == this[Keys.LIVE_MODE] } ?: LiveMode.AUTO,
        pinnedCertificate = this[Keys.PINNED_CERT] ?: "",
        localUrl = this[Keys.LOCAL_URL] ?: "",
        localPinnedCertificate = this[Keys.LOCAL_PINNED_CERT] ?: "",
    )

    private companion object {
        const val TAG = "SettingsRepository"
    }
}
