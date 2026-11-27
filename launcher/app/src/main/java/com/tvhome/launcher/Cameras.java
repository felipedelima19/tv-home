package com.tvhome.launcher;

import java.util.ArrayList;
import java.util.List;

/** Câmeras RTSP de segredos.properties (camera.N=Nome|rtsp://...). Abrem no mesmo player da TV ao vivo. */
final class Cameras {

    static List<Canais.Canal> todas() {
        List<Canais.Canal> l = new ArrayList<>();
        for (String linha : BuildConfig.CAMERAS.split("\n")) {
            int barra = linha.indexOf('|');
            if (barra <= 0) continue;
            Canais.Canal c = new Canais.Canal();
            c.nome = linha.substring(0, barra).trim();
            c.url = linha.substring(barra + 1).trim();
            c.categoria = "Câmeras";
            if (!c.nome.isEmpty() && !c.url.isEmpty()) l.add(c);
        }
        return l;
    }

    /** Canais com banner próprio no Início (canal.N=Nome|http://...|logo). Também abrem no mesmo player. */
    static List<Canais.Canal> canais() {
        List<Canais.Canal> l = new ArrayList<>();
        for (String linha : BuildConfig.CANAIS.split("\n")) {
            String[] p = linha.split("\\|");
            if (p.length < 2) continue;
            Canais.Canal c = new Canais.Canal();
            c.nome = p[0].trim();
            c.url = p[1].trim();
            c.logo = p.length > 2 ? p[2].trim() : "";
            c.categoria = "TV";
            if (!c.nome.isEmpty() && !c.url.isEmpty()) l.add(c);
        }
        return l;
    }

    private Cameras() {}
}
