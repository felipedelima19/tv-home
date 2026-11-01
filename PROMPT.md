# Prompt para o Claude Code

Cole o texto abaixo no Claude Code, rodando num computador **na mesma rede da TV**, com este repositório aberto. Troque o que está entre `< >`.

---

Quero deixar minha TV <marca/modelo, ex.: TCL 55" Google TV> igual ao projeto deste repositório. Leia `README.md` e `docs/GUIA.md` inteiros antes de começar e siga o guia na ordem das etapas.

Regras:
- Fale comigo em português, sem jargão. Links e senhas (agenda, álbum, câmeras) eu coloco direto em `launcher/segredos.properties` (copiado do `.exemplo`); não peça para eu colar no chat.
- Antes de desativar a tela do Google TV, confira quais botões do controle dependem dela (etapa 3c do guia) e ative o serviço de botões da home. Pergunte antes de qualquer coisa que mude a TV (desativar app, instalar, trocar a tela inicial) e me mostre a lista antes.
- Faça backup (lista de pacotes e `settings list global/secure/system`) antes de mexer.
- Desative, nunca desinstale. Mantenha um script de desfazer atualizado.
- A tela do Google TV só sai **depois** que o launcher novo estiver instalado e o botão Home testado.
- Confira cada etapa com print da TV (`adb shell screencap`) ou, quando houver vídeo na tela, pelo logcat.
- Não baixe ROM, BIOS nem lista de IPTV pirata. Os jogos eu forneço.
- Se o RetroArch estiver aberto na TV, pergunte antes de testar qualquer jogo (trocar de jogo por comando não salva a partida).

Meus dados:
- Cidade para o clima: <cidade> (latitude/longitude você descobre).
- Apps que eu mais uso, para a barra do Início: <ex.: YouTube, Netflix, Disney+, Prime Video>.
- Primeiro bloco da barra (opcional): <ex.: "Claro TV" abrindo o HDMI 4>.
- Agenda da família / álbum de fotos / câmeras: <sim/não para cada um; os links eu coloco no segredos.properties>.
- Controle para jogos: <ex.: Xbox One Bluetooth / 8BitDo>.
- Quero: <tudo / só limpeza e tela nova / também agenda, fotos e câmeras / também jogos / também PC na TV>.
