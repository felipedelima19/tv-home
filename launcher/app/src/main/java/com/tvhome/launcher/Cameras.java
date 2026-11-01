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

    private Cameras() {}
}
