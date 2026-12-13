package com.tvhome.launcher;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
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
        Canais.Canal cam = camera();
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

        player = new ExoPlayer.Builder(ctx)
                .setLoadControl(new DefaultLoadControl.Builder().setBufferDurationsMs(800, 2500, 300, 300).build())
                .build();
        player.setVolume(0f);
        player.setVideoTextureView(video);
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

    /** Alerta de choro: abre (se estiver fechado) e marca em vermelho, até ser fechado pelo botão. */
    void alertar() {
        abrir();
        if (!aberto()) return;
        nome.setText(nomeCamera + " chorando");
        bolinha.setColor(0xFFFF3B30);
        GradientDrawable borda = new GradientDrawable();
        borda.setCornerRadius(Ui.px(20));
        borda.setStroke(Ui.px(6), 0xFFFF3B30);
        janela.setForeground(borda);
    }

    void fechar() {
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
