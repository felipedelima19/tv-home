# Guia passo a passo

Testado numa **TCL Smart TV Pro (BeyondTV4), Google TV, Android 11, 2 GB de RAM, processador 4× Cortex-A55 em 32 bits, GPU Mali-G31**. Outras TVs Android/Google TV devem funcionar; a lista de pacotes da etapa 2 muda de marca para marca.

Ferramentas no computador: `adb` (Android SDK platform-tools), JDK 17 ou 21, Android SDK com platform 35, Python 3 com Pillow (`pip install pillow`).

---

## Etapa 0 — Conectar na TV

1. Na TV: **Configurações → Sistema → Sobre → Build do Android TV OS**, aperte OK 7 vezes.
2. **Sistema → Opções do desenvolvedor → Depuração USB: ligada.** (Na TCL não existe "depuração pela rede"; a USB já abre a porta 5555.)
3. Ache a TV na rede: ela responde nas portas 5555 (ADB), 6466 (controle remoto do Google TV) e 8008/8009 (Chromecast).
4. `adb connect <ip>:5555` → a TV pergunta "Permitir depuração?" → **Sempre permitir**.
5. Backup: `pm list packages -f`, `settings list global|secure|system`, um `screencap`.

> O IP muda quando a TV religa ou troca de Wi-Fi para cabo. Se a conexão cair, procure de novo (ex.: `nc -z` na porta 5555 em cada IP da rede). Uma reserva de DHCP no roteador resolve.

> **Android 14 (TCL C6K)**: a opção "Depuração por Wi-Fi" abre uma porta aleatória que exige pareamento; a porta 5555 da depuração USB funciona direto. No macOS, se `adb connect` responder "No route to host" mas `nc -z <ip> 5555` conectar, reinicie o adb (`adb kill-server && adb start-server`).

## Etapa 1 — Diagnóstico

- RAM livre: `grep MemAvailable /proc/meminfo` (na TCL de 2 GB: ~400 MB com a tela do Google TV).
- Quem come memória: `dumpsys meminfo` (seção "Total PSS by process").
- Espaço: `df -h /data`. `pm trim-caches 999G` liberou 2,7 GB de cache na TCL.

## Etapa 2 — Limpeza

`TV_HOST=<ip> bash debloat/aplicar.sh` aplica `debloat/tcl-beyondtv4-android11.txt` (TCL + Google sem uso) e:
animações 0.5, `activity_manager_constants max_cached_processes=16`, limpeza de cache.

Para outra marca: liste com `pm list packages -s -e` e `dumpsys meminfo`, monte a lista, **mostre ao dono antes**. Nunca desative: o controle remoto e a entrada de TV/HDMI da fabricante (na TCL: `com.tcl.tv`, `com.tcl.tvinput`, `com.tcl.tcl_bt_rcu_service`), Play Store, GMS, WebView, teclado, Bluetooth, `com.google.android.tv.remote.service`.

Desfazer: `TV_HOST=<ip> bash debloat/desfazer.sh`.

**TCL C6K / Android 14**: use `debloat/tcl-c6k-android14.txt` (`TV_HOST=<ip> bash debloat/aplicar.sh debloat/tcl-c6k-android14.txt`). Nessa TV também zeramos as animações (`settings put global window_animation_scale 0`, idem `transition_animation_scale` e `animator_duration_scale`) e desligamos o protetor de tela (`settings put secure screensaver_enabled 0`, `screensaver_activate_on_sleep 0`, `screensaver_activate_on_dock 0`). Guarde os valores antigos (`settings get ...`) antes de mudar.

## Etapa 3 — Tela inicial (`launcher/`)

1. Edite `launcher/app/src/main/java/com/tvhome/launcher/Config.java` (cidade, latitude/longitude, apps da barra, `TV_ABERTA_*` para o primeiro bloco abrir uma entrada HDMI, `BOTOES`/`BOTAO_TV` para os botões do controle).
2. Copie `launcher/segredos.exemplo.properties` para `launcher/segredos.properties` e preencha o que quiser (agenda, álbum, câmeras). Esse arquivo fica fora do git, mas vai dentro do APK.
3. `python tools/baixar_recursos.py` (capas dos jogos e papéis de parede de exemplo). Sem Pillow: as capas podem ser convertidas com `sips` no macOS. Para usar **suas** fotos sem álbum: coloque-as numa pasta e rode `bash tools/preparar_papeis.sh <pasta>`.
4. Compile: crie `launcher/local.properties` com `sdk.dir=<caminho do SDK>` e rode `./gradlew assembleDebug` (com `JAVA_HOME` apontando para o JDK 17/21).
5. `adb install -r launcher/app/build/outputs/apk/debug/app-debug.apk`
6. `adb shell cmd package set-home-activity com.tvhome.launcher/.MainActivity`
7. `adb shell appops set com.tvhome.launcher MANAGE_EXTERNAL_STORAGE allow` (para ver quais jogos existem).

Para descobrir a entrada HDMI do primeiro bloco: `adb shell dumpsys tv_input` (na TCL C6K: `com.tcl.tvinput/.TvPassThroughService/HW15..HW18` = HDMI 1..4). Teste com `adb shell am start -a android.intent.action.VIEW -d "content://android.media.tv/passthrough/<id com / trocado por %2F>"`.

**Ligar a TV pelo controle do aparelho de TV (Claro):** a TV só acorda se os dois lados aceitarem HDMI-CEC. Na TV: `adb shell cmd hdmi_control cec_setting set tv_wake_on_one_touch_play 1` e `adb shell settings put global hdmi_control_auto_wakeup_enabled 1` (a TCL usa a segunda). No aparelho da Claro o **HDMI-CEC vem desligado de fábrica**: ligue no menu dele. Para conferir o que cada aparelho manda: `adb shell dumpsys hdmi_control` (histórico "CEC message history"; o aparelho tem que mandar `<Image View On>`/`<Active Source>`).

Como funciona: Java puro, tudo desenhado numa grade 1920×1080 e escalado. Navegação feita à mão em `dispatchKeyEvent` (mais previsível na TV do que o foco do Android). Os ícones dos apps são o **banner oficial** de cada app (`PackageManager.getApplicationBanner`). Papel de parede com fade e movimento lento; troca a cada 1/5/15/60 min (Ajustes ⚙). Clima pelo Open-Meteo, guardado para funcionar sem internet. **Liberar memória** (botão nos Ajustes, e antes de abrir um jogo): `killBackgroundProcesses` em tudo menos o RetroArch. Ao voltar ao Início com menos de `Config.MEMORIA_MINIMA_MB` livres, a home faz isso sozinha (no máximo a cada 10 min), sem tocar em apps da TCL, MediaTek e Android.

### Tela inicial: o que fica onde

- **Coluna da direita**: relógio (alinhado ao topo das abas), cartão do clima (cidade, agora, hoje + 3 dias com chance de chuva) e cartão da agenda (só os eventos que cabem até a linha de base, alinhada com as fotos).
- **Área das fotos**: à esquerda da coluna, encostada na linha dos apps. Fotos em pé vão em pares (na ordem da data); deitadas e quadradas, sozinhas; cortes de até 30% para preencher a área, senão a foto aparece inteira. Essas telas ficam paradas (sem o zoom lento) para manter os alinhamentos.
- **Atualização**: clima e agenda a cada 30 min, álbum a cada 3 h, sempre que a tela inicial está visível. Nos Ajustes ⚙ há **Atualizar fotos** e **Atualizar eventos** para forçar na hora.

### Agenda (link iCal)

`agenda.url` no `segredos.properties`. iCloud: Calendário → (i) na agenda → **Agenda Pública** → Compartilhar Link (só quem criou a agenda vê essa opção). Google: Configurações → a agenda → **Endereço secreto no formato iCal**. O leitor (`Ics.java`) entende fusos, dia inteiro, repetições (diária/semanal/mensal/anual, BYDAY, BYMONTHDAY, COUNT, UNTIL), datas excluídas e ocorrências editadas.

### Álbum do iCloud no papel de parede

`fotos.url` no `segredos.properties`, link `https://photos.icloud.com/shared/album/<código>` de um **Álbum Compartilhado** com **Site Público** ligado. Não é API documentada: `Album.java` faz o mesmo que o site (`records/resolve` público → token anônimo → `records/query` com `CPLAssetAndMasterByAssetDateWithoutHiddenOrDeleted`), baixa a versão JPEG média (já girada) e monta telas 1920×1080 em `files/album/`. Vídeos são ignorados; no máximo 50 fotos.

### Etapa 3b — Tirar a tela do Google TV

Só depois de testar o launcher: `TV_HOST=<ip> bash debloat/aplicar.sh debloat/tela-inicial-google.txt`

- `set-home-activity` sozinho **não basta** na TCL: o Home continua abrindo o Google TV.
- Ao desativar `com.google.android.apps.tv.launcherx`, o Home passa a abrir uma tela invisível de "recuperação" do assistente de configuração (`com.google.android.tungsten.setupwraith/.RecoveryActivity`). O shell não consegue desativar só essa activity, então desativa-se o pacote inteiro (ele volta sozinho num reset de fábrica).
- Confira: `dumpsys activity activities | grep mResumedActivity` depois de apertar Home e depois de reiniciar.

### Etapa 3c — Botões do controle (YouTube, Netflix, Prime Video, TV)

Na TCL, quem abre esses apps é a tela do Google TV: `KEYCODE_BUTTON_3` (YouTube) é tecla global do `launcherx`, e o gerenciador de atalhos da TCL pede ao `launcherx` para abrir o Prime (`com.google.global_button.ACTION_LAUNCH_APP`). Sem o Google TV, os botões param. A home traz o serviço de acessibilidade `Botoes`, que trata só as teclas de `Config.BOTOES` (abre o app) e `Config.BOTAO_TV` (abre a entrada HDMI do primeiro bloco). Ative uma vez:

```
adb shell settings put secure enabled_accessibility_services com.tvhome.launcher/com.tvhome.launcher.Botoes
adb shell settings put secure accessibility_enabled 1
```

(ou em Configurações → Acessibilidade).

**O app de TV da TCL (`com.tcl.tv`) às vezes esvazia essa lista** e os botões param de novo, sem aviso. Para a home religar o serviço sozinha, dê a ela, uma vez, a permissão de mudar essa configuração (desfaz com `pm revoke`):

```
adb shell pm grant com.tvhome.launcher android.permission.WRITE_SECURE_SETTINGS
```

**PiP da câmera:** o botão de `Config.BOTAO_PIP` (na TCL C6K, o **TCL Channels**, tecla 4020) abre e fecha uma janelinha no canto com a câmera de `Config.PIP_CAMERA`, por cima de qualquer app ou entrada HDMI. A TCL não tem o PiP do Android; a janela é do próprio serviço `Botoes`, sem outra permissão. Usa a imagem menor da Tapo (`stream2`), sem som. **Segurar** o botão (`Config.SEGURAR_MS`) abre a mesma câmera em tela cheia, com som, no player das câmeras; segurar de novo (ou Voltar) fecha e volta para o app ou HDMI que estava na frente (o player tem tarefa própria, `taskAffinity`). Na Tapo, o RTSP só funciona com **Tapo Lab → Compatibilidade com terceiros** ligado e uma **Conta da câmera** criada.

**Alerta de choro (babá eletrônica):** o serviço `Botoes` ouve o som da câmera de `Config.PIP_CAMERA` (só o áudio G.711; a Tapo exige pedir o vídeo junto, que é descartado) e passa no modelo **YAMNet** (`assets/yamnet.tflite`, Google, Apache 2.0) duas vezes por segundo. **Os avisos só valem com o bloco "Dormindo" ligado** (penúltimo da fila do Início, antes de Configurações: foto dela dormindo = ligado, acordada = desligado; OK alterna. As fotos ficam em `launcher/app/src/main/assets/sono/dormindo.jpg` e `acordada.jpg`, 676×381, fora do git; sem elas o bloco mostra lua e sol). Ele desliga sozinho no próximo `Config.SONO_FIM_HORA` (9:00), então é só ligar quando ela for dormir (de noite ou na soneca). Quando reconhece choro por alguns segundos: com o PiP fechado, abre o PiP com borda vermelha e "<nome> chorando" por 10 s e fecha sozinho (se ela continuar, cada novo aviso recomeça os 10 s); com o PiP já aberto, marca em vermelho por 10 s e continua aberto. **"Chamando"** (laranja, mesmo comportamento): voz de criança (fala, balbucio, grito) em algumas análises seguidas (`Config.CHAMADO_*`). Avisa toda vez que reconhece, no máximo um aviso a cada `CHORO_INTERVALO_MS` (10 s); choro tem prioridade sobre chamando. Com "Acordada" o modelo continua analisando e anotando no histórico, só não abre nada. Se a imagem do PiP parar (câmera ou Wi-Fi caiu), ele reconecta sozinho. Tudo fica na TV, nada sai de casa. Só funciona com a TV ligada e não substitui o app da Tapo. Ajustes em `Config.CHORO_*`; para calibrar: `adb shell run-as com.tvhome.launcher cat files/choro.txt` tem o histórico de cada análise com som (hora, volume, nota de choro e os 3 sons que o modelo mais reconheceu; o log do Android só guarda poucos segundos). Com o quarto em silêncio gasta 1–3% de CPU (o modelo só roda acima de `CHORO_SILENCIO_DB`).

**Depois de instalar uma versão nova da home, abra a home uma vez** (ou `adb shell am start -n com.tvhome.launcher/.MainActivity`): o gerenciador de inicialização da TCL (`TclAppBoot`) proíbe ligar o serviço `Botoes` com o processo da home parado, e aí o app de TV da TCL desliga a acessibilidade. Com a home aberta ela religa sozinha.

Códigos na TCL C6K: YouTube 190, Netflix 4062, Prime Video 4099, TV 4001. Para descobrir os de outro controle: `adb logcat | grep -E "TIDD: keyCode|TclShortCutKeyManager"` e aperte o botão. Teclas enviadas pelo `adb shell input` **não** passam pela acessibilidade: teste com o controle de verdade.

## Etapa 4 — Jogos

1. Instale o **RetroArch da Play Store** (o normal `com.retroarch` ou o **Plus** `com.retroarch.aarch64`, que também traz os núcleos de 32 bits; a home detecta qual está instalado e usa a pasta `Android/media/<pacote>/Jogos`). Se o botão "Instalar" parecer não fazer nada, é porque a Play Store abre um aviso "Conecte um gamepad" → **Continuar**.
2. Abra o RetroArch uma vez e espere a barra "Extraindo base.apk" terminar.
3. A versão da Play Store **não tem permissão de armazenamento**: ela só lê a pasta dela. Os jogos ficam em
   `/sdcard/Android/media/com.retroarch/Jogos/{SNES,Fliperama,PS1}`.
4. Os núcleos já vêm dentro do app (32 bits na TCL): `<nativeLibraryDir>/libsnes9x.so`, `libfbneo.so`, `libpcsx_rearmed.so`. O launcher abre o jogo direto com um intent para `com.retroarch/com.retroarch.browser.retroactivity.RetroActivityFuture` com os extras `ROM`, `LIBRETRO`, `CONFIGFILE`, `DATADIR`, `APK`, `SDCARD`, `EXTERNAL` (ver `Jogos.java`).
5. Edite `Android/data/com.retroarch/files/retroarch.cfg` **com o RetroArch fechado**:
   `savestate_auto_save/auto_load = "true"`, `config_save_on_exit = "false"`, `input_quit_gamepad_combo = "4"` (Start+Select sai salvando), `input_menu_toggle_gamepad_combo = "2"` (L3+R3), `video_threaded = "true"`, `remap_save_on_exit = "false"`.
6. PS1 mais leve: copie `retroarch/PCSX-ReARMed.opt` para `Android/data/com.retroarch/files/config/PCSX-ReARMed/`.
7. Fliperama: copie `retroarch/FinalBurn Neo.rmp` para `Android/media/com.retroarch/RetroArch/config/remaps/FinalBurn Neo/` (R2 = A+B esquiva, R1 = A+B+C, L1 = C+D, L2 = B+C+D). O FBNeo já cria esses botões combinados; especial de movimento num botão só não existe.
8. Personagens escondidos (KOF 97/98): `python tools/preparar_trapacas.py` e copie `retroarch/cheats/*.ini` para `Android/media/com.retroarch/RetroArch/system/fbneo/cheats/`. O FBNeo usa o `default` do .ini como valor da opção.

### Nomes dos arquivos

- **SNES**: qualquer nome; renomeie para o id do `Jogos.java` (`smw.sfc`, `dkc.sfc`…).
- **Fliperama**: o `.zip` precisa ter o **nome oficial do MAME/FBNeo** (`kof97.zip`, `mslug3.zip`, `dino.zip`) e o BIOS `neogeo.zip` na mesma pasta. Confira o conteúdo: "versões" de 1 a 10 MB costumam ser clones/hacks que dependem do jogo original.
- **PS1**: `.chd`, `.cue`+`.bin`, `.ccd`+`.img`+`.sub`. Um ".iso" de PS1 com tamanho múltiplo de 2352 é BIN bruto: renomeie para `.bin` e crie um `.cue` (`MODE2/2352`). `.img.ecm` precisa ser descompactado: `python tools/unecm.py jogo.img.ecm jogo.img` (confere o EDC no final).
- O PS2 não roda nessa TCL (32 bits, A55 + Mali-G31). Use a etapa 6.

### Cuidados

- **Trocar de jogo por intent não grava o save automático**; só sair com Start+Select grava. Antes de testar, veja se o RetroArch está aberto e pergunte ao dono.
- `force-stop` no RetroArch perde a partida. `input keyevent ESCAPE` pelo adb não fecha.
- Pelo adb dá para "jogar": `KEYCODE_BUTTON_SELECT` (ficha), `KEYCODE_BUTTON_START`, `KEYCODE_BUTTON_A`.
- O log do RetroArch não vai para o logcat: ligue `log_to_file = "true"` temporariamente e leia `Android/media/com.retroarch/RetroArch/logs/retroarch.log`.

## Etapa 5 — Câmeras (aba Câmeras)

`camera.N=Nome|rtsp://usuario:senha@ip:554/caminho` no `segredos.properties`. A aba mostra a lista à esquerda (bolinha verde na câmera exibida) e a imagem ao vivo num quadro à direita (RTSP por TCP, buffer curto, sem som); OK abre em tela cheia com ↑↓ para trocar. O player só existe com a aba aberta.

## Etapa 5b — TV ao vivo (canais públicos, opcional)

Nesta versão a aba "TV ao vivo" foi trocada pela aba Câmeras. O script (`tools/gerar_canais.py`), a lista (`Canais.java`) e o player (`PlayerActivity`) continuam no projeto, mas a aba precisa ser religada no `MainActivity` para quem quiser voltar com ela. Como era:

1. `python tools/gerar_canais.py` (testa cada canal até o vídeo; tira canais pagos e retransmissões de emissoras).
2. Recompile o launcher. O app atualiza os endereços 1×/dia pelo `tvg-id`.
3. Player Media3 em tela cheia: ↑↓ troca de canal, OK mostra o nome, Voltar sai.
- O `screencap` sai **preto** quando tem vídeo na tela (camada de vídeo da TCL). Confira pelo logcat (tag `TvHome`).
- Alguns canais dão 403 de vez em quando na origem; o app mostra "Fora do ar".

## Etapa 6 — PC na TV (Sunshine + Moonlight)

1. No PC: instale o **Sunshine** do GitHub oficial (LizardByte). Confira hash/assinatura. O dono cria o usuário e senha no painel `https://localhost:47990` (não preencha senha por ele).
2. Na TV: **Moonlight** (Play Store) → escolha o PC → aparece um PIN → no painel do Sunshine, aba **PIN**.
3. Prefira **cabo de rede** na TV. Se a TV tem cabo mas continua no Wi-Fi, confira `ifconfig eth0`: sem `RUNNING` e 0 pacotes = problema físico (cabo, conector, porta do roteador).

## Problemas conhecidos

- Os botões YouTube/Netflix/Prime/TV param quando a tela do Google TV é desativada (etapa 3c).
- O IP da TV muda depois de religar (etapa 0): faça reserva de DHCP.

- Screenshot de vídeo sai preto (etapa 5).
- O Home da TCL ignora o launcher padrão enquanto o Google TV estiver ativo (etapa 3b).
- Desativar `com.google.android.apps.tv.dreamx` deixa o descanso de tela apontando para ele: `settings put secure screensaver_components com.android.dreams.basic/.Colors`.
- Fire TV: o Fire OS é Android e roda o launcher e o RetroArch, mas não deixa trocar a tela inicial; os modelos com **Vega OS** (Fire TV Stick 4K Select, 2025) não rodam apps Android.
