package io.github.frigatecompanion

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import io.github.frigatecompanion.data.CameraStore
import io.github.frigatecompanion.data.ClipDownloader
import io.github.frigatecompanion.data.AddressSelector
import io.github.frigatecompanion.data.AppLock
import io.github.frigatecompanion.data.CrashLog
import io.github.frigatecompanion.data.FrigateApi
import io.github.frigatecompanion.data.LiveRecorder
import io.github.frigatecompanion.data.NotificationSettingsRepository
import io.github.frigatecompanion.data.PresenceStatus
import io.github.frigatecompanion.data.ReviewStore
import io.github.frigatecompanion.data.SettingsBackupManager
import io.github.frigatecompanion.data.SettingsRepository
import io.github.frigatecompanion.notify.MonitorStatus
import io.github.frigatecompanion.update.UpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

/** Injeção de dependências manual: sem frameworks, inicialização mais rápida. */
class AppContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsRepository(context, scope)
    val appLock = AppLock(settings, scope)
    // O endereço em uso pode ser o local (opcional) quando o celular alcança a rede de casa.
    val api: FrigateApi = FrigateApi { addresses.effective }
    val addresses = AddressSelector(context, settings, { api }, scope)
    val cameras = CameraStore(api, settings.cameraOrder, scope)
    val reviews = ReviewStore(api)
    val downloads = ClipDownloader(context, api, scope)
    val liveRecorder = LiveRecorder(context, api, downloads, scope)
    val notificationSettings = NotificationSettingsRepository(context)
    val updates = UpdateManager(context, api.publicClient)
    val settingsBackup = SettingsBackupManager(context, settings, notificationSettings, updates)

    /** Eventos apagados pelo app nesta sessão: as listas já carregadas tiram eles sem recarregar. */
    val deletedEvents = MutableStateFlow<Set<String>>(emptySet())

    /** Estado da conexão do serviço de notificações (atualizado pelo próprio serviço). */
    val notificationStatus = MutableStateFlow(MonitorStatus.STOPPED)

    /** Em casa / fora segundo o serviço; null com o serviço parado ou o modo desligado. */
    val presenceStatus = MutableStateFlow<PresenceStatus?>(null)
}

class CompanionApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Primeiro de tudo, para registrar também falhas na inicialização.
        CrashLog.install(this)
        instance = this
        container = AppContainer(this)
        container.liveRecorder.recover()
    }

    // Coil 3: o 2.x lançava uma corrotina durante a composição do AsyncImage e, numa LazyColumn,
    // às vezes derrubava o app com "Unsupported concurrent change during composition".
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            // Mídia autenticada: o cliente do FrigateApi injeta o JWT.
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.api.client })) }
            .crossfade(true)
            .build()

    companion object {
        lateinit var instance: CompanionApp
            private set
    }
}

val Context.container: AppContainer
    get() = (applicationContext as CompanionApp).container
