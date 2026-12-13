package com.tvhome.launcher;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

import java.io.File;
import java.util.List;

/**
 * Libera memória fechando os apps que ficaram parados em segundo plano.
 * O RetroArch nunca é fechado aqui: um jogo pausado nele perderia o ponto onde parou.
 * (Cache de outros apps só o sistema apaga; o app limpa o próprio cache temporário.)
 */
final class Memoria {

    static long livreMb(Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        return mi.availMem / (1024 * 1024);
    }

    /** Roda fora da thread principal. Devolve {livre antes, livre depois} em MB. */
    static long[] liberar(Context c) { return liberar(c, false); }

    /**
     * automatico: a home faz sozinha quando a memória está baixa (Config.MEMORIA_MINIMA_MB). Nesse modo só fecha
     * apps comuns: nada da TCL, da MediaTek nem do próprio Android.
     */
    static long[] liberar(Context c, boolean automatico) {
        long antes = livreMb(c);
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        PackageManager pm = c.getPackageManager();
        List<ApplicationInfo> apps = pm.getInstalledApplications(0);
        for (ApplicationInfo ai : apps) {
            String p = ai.packageName;
            if (p.equals(c.getPackageName()) || p.equals(Jogos.retroarch())) continue;
            if (automatico && (p.startsWith("com.tcl.") || p.startsWith("com.mediatek.") || p.startsWith("com.android.")
                    || p.equals("android") || p.startsWith("com.google.android.tv") || p.startsWith("com.google.android.katniss"))) continue;
            try {
                am.killBackgroundProcesses(p);
            } catch (Exception ignored) {}
        }
        apagar(new File(c.getCacheDir(), "tmp"));
        System.gc();
        try {
            Thread.sleep(1500); // o sistema leva um instante para devolver a memória
        } catch (InterruptedException ignored) {}
        return new long[]{antes, livreMb(c)};
    }

    private static void apagar(File f) {
        File[] filhos = f.listFiles();
        if (filhos != null) for (File x : filhos) apagar(x);
        f.delete();
    }

    private Memoria() {}
}
