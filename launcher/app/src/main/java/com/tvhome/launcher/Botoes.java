package com.tvhome.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.tv.TvContract;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Faz os botões de apps do controle (YouTube, Netflix, Prime Video) abrirem os apps de qualquer tela,
 * e o botão TV abrir a entrada da Claro TV (HDMI 2).
 * Também liga e desliga o PiP da câmera (Config.BOTAO_PIP; segurado, abre a câmera em tela cheia e com som,
 * e segurado de novo fecha a tela cheia, voltando para onde a TV estava)
 * e roda o alerta de choro e de "chamando" (Choro), que abre o PiP.
 * Só olha as teclas de Config.BOTOES, Config.BOTAO_TV e Config.BOTAO_PIP; todas as outras seguem normalmente (return false).
 */
public class Botoes extends AccessibilityService {
    private Pip pip;
    private Choro choro;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean segurou;
    private final Runnable telaCheia = () -> {
        segurou = true;
        // segurar de novo com a tela cheia aberta = Voltar: fecha e a TV volta para onde estava
        if (PlayerActivity.naTela != null) PlayerActivity.naTela.finish();
        else cameraTelaCheia();
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        if (Config.CHORO_ATIVO && choro == null) {
            choro = new Choro(this, new Choro.Aviso() {
                @Override
                public void chorando() { pip().alertar(); }

                @Override
                public void chamando() { pip().alertarChamando(); }
            });
            choro.iniciar();
        }
    }

    private Pip pip() {
        if (pip == null) pip = new Pip(this);
        return pip;
    }

    private static String pacote(int tecla) {
        for (String[] b : Config.BOTOES) if (Integer.parseInt(b[0]) == tecla) return b[1];
        return null;
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        boolean primeiro = e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0;
        if (Config.BOTAO_PIP != 0 && e.getKeyCode() == Config.BOTAO_PIP) {
            // toque curto: liga/desliga o PiP; segurar (Config.SEGURAR_MS): câmera em tela cheia
            if (primeiro) {
                segurou = false;
                h.postDelayed(telaCheia, Config.SEGURAR_MS);
            } else if (e.getAction() == KeyEvent.ACTION_UP) {
                h.removeCallbacks(telaCheia);
                if (!segurou) {
                    if (pip == null) pip = new Pip(this);
                    pip.alternar();
                }
            }
            return true;
        }
        if (e.getKeyCode() == Config.BOTAO_TV) {
            if (primeiro) abrirTv();
            return true; // a TCL tentaria abrir o guia da TV de antena
        }
        String p = pacote(e.getKeyCode());
        if (p == null) return false;
        if (primeiro) abrir(p);
        return true; // engole o apertar e o soltar, para o sistema não tentar mandar para o Google TV
    }

    /** A câmera do PiP no player de tela cheia (o mesmo das câmeras da home), com som. */
    private void cameraTelaCheia() {
        java.util.List<Canais.Canal> cams = Cameras.todas();
        int i = 0;
        while (i < cams.size() && !cams.get(i).nome.equalsIgnoreCase(Config.PIP_CAMERA)) i++;
        if (i == cams.size()) { Log.w("TvHome", "botão: câmera " + Config.PIP_CAMERA + " não configurada"); return; }
        if (pip != null) pip.fechar(); // a câmera aceita poucas conexões ao mesmo tempo
        PlayerActivity.lista = cams;
        PlayerActivity.atual = i;
        try {
            // tarefa própria do player (taskAffinity): ao fechar, volta o app/HDMI que estava na frente
            startActivity(new Intent(this, PlayerActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            Log.i("TvHome", "botão: câmera em tela cheia");
        } catch (Exception ex) {
            Log.w("TvHome", "botão tela cheia: " + ex);
        }
    }

    /** Mesma entrada do bloco Claro TV da home (HDMI 2). */
    private void abrirTv() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    TvContract.buildChannelUriForPassthroughInput(Config.TV_ABERTA_ENTRADA))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Log.i("TvHome", "botão: abrindo " + Config.TV_ABERTA_ENTRADA);
        } catch (Exception ex) {
            Log.w("TvHome", "botão TV: " + ex);
        }
    }

    private void abrir(String p) {
        PackageManager pm = getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(p);
        if (i == null) i = pm.getLaunchIntentForPackage(p);
        if (i == null) { Log.w("TvHome", "botão: " + p + " não instalado"); return; }
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
            Log.i("TvHome", "botão: abrindo " + p);
        } catch (Exception ex) {
            Log.w("TvHome", "botão: " + ex);
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        h.removeCallbacks(telaCheia);
        if (pip != null) pip.fechar();
        if (choro != null) choro.parar();
        super.onDestroy();
    }
}
