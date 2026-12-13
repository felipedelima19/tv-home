package com.tvhome.launcher;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.rtsp.RtspMediaSource;

import java.util.ArrayList;
import java.util.List;

/**
 * Aba Câmeras: lista à esquerda e a câmera selecionada ao vivo num quadro à direita.
 * ↑ ↓ troca a câmera (o quadro acompanha), OK abre em tela cheia (PlayerActivity).
 * O player só existe enquanto a aba está aberta (ativar/desativar).
 */
final class CamerasTela extends FrameLayout {
    private static final int ITEM_W = 420, ITEM_H = 88, ITEM_VAO = 18, LISTA_TOPO = 220;
    private static final int QUADRO_X = 600, QUADRO_W = 1200, QUADRO_H = 675;

    private final List<Canais.Canal> cameras;
    private final List<Item> itens = new ArrayList<>();
    private final LinearLayout lista;
    private final FrameLayout quadro;
    private final TextureView video;
    private final TextView aviso, nome;
    private final Handler h = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private int foco = 0;
    private boolean ativa, focada;
    private final Runnable tocarFoco = this::tocar;

    CamerasTela(Context c, List<Canais.Canal> cameras) {
        super(c);
        this.cameras = cameras;
        // fundo bem escuro: as fotos do papel de parede não disputam atenção com a câmera
        View sombra = new View(c);
        sombra.setBackgroundColor(0xE0000000);
        addView(sombra, new LayoutParams(-1, -1));

        TextView titulo = Ui.texto(c, 22, 600, Ui.BRANCO_72);
        titulo.setLetterSpacing(0.22f);
        titulo.setText(cameras.isEmpty() ? "NENHUMA CÂMERA CONFIGURADA" : "CÂMERAS");
        addView(titulo, Ui.em(-2, -2, 122, 170));

        // lista (rola se não couber)
        FrameLayout janela = new FrameLayout(c);
        janela.setClipChildren(false);
        lista = new LinearLayout(c);
        lista.setOrientation(LinearLayout.VERTICAL);
        lista.setClipChildren(false);
        Bitmap icone = icone(Desenhos.camera(), 64);
        for (Canais.Canal cam : cameras) {
            Item b = new Item(c, cam.nome, icone);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.px(ITEM_W), Ui.px(ITEM_H));
            lp.bottomMargin = Ui.px(ITEM_VAO);
            lista.addView(b, lp);
            itens.add(b);
        }
        janela.addView(lista, new LayoutParams(-2, -2));
        addView(janela, Ui.em(Ui.px(ITEM_W + 40), Ui.px(QUADRO_H), Ui.MARGEM_ESQ, LISTA_TOPO));

        // quadro do vídeo, com cantos arredondados
        quadro = new FrameLayout(c);
        GradientDrawable fundo = new GradientDrawable();
        fundo.setColor(0xFF0B0B0B);
        fundo.setCornerRadius(Ui.px(24));
        fundo.setStroke(Ui.px(1.5f), 0x47FFFFFF);
        quadro.setBackground(fundo);
        quadro.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.px(24)); }
        });
        quadro.setClipToOutline(true);
        quadro.setElevation(Ui.px(16));
        video = new TextureView(c); // TextureView: pode ser recortado nos cantos (SurfaceView não)
        quadro.addView(video, new LayoutParams(-1, -1, Gravity.CENTER));
        aviso = Ui.texto(c, 30, 400, Ui.BRANCO_72);
        quadro.addView(aviso, new LayoutParams(-2, -2, Gravity.CENTER));
        View degrade = new View(c);
        degrade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xB3000000, 0x00000000}));
        quadro.addView(degrade, new LayoutParams(-1, Ui.px(140), Gravity.BOTTOM));
        nome = Ui.texto(c, 36, 600, Ui.BRANCO);
        LayoutParams ln = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        ln.leftMargin = Ui.px(32);
        ln.bottomMargin = Ui.px(26);
        quadro.addView(nome, ln);
        addView(quadro, Ui.em(Ui.px(QUADRO_W), Ui.px(QUADRO_H), QUADRO_X, LISTA_TOPO));

        TextView dica = Ui.texto(c, 22, 400, Ui.BRANCO_72);
        dica.setText("OK abre em tela cheia  ·  ↑ ↓ troca de câmera");
        addView(dica, Ui.em(-2, -2, QUADRO_X + 4, LISTA_TOPO + QUADRO_H + 22));
        Ui.mostrar(quadro, !cameras.isEmpty());
        Ui.mostrar(dica, !cameras.isEmpty());
    }

    boolean temCameras() { return !cameras.isEmpty(); }

    /** Aba aberta: começa a tocar a câmera selecionada. */
    void ativar() {
        if (ativa || cameras.isEmpty()) return;
        ativa = true;
        tocar();
    }

    /** Saiu da aba (ou da tela inicial): solta a câmera. */
    void desativar() {
        ativa = false;
        h.removeCallbacks(tocarFoco);
        if (player != null) { player.release(); player = null; }
    }

    /** A câmera do quadro tem a bolinha verde; com a lista em foco, o item dela também fica mais claro. Sem zoom. */
    void focar(boolean f) {
        focada = f;
        for (int i = 0; i < itens.size(); i++) itens.get(i).estado(i == foco, f && i == foco);
    }

    /** Move a seleção; devolve false se passou do topo (o foco volta para as abas). */
    boolean mover(int dy) {
        int n = foco + dy;
        if (n < 0) return false;
        if (n >= itens.size()) return true;
        foco = n;
        focar(focada);
        rolar();
        nome.setText(cameras.get(foco).nome);
        aviso.setText("Conectando…");
        Ui.mostrar(aviso, true);
        // espera um instante: passar rápido pela lista não abre uma conexão por câmera
        h.removeCallbacks(tocarFoco);
        h.postDelayed(tocarFoco, 350);
        return true;
    }

    void telaCheia() {
        if (cameras.isEmpty()) return;
        desativar(); // muitas câmeras só aceitam poucas conexões ao mesmo tempo
        PlayerActivity.lista = cameras;
        PlayerActivity.atual = foco;
        getContext().startActivity(new Intent(getContext(), PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }

    private void rolar() {
        int passo = Ui.px(ITEM_H + ITEM_VAO);
        int visiveis = Math.max(1, Ui.px(QUADRO_H) / passo);
        int primeiro = Math.max(0, foco - visiveis + 1);
        lista.animate().translationY(-primeiro * passo).setDuration(220).start();
    }

    private void tocar() {
        if (!ativa || cameras.isEmpty()) return;
        Canais.Canal c = cameras.get(foco);
        nome.setText(c.nome);
        aviso.setText("Conectando…");
        Ui.mostrar(aviso, true);
        if (player == null) criarPlayer();
        player.setMediaSource(new RtspMediaSource.Factory().setForceUseRtpTcp(true).setTimeoutMs(8000)
                .createMediaSource(MediaItem.fromUri(Uri.parse(c.url))));
        player.prepare();
        player.setPlayWhenReady(true);
    }

    private void criarPlayer() {
        player = new ExoPlayer.Builder(getContext())
                .setLoadControl(new DefaultLoadControl.Builder().setBufferDurationsMs(800, 2500, 300, 300).build())
                .build();
        player.setVolume(0f); // a prévia fica muda; o som vem na tela cheia
        player.setVideoTextureView(video);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int estado) {
                if (estado == Player.STATE_READY) Ui.mostrar(aviso, false);
            }

            @Override
            public void onPlayerError(PlaybackException e) {
                android.util.Log.w("TvHome", "câmera " + cameras.get(foco).nome + ": " + e.getErrorCodeName());
                aviso.setText("Sem sinal");
                Ui.mostrar(aviso, true);
            }

            @Override
            public void onVideoSizeChanged(VideoSize v) {
                if (v.width == 0 || v.height == 0) return;
                // mantém a proporção da câmera dentro do quadro, sem esticar
                float pv = v.width * v.pixelWidthHeightRatio / v.height;
                int W = quadro.getWidth(), H = quadro.getHeight();
                LayoutParams p = (LayoutParams) video.getLayoutParams();
                if ((float) W / H > pv) { p.height = H; p.width = Math.round(H * pv); }
                else { p.width = W; p.height = Math.round(W / pv); }
                video.setLayoutParams(p);
            }
        });
    }

    /** Item da lista: vidro com cantos arredondados, bolinha verde (no quadro agora), ícone e nome. */
    private static final class Item extends View {
        private final String nome;
        private final Bitmap icone;
        private boolean noQuadro, comFoco;
        private final Paint fundo = new Paint(Paint.ANTI_ALIAS_FLAG), borda = new Paint(Paint.ANTI_ALIAS_FLAG),
                bola = new Paint(Paint.ANTI_ALIAS_FLAG), texto = new Paint(Paint.ANTI_ALIAS_FLAG),
                img = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        Item(Context c, String nome, Bitmap icone) {
            super(c);
            this.nome = nome;
            this.icone = icone;
            borda.setStyle(Paint.Style.STROKE);
            borda.setStrokeWidth(Ui.px(1.5f));
            bola.setColor(0xFF34C759);
            texto.setColor(Ui.BRANCO);
            texto.setTypeface(Ui.fonte(c, 500));
            texto.setTextSize(Ui.px(30));
            estado(false, false);
        }

        void estado(boolean quadro, boolean foco) {
            noQuadro = quadro;
            comFoco = foco;
            fundo.setColor(foco ? 0x47FFFFFF : quadro ? 0x2EFFFFFF : 0x1AFFFFFF);
            borda.setColor(foco ? 0x99FFFFFF : 0x40FFFFFF);
            setAlpha(quadro || foco ? 1f : 0.75f);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = Ui.px(22), m = borda.getStrokeWidth() / 2f;
            c.drawRoundRect(new RectF(m, m, w - m, h - m), r, r, fundo);
            c.drawRoundRect(new RectF(m, m, w - m, h - m), r, r, borda);
            float x = Ui.px(28);
            if (noQuadro) c.drawCircle(x + Ui.px(7), h / 2f, Ui.px(7), bola);
            x += Ui.px(30);
            float ih = Ui.px(34);
            c.drawBitmap(icone, null, new RectF(x, (h - ih) / 2f, x + ih, (h + ih) / 2f), img);
            x += ih + Ui.px(18);
            String t = nome;
            float max = w - x - Ui.px(20);
            while (texto.measureText(t) > max && t.length() > 3) t = t.substring(0, t.length() - 2);
            if (!t.equals(nome)) t += "…";
            Paint.FontMetrics fm = texto.getFontMetrics();
            c.drawText(t, x, h / 2f - (fm.ascent + fm.descent) / 2f, texto);
        }
    }

    private static Bitmap icone(Drawable d, int lado) {
        Bitmap b = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, lado, lado);
        d.draw(new Canvas(b));
        return b;
    }
}
