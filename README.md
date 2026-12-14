# TV Home — Google TV limpa, rápida e com a cara da casa

Transforma uma TV com **Google TV / Android TV** (testado em TCL de 2 GB) em algo bem mais leve, **sem root e com tudo reversível**:

- **Tela inicial própria**: relógio, clima com chance de chuva (hoje + 3 dias), agenda da família e seus apps com o ícone oficial.
- **Fotos da família no fundo**: um álbum compartilhado do iCloud vira o papel de parede; fotos em pé aparecem em pares, com cantos arredondados e sombra. Foto nova no álbum aparece sozinha na TV.
- **Agenda da família**: os próximos eventos de uma agenda iCloud/Google (link iCal), atualizados sozinhos.
- **Câmeras**: lista de câmeras RTSP com a imagem ao vivo num quadro ao lado; OK abre em tela cheia.
- **Botões do controle**: YouTube, Netflix, Prime Video e TV voltam a funcionar depois de tirar a tela do Google TV.
- **Babá eletrônica**: um botão do controle abre a câmera do quarto numa janelinha por cima de qualquer coisa (PiP; segurado, em tela cheia com som), e a TV abre essa janelinha sozinha quando reconhece choro ou ela chamando no som da câmera (modelo de som rodando na própria TV), enquanto o bloco "Dormindo" do Início estiver ligado (desliga sozinho às 9:00).
- **Sem propaganda**: desativa a tela do Google TV e os serviços de propaganda/telemetria da fabricante (nada é apagado, tudo volta com um comando).
- **Jogos**: prateleiras com capas (Super Nintendo, Fliperama, PlayStation 1). OK na capa abre o jogo direto no RetroArch, com save automático.
- **PC na TV**: guia para jogar jogos do PC na TV com Sunshine + Moonlight.

Feito conversando com o Claude Code ligado na TV pela rede (ADB). O jeito mais fácil de repetir é o mesmo: abra o Claude Code, cole o [PROMPT.md](PROMPT.md) e siga.

> Baseado no [tv-home](https://github.com/luanorezende/tv-home) (luanorezende/tv-home). Esta versão foi adaptada para uma **TCL C6K (Android 14)** e ganhou agenda, álbum do iCloud, câmeras e os botões do controle.

## O que tem aqui

| Pasta | O quê |
|---|---|
| [`PROMPT.md`](PROMPT.md) | Prompt para colar no Claude Code (ou outro assistente com terminal). |
| [`docs/GUIA.md`](docs/GUIA.md) | Passo a passo completo, com os tropeços que já aconteceram e como evitar. |
| `launcher/` | O app da tela inicial (Java puro + Media3 para câmeras). |
| `launcher/segredos.exemplo.properties` | Modelo dos links da agenda, do álbum e das câmeras. Copie para `segredos.properties` (que fica fora do git). |
| `debloat/` | Listas de pacotes testadas (TCL BeyondTV4 Android 11 e TCL C6K Android 14) + scripts para aplicar/desfazer. |
| `retroarch/` | Ajustes do RetroArch: PS1 mais leve, botões de fliperama. |
| `tools/` | Scripts: capas e papéis de parede, suas fotos como papel de parede (`preparar_papeis.sh`), canais, trapaças, `.ecm`. |

## Configurar para a sua casa

1. **`launcher/app/src/main/java/com/tvhome/launcher/Config.java`**: cidade do clima (latitude/longitude), apps da barra, a entrada de TV do primeiro bloco (ex.: HDMI 4) e os códigos dos botões do controle.
2. **`launcher/segredos.properties`** (copie do `.exemplo`): link da agenda, link do álbum e as câmeras. Tudo opcional: o que ficar vazio some da tela.
3. Compile e instale: ver [docs/GUIA.md](docs/GUIA.md#etapa-3--tela-inicial-launcher).

## O que NÃO tem aqui (de propósito)

- **Nenhum link, senha ou foto de ninguém.** Agenda, álbum e câmeras ficam no `segredos.properties`, fora do git. Atenção: eles vão **dentro do APK** que você instala na TV, então não publique o seu APK.
- **Nenhum jogo (ROM) e nenhum BIOS.** Use só cópias de jogos que você tem. O guia explica onde colocar os arquivos e como nomear.
- **Nenhuma capa, logo ou foto de terceiros.** O `tools/baixar_recursos.py` baixa na sua máquina (libretro-thumbnails e Unsplash).

## Avisos

- **Álbum do iCloud**: a Apple não tem API pública para álbuns compartilhados. A home faz o mesmo que o site `photos.icloud.com` (CloudKit, acesso anônimo pelo link). Se a Apple mudar o site, a TV continua com as últimas fotos baixadas até o código ser ajustado.
- **Botões do controle**: usam um serviço de **acessibilidade** da própria home, que só trata as teclas configuradas em `Config.java` (as outras passam direto). Precisa ser ativado uma vez (ver o guia).
- **Testado em**: TCL BeyondTV4 (Android 11) e TCL C6K / Smart TV Pro G08 (Android 14). Em outras marcas, os nomes de pacotes, a entrada HDMI e os códigos dos botões mudam: o guia mostra como descobrir.

## Créditos

Projeto original: [tv-home](https://github.com/luanorezende/tv-home). Inspirado em [tv-vibehack](https://github.com/Gathin23/tv-vibehack) (método de limpeza por ADB) e [Sva Launcher](https://github.com/clay-36/Sva-launcher). Usa [YAMNet](https://www.kaggle.com/models/google/yamnet) (Google, Apache 2.0) com [TensorFlow Lite](https://www.tensorflow.org/lite), [RetroArch](https://github.com/libretro/RetroArch), [Media3/ExoPlayer](https://github.com/androidx/media), [Open-Meteo](https://open-meteo.com), [libretro-thumbnails](https://github.com/libretro-thumbnails), [FBNeo-cheats](https://github.com/finalburnneo/FBNeo-cheats), [Sunshine](https://github.com/LizardByte/Sunshine)/[Moonlight](https://moonlight-stream.org) e a fonte [Outfit](https://fonts.google.com/specimen/Outfit) (SIL OFL).

Licença: MIT (código). A fonte Outfit segue a SIL Open Font License (`launcher/app/src/main/assets/fonts/OFL.txt`).
