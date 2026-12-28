package io.github.frigatecompanion.update

import io.github.frigatecompanion.plural
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.frigatecompanion.data.AppRelease
import io.github.frigatecompanion.data.AppVersion
import io.github.frigatecompanion.data.UpdateChannel
import io.github.frigatecompanion.data.friendlyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

private val Context.updateStore by preferencesDataStore(name = "updates")

data class UpdatePrefs(
    val autoCheck: Boolean = true,
    val channel: UpdateChannel = UpdateChannel.STABLE,
    /** Última verificação (milissegundos Unix). */
    val lastCheck: Long = 0,
    /** Versão já avisada por notificação (para não avisar de novo a cada verificação). */
    val notifiedVersion: String? = null,
)

data class UpdateState(
    val installed: AppVersion? = null,
    val available: AppRelease? = null,
    val checking: Boolean = false,
    /** 0..1 durante o download; null fora dele. */
    val progress: Float? = null,
    val installing: Boolean = false,
    val error: String? = null,
)

/**
 * Atualização pelo GitHub Releases: consulta a lista de releases (sem login), escolhe a mais
 * nova do canal, baixa o APK, confere o SHA-256 informado pelo GitHub e entrega ao instalador
 * do Android, que pede confirmação e só aceita APK assinado com a mesma chave do app.
 *
 * Usa o cliente HTTP sem o JWT do Frigate: o token nunca vai para o GitHub.
 */
class UpdateManager(private val context: Context, private val http: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mutex = Mutex()

    private object Keys {
        val AUTO = booleanPreferencesKey("auto_check")
        val CHANNEL = stringPreferencesKey("channel")
        val LAST_CHECK = longPreferencesKey("last_check")
        val NOTIFIED = stringPreferencesKey("notified_version")
    }

    val prefs: Flow<UpdatePrefs> = context.updateStore.data.map { p ->
        UpdatePrefs(
            autoCheck = p[Keys.AUTO] ?: true,
            channel = UpdateChannel.entries.firstOrNull { it.name == p[Keys.CHANNEL] } ?: defaultChannel(),
            lastCheck = p[Keys.LAST_CHECK] ?: 0L,
            notifiedVersion = p[Keys.NOTIFIED],
        )
    }.distinctUntilChanged()

    private val _state = MutableStateFlow(UpdateState(installed = installedVersion()))
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Quem já está num beta começa no canal beta; os demais, no estável. */
    private fun defaultChannel() =
        if (installedVersion()?.isPreRelease == true) UpdateChannel.BETA else UpdateChannel.STABLE

    fun installedVersion(): AppVersion? = AppVersion.parse(
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull(),
    )

    suspend fun setAutoCheck(on: Boolean) = context.updateStore.edit { it[Keys.AUTO] = on }

    suspend fun currentPrefs(): UpdatePrefs = prefs.first()

    /** Aplica os ajustes vindos de um backup sem disparar verificação na hora. */
    suspend fun importPrefs(autoCheck: Boolean, channel: UpdateChannel) {
        context.updateStore.edit {
            it[Keys.AUTO] = autoCheck
            it[Keys.CHANNEL] = channel.name
        }
    }

    suspend fun setChannel(channel: UpdateChannel) {
        context.updateStore.edit { it[Keys.CHANNEL] = channel.name }
        check()
    }

    /** Verifica se passou um dia desde a última vez; avisa por notificação se houver versão nova. */
    suspend fun checkIfDue() {
        val p = prefs.first()
        if (!p.autoCheck || System.currentTimeMillis() - p.lastCheck < CHECK_INTERVAL_MS) return
        val release = check() ?: return
        if (p.notifiedVersion != release.version.toString()) {
            UpdateNotifier.show(context, release)
            context.updateStore.edit { it[Keys.NOTIFIED] = release.version.toString() }
        }
    }

    /** Consulta o GitHub agora. Devolve a atualização disponível, se houver. */
    suspend fun check(): AppRelease? = mutex.withLock {
        _state.update { it.copy(checking = true, error = null, installed = installedVersion()) }
        try {
            val releases = withContext(Dispatchers.IO) {
                val request = Request.Builder()
                    .url("https://api.github.com/repos/$REPOSITORY/releases?per_page=30")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "FrigateCompanion")
                    .build()
                http.newCall(request).execute().use { r ->
                    if (!r.isSuccessful) throw IOException(str(R.string.github_http, r.code))
                    AppRelease.parseList(json.parseToJsonElement(r.body?.string().orEmpty()))
                }
            }
            val release = AppRelease.pickUpdate(releases, prefs.first().channel, installedVersion())
            context.updateStore.edit { it[Keys.LAST_CHECK] = System.currentTimeMillis() }
            _state.update { it.copy(checking = false, available = release) }
            if (release == null) withContext(Dispatchers.IO) { downloadDir().deleteRecursively() }
            release
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(checking = false, error = e.friendlyMessage()) }
            null
        }
    }

    /**
     * App assinado com a chave de debug (build local): o Android recusa por cima dele qualquer APK
     * do GitHub, que é assinado com a chave de release.
     */
    val isDebugSigned: Boolean by lazy {
        installedSigners().any { cert ->
            runCatching {
                val x509 = CertificateFactory.getInstance("X.509")
                    .generateCertificate(ByteArrayInputStream(cert)) as X509Certificate
                x509.subjectX500Principal.name.contains("CN=Android Debug")
            }.getOrDefault(false)
        }
    }

    private fun installedSigners(): List<ByteArray> = runCatching {
        context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            .signingInfo?.apkContentsSigners?.map { it.toByteArray() }
    }.getOrNull().orEmpty()

    /**
     * O APK baixado é assinado com a mesma chave do app instalado? null = não deu para ler a
     * assinatura do arquivo (aí o instalador decide).
     */
    private fun sameSigner(file: File): Boolean? {
        val pm = context.packageManager
        val signers = runCatching {
            pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES)
                ?.signingInfo?.apkContentsSigners
        }.getOrNull()
        if (signers.isNullOrEmpty()) return null
        return signers.all { pm.hasSigningCertificate(context.packageName, it.toByteArray(), PackageManager.CERT_INPUT_RAW_X509) }
    }

    /** Pode instalar? Sem isso o Android exige liberar "Instalar apps desconhecidos" para o app. */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Baixa, confere e manda instalar a versão disponível. */
    suspend fun downloadAndInstall() {
        val release = _state.value.available ?: return
        if (_state.value.progress != null || _state.value.installing) return
        _state.update { it.copy(progress = 0f, error = null) }
        try {
            val file = withContext(Dispatchers.IO) { download(release) }
            if (withContext(Dispatchers.IO) { sameSigner(file) } == false) {
                file.delete()
                throw IOException(str(R.string.update_signature_mismatch))
            }
            _state.update { it.copy(progress = null, installing = true) }
            withContext(Dispatchers.IO) { install(file) }
        } catch (e: CancellationException) {
            _state.update { it.copy(progress = null, installing = false) }
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(progress = null, installing = false, error = e.friendlyMessage()) }
        }
    }

    /** Resultado do instalador (ver [InstallResultReceiver]). */
    internal fun onInstallFinished(error: String?) {
        _state.update { it.copy(installing = false, error = error) }
    }

    private fun downloadDir() = File(context.cacheDir, "updates")

    private fun download(release: AppRelease): File {
        val dir = downloadDir().apply {
            deleteRecursively()
            mkdirs()
        }
        val target = File(dir, release.apkName.replace(Regex("[^A-Za-z0-9._-]"), "_"))
        val digest = MessageDigest.getInstance("SHA-256")
        http.newCall(Request.Builder().url(release.apkUrl).header("User-Agent", "FrigateCompanion").build())
            .execute().use { r ->
                if (!r.isSuccessful) throw IOException(str(R.string.update_download_http, r.code))
                val body = r.body ?: throw IOException(str(R.string.update_download_empty))
                val total = body.contentLength().takeIf { it > 0 } ?: release.apkSize
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            done += n
                            if (total > 0) _state.update { it.copy(progress = (done.toFloat() / total).coerceIn(0f, 1f)) }
                        }
                    }
                }
            }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        if (release.apkSha256 != null && release.apkSha256 != sha) {
            target.delete()
            throw IOException(str(R.string.update_checksum))
        }
        return target
    }

    private fun install(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            // Android 12+: dispensa a confirmação quando o próprio app é quem o instalou antes.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("app.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // Mutável: o instalador preenche o resultado nos extras.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val callback = PendingIntent.getBroadcast(
                context,
                id,
                Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName),
                flags,
            )
            session.commit(callback.intentSender)
        }
    }

    companion object {
        const val REPOSITORY = "TiagoK-777/frigate-companion"
        private const val CHECK_INTERVAL_MS = 24 * 60 * 60_000L
    }
}
