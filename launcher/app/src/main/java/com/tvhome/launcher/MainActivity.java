package com.tvhome.launcher;

import android.app.Activity;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.database.ContentObserver;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.tv.TvContract;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {

    private static final String[][] APPS = Config.APPS;
    /** Marcador do bloco que abre as configurações da TV. */
    private static final String CONFIG = "#config";
    /** Marcador do bloco "dormindo" (Sono): liga/desliga os alertas de choro e chamando. */
    private static final String SONO = "#sono";
    private Bloco blocoSono;
    /** Marcador do bloco que abre a TV na entrada de Config.TV_ABERTA_ENTRADA. */
    private static final String TV_ABERTA = "#tvaberta";
    private final List<Canais.Canal> cameras = Cameras.todas();
    /** Canais com banner próprio (segredos.properties); o bloco de cada um leva este prefixo + a posição. */
    private final List<Canais.Canal> canais = Cameras.canais();
    private static final String CANAL = "#canal:";
    private static final String[] ABAS = {"Início", "Câmeras", "Jogos"};
    /** Posição de cada aba em ABAS (a ordem na tela). */
    private static final int ABA_INICIO = 0, ABA_CAMERAS = 1, ABA_JOGOS = 2;
    private static final Locale BR = new Locale("pt", "BR");

    private enum Zona { ABAS, APPS, JOGOS, TV, TODOS, AJUSTES }

    private final Handler h = new Handler(Looper.getMainLooper());
    private Papeis papeis;
    private Clima clima;
    private Fundo fundo;

    private FrameLayout raiz, inicio, outraAba, todos, ajustes;
    private LinearLayout linhaAbas, linhaApps;
    private TextView hora, data, temp, outraTitulo;
    private LinearLayout dias;
    private IconeClima iconeClima;
    private final List<View> abas = new ArrayList<>();
    private final List<Bloco> blocos = new ArrayList<>();

    private Zona zona = Zona.APPS;
    private int aba = 0, focoAba = 0, focoApp = 0;
    private int rodizio;
    private long climaEm = 0;
    private Agenda agenda;
    private Album album;
    private long albumEm = 0;
    private LinearLayout agendaLista;
    private long agendaEm = 0;

    // jogos
    private FrameLayout jogosTela;
    private ImageView jogosFundo;
    private TextView jogoSistema, jogoNome, jogoAno, jogoJog, jogoFalta;
    private LinearLayout prateleira;
    private final List<List<Bloco>> jLinhas = new ArrayList<>();
    private final List<List<Jogos.Jogo>> jJogos = new ArrayList<>();
    private int jr = 0, jc = 0;

    // câmeras: lista à esquerda e a câmera ao vivo num quadro à direita
    private CamerasTela camerasTela;

    // todos os apps
    private final List<Bloco> todosBlocos = new ArrayList<>();
    private LinearLayout todosGrade;
    private int focoTodos = 0;
    private static final int COLUNAS = 5;

    // ajustes
    private final List<List<View>> ajLinhas = new ArrayList<>();
    private int ajLinha = 0, ajColuna = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        Ui.escala = Math.max(dm.widthPixels, dm.heightPixels) / 1920f;
        papeis = new Papeis(this);
        Jogos.detectar(this);
        clima = new Clima(this);
        agenda = new Agenda(this);
        album = new Album(this);

        raiz = new FrameLayout(this);
        raiz.setBackgroundColor(0xFF000000);
        fundo = new Fundo(this);
        raiz.addView(fundo, new FrameLayout.LayoutParams(-1, -1));

        montarInicio();
        montarOutraAba();
        montarJogos();
        montarTv();
        montarAbas();
        montarApps();
        setContentView(raiz);

        List<String> r = papeis.rodizio();
        rodizio = papeis.ultimo() % Math.max(1, r.size());
        if (!r.isEmpty()) mostrarFundo(r.get(rodizio), true);
        mostrarClima();
        selecionarAba(ABA_INICIO);
        desenharFoco();
        religarBotoes();
        getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, vigiaBotoes);
    }

    // ---------------- botões do controle ----------------

    /** O app de TV da TCL (com.tcl.tv) às vezes esvazia a lista de serviços de acessibilidade: assim que isso acontece, religa. */
    private final ContentObserver vigiaBotoes = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean mudou) { religarBotoes(); }
    };

    /** Liga o serviço Botoes se estiver desligado. Precisa de WRITE_SECURE_SETTINGS, dada uma vez pelo ADB (ver o guia). */
    private void religarBotoes() {
        String meu = getPackageName() + "/" + Botoes.class.getName();
        try {
            String lista = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (lista == null) lista = "";
            if (!lista.contains(meu))
                Settings.Secure.putString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                        lista.isEmpty() ? meu : lista + ":" + meu);
            if (Settings.Secure.getInt(getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1)
                Settings.Secure.putInt(getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
        } catch (SecurityException semPermissao) {
            // sem a permissão, o serviço só volta pelo ADB ou por Configurações → Acessibilidade
        }
    }

    /** Ao voltar para o Início: se a memória está baixa, fecha os apps parados (no máximo a cada 10 min). */
    private static long memoriaEm = 0;

    private void liberarSePreciso() {
        if (System.currentTimeMillis() - memoriaEm < 10 * 60_000L) return;
        new Thread(() -> {
            long livre = Memoria.livreMb(this);
            if (livre >= Config.MEMORIA_MINIMA_MB) return;
            memoriaEm = System.currentTimeMillis();
            long[] r = Memoria.liberar(this, true);
            android.util.Log.i("TvHome", "memória baixa: " + r[0] + " → " + r[1] + " MB livres");
        }).start();
    }

    /**
     * Depois de atualizar a home, o Android às vezes deixa o Botoes na lista mas sem rodar. Tirá-lo da lista
     * faz o vigiaBotoes colocá-lo de volta, e aí o sistema o liga de novo.
     */
    private final Runnable conferirBotoes = () -> {
        AccessibilityManager am = getSystemService(AccessibilityManager.class);
        for (AccessibilityServiceInfo i : am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK))
            if (Botoes.class.getName().equals(i.getResolveInfo().serviceInfo.name)) return;
        try {
            String lista = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            String meu = getPackageName() + "/" + Botoes.class.getName();
            if (lista == null || !lista.contains(meu)) return;
            Settings.Secure.putString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    lista.replace(":" + meu, "").replace(meu + ":", "").replace(meu, ""));
        } catch (SecurityException ignorada) {}
    };

    // ---------------- montagem ----------------

    private void montarInicio() {
        inicio = new FrameLayout(this);
        raiz.addView(inicio, new FrameLayout.LayoutParams(-1, -1));

        // coluna da direita: relógio, clima e agenda (a esquerda fica para as fotos do papel de parede)
        LinearLayout clm = new LinearLayout(this);
        clm.setOrientation(LinearLayout.VERTICAL);
        clm.setGravity(Gravity.END);

        // relógio solto no topo, alinhado à direita com o texto de dentro dos cartões (mesmo recuo do padding)
        hora = Ui.texto(this, 120, 200, Ui.BRANCO);
        hora.setLetterSpacing(-0.03f);
        hora.setShadowLayer(Ui.px(30), 0, Ui.px(4), 0x59000000);
        hora.setGravity(Gravity.END);
        hora.setPadding(0, 0, Ui.px(22), 0);
        clm.addView(hora, new LinearLayout.LayoutParams(-1, -2));

        data = Ui.texto(this, 30, 300, Ui.BRANCO_72);
        data.setShadowLayer(Ui.px(16), 0, Ui.px(2), 0x59000000);
        data.setGravity(Gravity.END);
        data.setPadding(0, 0, Ui.px(26), 0);
        LinearLayout.LayoutParams lda = new LinearLayout.LayoutParams(-1, -2);
        lda.topMargin = Ui.px(6);
        lda.bottomMargin = Ui.px(Ui.VAO_COLUNA);
        clm.addView(data, lda);

        // clima num cartão de vidro igual ao da agenda
        LinearLayout cartaoClima = new LinearLayout(this);
        cartaoClima.setOrientation(LinearLayout.VERTICAL);
        cartaoClima.setGravity(Gravity.CENTER_HORIZONTAL);
        cartaoClima.setPadding(Ui.px(26), Ui.px(10), Ui.px(26), Ui.px(14));
        cartaoClima.setBackground(vidro());
        clm.addView(cartaoClima, new LinearLayout.LayoutParams(-1, -2));

        // cidade à esquerda (alinhada com "hoje") e o tempo agora à direita (alinhado com o último dia)
        LinearLayout agora = new LinearLayout(this);
        agora.setGravity(Gravity.CENTER_VERTICAL);
        TextView cidade = Ui.texto(this, 28, 400, Ui.BRANCO_72);
        cidade.setText(Config.CIDADE);
        agora.addView(cidade, new LinearLayout.LayoutParams(0, -2, 1f));
        iconeClima = new IconeClima(this);
        agora.addView(iconeClima, new LinearLayout.LayoutParams(Ui.px(72), Ui.px(72)));
        temp = Ui.texto(this, 80, 200, Ui.BRANCO);
        LinearLayout.LayoutParams lt = new LinearLayout.LayoutParams(-2, -2);
        lt.leftMargin = Ui.px(16);
        agora.addView(temp, lt);
        cartaoClima.addView(agora, new LinearLayout.LayoutParams(-1, -2));
        dias = new LinearLayout(this);
        LinearLayout.LayoutParams ld = new LinearLayout.LayoutParams(-2, -2);
        ld.topMargin = Ui.px(4);
        cartaoClima.addView(dias, ld);
        // 39: o topo dos números do relógio fica na mesma linha do topo do texto das abas (medido na tela: y=76)
        inicio.addView(clm, Ui.noTopoDireita(120, 39));

        // cartão de vidro da agenda: mesma largura do bloco do clima, logo abaixo dele
        agendaLista = new LinearLayout(this);
        agendaLista.setOrientation(LinearLayout.VERTICAL);
        agendaLista.setPadding(Ui.px(26), Ui.px(16), Ui.px(26), Ui.px(16));
        agendaLista.setBackground(vidro());
        agendaLista.setVisibility(View.GONE);
        FrameLayout.LayoutParams la = Ui.noTopoDireita(120, 400);
        la.width = Ui.px(360);
        inicio.addView(agendaLista, la);
        clm.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) agendaLista.getLayoutParams();
            // o cartão vai sempre até a linha de base (alinhado com a base das fotos), com qualquer número de eventos
            int largura = Math.max(Ui.px(300), r - l), topo = b + Ui.px(Ui.VAO_COLUNA), altura = Ui.px(Ui.BASE_COLUNA) - topo;
            if (lp.width == largura && lp.topMargin == topo && lp.height == altura) return;
            lp.width = largura;
            lp.topMargin = topo;
            lp.height = altura;
            agendaLista.post(() -> {
                agendaLista.setLayoutParams(lp);
                mostrarAgenda(agendaEventos); // a altura livre mudou: refaz a lista
            });
        });
    }

    private void montarOutraAba() {
        outraAba = new FrameLayout(this);
        outraTitulo = Ui.texto(this, 76, 600, Ui.BRANCO);
        outraAba.addView(outraTitulo, Ui.em(-2, -2, 120, 174));
        TextView sub = Ui.texto(this, 32, 300, Ui.BRANCO_72);
        sub.setText("Em breve");
        outraAba.addView(sub, Ui.em(-2, -2, 122, 284));
        outraAba.setVisibility(View.GONE);
        raiz.addView(outraAba, new FrameLayout.LayoutParams(-1, -1));
    }

    private void montarAbas() {
        linhaAbas = new LinearLayout(this);
        linhaAbas.setGravity(Gravity.CENTER_VERTICAL);
        for (String nome : ABAS) {
            TextView t = Ui.texto(this, 32, 400, Ui.BRANCO_72);
            t.setText(nome);
            t.setPadding(Ui.px(30), Ui.px(12), Ui.px(30), Ui.px(14));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.px(10);
            linhaAbas.addView(t, lp);
            abas.add(t);
        }
        ImageView eng = new ImageView(this);
        eng.setImageDrawable(Desenhos.engrenagem());
        eng.setPadding(Ui.px(18), Ui.px(14), Ui.px(18), Ui.px(14));
        LinearLayout.LayoutParams le = new LinearLayout.LayoutParams(Ui.px(70), Ui.px(62));
        le.leftMargin = Ui.px(16);
        linhaAbas.addView(eng, le);
        abas.add(eng);
        raiz.addView(linhaAbas, Ui.em(-2, -2, 108, Ui.TOPO_ABAS)); // sempre no topo, em todas as abas
    }

    private void montarApps() {
        linhaApps = new LinearLayout(this);
        linhaApps.setClipChildren(false);
        linhaApps.setClipToPadding(false);
        PackageManager pm = getPackageManager();
        Bloco tv = new Bloco(this, TV_ABERTA, Config.TV_ABERTA_NOME);
        Bitmap banTv = banner(pm, Config.TV_ABERTA_BANNER);
        if (banTv != null) tv.comBanner(banTv);
        else tv.comDesenho(Desenhos.tv(), Config.TV_ABERTA_NOME);
        adicionarBloco(tv);
        boolean comCanais = intencao(Config.CANAIS_DEPOIS_DE) == null;
        if (comCanais) adicionarCanais();
        for (String[] a : APPS) {
            if (intencao(a[0]) == null) continue;
            Bloco bl = new Bloco(this, a[0], a[1]);
            Bitmap ban = banner(pm, a[0]);
            if (ban != null) bl.comBanner(ban);
            else bl.comDesenho(icone(pm, a[0]), a[1]);
            adicionarBloco(bl);
            if (!comCanais && a[0].equals(Config.CANAIS_DEPOIS_DE)) { adicionarCanais(); comCanais = true; }
        }
        if (!comCanais) adicionarCanais();
        Bloco tudo = new Bloco(this, null, "Apps").comDesenho(Desenhos.grade(), "Apps");
        adicionarBloco(tudo);
        if (Config.CHORO_ATIVO) {
            blocoSono = new Bloco(this, SONO, "Dormindo");
            mostrarSono();
            adicionarBloco(blocoSono);
        }
        Bloco cfg = new Bloco(this, CONFIG, "Configurações").comDesenho(Desenhos.engrenagem(), "Configurações");
        adicionarBloco(cfg);
        FrameLayout.LayoutParams lp = Ui.em(-2, -2, 120, 1080 - 100 - 127);
        raiz.addView(linhaApps, lp);
        raiz.setClipChildren(false);
    }

    /** Um bloco por canal: o logo da lista sobre vidro (enquanto baixa, ou sem logo, o nome do canal). */
    private void adicionarCanais() {
        if (canais.isEmpty()) return;
        Logos logos = new Logos(this);
        for (int i = 0; i < canais.size(); i++) {
            Canais.Canal c = canais.get(i);
            Bloco bl = new Bloco(this, CANAL + i, c.nome).comLogo(null, c.nome);
            logos.carregar(c.logo, b -> bl.comLogo(b, c.nome));
            adicionarBloco(bl);
        }
    }

    /** A barra não cabe na tela com muitos apps: desliza para manter o bloco em foco visível. */
    private int inicioApps;

    private void rolarApps() {
        if (linhaApps == null) return;
        int visiveis = (1920 - 2 * 120 + 24) / (225 + 24);
        if (focoApp < inicioApps) inicioApps = focoApp;
        else if (focoApp >= inicioApps + visiveis) inicioApps = focoApp - visiveis + 1;
        linhaApps.animate().translationX(-Ui.px(inicioApps * (225 + 24))).setDuration(220).start();
    }

    private void adicionarBloco(Bloco bl) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.px(225), Ui.px(127));
        lp.rightMargin = Ui.px(24);
        linhaApps.addView(bl, lp);
        blocos.add(bl);
    }

    // ---------------- jogos ----------------

    private void montarJogos() {
        jogosTela = new FrameLayout(this);
        jogosTela.setClipChildren(false);
        jogosFundo = new ImageView(this);
        jogosFundo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        jogosFundo.setColorFilter(0x8C000000);
        jogosTela.addView(jogosFundo, new FrameLayout.LayoutParams(-1, -1));
        View sombra = new View(this);
        sombra.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x99000000, 0x33000000, 0xB3000000}));
        jogosTela.addView(sombra, new FrameLayout.LayoutParams(-1, -1));

        jogoSistema = Ui.texto(this, 22, 600, Ui.BRANCO_72);
        jogoSistema.setLetterSpacing(0.22f);
        jogosTela.addView(jogoSistema, Ui.em(-2, -2, 122, 174));
        jogoNome = Ui.texto(this, 76, 600, Ui.BRANCO);
        jogosTela.addView(jogoNome, Ui.em(-2, -2, 118, 210));
        LinearLayout meta = new LinearLayout(this);
        jogoAno = chip();
        jogoJog = chip();
        jogoFalta = chip();
        jogoFalta.setText("Sem o arquivo do jogo");
        jogoFalta.setTextColor(0xFFFFC46B);
        meta.addView(jogoAno);
        meta.addView(jogoJog);
        meta.addView(jogoFalta);
        jogosTela.addView(meta, Ui.em(-2, -2, 120, 312));

        FrameLayout janela = new FrameLayout(this);
        janela.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
        janela.setClipToOutline(true);
        prateleira = new LinearLayout(this);
        prateleira.setOrientation(LinearLayout.VERTICAL);
        prateleira.setClipChildren(false);
        prateleira.setPadding(0, Ui.px(20), 0, 0);
        janela.addView(prateleira, Ui.em(Ui.px(1920), Ui.px(3000), 0, 0));
        FrameLayout.LayoutParams lj = new FrameLayout.LayoutParams(-1, Ui.px(1080 - 384));
        lj.topMargin = Ui.px(384);
        jogosTela.addView(janela, lj);

        Jogos.Sistema atual = null;
        List<Bloco> linha = null;
        List<Jogos.Jogo> linhaJ = null;
        LinearLayout fila = null;
        for (Jogos.Jogo j : Jogos.TODOS) {
            boolean novaSecao = j.sistema != atual;
            if (novaSecao) {
                atual = j.sistema;
                TextView t = Ui.texto(this, 24, 600, Ui.BRANCO_72);
                t.setLetterSpacing(0.22f);
                t.setText(j.sistema.nome.toUpperCase(BR));
                LinearLayout.LayoutParams lt = new LinearLayout.LayoutParams(-2, -2);
                lt.leftMargin = Ui.px(122);
                lt.bottomMargin = Ui.px(16);
                prateleira.addView(t, lt);
            }
            if (novaSecao) {
                fila = new LinearLayout(this);
                fila.setClipChildren(false);
                fila.setClipToPadding(false);
                fila.setPadding(Ui.px(120), 0, 0, 0);
                LinearLayout.LayoutParams lf = new LinearLayout.LayoutParams(-2, -2);
                lf.bottomMargin = Ui.px(24);
                prateleira.addView(fila, lf);
                linha = new ArrayList<>();
                linhaJ = new ArrayList<>();
                jLinhas.add(linha);
                jJogos.add(linhaJ);
            }
            Bloco b = new Bloco(this, null, j.nome).comBanner(capa(j));
            // caixa do SNES é larga, arte do fliperama é 16:9, caixa do PlayStation é quadrada
            int larg = j.sistema == Jogos.Sistema.PS1 ? 165 : 260;
            int alt = j.sistema == Jogos.Sistema.SNES ? 182 : j.sistema == Jogos.Sistema.PS1 ? 165 : 146;
            LinearLayout.LayoutParams lb = new LinearLayout.LayoutParams(Ui.px(larg), Ui.px(alt));
            lb.rightMargin = Ui.px(32);
            fila.addView(b, lb);
            linha.add(b);
            linhaJ.add(j);
        }
        jogosTela.setVisibility(View.GONE);
        raiz.addView(jogosTela, new FrameLayout.LayoutParams(-1, -1));
    }

    private TextView chip() {
        TextView t = Ui.texto(this, 24, 400, Ui.BRANCO);
        t.setPadding(Ui.px(18), Ui.px(7), Ui.px(18), Ui.px(9));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.px(30));
        g.setColor(0x24FFFFFF);
        g.setStroke(Ui.px(1), 0x33FFFFFF);
        t.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.px(14);
        t.setLayoutParams(lp);
        return t;
    }

    private Bitmap capa(Jogos.Jogo j) {
        try (java.io.InputStream in = getAssets().open("capas/" + j.capa + ".jpg")) {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            return null;
        }
    }

    private void atualizarJogos() {
        for (int l = 0; l < jJogos.size(); l++)
            for (int c = 0; c < jJogos.get(l).size(); c++)
                jLinhas.get(l).get(c).setAlpha(jJogos.get(l).get(c).rom() == null ? 0.4f : 1f);
    }

    private void mostrarJogo() {
        if (jJogos.isEmpty()) return;
        Jogos.Jogo j = jJogos.get(jr).get(jc);
        jogoSistema.setText(j.sistema.nome.toUpperCase(BR));
        jogoNome.setText(j.nome);
        jogoAno.setText(String.valueOf(j.ano));
        jogoJog.setText(j.jogadores);
        Ui.mostrar(jogoFalta, j.rom() == null);
        Bitmap c = capa(j);
        if (c != null) {
            // desfoque barato: reduz muito e amplia de volta
            Bitmap peq = Bitmap.createScaledBitmap(c, 24, Math.max(1, 24 * c.getHeight() / c.getWidth()), true);
            jogosFundo.setImageBitmap(Bitmap.createScaledBitmap(peq, 192, Math.max(1, 192 * peq.getHeight() / peq.getWidth()), true));
        }
        // uma fileira por console: rola para o lado até o jogo focado ficar à vista
        View alvo = jLinhas.get(jr).get(jc);
        View fila = (View) alvo.getParent();
        float tx = fila.getTranslationX();
        int largura = Ui.px(1920);
        if (alvo.getRight() + tx > largura - Ui.px(120)) tx = -(alvo.getRight() - largura + Ui.px(120));
        if (alvo.getLeft() + tx < Ui.px(120)) tx = -(alvo.getLeft() - Ui.px(120));
        if (alvo.getWidth() == 0 || tx > 0) tx = 0;
        fila.animate().translationX(tx).setDuration(220).start();
    }

    // ---------------- câmeras ----------------

    private void montarTv() {
        camerasTela = new CamerasTela(this, cameras);
        camerasTela.setVisibility(View.GONE);
        raiz.addView(camerasTela, new FrameLayout.LayoutParams(-1, -1));
    }

    // ---------------- abas e foco ----------------

    private void selecionarAba(int i) {
        aba = i;
        boolean ini = i == ABA_INICIO;
        Ui.mostrar(inicio, ini);
        Ui.mostrar(linhaApps, ini);
        Ui.mostrar(outraAba, i >= 3);
        Ui.mostrar(jogosTela, i == ABA_JOGOS);
        Ui.mostrar(camerasTela, i == ABA_CAMERAS);
        if (i == ABA_CAMERAS) camerasTela.ativar();
        else camerasTela.desativar();
        if (i >= 3) outraTitulo.setText(ABAS[i]);
        if (i == ABA_JOGOS) mostrarJogo();
        fundo.definirSombra(ini);
    }

    private void desenharFoco() {
        for (int i = 0; i < abas.size(); i++) {
            View v = abas.get(i);
            boolean f = zona == Zona.ABAS && i == focoAba;
            GradientDrawable pilula = new GradientDrawable();
            pilula.setCornerRadius(Ui.px(40));
            pilula.setColor(f ? Ui.BRANCO : 0x00000000);
            v.setBackground(pilula);
            if (v instanceof TextView) {
                TextView t = (TextView) v;
                boolean sel = i == aba;
                t.setTextColor(f ? 0xFF000000 : (sel ? Ui.BRANCO : Ui.BRANCO_72));
                t.setTypeface(Ui.fonte(this, sel || f ? 600 : 400));
            } else {
                Drawable d = ((ImageView) v).getDrawable();
                d.setColorFilter(new android.graphics.PorterDuffColorFilter(f ? 0xFF000000 : Ui.BRANCO_72, android.graphics.PorterDuff.Mode.SRC_IN));
                v.invalidate();
            }
        }
        for (int i = 0; i < blocos.size(); i++) blocos.get(i).focar(zona == Zona.APPS && i == focoApp);
        rolarApps();
        for (int l = 0; l < jLinhas.size(); l++)
            for (int c = 0; c < jLinhas.get(l).size(); c++)
                jLinhas.get(l).get(c).focar(zona == Zona.JOGOS && l == jr && c == jc);
        camerasTela.focar(zona == Zona.TV);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE)
            return super.dispatchKeyEvent(e);
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
                || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_BUTTON_A;
        // OK segurado repete o aperto: o bloco Apps abria a grade e a repetição abria o 1º app (Apple TV).
        if (ok && e.getRepeatCount() > 0) return true;
        boolean voltar = k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_BUTTON_B || k == KeyEvent.KEYCODE_ESCAPE;
        int dx = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        int dy = k == KeyEvent.KEYCODE_DPAD_UP ? -1 : k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;

        switch (zona) {
            case TODOS: teclaTodos(dx, dy, ok, voltar); return true;
            case AJUSTES: teclaAjustes(dx, dy, ok, voltar); return true;
            case ABAS:
                if (dx != 0) {
                    int n = Math.max(0, Math.min(abas.size() - 1, focoAba + dx));
                    focoAba = n;
                    if (n < ABAS.length) selecionarAba(n);
                } else if (dy > 0 && aba == ABA_INICIO && focoAba < ABAS.length) {
                    zona = Zona.APPS;
                } else if (dy > 0 && aba == ABA_JOGOS && focoAba == ABA_JOGOS) {
                    zona = Zona.JOGOS;
                } else if (dy > 0 && aba == ABA_CAMERAS && focoAba == ABA_CAMERAS && camerasTela.temCameras()) {
                    zona = Zona.TV;
                } else if (ok && focoAba == ABAS.length) {
                    abrirAjustes();
                } else if (voltar && aba != ABA_INICIO) {
                    focoAba = ABA_INICIO;
                    selecionarAba(ABA_INICIO);
                }
                break;
            case JOGOS:
                if (voltar) { zona = Zona.ABAS; focoAba = ABA_JOGOS; break; }
                if (dx != 0) jc = Math.max(0, Math.min(jLinhas.get(jr).size() - 1, jc + dx));
                if (dy > 0 && jr < jLinhas.size() - 1) { jr++; jc = Math.min(jc, jLinhas.get(jr).size() - 1); }
                if (dy < 0) {
                    if (jr > 0) { jr--; jc = Math.min(jc, jLinhas.get(jr).size() - 1); }
                    else { zona = Zona.ABAS; focoAba = ABA_JOGOS; }
                }
                if (ok) {
                    Jogos.Jogo j = jJogos.get(jr).get(jc);
                    if (j.rom() == null) {
                        Ui.mostrar(jogoFalta, true);
                    } else {
                        new Thread(() -> {
                            Memoria.liberar(this);
                            h.post(() -> Jogos.jogar(this, j));
                        }).start();
                    }
                }
                mostrarJogo();
                break;
            case TV:
                if (voltar || (dy != 0 && !camerasTela.mover(dy))) { zona = Zona.ABAS; focoAba = ABA_CAMERAS; break; }
                if (ok) camerasTela.telaCheia();
                break;
            case APPS:
                if (dx != 0) focoApp = Math.max(0, Math.min(blocos.size() - 1, focoApp + dx));
                else if (dy < 0) { zona = Zona.ABAS; focoAba = aba; }
                else if (ok) abrir(blocos.get(focoApp));
                break;
        }
        desenharFoco();
        return true;
    }

    /**
     * Bloco "dormindo": foto dela dormindo com os alertas ligados (até Config.SONO_FIM_HORA), acordada com eles
     * desligados. As fotos ficam em assets/sono/ (fora do git); sem elas, lua e sol.
     */
    private void mostrarSono() {
        if (blocoSono == null) return;
        boolean dormindo = Sono.ativo(this);
        Bitmap foto = fotoSono(dormindo ? "dormindo" : "acordada");
        if (foto != null) blocoSono.comBanner(foto);
        else if (dormindo) blocoSono.comDesenho(Desenhos.lua(), "Dormindo");
        else blocoSono.comDesenho(Desenhos.sol(), "Acordada");
    }

    private final java.util.Map<String, Bitmap> fotosSono = new java.util.HashMap<>();

    private Bitmap fotoSono(String nome) {
        if (!fotosSono.containsKey(nome)) {
            Bitmap b = null;
            try (java.io.InputStream in = getAssets().open("sono/" + nome + ".jpg")) {
                b = android.graphics.BitmapFactory.decodeStream(in);
            } catch (Exception ignored) {}
            fotosSono.put(nome, b);
        }
        return fotosSono.get(nome);
    }

    private void abrir(Bloco b) {
        if (b.pacote == null) { abrirTodos(); return; }
        if (SONO.equals(b.pacote)) {
            if (Sono.ativo(this)) Sono.desligar(this);
            else Sono.ligar(this);
            mostrarSono();
            return;
        }
        if (TV_ABERTA.equals(b.pacote)) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        TvContract.buildChannelUriForPassthroughInput(Config.TV_ABERTA_ENTRADA))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {}
            return;
        }
        if (b.pacote.startsWith(CANAL)) {
            PlayerActivity.lista = canais;
            PlayerActivity.atual = Integer.parseInt(b.pacote.substring(CANAL.length()));
            startActivity(new Intent(this, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            return;
        }
        if (CONFIG.equals(b.pacote)) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {}
            return;
        }
        Intent i = intencao(b.pacote);
        if (i == null) return;
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {}
    }

    private Intent intencao(String pacote) {
        PackageManager pm = getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pacote);
        if (i == null) i = pm.getLaunchIntentForPackage(pacote);
        return i;
    }

    private Bitmap banner(PackageManager pm, String pacote) {
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pacote, 0);
            Drawable d = pm.getApplicationBanner(ai);
            if (d == null) {
                Intent i = pm.getLeanbackLaunchIntentForPackage(pacote);
                if (i != null) d = pm.getActivityBanner(i);
            }
            return d == null ? null : bitmap(d, 640, 360);
        } catch (Exception e) {
            return null;
        }
    }

    private Drawable icone(PackageManager pm, String pacote) {
        try {
            return pm.getApplicationIcon(pacote);
        } catch (Exception e) {
            return Desenhos.grade();
        }
    }

    private static Bitmap bitmap(Drawable d, int w, int hh) {
        if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null)
            return ((BitmapDrawable) d).getBitmap();
        Bitmap b = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        d.setBounds(0, 0, w, hh);
        d.draw(c);
        return b;
    }

    // ---------------- todos os apps ----------------

    private void abrirTodos() {
        if (todos == null) {
            todos = new FrameLayout(this);
            todos.setBackgroundColor(0xE6000000);
            TextView t = Ui.texto(this, 64, 600, Ui.BRANCO);
            t.setText("Apps");
            todos.addView(t, Ui.em(-2, -2, 120, 70));
            todosGrade = new LinearLayout(this);
            todosGrade.setOrientation(LinearLayout.VERTICAL);
            todosGrade.setClipChildren(false);
            todos.addView(todosGrade, Ui.em(-2, -2, 120, 190));
            todos.setClipChildren(false);
            raiz.addView(todos, new FrameLayout.LayoutParams(-1, -1));
        }
        todosGrade.removeAllViews();
        todosBlocos.clear();
        PackageManager pm = getPackageManager();
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        List<ResolveInfo> lista = pm.queryIntentActivities(q, 0);
        final Collator col = Collator.getInstance(BR);
        Collections.sort(lista, (a, b) -> col.compare(a.loadLabel(pm).toString(), b.loadLabel(pm).toString()));
        LinearLayout linha = null;
        for (ResolveInfo ri : lista) {
            String pac = ri.activityInfo.packageName;
            if (pac.equals(getPackageName())) continue;
            String nome = ri.loadLabel(pm).toString();
            Bloco bl = new Bloco(this, pac, nome);
            Drawable ban = ri.activityInfo.loadBanner(pm);
            if (ban == null) ban = ri.activityInfo.applicationInfo.loadBanner(pm);
            if (ban != null) bl.comBanner(bitmap(ban, 640, 360));
            else bl.comDesenho(ri.loadIcon(pm), nome);
            if (todosBlocos.size() % COLUNAS == 0) {
                linha = new LinearLayout(this);
                linha.setClipChildren(false);
                // Altura fixa: com -2, as linhas abaixo da tela eram medidas com o espaço que sobrava,
                // ficavam mais baixas e a seguinte subia por cima delas.
                LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-2, Ui.px(169));
                ll.bottomMargin = Ui.px(44);
                todosGrade.addView(linha, ll);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.px(300), Ui.px(169));
            lp.rightMargin = Ui.px(40);
            linha.addView(bl, lp);
            todosBlocos.add(bl);
        }
        // A grade passa da altura da tela; com a altura toda, as linhas de baixo também são desenhadas ao rolar.
        todosGrade.getLayoutParams().height = todosGrade.getChildCount() * Ui.px(169 + 44);
        todosGrade.requestLayout();
        focoTodos = 0;
        todos.setVisibility(View.VISIBLE);
        zona = Zona.TODOS;
        focarTodos();
    }

    private void teclaTodos(int dx, int dy, boolean ok, boolean voltar) {
        int n = todosBlocos.size();
        if (voltar) { fecharTodos(); return; }
        if (n == 0) return;
        if (dx != 0 && (focoTodos % COLUNAS) + dx >= 0 && (focoTodos % COLUNAS) + dx < COLUNAS)
            focoTodos = Math.max(0, Math.min(n - 1, focoTodos + dx));
        if (dy != 0) {
            int novo = focoTodos + dy * COLUNAS;
            if (novo >= 0 && novo < n) focoTodos = novo;
            else if (dy > 0 && focoTodos / COLUNAS < (n - 1) / COLUNAS) focoTodos = n - 1;
        }
        if (ok) {
            Bloco b = todosBlocos.get(focoTodos);
            fecharTodos();
            abrir(b);
            return;
        }
        focarTodos();
    }

    private void focarTodos() {
        for (int i = 0; i < todosBlocos.size(); i++) todosBlocos.get(i).focar(i == focoTodos);
        int linha = focoTodos / COLUNAS;
        todosGrade.animate().translationY(-Math.max(0, linha - 2) * Ui.px(213)).setDuration(220).start();
    }

    private void fecharTodos() {
        todos.setVisibility(View.GONE);
        todosGrade.removeAllViews();
        todosBlocos.clear();
        zona = Zona.APPS;
        desenharFoco();
    }

    // ---------------- ajustes ----------------

    private void abrirAjustes() {
        if (ajustes != null) raiz.removeView(ajustes);
        ajustes = new FrameLayout(this);
        ajustes.setBackgroundColor(0xEB000000);
        ajustes.setClipChildren(false);
        ajLinhas.clear();

        TextView t = Ui.texto(this, 64, 600, Ui.BRANCO);
        t.setText("Ajustes");
        ajustes.addView(t, Ui.em(-2, -2, 120, 70));

        TextView l1 = Ui.texto(this, 30, 400, Ui.BRANCO_72);
        l1.setText("Trocar o papel de parede a cada");
        ajustes.addView(l1, Ui.em(-2, -2, 122, 190));
        LinearLayout tempos = new LinearLayout(this);
        List<View> linhaTempos = new ArrayList<>();
        for (int m : Papeis.MINUTOS) {
            TextView c = Ui.texto(this, 30, 500, Ui.BRANCO);
            c.setText(m >= 60 ? (m / 60) + " h" : m + " min");
            c.setPadding(Ui.px(30), Ui.px(12), Ui.px(30), Ui.px(14));
            c.setTag(m);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.px(16);
            tempos.addView(c, lp);
            linhaTempos.add(c);
        }
        ajustes.addView(tempos, Ui.em(-2, -2, 110, 240));
        ajLinhas.add(linhaTempos);

        TextView l2 = Ui.texto(this, 30, 400, Ui.BRANCO_72);
        l2.setText("Papéis de parede no rodízio");
        ajustes.addView(l2, Ui.em(-2, -2, 122, 350));
        LinearLayout grade = new LinearLayout(this);
        grade.setOrientation(LinearLayout.VERTICAL);
        grade.setClipChildren(false);
        LinearLayout linha = null;
        List<View> atual = null;
        for (int i = 0; i < papeis.todos.size(); i++) {
            if (i % 6 == 0) {
                linha = new LinearLayout(this);
                linha.setClipChildren(false);
                LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-2, -2);
                ll.bottomMargin = Ui.px(26);
                grade.addView(linha, ll);
                atual = new ArrayList<>();
                ajLinhas.add(atual);
            }
            FrameLayout mini = new FrameLayout(this);
            ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setImageBitmap(papeis.carregar(papeis.todos.get(i), 8));
            img.setClipToOutline(true);
            GradientDrawable fundoMini = new GradientDrawable();
            fundoMini.setCornerRadius(Ui.px(16));
            img.setBackground(fundoMini);
            mini.addView(img, new FrameLayout.LayoutParams(-1, -1));
            ImageView marca = new ImageView(this);
            marca.setImageDrawable(Desenhos.marca());
            FrameLayout.LayoutParams lm = new FrameLayout.LayoutParams(Ui.px(40), Ui.px(40));
            lm.gravity = Gravity.TOP | Gravity.END;
            lm.topMargin = Ui.px(10);
            lm.rightMargin = Ui.px(10);
            mini.addView(marca, lm);
            mini.setTag(papeis.todos.get(i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.px(246), Ui.px(138));
            lp.rightMargin = Ui.px(26);
            linha.addView(mini, lp);
            atual.add(mini);
        }
        ajustes.addView(grade, Ui.em(-2, -2, 120, 400));

        TextView fotos = Ui.texto(this, 30, 500, Ui.BRANCO);
        fotos.setText("Atualizar fotos");
        fotos.setPadding(Ui.px(30), Ui.px(12), Ui.px(30), Ui.px(14));
        fotos.setTag("fotos");
        TextView eventos = Ui.texto(this, 30, 500, Ui.BRANCO);
        eventos.setText("Atualizar eventos");
        eventos.setPadding(Ui.px(30), Ui.px(12), Ui.px(30), Ui.px(14));
        eventos.setTag("eventos");
        TextView tv = Ui.texto(this, 30, 500, Ui.BRANCO);
        tv.setText("Configurações da TV");
        tv.setPadding(Ui.px(30), Ui.px(12), Ui.px(30), Ui.px(14));
        tv.setTag("tv");
        TextView mem = Ui.texto(this, 30, 500, Ui.BRANCO);
        mem.setText("Liberar memória");
        mem.setPadding(Ui.px(30), Ui.px(12), Ui.px(30), Ui.px(14));
        mem.setTag("memoria");
        LinearLayout botoes = new LinearLayout(this);
        for (TextView b : new TextView[]{fotos, eventos, mem}) {
            LinearLayout.LayoutParams lb = new LinearLayout.LayoutParams(-2, -2);
            lb.rightMargin = Ui.px(16);
            botoes.addView(b, lb);
        }
        botoes.addView(tv, new LinearLayout.LayoutParams(-2, -2));
        ajustes.addView(botoes, Ui.em(-2, -2, 110, 760));
        memAviso = Ui.texto(this, 28, 400, Ui.BRANCO_72);
        memAviso.setText(Memoria.livreMb(this) + " MB livres");
        ajustes.addView(memAviso, Ui.em(-2, -2, 122, 840));
        List<View> ultima = new ArrayList<>();
        ultima.add(fotos);
        ultima.add(eventos);
        ultima.add(mem);
        ultima.add(tv);
        ajLinhas.add(ultima);

        raiz.addView(ajustes, new FrameLayout.LayoutParams(-1, -1));
        ajLinha = 0;
        ajColuna = 0;
        zona = Zona.AJUSTES;
        desenharAjustes();
    }

    private TextView memAviso;

    /** Linha de aviso embaixo dos botões dos Ajustes (memória, fotos, eventos). */
    private void avisoAjustes(String texto) {
        if (memAviso != null && ajustes != null) memAviso.setText(texto);
    }

    /** Remonta os Ajustes (a grade de fotos mudou) mantendo o foco na fileira de botões. */
    private void reabrirAjustes() {
        int col = ajColuna;
        boolean nosBotoes = ajLinha == ajLinhas.size() - 1;
        abrirAjustes();
        if (nosBotoes) {
            ajLinha = ajLinhas.size() - 1;
            ajColuna = Math.min(col, ajLinhas.get(ajLinha).size() - 1);
        }
        desenharAjustes();
    }

    private void liberarMemoria() {
        memAviso.setText("Liberando…");
        new Thread(() -> {
            long[] r = Memoria.liberar(this);
            long ganho = Math.max(0, r[1] - r[0]);
            h.post(() -> {
                if (memAviso != null) memAviso.setText("Pronto: +" + ganho + " MB  ·  " + r[1] + " MB livres");
            });
        }).start();
    }

    private void teclaAjustes(int dx, int dy, boolean ok, boolean voltar) {
        if (voltar) {
            raiz.removeView(ajustes);
            ajustes = null;
            zona = Zona.ABAS;
            desenharFoco();
            return;
        }
        if (dy != 0) {
            ajLinha = Math.max(0, Math.min(ajLinhas.size() - 1, ajLinha + dy));
            ajColuna = Math.min(ajColuna, ajLinhas.get(ajLinha).size() - 1);
        }
        if (dx != 0) ajColuna = Math.max(0, Math.min(ajLinhas.get(ajLinha).size() - 1, ajColuna + dx));
        if (ok) {
            Object tag = ajLinhas.get(ajLinha).get(ajColuna).getTag();
            if (tag instanceof Integer) {
                papeis.definirMinutos((Integer) tag);
                agendarTroca();
            } else if ("memoria".equals(tag)) {
                liberarMemoria();
            } else if ("fotos".equals(tag)) {
                atualizarFotos(true);
            } else if ("eventos".equals(tag)) {
                atualizarEventos();
            } else if ("tv".equals(tag)) {
                try {
                    startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception ignored) {}
            } else if (tag instanceof String) {
                papeis.alternarFavorito((String) tag);
            }
        }
        desenharAjustes();
    }

    private void desenharAjustes() {
        Set<String> fav = papeis.favoritos();
        int minutos = papeis.minutos();
        for (int l = 0; l < ajLinhas.size(); l++) {
            List<View> linha = ajLinhas.get(l);
            for (int c = 0; c < linha.size(); c++) {
                View v = linha.get(c);
                boolean f = l == ajLinha && c == ajColuna;
                Object tag = v.getTag();
                if (v instanceof TextView) {
                    boolean ativo = tag instanceof Integer && (Integer) tag == minutos;
                    GradientDrawable p = new GradientDrawable();
                    p.setCornerRadius(Ui.px(40));
                    p.setColor(f ? Ui.BRANCO : (ativo ? 0x33FFFFFF : 0x14FFFFFF));
                    if (ativo && !f) p.setStroke(Ui.px(2), Ui.BRANCO);
                    v.setBackground(p);
                    ((TextView) v).setTextColor(f ? 0xFF000000 : Ui.BRANCO);
                } else {
                    boolean sim = fav.contains((String) tag);
                    FrameLayout mini = (FrameLayout) v;
                    mini.getChildAt(0).setAlpha(sim ? 1f : 0.35f);
                    mini.getChildAt(1).setVisibility(sim ? View.VISIBLE : View.INVISIBLE);
                    GradientDrawable borda = new GradientDrawable();
                    borda.setCornerRadius(Ui.px(18));
                    borda.setColor(0x00000000);
                    if (f) borda.setStroke(Ui.px(5), Ui.BRANCO);
                    mini.setForeground(borda);
                    float s = f ? 1.1f : 1f;
                    mini.animate().scaleX(s).scaleY(s).setDuration(200).start();
                }
            }
        }
    }

    // ---------------- relógio, clima e papel de parede ----------------

    private final Runnable relogio = new Runnable() {
        @Override
        public void run() {
            Date agora = new Date();
            hora.setText(new SimpleDateFormat("HH:mm", BR).format(agora));
            String d = new SimpleDateFormat("EEEE, d 'de' MMMM", BR).format(agora);
            data.setText(Character.toUpperCase(d.charAt(0)) + d.substring(1));
            if (System.currentTimeMillis() / 1000 % 60 == 0) mostrarSono(); // às 9:00 volta para "Acordada" sozinho
            h.postDelayed(this, 1000 - (System.currentTimeMillis() % 1000) + 5);
        }
    };

    private final Runnable trocar = new Runnable() {
        @Override
        public void run() {
            List<String> r = papeis.rodizio();
            if (r.size() > 1) {
                rodizio = (rodizio + 1) % r.size();
                papeis.guardarUltimo(rodizio);
                mostrarFundo(r.get(rodizio), false);
            }
            agendarTroca();
        }
    };

    /** Telas com moldura ficam paradas (alinhadas com a barra de apps e a agenda); as demais se movem devagar. */
    private void mostrarFundo(String nome, boolean instantaneo) {
        fundo.mostrar(papeis.carregar(nome, 1), instantaneo, Papeis.parado(nome));
    }

    private void agendarTroca() {
        h.removeCallbacks(trocar);
        h.postDelayed(trocar, papeis.minutos() * 60000L);
    }

    private void mostrarClima() {
        if (!clima.temDados()) { temp.setText("--°"); return; }
        temp.setText(clima.temperatura + "°");
        iconeClima.definir(clima.codigo, clima.dia);
        dias.removeAllViews();
        SimpleDateFormat entrada = new SimpleDateFormat("yyyy-MM-dd", BR);
        SimpleDateFormat semana = new SimpleDateFormat("EEE", BR);
        for (Clima.Dia d : clima.proximos) {
            if (d == null) continue;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.END);
            TextView nome = Ui.texto(this, 24, 400, Ui.BRANCO_72);
            try {
                nome.setText(d.data.equals(java.time.LocalDate.now().toString())
                        ? "hoje" : semana.format(entrada.parse(d.data)).replace(".", ""));
            } catch (Exception e) {
                nome.setText("");
            }
            TextView t = Ui.texto(this, 28, 400, Ui.BRANCO);
            t.setText(d.max + "°  " + d.min + "°");
            col.addView(nome);
            col.addView(t);
            if (d.chuva >= 0) {
                TextView ch = Ui.texto(this, 22, 400, Ui.BRANCO_72);
                ch.setText(d.chuva + "%");
                Drawable g = Desenhos.gota();
                g.setBounds(0, 0, Ui.px(13), Ui.px(18));
                g.setAlpha(0xB8);
                ch.setCompoundDrawables(g, null, null, null);
                ch.setCompoundDrawablePadding(Ui.px(6));
                // mesma largura das linhas de cima (padrão da coluna), senão a coluna encolhe e corta a mínima
                LinearLayout.LayoutParams lc = new LinearLayout.LayoutParams(-1, -2);
                lc.topMargin = Ui.px(2);
                col.addView(ch, lc);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            if (dias.getChildCount() > 0) lp.leftMargin = Ui.px(30); // espaço só entre colunas: a fileira fica centrada
            dias.addView(col, lp);
        }
    }

    private void atualizarClima() {
        if (System.currentTimeMillis() - climaEm < 30 * 60000L) return;
        new Thread(() -> {
            if (clima.atualizar()) {
                climaEm = System.currentTimeMillis();
                h.post(this::mostrarClima);
            }
        }).start();
    }

    // ---------------- agenda ----------------

    /** Fundo dos cartões da coluna da direita (clima e agenda). */
    private static GradientDrawable vidro() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x26FFFFFF);
        g.setCornerRadius(Ui.px(28));
        g.setStroke(Ui.px(1.5f), 0x47FFFFFF);
        return g;
    }

    private List<Ics.Evento> agendaEventos = new ArrayList<>();

    /** Cartão da agenda: tamanho do horário e do título do evento, espaço antes de cada evento e entre as duas linhas. */
    private static final int AG_HORA = 18, AG_NOME = 22, AG_VAO = 9, AG_VAO_NOME = 2;

    private void mostrarAgenda(List<Ics.Evento> todos) {
        agendaEventos = todos;
        // título no estilo das etiquetas (maiúsculas espaçadas); se não couber, aperta só o espaço entre as letras
        TextView titulo = Ui.texto(this, 18, 600, Ui.BRANCO_72);
        titulo.setEllipsize(android.text.TextUtils.TruncateAt.END);
        String textoTitulo = "AGENDA DA FAMÍLIA (PRÓX EVENTOS)";
        titulo.setText(textoTitulo);
        int larguraTitulo = ((FrameLayout.LayoutParams) agendaLista.getLayoutParams()).width
                - agendaLista.getPaddingLeft() - agendaLista.getPaddingRight();
        for (float ls = 0.2f; ls >= 0f; ls -= 0.02f) {
            titulo.setLetterSpacing(ls);
            if (titulo.getPaint().measureText(textoTitulo) <= larguraTitulo) break;
        }
        // só os eventos que cabem no cartão (até a linha de base), pela altura real das linhas
        int topo = ((FrameLayout.LayoutParams) agendaLista.getLayoutParams()).topMargin;
        int livre = Ui.px(Ui.BASE_COLUNA) - topo - agendaLista.getPaddingTop() - agendaLista.getPaddingBottom()
                - titulo.getLineHeight();
        int porEvento = Ui.px(AG_VAO + AG_VAO_NOME) + Ui.texto(this, AG_HORA, 400, 0).getLineHeight()
                + Ui.texto(this, AG_NOME, 500, 0).getLineHeight();
        List<Ics.Evento> eventos = todos.subList(0, Math.max(0, Math.min(todos.size(), livre / porEvento)));
        agendaLista.removeAllViews();
        Ui.mostrar(agendaLista, !eventos.isEmpty());
        if (eventos.isEmpty()) return;
        agendaLista.addView(titulo, new LinearLayout.LayoutParams(-1, -2));
        java.time.ZonedDateTime agora = java.time.ZonedDateTime.now();
        for (Ics.Evento e : eventos) {
            TextView quando = Ui.texto(this, AG_HORA, 400, Ui.BRANCO_72);
            quando.setText(quando(e, agora));
            LinearLayout.LayoutParams lq = new LinearLayout.LayoutParams(-1, -2);
            lq.topMargin = Ui.px(AG_VAO);
            agendaLista.addView(quando, lq);
            TextView nome = Ui.texto(this, AG_NOME, 500, Ui.BRANCO);
            nome.setText(e.titulo);
            nome.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams ln = new LinearLayout.LayoutParams(-1, -2);
            ln.topMargin = Ui.px(AG_VAO_NOME);
            agendaLista.addView(nome, ln);
        }
    }

    /** "Agora", "Hoje 19:00", "Amanhã · dia todo", "sáb 25/10 10:00". */
    private static String quando(Ics.Evento e, java.time.ZonedDateTime agora) {
        if (!e.diaInteiro && !e.inicio.isAfter(agora)) return "Agora";
        java.time.ZonedDateTime ini = e.inicio.withZoneSameInstant(agora.getZone());
        java.time.LocalDate dia = ini.toLocalDate(), hoje = agora.toLocalDate();
        if (dia.isBefore(hoje)) dia = hoje; // dia inteiro que começou antes e ainda não acabou
        String d;
        if (dia.equals(hoje)) d = "Hoje";
        else if (dia.equals(hoje.plusDays(1))) d = "Amanhã";
        else d = java.time.format.DateTimeFormatter.ofPattern("EEE dd/MM", BR).format(dia).replace(".", "");
        return e.diaInteiro ? d + " · dia todo" : d + " " + java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(ini);
    }

    private final Runnable cicloAgenda = new Runnable() {
        @Override
        public void run() {
            if (Agenda.configurada()) {
                boolean baixar = System.currentTimeMillis() - agendaEm >= 30 * 60000L;
                new Thread(() -> {
                    // primeiro a cópia guardada (aparece na hora), depois a versão nova do servidor
                    List<Ics.Evento> l = agenda.proximos(5);
                    h.post(() -> mostrarAgenda(l));
                    if (baixar && agenda.baixar()) {
                        agendaEm = System.currentTimeMillis();
                        List<Ics.Evento> novos = agenda.proximos(5);
                        h.post(() -> mostrarAgenda(novos));
                    }
                }).start();
            }
            h.postDelayed(this, 5 * 60000L);
        }
    };

    /** Confere o álbum do iCloud a cada 3 horas (e ao abrir); quando muda, troca o fundo na hora. */
    private final Runnable cicloAlbum = new Runnable() {
        @Override
        public void run() {
            if (Album.configurado() && System.currentTimeMillis() - albumEm >= 3 * 3600000L) atualizarFotos(false);
            h.postDelayed(this, 30 * 60000L);
        }
    };

    /** Busca o álbum agora; com avisar, mostra o resultado na linha de aviso dos Ajustes. */
    private void atualizarFotos(boolean avisar) {
        if (!Album.configurado()) { avisoAjustes("Nenhum álbum configurado"); return; }
        albumEm = System.currentTimeMillis();
        if (avisar) avisoAjustes("Atualizando fotos…");
        new Thread(() -> {
            boolean mudou = album.sincronizar();
            h.post(() -> {
                if (mudou) {
                    boolean vazio = papeis.rodizio().isEmpty();
                    papeis.recarregar();
                    List<String> r = papeis.rodizio();
                    if (!r.isEmpty()) {
                        rodizio = vazio ? 0 : rodizio % r.size();
                        mostrarFundo(r.get(rodizio), vazio);
                    }
                    if (ajustes != null) reabrirAjustes(); // a grade de papéis de parede mudou
                }
                if (avisar) avisoAjustes(album.falhou ? "Não consegui acessar o álbum (sem internet?)"
                        : mudou ? "Fotos atualizadas: " + album.telas + " telas no rodízio" : "O álbum não tem novidades");
            });
        }).start();
    }

    /** Baixa a agenda agora e mostra o resultado na linha de aviso dos Ajustes. */
    private void atualizarEventos() {
        if (!Agenda.configurada()) { avisoAjustes("Nenhuma agenda configurada"); return; }
        avisoAjustes("Atualizando eventos…");
        new Thread(() -> {
            boolean ok = agenda.baixar();
            if (ok) agendaEm = System.currentTimeMillis();
            List<Ics.Evento> l = agenda.proximos(5);
            h.post(() -> {
                mostrarAgenda(l);
                avisoAjustes(!ok ? "Não consegui acessar a agenda (sem internet?)"
                        : l.isEmpty() ? "Agenda atualizada: nenhum evento próximo"
                        : "Agenda atualizada: " + l.size() + (l.size() == 1 ? " próximo evento" : " próximos eventos"));
            });
        }).start();
    }

    private final Runnable cicloClima = new Runnable() {
        @Override
        public void run() {
            atualizarClima();
            h.postDelayed(this, 5 * 60000L);
        }
    };

    @Override
    protected void onStart() {
        super.onStart();
        h.post(relogio);
        mostrarSono();
        h.post(cicloClima);
        h.post(cicloAgenda);
        h.post(cicloAlbum);
        agendarTroca();
        religarBotoes();
        h.postDelayed(conferirBotoes, 5000);
        liberarSePreciso();
        fundo.retomar();
        atualizarJogos();
        if (aba == ABA_JOGOS) mostrarJogo();
        if (aba == ABA_CAMERAS) camerasTela.ativar(); // volta da tela cheia: retoma a prévia
    }

    @Override
    protected void onDestroy() {
        getContentResolver().unregisterContentObserver(vigiaBotoes);
        super.onDestroy();
    }

    @Override
    protected void onStop() {
        super.onStop();
        h.removeCallbacksAndMessages(null);
        fundo.pausar();
        camerasTela.desativar();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // botão Home: volta sempre para o Início
        if (todos != null && todos.getVisibility() == View.VISIBLE) fecharTodos();
        if (ajustes != null) { raiz.removeView(ajustes); ajustes = null; }
        selecionarAba(ABA_INICIO);
        zona = Zona.APPS;
        desenharFoco();
    }

    @Override
    public void onBackPressed() {
        // o Início nunca fecha
    }
}
