package com.tvhome.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;

/**
 * "Gabriela dormindo": só com isto ligado o Choro avisa na TV. Ligar guarda até quando vale (o próximo
 * Config.SONO_FIM_HORA:00), então desliga sozinho de manhã, sem alarme nem serviço rodando.
 */
final class Sono {
    private static final String ATE = "dormindoAte";

    private Sono() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("sono", Context.MODE_PRIVATE);
    }

    static boolean ativo(Context c) {
        return System.currentTimeMillis() < prefs(c).getLong(ATE, 0);
    }

    static void ligar(Context c) {
        Calendar fim = Calendar.getInstance();
        fim.set(Calendar.HOUR_OF_DAY, Config.SONO_FIM_HORA);
        fim.set(Calendar.MINUTE, 0);
        fim.set(Calendar.SECOND, 0);
        fim.set(Calendar.MILLISECOND, 0);
        if (fim.getTimeInMillis() <= System.currentTimeMillis()) fim.add(Calendar.DAY_OF_MONTH, 1);
        prefs(c).edit().putLong(ATE, fim.getTimeInMillis()).apply();
    }

    static void desligar(Context c) {
        prefs(c).edit().putLong(ATE, 0).apply();
    }
}
