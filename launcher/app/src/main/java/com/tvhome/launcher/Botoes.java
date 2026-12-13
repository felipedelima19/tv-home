package com.tvhome.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.tv.TvContract;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Faz os botões de apps do controle (YouTube, Netflix, Prime Video) abrirem os apps de qualquer tela,
 * e o botão TV abrir a entrada da Claro TV (HDMI 2).
 * Também liga e desliga o PiP da câmera (Config.BOTAO_PIP) e roda o alerta de choro (Choro), que abre o PiP.
 * Só olha as teclas de Config.BOTOES, Config.BOTAO_TV e Config.BOTAO_PIP; todas as outras seguem normalmente (return false).
 */
public class Botoes extends AccessibilityService {
    private Pip pip;
    private Choro choro;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        if (Config.CHORO_ATIVO && choro == null) {
            choro = new Choro(this, () -> {
                if (pip == null) pip = new Pip(this);
                pip.alertar();
            });
            choro.iniciar();
        }
    }

    private static String pacote(int tecla) {
        for (String[] b : Config.BOTOES) if (Integer.parseInt(b[0]) == tecla) return b[1];
        return null;
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        boolean primeiro = e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0;
        if (Config.BOTAO_PIP != 0 && e.getKeyCode() == Config.BOTAO_PIP) {
            if (primeiro) {
                if (pip == null) pip = new Pip(this);
                pip.alternar();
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
        if (pip != null) pip.fechar();
        if (choro != null) choro.parar();
        super.onDestroy();
    }
}
