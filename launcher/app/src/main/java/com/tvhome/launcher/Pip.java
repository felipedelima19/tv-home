package com.tvhome.launcher;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.rtsp.RtspMediaSource;

/**
 * "PiP" da câmera (Config.PIP_CAMERA): janelinha no canto, por cima de qualquer app ou entrada HDMI.
 * A TCL não tem o PiP do Android; aqui é uma janela do serviço de acessibilidade (Botoes), que pode
 * desenhar por cima de tudo sem outra permissão. Não pega foco nem teclas: o controle continua no app de baixo.
 * Usa a imagem menor da câmera (stream2 na Tapo), sem som, para pesar pouco.
 * Se a imagem parar (câmera ou Wi-Fi caiu), reconecta sozinho em vez de ficar no último quadro.
 */
final class Pip {
    private static final int LARGURA = 560, ALTURA = 315, MARGEM = 48; // na grade de 1920×1080

    private final Context ctx;
    private final WindowManager wm;
    private FrameLayout janela;
    private TextView aviso, nome;
    private GradientDrawable bolinha;
    private String nomeCamera;
    private ExoPlayer player;
    private Canais.Canal cam;
    private final Handler h = new Handler(Looper.getMainLooper());
    private volatile long ultimoQuadro;
    private static final long PARADO_MS = 10_000, ALERTA_MS = 10_000;

    /** A cada 5 s: sem quadro novo há PARADO_MS, recomeça a conexão. */
    private final Runnable vigia = new Runnable() {
        @Override
        public void run() {
            if (player == null) return;
            if (SystemClock.elapsedRealtime() - ultimoQuadro > PARADO_MS) {
                Log.w("TvHome", "PiP: imagem parada, reconectando");
                aviso.setText("Reconectando…");
                Ui.mostrar(aviso, true);
                conectar();
            }
            h.postDelayed(this, 5000);
        }
    };
    private final Runnable fecharAlerta = this::fechar;
    private final Runnable normal = this::marcarNormal;
    /** O PiP foi aberto por um alerta (e não pelo botão): fecha sozinho quando o alerta acaba. */
    private boolean abertoPeloAlerta;

    Pip(Context c) {
        ctx = c;
        wm = c.getSystemService(WindowManager.class);
    }

    boolean aberto() { return janela != null; }

    void alternar() {
        if (aberto()) fechar();
        else abrir();
    }

    void abrir() {
        if (aberto()) return;
        cam = camera();
        if (cam == null) { Log.w("TvHome", "PiP: câmera \"" + Config.PIP_CAMERA + "\" não configurada"); return; }
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        Ui.escala = Math.max(dm.widthPixels, dm.heightPixels) / 1920f;

        janela = new FrameLayout(ctx);
        janela.setBackgroundColor(0xFF000000);
        janela.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.px(20));
            }
        });
        janela.setClipToOutline(true);
        TextureView video = new TextureView(ctx); // TextureView: recorta nos cantos arredondados
        janela.addView(video, new FrameLayout.LayoutParams(-1, -1));

        // nome da câmera com a bolinha verde, como na aba Câmeras; embaixo, porque a Tapo escreve a data no alto
        LinearLayout faixa = new LinearLayout(ctx);
        faixa.setGravity(Gravity.CENTER_VERTICAL);
        faixa.setPadding(Ui.px(14), Ui.px(6), Ui.px(16), Ui.px(6));
        GradientDrawable fundo = new GradientDrawable();
        fundo.setCornerRadius(Ui.px(14));
        fundo.setColor(0x99000000);
        faixa.setBackground(fundo);
        View ponto = new View(ctx);
        bolinha = new GradientDrawable();
        bolinha.setShape(GradientDrawable.OVAL);
        bolinha.setColor(0xFF34C759);
        ponto.setBackground(bolinha);
        LinearLayout.LayoutParams lb = new LinearLayout.LayoutParams(Ui.px(12), Ui.px(12));
        lb.rightMargin = Ui.px(10);
        faixa.addView(ponto, lb);
        nome = Ui.texto(ctx, 22, 600, Ui.BRANCO);
        nomeCamera = cam.nome;
        nome.setText(cam.nome);
        faixa.addView(nome);
        FrameLayout.LayoutParams lf = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        lf.leftMargin = lf.bottomMargin = Ui.px(14);
        janela.addView(faixa, lf);

        aviso = Ui.texto(ctx, 22, 400, Ui.BRANCO_72);
        aviso.setText("Conectando…");
        janela.addView(aviso, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                Ui.px(LARGURA), Ui.px(ALTURA),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.END;
        lp.x = lp.y = Ui.px(MARGEM);
        try {
            wm.addView(janela, lp);
        } catch (Exception e) {
            Log.w("TvHome", "PiP: " + e);
            janela = null;
            return;
        }

        conectar();
        h.postDelayed(vigia, 5000);
    }

    /** (Re)abre o RTSP da câmera no player da janela. */
    private void conectar() {
        TextureView video = (TextureView) janela.getChildAt(0);
        if (player != null) player.release();
        ultimoQuadro = SystemClock.elapsedRealtime(); // dá PARADO_MS para a primeira imagem chegar
        player = new ExoPlayer.Builder(ctx)
                .setLoadControl(new DefaultLoadControl.Builder().setBufferDurationsMs(800, 2500, 300, 300).build())
                .build();
        player.setVolume(0f);
        player.setVideoTextureView(video);
        player.setVideoFrameMetadataListener((pts, quando, formato, mf) -> ultimoQuadro = SystemClock.elapsedRealtime());
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int estado) {
                if (estado == Player.STATE_READY) Ui.mostrar(aviso, false);
            }

            @Override
            public void onPlayerError(PlaybackException e) {
                Log.w("TvHome", "PiP: " + e.getErrorCodeName());
                aviso.setText("Câmera fora do ar");
                Ui.mostrar(aviso, true);
            }
        });
        player.setMediaSource(new RtspMediaSource.Factory().setForceUseRtpTcp(true).setTimeoutMs(8000)
                .createMediaSource(MediaItem.fromUri(Uri.parse(cam.url))));
        player.prepare();
        player.setPlayWhenReady(true);
    }

    /**
     * Alerta de choro. PiP fechado: abre marcado em vermelho e fecha sozinho depois de ALERTA_MS; outro alerta
     * nesse meio tempo recomeça a contagem. PiP já aberto: fica vermelho por ALERTA_MS e volta ao normal, continuando aberto.
     */
    void alertar() { alertar("chorando", 0xFFFF3B30); }

    /** Alerta de voz depois de silêncio (Choro.Aviso.chamando), em laranja. */
    void alertarChamando() { alertar("chamando", 0xFFFF9500); }

    private void alertar(String oQue, int cor) {
        if (!aberto()) abertoPeloAlerta = true;
        abrir();
        if (!aberto()) { abertoPeloAlerta = false; return; }
        h.removeCallbacks(fecharAlerta);
        h.removeCallbacks(normal);
        marcar(oQue, cor);
        h.postDelayed(abertoPeloAlerta ? fecharAlerta : normal, ALERTA_MS);
    }

    private void marcar(String oQue, int cor) {
        nome.setText(nomeCamera + " " + oQue);
        bolinha.setColor(cor);
        GradientDrawable borda = new GradientDrawable();
        borda.setCornerRadius(Ui.px(20));
        borda.setStroke(Ui.px(6), cor);
        janela.setForeground(borda);
    }

    private void marcarNormal() {
        if (!aberto()) return;
        nome.setText(nomeCamera);
        bolinha.setColor(0xFF34C759);
        janela.setForeground(null);
    }

    void fechar() {
        abertoPeloAlerta = false;
        h.removeCallbacks(vigia);
        h.removeCallbacks(fecharAlerta);
        h.removeCallbacks(normal);
        if (player != null) { player.release(); player = null; }
        if (janela != null) {
            try { wm.removeView(janela); } catch (Exception ignored) {}
            janela = null;
        }
    }

    /** A câmera do PiP, com a imagem menor (stream1 → stream2) quando o endereço segue o padrão da Tapo. */
    private static Canais.Canal camera() {
        for (Canais.Canal c : Cameras.todas()) {
            if (!c.nome.equalsIgnoreCase(Config.PIP_CAMERA)) continue;
            Canais.Canal p = new Canais.Canal();
            p.nome = c.nome;
            p.url = c.url.replaceFirst("/stream1$", "/stream2");
            return p;
        }
        return null;
    }
}
