package com.tvhome.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Papéis de parede de um álbum compartilhado do iCloud com "Site Público" (link photos.icloud.com/shared/album/…).
 * Não é uma API documentada: faz o mesmo que o site do iCloud (CloudKit, acesso anônimo pelo link).
 *
 * Cada foto vira uma tela 1920x1080 em files/album/ (funciona sem internet), sempre na área das fotos
 * (à esquerda da coluna do relógio), com cantos arredondados e sombra sobre um fundo desfocado:
 * - em pé: duas por tela, na ordem da data;
 * - deitada, quase quadrada, ou em pé que sobrou sem par: sozinha.
 * O nome do arquivo começa pela data, então o rodízio segue a ordem em que as fotos foram tiradas.
 */
final class Album {
    static final String URL_ALBUM = BuildConfig.FOTOS_URL.trim();
    static final String PASTA = "album";
    private static final int MAXIMO = 50;
    private static final String CK = "/database/1/com.apple.photos.cloud/production/";
    private static final int W = 1920, H = 1080;
    /** Abaixo disto a foto está em pé e vai em dupla. */
    private static final float EM_PE = 0.9f;

    private static final class Foto {
        String id, url;
        long data;
        float proporcao;
    }

    private final File pasta;
    /** Resultado da última sincronização (para o aviso do botão nos Ajustes). */
    volatile boolean falhou;
    volatile int telas;

    Album(Context c) {
        pasta = new File(c.getFilesDir(), PASTA);
    }

    static boolean configurado() { return !chave().isEmpty(); }

    /** O código no fim do link: photos.icloud.com/shared/album/<código>. */
    private static String chave() {
        String u = URL_ALBUM.replaceAll("[/?#]+$", "");
        int i = u.lastIndexOf('/');
        return i < 0 ? "" : u.substring(i + 1);
    }

    /** Roda fora da thread principal. Devolve true se algo mudou na pasta. */
    boolean sincronizar() {
        if (!configurado()) return false;
        falhou = false;
        try {
            List<Foto> fotos = listar();
            Collections.sort(fotos, (a, b) -> Long.compare(a.data, b.data));

            // monta as telas: deitadas sozinhas, em pé de duas em duas na ordem da data
            List<List<Foto>> telas = new ArrayList<>();
            Foto sobra = null;
            for (Foto f : fotos) {
                if (f.proporcao >= EM_PE) { telas.add(Collections.singletonList(f)); continue; }
                if (sobra == null) { sobra = f; continue; }
                List<Foto> par = new ArrayList<>();
                par.add(sobra);
                par.add(f);
                telas.add(par);
                sobra = null;
            }
            if (sobra != null) telas.add(Collections.singletonList(sobra));

            Set<String> esperados = new HashSet<>();
            boolean mudou = false;
            SimpleDateFormat quando = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT);
            for (List<Foto> t : telas) {
                StringBuilder nome = new StringBuilder(quando.format(new Date(t.get(0).data)));
                for (Foto f : t) nome.append('_').append(f.id, 0, Math.min(12, f.id.length()));
                String arq = nome + "_m.jpg"; // "_m": na área das fotos, fica parada (Papeis.parado)
                esperados.add(arq);
                File destino = new File(pasta, arq);
                if (!destino.isFile() && montar(t, destino)) mudou = true;
            }

            // telas que não existem mais (foto apagada do álbum, par refeito) saem da TV
            File[] locais = pasta.listFiles();
            if (locais != null && !esperados.isEmpty())
                for (File l : locais) if (!esperados.contains(l.getName()) && l.delete()) mudou = true;
            Log.i("TvHome", "álbum: " + fotos.size() + " fotos em " + telas.size() + " telas" + (mudou ? " (atualizado)" : ""));
            this.telas = telas.size();
            return mudou;
        } catch (Exception e) {
            Log.w("TvHome", "álbum: " + e);
            falhou = true;
            return false;
        }
    }

    // ---------------- iCloud ----------------

    private List<Foto> listar() throws Exception {
        String k = chave();
        String q = "?remapEnums=true&getCurrentSyncToken=true&sharing_url_key=" + URLEncoder.encode(k, "UTF-8");
        JSONObject res = post("https://ckdatabasews.icloud.com" + CK + "public/records/resolve" + q,
                new JSONObject().put("shortGUIDs", new JSONArray().put(new JSONObject().put("value", k))))
                .getJSONArray("results").getJSONObject(0);
        JSONObject acesso = res.getJSONObject("anonymousPublicAccess");
        String servidor = acesso.optString("databasePartition", "https://ckdatabasews.icloud.com").replace(":443", "");
        String consulta = servidor + CK + "shared/records/query" + q
                + "&publicAccessAuthToken=" + URLEncoder.encode(acesso.getString("token"), "UTF-8");

        List<Foto> fotos = new ArrayList<>();
        String continuar = null;
        do {
            JSONObject corpo = new JSONObject()
                    .put("query", new JSONObject()
                            .put("recordType", "CPLAssetAndMasterByAssetDateWithoutHiddenOrDeleted")
                            .put("filterBy", new JSONArray()
                                    .put(filtro("direction", "ASCENDING", "STRING"))
                                    .put(filtro("startRank", 0, "INT64"))))
                    .put("zoneID", res.getJSONObject("zoneID"))
                    .put("resultsLimit", 200);
            if (continuar != null) corpo.put("continuationMarker", continuar);
            JSONObject pagina = post(consulta, corpo);
            JSONArray regs = pagina.optJSONArray("records");
            for (int i = 0; regs != null && i < regs.length() && fotos.size() < MAXIMO; i++) {
                JSONObject r = regs.getJSONObject(i);
                if (!"CPLMaster".equals(r.optString("recordType"))) continue;
                JSONObject f = r.getJSONObject("fields");
                if (valor(f, "itemType").contains("movie")) continue; // vídeos não entram
                JSONObject med = f.optJSONObject("resJPEGMedRes");
                if (med == null) continue;
                // a versão "Med" já vem girada certa (o campo de orientação é do arquivo original)
                Foto foto = new Foto();
                foto.id = valor(f, "resJPEGMedFingerprint").replaceAll("[^A-Za-z0-9]", "");
                foto.url = med.getJSONObject("value").getString("downloadURL").replace("${f}", "foto.jpg");
                foto.data = f.has("originalCreationDate") ? f.getJSONObject("originalCreationDate").optLong("value") : 0;
                float w = f.getJSONObject("resJPEGMedWidth").optInt("value", 1), h = f.getJSONObject("resJPEGMedHeight").optInt("value", 1);
                foto.proporcao = w / Math.max(1f, h);
                if (!foto.id.isEmpty()) fotos.add(foto);
            }
            continuar = pagina.optString("continuationMarker", null);
        } while (continuar != null && !continuar.isEmpty() && fotos.size() < MAXIMO);
        return fotos;
    }

    private static String valor(JSONObject campos, String nome) {
        JSONObject c = campos.optJSONObject(nome);
        return c == null ? "" : c.optString("value");
    }

    private static JSONObject filtro(String campo, Object valor, String tipo) throws Exception {
        return new JSONObject().put("fieldName", campo).put("comparator", "EQUALS")
                .put("fieldValue", new JSONObject().put("value", valor).put("type", tipo));
    }

    private static JSONObject post(String url, JSONObject corpo) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        try {
            con.setConnectTimeout(10000);
            con.setReadTimeout(20000);
            con.setRequestMethod("POST");
            con.setDoOutput(true);
            con.setRequestProperty("Content-Type", "text/plain");
            con.setRequestProperty("Origin", "https://photos.icloud.com");
            try (OutputStream o = con.getOutputStream()) { o.write(corpo.toString().getBytes("UTF-8")); }
            if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode() + " em " + url.substring(0, url.indexOf('?')));
            return new JSONObject(ler(con.getInputStream()));
        } finally {
            con.disconnect();
        }
    }

    private static String ler(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toString("UTF-8");
    }

    private static Bitmap baixar(String url) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        try {
            con.setConnectTimeout(10000);
            con.setReadTimeout(30000);
            if (con.getResponseCode() != 200) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeStream(con.getInputStream(), null, o);
        } finally {
            con.disconnect();
        }
    }

    // ---------------- montagem ----------------

    /** Baixa as fotos da tela e grava o JPEG 1920x1080. */
    private boolean montar(List<Foto> fotos, File destino) {
        List<Bitmap> bms = new ArrayList<>();
        Bitmap tela = null;
        try {
            for (Foto f : fotos) {
                Bitmap b = baixar(f.url);
                if (b == null) return false;
                bms.add(b);
            }
            tela = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(tela);
            fundoDesfocado(c, bms);
            emMolduras(c, bms);
            if (!pasta.isDirectory() && !pasta.mkdirs()) return false;
            File tmp = new File(destino.getPath() + ".tmp");
            try (FileOutputStream f = new FileOutputStream(tmp)) { tela.compress(Bitmap.CompressFormat.JPEG, 88, f); }
            return tmp.renameTo(destino);
        } catch (Exception | OutOfMemoryError e) {
            Log.w("TvHome", "álbum, montagem: " + e);
            return false;
        } finally {
            for (Bitmap b : bms) b.recycle();
            if (tela != null) tela.recycle();
        }
    }

    /** Cada foto ocupa sua faixa da tela em miniatura; ampliar a miniatura vira um desfoque suave e contínuo. */
    private static void fundoDesfocado(Canvas c, List<Bitmap> bms) {
        int mw = 48, mh = 27;
        Bitmap mini = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888);
        Canvas cm = new Canvas(mini);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        int n = bms.size();
        for (int i = 0; i < n; i++) {
            Bitmap b = bms.get(i);
            int x0 = mw * i / n, x1 = mw * (i + 1) / n;
            cm.drawBitmap(b, cobrir(b.getWidth(), b.getHeight(), x1 - x0, mh), new Rect(x0, 0, x1, mh), p);
        }
        c.drawBitmap(mini, null, new Rect(0, 0, W, H), p);
        mini.recycle();
        c.drawColor(0x73000000);
    }

    /**
     * Área das fotos com moldura (telas paradas, sem zoom: o arquivo é a tela). A foto da esquerda começa na linha
     * do primeiro app, o topo fica abaixo da linha das abas e a base é a base do cartão da agenda; à direita, um respiro antes da coluna
     * do relógio, clima e agenda (que começa em x≈1298).
     */
    private static final float AREA_ESQ = Ui.MARGEM_ESQ, AREA_DIR = 1298 - Ui.VAO_FOTOS, AREA_TOPO = 160, AREA_BASE = Ui.BASE_COLUNA;

    /** Até quanto da foto pode ser cortado para ela preencher o espaço dela na área (acima disso, aparece inteira). */
    private static final float CORTE_MAXIMO = 0.3f;

    /**
     * Fotos lado a lado na área da esquerda, com cantos arredondados e sombra (sem borda).
     * Normalmente preenchem a área inteira (cada uma no seu espaço, com um corte central pequeno: um par de fotos 3:4
     * perde ~9%); se alguma perderia mais que CORTE_MAXIMO, todas aparecem inteiras, encostadas à esquerda e embaixo.
     */
    private static void emMolduras(Canvas c, List<Bitmap> bms) {
        final float vao = Ui.VAO_FOTOS, raio = 20;
        final float aw = AREA_DIR - AREA_ESQ, ah = AREA_BASE - AREA_TOPO;
        int n = bms.size();
        float espacoW = (aw - vao * (n - 1)) / n, espacoP = espacoW / ah;

        boolean preencher = true;
        for (Bitmap b : bms) {
            float p = (float) b.getWidth() / b.getHeight();
            if (1f - Math.min(p, espacoP) / Math.max(p, espacoP) > CORTE_MAXIMO) preencher = false;
        }

        RectF[] destinos = new RectF[n];
        if (preencher) {
            for (int i = 0; i < n; i++) {
                float x = AREA_ESQ + i * (espacoW + vao);
                destinos[i] = new RectF(x, AREA_TOPO, x + espacoW, AREA_BASE);
            }
        } else {
            float altura = ah, total = vao * (n - 1);
            float[] larguras = new float[n];
            for (int i = 0; i < n; i++) {
                larguras[i] = altura * bms.get(i).getWidth() / bms.get(i).getHeight();
                total += larguras[i];
            }
            float esc = Math.min(1f, aw / total); // se não couber na largura, diminui tudo
            float x = AREA_ESQ, y = AREA_BASE - altura * esc;
            for (int i = 0; i < n; i++) {
                destinos[i] = new RectF(x, y, x + larguras[i] * esc, AREA_BASE);
                x += larguras[i] * esc + vao;
            }
        }

        // só projeta a sombra: escura e do tamanho da foto, para não sobrar um fio claro nos cantos
        Paint sombra = new Paint(Paint.ANTI_ALIAS_FLAG);
        sombra.setColor(0xFF101010);
        sombra.setShadowLayer(36, 0, 14, 0x99000000);
        Paint img = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < n; i++) {
            Bitmap b = bms.get(i);
            RectF d = destinos[i];
            c.drawRoundRect(d, raio, raio, sombra);
            Path recorte = new Path();
            recorte.addRoundRect(d, raio, raio, Path.Direction.CW);
            c.save();
            c.clipPath(recorte);
            c.drawBitmap(b, cobrir(b.getWidth(), b.getHeight(), Math.round(d.width()), Math.round(d.height())), d, img);
            c.restore();
        }
    }

    /** Recorte central da origem (w x h) que preenche um destino dw x dh sem distorcer. */
    private static Rect cobrir(float w, float h, int dw, int dh) {
        float esc = Math.max(dw / w, dh / h);
        int cw = Math.round(dw / esc), ch = Math.round(dh / esc);
        int x = Math.round((w - cw) / 2), y = Math.round((h - ch) / 2);
        return new Rect(x, y, x + cw, y + ch);
    }
}
