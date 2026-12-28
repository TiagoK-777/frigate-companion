# Frigate Companion

[English](README.md) | **Português (Brasil)**

App Android nativo e open source para o [Frigate NVR](https://frigate.video):
câmeras ao vivo, eventos e reprodução da gravação contínua, com uma experiência
pensada para o celular.

> **Projeto não oficial.** Não tem ligação com o projeto Frigate nem com seus mantenedores.
> "Frigate" é usado apenas para indicar compatibilidade.

## Funcionalidades (v0.1)

- **Câmeras**: cards grandes com imagem quase ao vivo e "há Xs" desde a última
  atualização; alterna entre 1 e 2 colunas. A ordem pode ser mudada arrastando (fica salva
  só no celular) e a grade ao vivo segue a mesma. Uma faixa no topo mostra os alertas não
  revistos da última hora em miniaturas animadas; toque para abrir.
- **Ao vivo**: stream do go2rtc, por RTSP direto (menor latência) ou pelo servidor do
  Frigate via WebSocket (MSE), que funciona em https e atrás de proxy reverso. Sem
  streams no go2rtc, mostra a imagem atualizada a cada segundo. Com
  barra de controles (pausar, som, foto, trocar stream principal/sub, tela cheia),
  zoom com pinça e janela flutuante (picture-in-picture).
- **Gravação manual**: o botão de gravar do ao vivo grava o stream direto no celular e salva em
  Filmes sozinho, mesmo que o servidor saia do ar no meio (fica o que foi capturado até ali).
  Também cria um evento sob demanda no Frigate, igual à interface web. Sair da tela encerra a gravação.
  O botão **Gravar** nas notificações de alerta e detecção abre o ao vivo já gravando.
- **Arquivos salvos** (Ajustes): as fotos e os vídeos salvos no celular, por dia, com o espaço ocupado.
  Dá para ver no app (foto com zoom, vídeo no player), compartilhar ou apagar um ou vários de uma vez.
  Depois de reinstalar, os antigos ficam só na galeria, porque o Android deixa de mostrá-los ao app.
- **Áudio bidirecional**: em câmeras com alto-falante cujo stream no go2rtc tem backchannel,
  o ao vivo mostra o botão **Falar**, que manda o microfone do celular para a câmera por
  WebRTC (como a interface web do Frigate; precisa do WebRTC funcionando, porta 8555). Veja
  [two-way talk](https://docs.frigate.video/configuration/live/#two-way-talk) na documentação do Frigate.
- **Reprodução**: vídeo no topo e, embaixo, uma linha do tempo vertical que junta as gravações,
  os marcadores coloridos por objeto e as miniaturas dos eventos no horário em que aconteceram.
  Role (ou arraste a agulha) para assistir à gravação contínua (HLS) a partir daquele horário;
  enquanto o dedo se move, o vídeo mostra a prévia em baixa resolução do Frigate daquele
  instante (inclusive gravação por movimento, não só eventos). Pinça muda a escala (10 min a
  24 h); botões pulam para o evento anterior / próximo. Controles e filtro por objeto ficam em botões
  flutuantes; o dia é escolhido no calendário. Para baixar um trecho, marque o intervalo na
  própria linha do tempo (início e fim arrastáveis, com prévia do primeiro e do último quadro)
  e escolha "compatível" (recodificado) ou o arquivo original.
- **Revisão**: alertas e detecções do Frigate (0.14+), por padrão só os não revistos, com
  contador na aba. Abrir um item marca como revisto; também dá para marcar (ou desmarcar) pela
  lista, todos de uma vez ou direto na notificação. Filtros por câmera e objeto, rolagem
  infinita e puxar para atualizar. A tela do evento baixa o clipe ou a imagem; os demais
  detalhes ficam recolhidos até você abrir. Ali também dá para guardar o evento para sempre,
  apagar ou enviar ao Frigate+ como falso positivo.
- **Pesquisa**: busca semântica por texto (ex.: "white car") e "buscar parecidos" a partir
  de um evento. Câmeras e objetos ficam à mão; "Mais filtros" tem tudo da página Explorar do
  Frigate: datas, horário do dia, zonas, identificados, placas (LPR), pontuação, velocidade,
  imagem / clipe / Frigate+ e ordenação. Os filtros ativos ficam visíveis e saem com um toque.
  Exige `semantic_search` ligado no Frigate. Sem texto, pesquisa só pelos filtros.
- **Notificações**: alertas e detecções em tempo real, com imagem, mesmo com o app
  fechado. O app mantém aberto o WebSocket do próprio Frigate (`/ws`) num serviço em
  primeiro plano, então não é preciso ativar nada no Frigate (nem MQTT, nem Web Push,
  nem Firebase). Filtros por câmera, objeto e zona (câmera com zona marcada só avisa dentro dela),
  agenda semanal hora a hora (padrão e por câmera),
  intervalo mínimo por câmera e "pausar por um tempo". **Modo em casa / fora**: cadastre as redes
  Wi-Fi de casa e, quando o celular fica longe delas por um tempo configurável (3 min por padrão), avise a qualquer hora ou num
  horário próprio. O Android só revela o nome do Wi-Fi para apps com acesso à localização
  ("permitir o tempo todo" para funcionar com o app fechado); o app não usa o GPS. Dica: libere o app da otimização
  de bateria para o Android não derrubar a conexão com a tela desligada.
- **Avisos de câmeras e servidor**: notificação quando uma câmera fica sem vídeo ou o Frigate para de
  responder (e quando volta), depois de um tempo configurável (2 min por padrão), a qualquer hora.
  Opcionalmente, também quando a CPU ou a memória do servidor passa 5 min seguidos acima do limite escolhido.
  Cada aviso tem o seu interruptor. O de servidor só vale enquanto o celular continua na rede em
  que estava conectado ao Frigate, para sair de casa não virar alarme falso.
- **Widget e Configurações rápidas**: widget na tela inicial com a última imagem de uma câmera
  (tocar abre o ao vivo dela, botão para atualizar; também atualiza a cada 30 min e ao abrir o app).
  Um bloco nas Configurações rápidas pausa as notificações (pelo tempo da pausa definido no app) ou retoma; segurar o bloco
  abre os ajustes de notificação.
- **Status do servidor**: versão do Frigate (com aviso de atualização), tempo ligado, uso de CPU,
  memória e GPU, velocidade e temperatura dos detectores com gráfico do histórico recente,
  armazenamento por disco, fps, qualidade da conexão, reconexões e espaço das gravações por
  câmera, e velocidade dos enriquecimentos. Atualiza a cada 10 s enquanto aberta.
- **PTZ**: direcional, zoom e presets na tela ao vivo para câmeras com ONVIF.
- **Atualizações**: consulta o GitHub Releases uma vez por dia (canal estável ou beta), avisa,
  baixa o APK, confere o SHA-256 e entrega ao instalador do Android, que pede confirmação.
  Pode ser desligada.
- **Bloqueio do app** (opcional, Ajustes > Segurança): pede a digital ou o bloqueio de tela do celular (PIN, padrão,
  senha) para abrir o app, logo ao sair ou depois de 1, 5 ou 15 minutos em segundo plano. Ligado,
  a miniatura em apps recentes esconde as câmeras (Android 13+).
- **Diagnóstico**: as falhas ficam guardadas no celular com a pilha completa (nada é enviado
  para lugar nenhum), junto com o histórico do Android de por que o app fechou (falha, ANR,
  falta de memória, parada forçada). Dá para copiar ou compartilhar o relatório, e um botão
  abre uma issue no GitHub com aparelho, versão e logs preenchidos (sem endereços do servidor, IPs
  e e-mails) para você revisar e enviar.
- **Idiomas**: inglês, espanhol e português do Brasil. Segue o idioma do sistema por padrão,
  ou escolha em Ajustes > Idioma (no Android 13+ também nas configurações do app no sistema).
- **Backup** (Ajustes > Backup): exporta as configurações do app num arquivo JSON e importa em
  outro celular ou depois de reinstalar. Senhas e bloqueio do app ficam só em cada aparelho.
- **Conexão**: http ou https, na porta 5000 (sem autenticação) ou na 8971 (com usuário e
  senha / JWT). Certificados autoassinados (padrão do Frigate na 8971) podem ser
  confiados depois de conferir a impressão digital SHA-256. **Endereço local** opcional:
  quando o celular alcança esse endereço (Wi-Fi de casa, ou VPN para a rede de casa), o app usa
  ele no lugar do principal (ex.: proxy reverso) e volta sozinho quando a rede muda. Mais rápido
  em casa, e continua funcionando se a internet cair.
  As senhas salvas são cifradas com uma chave do Android Keystore e não são mais exibidas.

## Download

Baixe o APK assinado mais recente em [Releases](https://github.com/TiagoK-777/frigate-companion/releases/latest).

## Requisitos

- Android 10 (API 29) ou mais novo
- Frigate 0.14 ou mais novo (testado com a 0.18.2)
- Gravação (`record`) habilitada no Frigate para os clipes e a reprodução

## Como compilar

1. Instale o [Android Studio](https://developer.android.com/studio). Ele já traz o JDK 21 e o SDK.
2. No SDK Manager, instale **Android SDK Platform 35** e **Build-Tools 35.x**.
3. Abra esta pasta no Android Studio e aguarde o Gradle sincronizar.
4. Rode em um aparelho (USB ou depuração por Wi-Fi) com ▶️.

Pela linha de comando (JDK 17 a 23):

```bash
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

## Arquitetura

| Camada | Tecnologia |
|---|---|
| UI | Jetpack Compose + Material 3 |
| Vídeo | Media3 / ExoPlayer (RTSP ao vivo, HLS e MP4 para gravações) |
| Rede | OkHttp + kotlinx.serialization |
| Imagens | Coil (eventos) e um carregador próprio para as miniaturas ao vivo |
| Armazenamento | DataStore Preferences |
| DI | Manual (`AppContainer`) |

Endpoints do Frigate usados:

| Uso | Endpoint |
|---|---|
| Câmeras e streams | `GET /api/config` |
| Miniatura ao vivo | `GET /api/{camera}/latest.jpg?h=` |
| Revisão | `GET /api/review`, `/api/review/summary`, `POST /api/reviews/viewed`, `DELETE /api/review/{id}/viewed` |
| Eventos | `GET /api/events`, `GET` / `DELETE /api/events/{id}`, `POST` / `DELETE .../retain`, `PUT .../false_positive` |
| Gravação manual | `POST /api/events/{camera}/on_demand/create`, `PUT /api/events/{id}/end` |
| Mídia do evento | `/api/events/{id}/thumbnail.jpg`, `snapshot.jpg`, `clip.mp4` |
| Gravação contínua | `/vod/{camera}/start/{t}/end/{t}/index.m3u8` |
| Ao vivo | `rtsp://{host}:8554/{stream}` ou WebSocket `/live/mse/api/ws?src={stream}` (go2rtc) |
| Busca | `GET /api/events/search` (texto ou `event_id`), `/api/recognized_license_plates`, `/api/sub_labels` |
| Status do servidor | `GET /api/stats`, `/api/stats/history?keys=detectors,service`, `/api/recordings/storage` |
| PTZ | `GET /api/{camera}/ptz/info` + WebSocket `/ws` (tópico `{camera}/ptz`) |
| Notificações | WebSocket `/ws` (tópicos `reviews`, `events`, para as zonas, e `stats`, para câmeras fora do ar e uso do servidor) + miniatura da revisão `/clips/review/...` |
| Atualizações do app | `api.github.com/repos/TiagoK-777/frigate-companion/releases` (sem o token do Frigate) |
| Login | `POST /api/login` → cookie `frigate_token` |

## Próximos passos

Feito:

- [x] Notificações de eventos (WebSocket do Frigate, sem push de terceiros)
- [x] Grade ao vivo com várias câmeras ao mesmo tempo (usando o substream)
- [x] Download de clipes
- [x] Acesso remoto (Tailscale / proxy reverso com HTTPS)
- [x] Aba **Revisão** (alertas / detecções) com "marcar como revisto", também pela notificação
- [x] Status do servidor (`/api/stats`)
- [x] Modo em casa / fora pelo Wi-Fi (só no app, nada muda no servidor)
- [x] Atualizações pelo GitHub Releases (estável / beta)
- [x] Traduções: inglês, espanhol e português
- [x] Zoom com pinça no vídeo ao vivo e gravado
- [x] Picture-in-picture no ao vivo
- [x] Prévia ao arrastar a linha do tempo e pular para o evento anterior / próximo
- [x] Ordem personalizada das câmeras no início, seguida também pela grade ao vivo
- [x] Bloqueio do app com digital / bloqueio de tela (opcional)
- [x] Áudio bidirecional (backchannel do go2rtc)
- [x] Endereço local opcional, trocando sozinho com a rede (Wi-Fi de casa vs. proxy)
- [x] Widget na tela inicial com a imagem de uma câmera e bloco nas Configurações rápidas para pausar as notificações
- [x] Alerta de câmera ou servidor fora do ar e de uso alto de CPU ou memória
- [x] Ações no evento: guardar para sempre (`retain`), apagar, enviar falso positivo ao Frigate+
- [x] Botão de gravar no ao vivo (evento manual no Frigate ou trecho salvo no celular)
- [x] Botão de gravar na notificação: abre o ao vivo já gravando
- [x] Tela de arquivos salvos: ver, compartilhar e apagar as fotos e os vídeos salvos no celular, com o espaço ocupado
- [x] Compartilhar fotos: o "Ver" ao salvar uma foto do ao vivo ou da reprodução a abre, pronta para compartilhar
- [x] Guardar a senha com criptografia (Android Keystore)
- [x] Ajustes: exportar e importar as configurações do app (arquivo de backup, sem as senhas)
- [x] Serviço: wake lock curto ao tratar avisos e reconectar (não contínuo)

A fazer (mais importantes primeiro):

- [ ] Controles da câmera: ligar e desligar detecção, gravação, fotos, áudio ou a câmera inteira
- [ ] Câmeras favoritas no início (guardado só no celular)
- [ ] Exportações do Frigate: listar, criar e baixar as que ficam no servidor, inclusive timelapse
- [ ] Prévia animada (GIF do Frigate) nas notificações, Android 12+ (opcional; imagem parada nas versões anteriores)
- [ ] Vários servidores Frigate
- [ ] Modo opcional com UnifiedPush (Web Push do Frigate) para economizar bateria
- [ ] Notificações: buscar revisões perdidas depois de reconectar
- [ ] Ajustes: tela guiada de segundo plano por fabricante (Samsung, OPPO, Huawei, vivo) e acesso a Não Perturbe
- [ ] Atalhos no ícone do app para abrir uma câmera direto
- [ ] Birdseye, a visão geral automática das câmeras do Frigate

## Como traduzir

Traduções são bem-vindas. Copie `app/src/main/res/values/strings.xml` (inglês) para
`app/src/main/res/values-XX/strings.xml`, em que `XX` é o código do idioma (por exemplo
`values-fr` ou `values-de`), traduza os textos, acrescente o idioma em
`app/src/main/res/xml/locales_config.xml` e em `AppLanguage` no `Language.kt` e abra um
pull request. Mantenha os marcadores como `%1$s` e `%1$d`.

## Licença

MIT
