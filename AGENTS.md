# Instruções para agentes

App Android **nativo** (Kotlin + Jetpack Compose) e open source, companion não oficial
do Frigate NVR. Comentários em **português do Brasil**. A interface é traduzida (inglês,
espanhol e português) com `strings.xml`.
O `README.md` é em inglês (padrão no GitHub) e o `README.pt-BR.md` em português;
ao mudar um, atualizar o outro.

## Regras importantes

- **Não copiar o app da Reolink.** Os prints `Screenshot_*_com.mcu.reolink.jpg`
  (na pasta `.images/`) servem só como referência de **fluxo e funcionalidade**.
  Nunca descompilar o APK deles nem reproduzir ícones, imagens, cores, textos ou
  layouts idênticos. Criar sempre visual próprio. Esses prints nunca devem ir para o
  repositório (já estão no `.gitignore`).
- **Desempenho em primeiro lugar**: evitar abrir vários streams de vídeo ao mesmo tempo
  (a grade usa `latest.jpg`); liberar o player em `ON_STOP`; decodificar imagens em
  `RGB_565`; nada de rede ou decodificação na thread principal.
- **Sem frameworks pesados**: DI manual em `AppContainer` (sem Hilt/Koin), sem Retrofit
  (OkHttp + kotlinx.serialization bastam).
- Toda a mídia autenticada passa pelo `FrigateApi.client` (que injeta o JWT).
  Coil e ExoPlayer já usam esse cliente. Não criar outros `OkHttpClient`. Para hosts de fora
  (GitHub) usar `FrigateApi.publicClient`, que não leva o JWT.
- As APIs do Media3 marcadas com `@UnstableApi` exigem `@androidx.annotation.OptIn(UnstableApi::class)`;
  sem isso o `lintVitalRelease` quebra o build de release.

## Estrutura

```
app/src/main/java/io/github/frigatecompanion/
  CompanionApp.kt        Application + AppContainer (DI) + ImageLoader do Coil
  Language.kt            idioma do app (sistema ou escolhido), str()/plural() fora do Compose
  MainActivity.kt
  data/
    FrigateApi.kt        cliente HTTP, login/JWT, URLs (RTSP, MSE, VOD, mídia de eventos)
    Tls.kt               certificado autoassinado fixado pelo usuário (SHA-256)
    LiveRecorder.kt      gravação manual: stream MSE direto no celular (não depende do Frigate) + evento on_demand
    MseDataSource.kt     ao vivo pelo WebSocket MSE do go2rtc (fMP4 para o ExoPlayer)
    Models.kt            Camera, FrigateEvent
    Reviews.kt           ReviewSegment, resumo e ReviewStore (contador da aba)
    SavedFiles.kt        fotos e vídeos que o app salvou no celular (MediaStore): listar e apagar
    SettingsBackup.kt    backup das configurações em JSON (sem senhas nem bloqueio) e validação
    ServerStats.kt       métricas do /api/stats e formatação (tamanho, tempo ligado)
    SettingsRepository   DataStore com a conexão (senhas cifradas)
    SecretBox.kt         AES-GCM com chave no Android Keystore, usado para as senhas
    AddressSelector.kt   endereço em uso: o local (opcional) quando responde, senão o principal
    CameraStore.kt       cache das câmeras compartilhado entre telas
    Notifications.kt     ajustes, agenda semanal, filtros e leitura do tópico `reviews`
    Offline.kt           câmera/servidor fora do ar e uso alto: tópico `stats` e quando avisar (OfflineTracker, UsageTracker)
    Presence.kt          modo em casa / fora: estado do Wi-Fi e PresenceTracker (atraso na saída)
    AppLock.kt           bloqueio do app: ajustes e quando pedir a digital de novo
    CrashLog.kt          falhas gravadas em arquivo (handler de exceções) e histórico ApplicationExitInfo
    IssueReport.kt       issue do GitHub já preenchida (endereço curto, sem dados pessoais)
  update/                atualização pelo GitHub Releases (UpdateManager, PackageInstaller)
  widget/                widget da câmera na tela inicial (RemoteViews) e escolha da câmera
  notify/                serviço em primeiro plano no WebSocket /ws, canais, receivers, WifiMonitor (SSID), bloco de pausa (PauseTileService) e wake lock curto (BriefWakeLock, só ao avisar e no handshake)
  ui/
    AppNavigation.kt     rotas + barra inferior
    cameras/             início (cards das câmeras e faixa de alertas recentes em GIF)
    live/                ao vivo + barra de controles; TalkSession = áudio bidirecional (WebRTC num WebView)
    player/              PlaybackScreen (linha do tempo 24h) e EventPlayerScreen
    review/              revisão (alertas/detecções) + ViewModel (paginação, filtros, revisto)
    lock/                tela de bloqueio e BiometricPrompt
    setup/               menu de ajustes (SettingsScreen) e conexão (ConnectionScreen)
    files/               arquivos salvos: grade por dia, seleção e visualizador
    status/              status do servidor (/api/stats, atualiza a cada 10 s)
    components/          VideoPlayer, LiveThumbnail, DayTimeline, EventRow, ...
```

## API do Frigate

- Mirar na versão estável mais recente (0.17 em nov/2026), mantendo compatibilidade
  com a 0.14 ou mais nova quando der (ex.: `live.streams` vs. o antigo `live.stream_name`).
- Docs: https://docs.frigate.video/integrations/api. Um servidor rodando expõe `/api/docs`.
- Porta 5000 = sem autenticação. Porta 8971 = `POST /api/login` → cookie `frigate_token`.
- Ao vivo vem do go2rtc, com nomes de stream vindos de `cameras.*.live.streams`: RTSP direto
  (porta 8554) ou, em https/proxy reverso, o WebSocket `/live/mse/api/ws?src=` do nginx do Frigate.
  Stream ausente em `/api/go2rtc/streams` = sem vídeo ao vivo; o app cai para `latest.jpg`.
- A porta 8971 usa TLS com certificado autoassinado por padrão: o usuário confia pela impressão
  digital (nunca aceitar qualquer certificado).

## Build e verificação

- JDK 17 a 23 (o Gradle 8.11 **não** roda no JDK 25 do Android Studio novo). Nesta máquina use
  `JAVA_HOME=~/.jdks/jbr-21.0.11`. Android SDK Platform 35, Gradle 8.11, AGP 8.7, Kotlin 2.1.
- Celular de testes: Mi A2 (Android 13) via `adb install -r app/build/outputs/apk/release/app-release.apk`.
- **Ao concluir uma alteração, sempre instalar via `adb`** no celular de testes e testar no aparelho.
  Para algo crítico, como correção de bug ou funcionalidade nova, acompanhar os logs em tempo
  real com `logcat` durante o teste (inclusive checando ausência de exceções depois).
- `./gradlew assembleDebug` para compilar e `./gradlew lint` antes de abrir um PR.
- Ainda não há testes automatizados. Ao adicionar lógica (parse de config, formatação
  de tempo), criar testes unitários em `app/src/test`.
- Testar contra um Frigate real na rede local. Não há servidor de mock.

## Git

- Fazer **um commit ao concluir cada alteração** (depois de compilar e passar no lint), para
  manter o histórico completo. Mensagens em português. Push só quando pedido.

## Release

- `.github/workflows/release.yml` roda quando uma tag `vX.Y.Z` é enviada: compila
  `assembleRelease` com `-PappVersionName=X.Y.Z`, assina e publica
  `frigate-companion-X.Y.Z.apk` em Releases. Tags com sufixo (`v0.3.0-beta1`) viram pré-release.
  Ao publicar uma versão final, o workflow apaga as releases marcadas como pré-release
  anteriores (as tags do Git são mantidas).
- `versionCode` é derivado do nome (`1.2.3` → `10203`); cada parte vai de 0 a 99.
- Para lançar: `git tag v0.2.0 && git push origin v0.2.0`.
- Assinatura: secrets `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`,
  `RELEASE_KEY_ALIAS` e `RELEASE_KEY_PASSWORD`. Localmente, as mesmas variáveis de ambiente
  ou um `keystore.properties` na raiz (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`,
  fora do Git). Sem chave, o release cai na chave de debug. O `.jks` nunca entra no repositório.

## Padrões de interface

- **Regra principal: seguir sempre as boas práticas do Material Design 3** (https://m3.material.io).
  Usar os componentes do `material3` (`ListItem`, chips, `Card`, `IconButton`...) em vez de
  imitações feitas à mão; tipografia e cores só do `MaterialTheme` (sem negrito no título do
  `TopAppBar`, sem cores fixas fora do tema, exceto sobre vídeo/imagem); formas de
  `MaterialTheme.shapes`; área de toque mínima de 48dp (não encolher `IconButton` com `size`);
  linhas clicáveis com `Role` correto (`toggleable`/`selectable`) para o leitor de tela; botão
  de voltar com `Icons.AutoMirrored.Filled.ArrowBack`; nada de títulos repetidos na mesma tela.
- **Edge-to-edge** (`enableEdgeToEdge`): o conteúdo rolável passa por trás da barra do sistema.
  Nunca somar o `padding` do `Scaffold` com `navigationBarsPadding()`/`imePadding()` (o inset
  conta duas vezes e sobra uma faixa vazia acima dos botões do sistema). Ou usar só o topo do
  padding (`padding.calculateTopPadding()`) e reservar a barra dentro da rolagem
  (`contentPadding = WindowInsets.navigationBars.asPaddingValues()`), ou chamar
  `consumeWindowInsets(padding)` depois do `padding(padding)`.
- **Telas com lista** (abas): usar `CollapsingHeaderScaffold` (`ui/components/CollapsingHeader.kt`)
  com o `TopAppBar` + filtros no `header` e `windowInsets = WindowInsets(0)` no `TopAppBar`.
  Padrão *quick return*: rolar para baixo recolhe o topo; qualquer rolagem para cima o traz
  de volta; ao soltar ele termina de abrir ou fechar. A barra inferior segue a mesma regra
  automaticamente (o `NavHost` escuta a rolagem de qualquer lista).
- Telas com vídeo no topo (Ao vivo, Reprodução) não recolhem nada.

## Estilo

- Kotlin oficial (`kotlin.code.style=official`), comentários em português.
- Compose: estado elevado, `collectAsStateWithLifecycle`, `remember` com chaves corretas.
- **Nenhum texto da interface direto no código.** Todo texto novo entra nos três arquivos:
  `res/values/strings.xml` (inglês, padrão), `values-pt/` e `values-es/`; o lint
  (`MissingTranslation`) quebra o build se faltar algum. Nas telas use `stringResource` /
  `pluralStringResource`; fora do Compose (notificações, erros, ViewModels) use `str()` /
  `plural()` do `Language.kt`, que seguem o idioma escolhido no app.
- Não guardar texto traduzido em `val` de topo nem em `lazy`: o idioma pode mudar com o
  processo vivo. Datas com `Locale.getDefault()`, nunca com locale fixo.
- Evitar nomes de texto que já existem nas bibliotecas (ex.: `selected`, `in_progress`).
