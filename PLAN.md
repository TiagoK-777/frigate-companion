# Plano de melhorias

Documento de estudo e acompanhamento de melhorias do app. Cada item descreve o
problema, a causa provável, a proposta de ajuste e como verificar. Nada aqui é
implementado até o item ser marcado e trabalhado.

## Como adicionar um novo item

Copie o modelo abaixo para o fim do arquivo, numerando em sequência, e preencha
os campos. Marque `[x]` apenas o que já tiver sido concluído.

```markdown
## N. Título curto

**Status:** em estudo
**Problema:** o que acontece hoje e o incômodo para o usuário.
**Causa provável:** arquivos/funções envolvidos.
**Proposta:** ajuste sugerido (passos e decisões em aberto).
**Pontos a decidir:** alternativas, impactos, dúvidas.
**Verificação:** como testar (build, lint, aparelho).

- [ ] Ajuste 1
- [ ] Ajuste 2
- [ ] Testes no aparelho
- [ ] Commit
```

---

## 1. Revisão e Pesquisa: lembrar a posição da lista ao voltar de um evento

**Status:** em estudo
**Problema:** ao abrir um evento na tela de Revisão ou de Pesquisa e voltar, a
lista volta ao topo, obrigando a rolar de novo até o item seguinte.
**Causa provável:** os estados das listas (`rememberLazyListState` /
`rememberLazyGridState`) e os ViewModels já sobrevivem à ida e volta do evento,
mas os efeitos de reset rodam novamente quando a tela volta a compor:

- `ui/review/ReviewScreen.kt`: `LaunchedEffect(state.severity, state.onlyUnreviewed, state.cameras, state.labels)` chama `listState.scrollToItem(0)`.
- `ui/search/SearchScreen.kt`: `LaunchedEffect(state.searchId)` chama `gridState.scrollToItem(0)`.
- `SearchScreen.kt`: `LaunchedEffect(similarToEventId)` reaplica a busca por parecidos ao voltar (mesmo se o usuário já a tivesse limpado).

**Proposta:**

- [ ] **Revisão:** guardar em `rememberSaveable` a última combinação de filtros já aplicada (como `String`/primitivos, pois `Set` não é salvável pelo `autoSaver`) e rolar para o topo só quando a chave mudar de verdade (troca de gravidade, filtros etc.). Ao voltar do evento, a chave é a mesma e a posição restaurada permanece.
- [ ] **Pesquisa:** mesmo padrão para `searchId` — guardar em `rememberSaveable` o último id tratado e só rolar ao topo quando uma busca nova incrementar o id.
- [ ] **Busca por parecidos:** guardar em `rememberSaveable` qual `similarToEventId` já foi aplicado, para não reabrir a busca por parecidos nem repetir `getEvent` ao voltar de um evento.

**Pontos a decidir:**

- Se também deve lembrar a posição ao alternar entre abas (Revisão ↔ Pesquisa), seria preciso guardar índice/offset no ViewModel ou `SavedStateHandle`, já que o `restoreState` das abas pode recriar o ViewModel.

**Verificação:**

- [ ] `assembleDebug` e `./gradlew lint`.
- [ ] Instalar no Mi A2 via `adb` e testar no aparelho:
  - Revisão: rolar bastante, abrir evento, voltar → mesma posição; trocar filtro → deve ir ao topo.
  - Pesquisa: rolar a grade, abrir evento, voltar → mesma posição; nova busca → topo; busca por parecidos + abrir evento + voltar → mantém a busca e a posição.
- [ ] Commit em português ao final.

---

## 2. Widget da câmera: intervalo de atualização configurável

**Status:** em estudo
**Problema:** o intervalo da imagem do widget é fixo em 30 minutos, sem opção de
o usuário escolher algo diferente (mais curto ou mais longo).
**Situação atual:**

- `res/xml/camera_widget_info.xml`: `android:updatePeriodMillis="1800000"` (30 min).
- O Android trata 30 min como o mínimo para `updatePeriodMillis`; valores menores
  são ignorados. Esse valor é estático por provider, não dá para variar por widget
  em tempo de execução.
- Além do agendamento do sistema, o widget já atualiza ao tocar no botão
  "Atualizar", ao abrir o app (`MainActivity` chama `CameraWidgetProvider.updateAll`)
  e logo após a configuração (`CameraWidgetConfigActivity`).

**Como a referência (Phylax) faz:**

- `widget_camera_snapshot_info.xml` usa `android:updatePeriodMillis="0"` (desliga o
  agendamento nativo do Android); quem agenda é o `WorkManager`.
- `WidgetRefreshWorker`: `PeriodicWorkRequestBuilder` com trabalho periódico único
  (`enqueueUniquePeriodicWork(..., ExistingPeriodicWorkPolicy.UPDATE, ...)`) e
  restrição de rede (`NetworkType.CONNECTED`). Intervalo configurável globalmente em
  Configurações > Avançado (slider de passos de 5 min): mínimo de 15 min, até 3 h;
  último passo = "somente alertas" (cancela o trabalho periódico).
- `updateSchedule()` é chamado em `onUpdate`, `onEnabled`, `onDisabled` e ao salvar a
  preferência (passando o novo valor, pois ainda não foi salvo). Cancela o trabalho
  quando não há widget de imagem/status ou quando o intervalo está desligado.
- O worker baixa `latest.jpg?height=360` com `SnapshotDownloader`, grava a imagem em
  arquivo (`noBackupFilesDir/widgets`, qualidade 85, lado maior 640 px) e o horário em
  `WidgetStore`; depois os widgets são redesenhados a partir do cache. O `onUpdate`
  só redesenha o cache e reajusta o agendamento, sem baixar imagem.
- `refreshNow(camera)` enfileira um trabalho avulso único (`OneTimeWorkRequest`,
  `ExistingWorkPolicy.REPLACE`) para atualizar na hora ao configurar o widget e ao
  receber alerta da câmera exibida. `onDeleted` remove o widget e apaga imagens em
  cache de câmeras que não estão mais em uso.
- A configuração é **global** (não por widget), fica em `PreferenceManager` padrão e
  a tela de configuração do widget chama `updateSchedule` + `refreshNow`.

**Proposta (em estudo):**

- [ ] Guardar o intervalo escolhido por widget em `WidgetPrefs` (SharedPreferences),
  com opção na tela de configuração/reconfiguração do widget.
- [ ] Agendar as atualizações com `WorkManager` (`PeriodicWorkRequest`, mínimo de
  15 min), um trabalho único por widget, recriado ao mudar o intervalo e cancelado
  em `onDeleted`. Manter o `updatePeriodMillis` do XML como fallback (ou avaliar
  desativá-lo para não duplicar).
- [ ] Definir as opções de intervalo oferecidas (ex.: 15 min, 30 min, 1 h, 3 h)
  e se haverá opção de "nunca" (só manual/ao abrir o app).

**Pontos a decidir:**

- Alternativa a avaliar: `AlarmManager` inexato em vez de `WorkManager`; o
  WorkManager é adiado pelo Doze e não garante horário exato, mas é mais econômico
  e não exige permissões extras.
- `AlarmManager` exato no Android 12+ exige permissão de alarmes exatos e não
  parece adequado para uma imagem de widget.
- Impacto na bateria e no tráfego de rede (cada widget busca `latest.jpg` próprio).
- Se o intervalo deve ser global (configuração única do app) ou por widget.

**Verificação:**

- [ ] Testar no Mi A2 com o widget na tela inicial: trocar o intervalo, conferir
  se o horário de atualização muda, se sobrevive a reinício do aparelho e se
  remover o widget cancela o agendamento.
- [ ] `assembleDebug`, `./gradlew lint` e commit em português ao final.

---

## 3. Reprodução: instantâneos das outras câmeras durante o arrasto da linha do tempo

**Status:** em estudo
**Problema:** com a multi visualização de câmeras ativa na Reprodução, os
instantâneos das câmeras secundárias não carregam ao arrastar a linha do tempo;
parece sobrecarga.
**Causa provável:**

- `PlaybackScreen.kt` passa `snapshotTime = (scrubTime ?: heldPreview ?: playhead)`
  quantizado de 5 em 5 s para `OtherCamerasStrip`. A cada mudança de faixa de 5 s
  (inclusive durante o arrasto), todas as câmeras visíveis disparam um novo pedido
  de `recordings/<time>/snapshot.png?height=270`, que o Frigate gera sob demanda
  (extração de quadro, custosa).
- Em `OtherCamerasStrip.kt`, `LaunchedEffect(url, lifecycle)` reinicia a cada URL
  nova. Porém `FrigateApi.fetchBytes` usa `execute()` bloqueante dentro de
  `withContext(Dispatchers.IO)`, então o cancelamento da coroutine não cancela a
  chamada OkHttp em andamento: num arrasto rápido os pedidos antigos continuam na
  fila e se acumulam (rede, servidor e decodificação).
- Mesmo durante a reprodução normal, o pedido se repete a cada 5 s por câmera
  (com 4 secundárias = 48 extrações por minuto).
- A prévia da câmera principal (`ScrubPreview`) é leve (clipes/frames de prévia),
  mas é disputada com esse fluxo de instantâneos das secundárias.

**Proposta (em estudo):**

- [ ] Durante o arrasto (`scrubTime != null`), **não atualizar** as câmeras
  secundárias: manter o último instantâneo carregado (como sugerido). A prévia da
  câmera principal continua acompanhando o dedo normalmente.
- [ ] Atualizar as secundárias só no instante assentado (ao soltar a linha do
  tempo / mudar o `playhead`), com debounce curto (~250–300 ms) para um arrasto
  seguido de outro não disparar pedidos intermediários.
- [ ] Opcional: reduzir a cadência das secundárias durante reprodução contínua
  (ex.: 10–15 s em vez de 5 s) e manter a imagem anterior enquanto carrega, com
  indicador discreto de atualização.
- [ ] Serializar/limitar os pedidos de instantâneo (ex.: 1–2 por vez) e cancelar
  de verdade a chamada OkHttp obsoleta (ex.: `call.cancel()` ligado ao
  cancelamento da coroutine), para um arrasto rápido não deixar pedidos órfãos.
- [ ] Avaliar cache em memória por câmera + faixa de tempo (ex.: LRU pequeno) para
  não repetir a mesma extração ao ir e voltar no tempo.
- [ ] Ao falhar um pedido novo, manter o instantâneo atual em vez de trocar por
  ícone de erro (já ocorre quando há imagem; conferir o estado de carregamento).

**Pontos a decidir:**

- Se as secundárias devem atualizar só ao soltar ou também periodicamente durante
  a reprodução (trade-off entre frescor e carga no Frigate).
- Se vale mostrar alguma marca visual de "imagem do instante anterior" enquanto
  o dedo está na linha do tempo, ou se manter a imagem discretamente é suficiente.
- Se o limite de concorrência deve ser global (entre todas as câmeras) ou por
  câmera.
- De quanto em quanto tempo atualizar durante reprodução contínua.

**Verificação:**

- [ ] Testar no Mi A2 com 3+ câmeras na multi visualização: arrastar rápido,
  arrastar longo e soltar; conferir que a câmera principal acompanha o dedo, as
  secundárias ficam estáveis durante o arrasto e atualizam uma vez ao soltar.
- [ ] Conferir no Frigate que não sobram requisições de `snapshot.png` acumuladas
  e que a reprodução não trava.
- [ ] `assembleDebug`, `./gradlew lint` e commit em português ao final.

---

## 4. Multi visualização: secundárias acompanhando a reprodução a ~1 s (como no Frigate)

**Status:** em estudo
**Problema:** durante a reprodução normal da câmera principal, os instantâneos
das secundárias atualizam num intervalo muito grande (>= 5 s e, com a fila de
pedidos, bem mais), enquanto no Frigate parecem acompanhar a ~1 s.
**Causa provável:**

- `PlaybackScreen.kt` arredonda `playhead` para baixo em blocos de 5 s
  (`floor(it / 5.0) * 5.0`) antes de passar para `OtherCamerasStrip`, então já
  existe um piso artificial de 5 s (e não 1 s).
- Cada atualização pede `recordings/<time>/snapshot.png?height=270`, que o
  Frigate gera sob demanda (extração de quadro cara). Baixar isso a cada 1 s por
  câmera sobrecarregaria o servidor e a fila atual (requisições OkHttp não
  canceláveis) só pioraria.
- O Frigate não usa `snapshot.png` para isso: ele gera prévias de baixa resolução
  (320x180, normalmente 1 quadro/s, variável conforme movimento/objetos) e o
  player web acompanha esses clipes. São os mesmos `/api/preview/...` que a
  câmera principal já usa em `ScrubPreview`.

**Medições no Frigate local (0.18.2, 8 câmeras, preview `medium`):**

- Hora fechada: clipe `/clips/previews/<camera>/<inicio>-<fim>.mp4`
  (320x180, ~1 fps VFR), ~4,07 MB por hora/câmera (~1,1 KB/s em reprodução
  contínua). Responde com `Accept-Ranges: bytes` (HTTP 206), `Content-Type:
  video/mp4` e `Cache-Control: public, max-age=604800`.
- Hora atual: `/api/preview/<camera>/start/<inicio>/end/<fim>/frames` lista
  quadros webp a cada ~1,1 s; cada `/api/preview/<arquivo>.webp/thumbnail.webp`
  tem ~15 KB e responde em ~9 ms. Os frames da hora são apagados quando viram
  MP4.
- `recordings/<tempo>/snapshot.png?height=270`: ~222 KB e ~250 ms por pedido
  (extração sob demanda). A 1 fps por câmera seria ~15x mais tráfego e ~28x mais
  lento que o webp, além do custo de CPU no Frigate.
- No player web do Frigate (`PreviewPlayer.tsx`): hora fechada usa `<video muted>`
  com o MP4 de prévia; hora atual usa `<img>` trocando os quadros webp conforme a
  lista de frames. O `PreviewController.scrubToTimestamp` sincroniza os dois com
  o instante pedido. É isso que dá o visual de ~1 s.

**Proposta (em estudo):**

- [ ] **Hora atual:** para cada secundária visível, buscar a lista de quadros
  (`getPreviewFrames`, já existe) e trocar o `thumbnail.webp` (~15 KB, em cache
  no Frigate) no ritmo do `playhead` (~1/s), com carga “latest-wins” (descarta
  pedido antigo e cancela de verdade o OkHttp, como no item 3). Não precisa de
  player para a hora atual.
- [ ] **Horas fechadas:** usar o clipe de prévia (`getPreviews(camera, ...)` +
  `previewClipUrl`) num player leve mudo (sem áudio, mesmo esquema do
  `ScrubPreview`, só vídeo) em vez de `snapshot.png`. O clipe já tem cache de 7
  dias e aceita Range.
- [ ] Sincronizar o player/clipe com o `playhead`: tocar em 1x enquanto a
  principal toca; pausar junto; corrigir a posição com `seekTo` quando a diferença
  passar de ~1–1,5 s; ao trocar de hora/dia trocar o clipe. Assim o visual atualiza
  no ritmo natural da prévia (~1 s ou 2 s com movimento), sem requisição por
  segundo.
- [ ] Manter o comportamento do item 3 no arrasto: não sobrecarregar; atualizar
  as secundárias ao soltar (ou sincronizar o seek do clipe no fim).
- [ ] Compose só dos cards visíveis do `LazyRow` (já ocorre) e limitar a
  quantidade de players vivos; liberar em `ON_STOP` e ao fechar a multi
  visualização.
- [ ] Avaliar no 0.18+ o endpoint `camera_name=all` de `/api/preview/all/...`
  (uma chamada para os clipes de todas as câmeras), mantendo fallback por câmera
  para versões antigas.
- [ ] Fallback: se a câmera/servidor não tiver prévia (lista vazia, versão antiga
  ou falha), continuar com `snapshot.png` no intervalo atual (ou mais espaçado),
  sem quebrar o card.

**Pontos a decidir:**

- Se usar um `ExoPlayer` por card visível é aceitável no Mi A2 (são clipes de
  320x180 e ~1 quadro/s, não streams ao vivo, mas ainda são decodificadores a
  mais) ou se convém limitar a 2–3 simultâneos / usar uma abordagem única.
- Se compensa extrair quadros do MP4 de prévia por outro meio em vez de players,
  ou se os players leves já resolvem.
- Como tratar o atraso/buffering para não mostrar imagem antiga sem aviso.
- Se o mesmo vale para a câmera principal durante o arrasto (já usa prévia) e
  qual a cadência mínima aceitável no fallback.
- Na hora atual, se os frames da lista devem ser atualizados periodicamente
  enquanto a reprodução avança (a lista cresce a cada segundo).

**Verificação:**

- [ ] Testar no Mi A2 com 3+ câmeras: durante reprodução normal as secundárias
  devem mudar de imagem a cada ~1 s (quando a prévia tiver quadros novos), sem
  gerar `snapshot.png` em série.
- [ ] Testar pausa, retomada, troca de câmera, troca de dia, saída da tela e
  `ON_STOP` (conferir que os players são liberados).
- [ ] Testar servidor sem prévias para validar o fallback.
- [ ] `assembleDebug`, `./gradlew lint` e commit em português ao final.

---

## 5. Pesquisa: atualizar ao puxar para baixo (pull-to-refresh)

**Status:** em estudo
**Problema:** a tela de Pesquisa não atualiza ao puxar a grade para baixo; os
eventos mais recentes só aparecem quando o app é fechado e aberto de novo.
**Causa provável:**

- `SearchScreen.kt` não tem `PullToRefreshBox` (diferente de `ReviewScreen` e
  `CamerasScreen`, que já têm).
- `SearchViewModel` só executa `run()` no `init`, em `submit`, `findSimilar`,
  `clearSearch` e `setFilters`. `init` só roda quando o ViewModel é criado; ao
  voltar para a aba/app o ViewModel continua vivo, então a lista fica com o que
  já tinha (só recarrega quando o processo morre e o app “reabre”).
- `run()` limpa `results` e usa `loading`, que na tela troca a grade por um
  spinner central; isso não serve para o gesto de puxar, que deve manter a lista
  visível e mostrar só o indicador do topo.

**Proposta (em estudo):**

- [ ] Adicionar `PullToRefreshBox` na área de resultados da `SearchScreen`,
  seguindo o padrão de `ReviewScreen`/`CamerasScreen`. Não ativar no lugar das
  buscas recentes (quando o campo está em foco).
- [ ] Criar `refresh()` no `SearchViewModel` com um estado próprio
  `refreshing`: mantém `results`/filtros/consulta atuais, cancela o job em
  andamento, busca a primeira página de novo (`offset = 0`) e troca a lista ao
  chegar; em caso de erro, manter a lista atual (e, se possível, avisar).
- [ ] No refresh, **não** incrementar `searchId` (nem rolar ao topo): puxar para
  atualizar não deve disparar o reset de posição do item 1.
- [ ] Recalcular `endReached` com a lista nova e garantir que `loadMore()` não
  dispare durante o refresh.
- [ ] Opcional: decidir se também deve atualizar sozinho ao voltar para a aba ou
  ao app voltar do segundo plano, ou se basta o gesto (como nas outras abas),
  para não resetar posição/rolagem sem o usuário pedir.

**Pontos a decidir:**

- Se o refresh deve trazer só a primeira página (como `ReviewViewModel.refresh`)
  ou recarregar mantendo a quantidade de páginas já carregadas.
- Se um erro de refresh com lista já preenchida aparece em snackbar ou fica
  silencioso.
- Se o gesto também vale quando a tela está no estado vazio/erro (depende de o
  `MessageState` permitir o arrasto; validar como em `ReviewScreen`).

**Verificação:**

- [ ] Testar no Mi A2: com resultados na Pesquisa, puxar para baixo mostra o
  indicador, mantém a grade visível e traz eventos novos; com busca/filtros
  ativos, mantém os critérios e atualiza os resultados.
- [ ] Testar com lista vazia/erro de rede, durante uma busca em andamento e com
  carregamento de mais páginas (sem duplicar itens).
- [ ] Conferir que a posição da lista não pula e que o campo de busca/recentes
  continua funcionando.
- [ ] `assembleDebug`, `./gradlew lint` e commit em português ao final.

---
