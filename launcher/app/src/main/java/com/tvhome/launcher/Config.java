package com.tvhome.launcher;

/** Tudo que muda de casa para casa fica aqui. Edite e recompile. */
final class Config {

    /** Cidade do clima (Open-Meteo, sem chave). */
    static final String CIDADE = "Guarulhos";
    static final double LATITUDE = -23.46;
    static final double LONGITUDE = -46.53;

    /** Apps fixos da barra do Início: {pacote, nome}. Só aparecem os que estiverem instalados. */
    static final String[][] APPS = {
            {"ar.tvplayer.tv", "TiviMate"},
            {"com.apple.atve.androidtv.appletv", "Apple TV"},
            {"com.google.android.youtube.tv", "YouTube"},
            {"com.netflix.ninja", "Netflix"},
            {"com.globo.globotv", "Globoplay"},
            {"com.disney.disneyplus", "Disney+"},
            {"com.wbd.stream", "HBO Max"},
            {"com.amazon.amazonvideo.livingroom", "Prime Video"},
    };

    /** Os canais de segredos.properties (canal.N) entram na barra logo depois deste app (ou depois da TV, se ele não estiver instalado). */
    static final String CANAIS_DEPOIS_DE = "ar.tvplayer.tv";

    /** Primeiro bloco da barra: abre sempre esta entrada de TV (na TCL, HDMI 2 = HW16, onde está o aparelho da Claro). */
    static final String TV_ABERTA_NOME = "Claro TV";
    static final String TV_ABERTA_ENTRADA = "com.tcl.tvinput/.TvPassThroughService/HW16";
    /** O bloco usa o banner oficial deste app (se estiver instalado); senão, um ícone de TV. */
    static final String TV_ABERTA_BANNER = "br.com.claro.now.smarttvclient";

    /**
     * Botões de apps do controle TCL: {código da tecla, pacote}. A TCL mandava a tela do Google TV abrir esses apps;
     * com ela desativada, o serviço Botoes faz isso. Códigos vistos no log da TV (TclShortCutKeyManager/InputReader).
     */
    static final String[][] BOTOES = {
            {"190", "com.google.android.youtube.tv"},        // YouTube: KEYCODE_BUTTON_3
            {"4062", "com.netflix.ninja"},                  // Netflix: tecla própria da TCL
            {"4099", "com.amazon.amazonvideo.livingroom"},  // Prime Video: tecla própria da TCL
    };

    /** PiP: câmera (nome em segredos.properties) que abre numa janelinha no canto, por cima de qualquer tela. */
    static final String PIP_CAMERA = "Gabriela";
    /** Tecla do controle que liga e desliga o PiP (código visto no log da TV). 0 = sem tecla. */
    static final int BOTAO_PIP = 4020; // TCL Channels: abria o com.tcl.waterfall.overseas, desativado na limpeza

    /** Botão "TV" do controle TCL (tecla 4001): abre a entrada TV_ABERTA_ENTRADA, como o bloco Claro TV. */
    static final int BOTAO_TV = 4001;

    private Config() {}
}
