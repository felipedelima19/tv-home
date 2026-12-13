package com.tvhome.launcher;

import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recebe o som de uma câmera RTSP, por TCP, e entrega amostras de 16 bits a 8 kHz.
 * Cliente RTSP mínimo, feito para o áudio G.711 (PCMA/PCMU) das câmeras Tapo: DESCRIBE, SETUP das faixas,
 * PLAY e leitura dos pacotes RTP intercalados no próprio TCP. Login Digest ou Basic.
 * A Tapo só transmite com a faixa de vídeo também pedida: ela vem (na imagem menor, stream2) e é descartada.
 */
final class OuvidoCamera {
    interface Saida { void amostras(short[] pcm, int n); }

    private final Uri uri;
    private final String limpa; // endereço sem usuário e senha, como vai nos pedidos
    private final String usuario, senha;
    private final Saida saida;
    private volatile Socket socket;
    private int cseq = 1;
    private String sessao, realm, nonce;
    private long manterMs = 10000;

    OuvidoCamera(String url, Saida saida) {
        uri = Uri.parse(url);
        String info = uri.getUserInfo(); // já decodificado (%40 → @)
        int dp = info == null ? -1 : info.indexOf(':');
        usuario = info == null ? "" : dp < 0 ? info : info.substring(0, dp);
        senha = dp < 0 ? "" : info.substring(dp + 1);
        limpa = "rtsp://" + uri.getHost() + ":" + (uri.getPort() > 0 ? uri.getPort() : 554) + uri.getEncodedPath()
                + (uri.getEncodedQuery() != null ? "?" + uri.getEncodedQuery() : "");
        this.saida = saida;
    }

    void parar() {
        Socket s = socket;
        if (s != null) try { s.close(); } catch (IOException ignored) {}
    }

    /** Conecta e fica recebendo até dar erro ou parar(). */
    void rodar() throws IOException {
        Socket s = new Socket();
        socket = s;
        try {
            s.connect(new InetSocketAddress(uri.getHost(), uri.getPort() > 0 ? uri.getPort() : 554), 8000);
            s.setSoTimeout(10000);
            DataInputStream in = new DataInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();

            Resposta r = pedir(in, out, "DESCRIBE", limpa, "Accept: application/sdp\r\n");
            if (r.codigo != 200) throw new IOException("DESCRIBE " + r.codigo);
            String base = r.cabecalhos.containsKey("content-base") ? r.cabecalhos.get("content-base") : limpa + "/";
            Faixa f = faixaDeAudio(r.corpo);
            if (f == null) throw new IOException("câmera sem áudio");
            if (!base.endsWith("/")) base += "/";
            int canalSom = 0;
            if (f.video != null) { // vídeo nos canais 0-1, som nos 2-3
                r = pedir(in, out, "SETUP", endereco(base, f.video), "Transport: RTP/AVP/TCP;unicast;interleaved=0-1\r\n");
                if (r.codigo != 200) throw new IOException("SETUP vídeo " + r.codigo);
                lerSessao(r);
                canalSom = 2;
            }
            r = pedir(in, out, "SETUP", endereco(base, f.controle),
                    "Transport: RTP/AVP/TCP;unicast;interleaved=" + canalSom + "-" + (canalSom + 1) + "\r\n");
            if (r.codigo != 200) throw new IOException("SETUP som " + r.codigo);
            lerSessao(r);

            r = pedir(in, out, "PLAY", base, "Range: npt=0.000-\r\n");
            if (r.codigo != 200) throw new IOException("PLAY " + r.codigo);

            long manter = System.currentTimeMillis();
            short[] pcm = new short[4096];
            byte[] pacote = new byte[2048];
            while (true) {
                int b = in.readUnsignedByte();
                if (b == 'R') { lerResposta(in, (char) b); continue; } // resposta ao GET_PARAMETER
                if (b != '$') continue;
                int canal = in.readUnsignedByte();
                int tam = in.readUnsignedShort();
                if (canal != canalSom) { // vídeo e RTCP: descarta sem guardar
                    for (int falta = tam; falta > 0; ) falta -= Math.max(1, in.skipBytes(falta));
                    continue;
                }
                if (tam > pacote.length) pacote = new byte[tam];
                in.readFully(pacote, 0, tam);
                if (tam > 12) {
                    int cc = pacote[0] & 0x0F;
                    int ini = 12 + cc * 4;
                    if ((pacote[0] & 0x10) != 0 && tam >= ini + 4) // extensão do cabeçalho RTP
                        ini += 4 + (((pacote[ini + 2] & 0xFF) << 8) | (pacote[ini + 3] & 0xFF)) * 4;
                    int n = Math.min(tam - ini, pcm.length);
                    if (n > 0) {
                        for (int i = 0; i < n; i++) pcm[i] = f.alaw ? alaw(pacote[ini + i]) : ulaw(pacote[ini + i]);
                        saida.amostras(pcm, n);
                    }
                }
                // a câmera derruba a sessão sem sinal de vida (Session: ...;timeout=15 na Tapo)
                if (System.currentTimeMillis() - manter > manterMs) {
                    manter = System.currentTimeMillis();
                    enviar(out, "GET_PARAMETER", base, "");
                }
            }
        } finally {
            try { s.close(); } catch (IOException ignored) {}
            socket = null;
        }
    }

    // ---------------- RTSP ----------------

    private static final class Resposta {
        int codigo;
        final Map<String, String> cabecalhos = new HashMap<>();
        String corpo = "";
    }

    private Resposta pedir(DataInputStream in, OutputStream out, String metodo, String alvo, String extra) throws IOException {
        enviar(out, metodo, alvo, extra);
        Resposta r = lerResposta(in, (char) 0);
        if (r.codigo == 401 && r.cabecalhos.containsKey("www-authenticate")) {
            Matcher m = Pattern.compile("Digest\\s+(.*)", Pattern.CASE_INSENSITIVE).matcher(r.cabecalhos.get("www-authenticate"));
            if (m.find()) {
                realm = valor(m.group(1), "realm");
                nonce = valor(m.group(1), "nonce");
            }
            enviar(out, metodo, alvo, extra);
            r = lerResposta(in, (char) 0);
        }
        return r;
    }

    private void lerSessao(Resposta r) throws IOException {
        String ses = r.cabecalhos.get("session");
        if (ses == null) throw new IOException("sem sessão");
        String[] p = ses.split(";");
        sessao = p[0].trim();
        for (String x : p)
            if (x.trim().startsWith("timeout=")) {
                try { manterMs = Math.max(3000, Long.parseLong(x.trim().substring(8)) * 1000 / 2); } catch (NumberFormatException ignored) {}
            }
    }

    private static String endereco(String base, String controle) {
        return controle.startsWith("rtsp://") ? controle : base + controle;
    }

    private void enviar(OutputStream out, String metodo, String alvo, String extra) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append(metodo).append(' ').append(alvo).append(" RTSP/1.0\r\nCSeq: ").append(cseq++).append("\r\n");
        sb.append("User-Agent: TvHome\r\n");
        if (sessao != null) sb.append("Session: ").append(sessao).append("\r\n");
        if (nonce != null) {
            String ha1 = md5(usuario + ":" + realm + ":" + senha), ha2 = md5(metodo + ":" + alvo);
            sb.append("Authorization: Digest username=\"").append(usuario).append("\", realm=\"").append(realm)
                    .append("\", nonce=\"").append(nonce).append("\", uri=\"").append(alvo)
                    .append("\", response=\"").append(md5(ha1 + ":" + nonce + ":" + ha2)).append("\"\r\n");
        } else if (!usuario.isEmpty()) {
            sb.append("Authorization: Basic ").append(android.util.Base64.encodeToString(
                    (usuario + ":" + senha).getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP)).append("\r\n");
        }
        sb.append(extra).append("\r\n");
        out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    /** Lê uma resposta RTSP; pula pacotes RTP que chegarem antes dela. */
    private Resposta lerResposta(DataInputStream in, char primeiro) throws IOException {
        ByteArrayOutputStream cab = new ByteArrayOutputStream();
        if (primeiro != 0) cab.write(primeiro);
        else {
            int b;
            while ((b = in.readUnsignedByte()) == '$') { // pacote intercalado: descarta
                in.readUnsignedByte();
                in.skipBytes(in.readUnsignedShort());
            }
            cab.write(b);
        }
        while (true) {
            cab.write(in.readUnsignedByte());
            byte[] a = cab.toByteArray();
            int n = a.length;
            if (n >= 4 && a[n - 4] == '\r' && a[n - 3] == '\n' && a[n - 2] == '\r' && a[n - 1] == '\n') break;
            if (n > 16384) throw new IOException("resposta grande demais");
        }
        Resposta r = new Resposta();
        String[] linhas = cab.toString("UTF-8").split("\r\n");
        String[] status = linhas[0].split(" ");
        r.codigo = status.length > 1 ? Integer.parseInt(status[1].trim()) : 0;
        for (int i = 1; i < linhas.length; i++) {
            int dp = linhas[i].indexOf(':');
            if (dp <= 0) continue;
            String k = linhas[i].substring(0, dp).trim().toLowerCase(Locale.ROOT), v = linhas[i].substring(dp + 1).trim();
            if (k.equals("www-authenticate") && r.cabecalhos.containsKey(k) && !v.startsWith("Digest")) continue;
            r.cabecalhos.put(k, v);
        }
        String cl = r.cabecalhos.get("content-length");
        if (cl != null) {
            byte[] corpo = new byte[Integer.parseInt(cl.trim())];
            in.readFully(corpo);
            r.corpo = new String(corpo, StandardCharsets.UTF_8);
        }
        return r;
    }

    private static final class Faixa {
        String controle, video; // controle da faixa de som e da de vídeo (se houver)
        boolean alaw;
    }

    /** A primeira faixa de áudio G.711 do SDP (e a de vídeo, que a Tapo exige junto). */
    private static Faixa faixaDeAudio(String sdp) {
        Faixa f = new Faixa();
        String secao = "";
        boolean g711 = false;
        for (String l : sdp.split("\r?\n")) {
            if (l.startsWith("m=")) {
                String[] p = l.split(" ");
                secao = l.startsWith("m=audio") ? "audio" : l.startsWith("m=video") ? "video" : "";
                if (secao.equals("audio") && f.controle == null) {
                    String tipo = p.length > 3 ? p[3] : "";
                    g711 = tipo.equals("8") || tipo.equals("0");
                    f.alaw = tipo.equals("8");
                }
            } else if (l.startsWith("a=control:")) {
                String c = l.substring(10).trim();
                if (secao.equals("audio") && g711 && f.controle == null) f.controle = c;
                else if (secao.equals("video") && f.video == null) f.video = c;
            }
        }
        return f.controle != null ? f : null;
    }

    private static String valor(String s, String chave) {
        Matcher m = Pattern.compile(chave + "=\"([^\"]*)\"").matcher(s);
        return m.find() ? m.group(1) : "";
    }

    private static String md5(String s) {
        try {
            byte[] d = MessageDigest.getInstance("MD5").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    // ---------------- G.711 ----------------

    private static short alaw(byte b) {
        int a = (b & 0xFF) ^ 0x55;
        int t = (a & 0x0F) << 4;
        int seg = (a & 0x70) >> 4;
        if (seg == 0) t += 8;
        else if (seg == 1) t += 0x108;
        else { t += 0x108; t <<= seg - 1; }
        return (short) ((a & 0x80) != 0 ? t : -t);
    }

    private static short ulaw(byte b) {
        int u = ~b & 0xFF;
        int t = ((u & 0x0F) << 3) + 0x84;
        t <<= (u & 0x70) >> 4;
        return (short) ((u & 0x80) != 0 ? 0x84 - t : t - 0x84);
    }
}
