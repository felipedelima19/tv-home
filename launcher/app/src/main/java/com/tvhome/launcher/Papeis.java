package com.tvhome.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Coleção de papéis de parede: fotos do álbum do iCloud (files/album, ver Album) e as embutidas (assets/wallpapers),
 * quais estão no rodízio e o intervalo de troca.
 */
final class Papeis {
    static final int[] MINUTOS = {1, 5, 15, 60};

    private final Context ctx;
    private final SharedPreferences prefs;
    final List<String> todos = new ArrayList<>();

    Papeis(Context c) {
        ctx = c;
        prefs = c.getSharedPreferences("papeis", Context.MODE_PRIVATE);
        recarregar();
    }

    /** Relê as duas fontes (depois que o álbum sincroniza). Fotos do álbum têm o nome "album/arquivo.jpg". */
    void recarregar() {
        todos.clear();
        String[] album = new File(ctx.getFilesDir(), Album.PASTA).list((d, n) -> n.endsWith(".jpg"));
        if (album != null) {
            Arrays.sort(album);
            for (String a : album) todos.add(Album.PASTA + "/" + a);
        }
        try {
            String[] arqs = ctx.getAssets().list("wallpapers");
            if (arqs != null) {
                Arrays.sort(arqs);
                for (String a : arqs) if (a.endsWith(".jpg")) todos.add(a);
            }
        } catch (Exception ignored) {}
    }

    /** No rodízio: todas menos as que a pessoa tirou nos Ajustes (assim fotos novas do álbum já entram). */
    Set<String> favoritos() {
        Set<String> f = new HashSet<>(todos);
        f.removeAll(prefs.getStringSet("fora", new HashSet<>()));
        return f.isEmpty() ? new HashSet<>(todos) : f;
    }

    void alternarFavorito(String nome) {
        Set<String> fora = new HashSet<>(prefs.getStringSet("fora", new HashSet<>()));
        if (fora.contains(nome)) fora.remove(nome);
        else if (favoritos().size() > 1) fora.add(nome); // sempre sobra pelo menos um
        prefs.edit().putStringSet("fora", fora).apply();
    }

    /** Favoritos na ordem da coleção. */
    List<String> rodizio() {
        Set<String> f = favoritos();
        List<String> r = new ArrayList<>();
        for (String n : todos) if (f.contains(n)) r.add(n);
        if (r.isEmpty()) r.addAll(todos);
        return r;
    }

    /** Telas do álbum montadas com moldura terminam em "_m.jpg" (ver Album): sem o zoom lento do Fundo. */
    static boolean parado(String nome) { return nome.endsWith("_m.jpg"); }

    int minutos() { return prefs.getInt("minutos", 5); }

    void definirMinutos(int m) { prefs.edit().putInt("minutos", m).apply(); }

    int ultimo() { return prefs.getInt("ultimo", 0); }

    void guardarUltimo(int i) { prefs.edit().putInt("ultimo", i).apply(); }

    Bitmap carregar(String nome, int reduzir) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        o.inSampleSize = reduzir;
        if (nome.startsWith(Album.PASTA + "/"))
            return BitmapFactory.decodeFile(new File(ctx.getFilesDir(), nome).getPath(), o);
        try (InputStream in = ctx.getAssets().open("wallpapers/" + nome)) {
            return BitmapFactory.decodeStream(in, null, o);
        } catch (Exception e) {
            return null;
        }
    }
}
