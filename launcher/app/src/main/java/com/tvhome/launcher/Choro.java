package com.tvhome.launcher;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import org.tensorflow.lite.Interpreter;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.Locale;

/**
 * Alerta de choro: ouve o som da câmera de Config.PIP_CAMERA e, quando reconhece choro por alguns segundos,
 * chama o aviso (abre o PiP). Tudo fica na TV: o som não sai de casa.
 *
 * Reconhecimento: YAMNet (Google, Apache 2.0, assets/yamnet.tflite), que classifica 521 tipos de som em
 * janelas de 0,975 s a 16 kHz. Usa as classes "Crying, sobbing" (19), "Baby cry, infant cry" (20) e "Whimper" (21).
 * Cada análise com som fica em files/choro.txt (hora, volume, nota de choro e os 3 sons mais prováveis), para
 * calibrar: adb shell run-as com.tvhome.launcher cat files/choro.txt
 * Para gastar pouco, só roda o modelo quando há som acima de Config.CHORO_SILENCIO_DB, e para com a tela desligada.
 */
final class Choro implements OuvidoCamera.Saida {
    interface Aviso {
        void chorando();
        /** Voz de criança depois de um tempo de silêncio: acordou e está chamando. */
        void chamando();
    }

    private static final int TAXA = 16000, JANELA = 15600, PASSO = 8000; // análise a cada 0,5 s
    private static final int[] CLASSES = {19, 20, 21};
    // "Child speech, kid speaking", "Babbling", "Shout", "Yell", "Children shouting"
    private static final int[] VOZ = {1, 4, 6, 9, 10};
    private static final long HISTORICO_MAX = 3_000_000; // bytes; o anterior vira choro.1.txt
    private static final String TAG = "TvHomeChoro";

    private final Context ctx;
    private final Aviso aviso;
    private final Handler principal = new Handler(Looper.getMainLooper());
    private final float[] som = new float[JANELA];   // últimos 0,975 s, a 16 kHz (buffer circular)
    private int fim = 0;                               // onde entra a próxima amostra (= a mais antiga)
    private int novos = 0;
    private float anterior = 0f;
    private final boolean[] historico = new boolean[Config.CHORO_JANELAS_VISTAS];
    private int pos = 0;
    private long ultimoAviso = 0;
    private final boolean[] historicoVoz = new boolean[Config.CHORO_JANELAS_VISTAS];
    private long ultimaVoz = 0, acordouEm = 0;
    private double maiorDb = -200;
    private int analises = 0;
    private Interpreter modelo;
    private float[][] saida;
    private Object entrada;
    private volatile boolean rodando;
    private volatile OuvidoCamera ouvido;
    private String[] rotulos = new String[0];
    private FileWriter arquivo;
    private final SimpleDateFormat hora = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.ROOT);

    Choro(Context c, Aviso aviso) {
        ctx = c.getApplicationContext();
        this.aviso = aviso;
    }

    void iniciar() {
        if (rodando) return;
        final String url = urlDoSom();
        if (url == null) { Log.w(TAG, "câmera \"" + Config.PIP_CAMERA + "\" não configurada"); return; }
        rodando = true;
        Thread t = new Thread(() -> {
            PowerManager pm = ctx.getSystemService(PowerManager.class);
            while (rodando) {
                if (!pm.isInteractive()) { dormir(30000); continue; } // TV em espera: não ouve
                try {
                    if (modelo == null) carregarModelo();
                    ouvido = new OuvidoCamera(url, this);
                    Log.i(TAG, "ouvindo " + Config.PIP_CAMERA);
                    vigiarTela();
                    ouvido.rodar();
                } catch (Exception e) {
                    if (rodando) Log.w(TAG, "som da câmera: " + e);
                }
                ouvido = null;
                if (rodando) dormir(15000);
            }
        }, "choro");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    void parar() {
        rodando = false;
        OuvidoCamera o = ouvido;
        if (o != null) o.parar();
    }

    /** Com a tela desligada, derruba a conexão (o laço volta a esperar a TV ligar). */
    private void vigiarTela() {
        principal.postDelayed(new Runnable() {
            @Override
            public void run() {
                OuvidoCamera o = ouvido;
                if (o == null) return;
                if (!ctx.getSystemService(PowerManager.class).isInteractive()) { o.parar(); return; }
                principal.postDelayed(this, 30000);
            }
        }, 30000);
    }

    /** Só o som é pedido, então a resolução não importa; a imagem menor (stream2) é a mesma sessão mais leve. */
    private static String urlDoSom() {
        for (Canais.Canal c : Cameras.todas())
            if (c.nome.equalsIgnoreCase(Config.PIP_CAMERA)) return c.url.replaceFirst("/stream1$", "/stream2");
        return null;
    }

    private void carregarModelo() throws Exception {
        try (AssetFileDescriptor fd = ctx.getAssets().openFd("yamnet.tflite");
             FileInputStream in = new FileInputStream(fd.getFileDescriptor())) {
            MappedByteBuffer b = in.getChannel().map(FileChannel.MapMode.READ_ONLY, fd.getStartOffset(), fd.getDeclaredLength());
            Interpreter.Options o = new Interpreter.Options().setNumThreads(1);
            modelo = new Interpreter(b, o);
        }
        int[] forma = modelo.getInputTensor(0).shape();
        modelo.resizeInput(0, forma.length == 2 ? new int[]{1, JANELA} : new int[]{JANELA});
        modelo.allocateTensors();
        entrada = forma.length == 2 ? new float[1][JANELA] : new float[JANELA];
        int[] fs = modelo.getOutputTensor(0).shape();
        saida = new float[fs.length == 2 ? fs[0] : 1][fs[fs.length - 1]];
        try (BufferedReader r = new BufferedReader(new InputStreamReader(ctx.getAssets().open("yamnet_labels.txt")))) {
            rotulos = r.lines().toArray(String[]::new);
        } catch (Exception e) {
            Log.w(TAG, "sem nomes dos sons: " + e);
        }
        Log.i(TAG, "modelo pronto: entrada " + java.util.Arrays.toString(forma) + " saída " + java.util.Arrays.toString(fs));
    }

    /** Amostras de 8 kHz: dobra para 16 kHz (interpolação linear) e analisa a cada 0,5 s. */
    @Override
    public void amostras(short[] pcm, int n) {
        for (int i = 0; i < n; i++) {
            float x = pcm[i] / 32768f;
            empurrar((anterior + x) / 2f);
            empurrar(x);
            anterior = x;
        }
    }

    private void empurrar(float x) {
        som[fim] = x;
        fim = (fim + 1) % JANELA;
        if (++novos >= PASSO) {
            novos = 0;
            analisar();
        }
    }

    private void analisar() {
        double soma = 0;
        for (float v : som) soma += v * v;
        double db = 10 * Math.log10(soma / JANELA + 1e-12);
        float nota = 0f, voz = 0f;
        maiorDb = Math.max(maiorDb, db);
        if (++analises >= 120) { // a cada minuto: mostra que o som está chegando e o nível do quarto
            Log.i(TAG, String.format(Locale.ROOT, "último minuto: som mais alto %.0f dB", maiorDb));
            analises = 0;
            maiorDb = -200;
        }
        if (db > Config.CHORO_SILENCIO_DB && modelo != null) {
            float[] e = entrada instanceof float[][] ? ((float[][]) entrada)[0] : (float[]) entrada;
            System.arraycopy(som, fim, e, 0, JANELA - fim); // da mais antiga para a mais nova
            System.arraycopy(som, 0, e, JANELA - fim, fim);
            modelo.run(entrada, saida);
            // a saída tem uma linha por quadro do modelo; fica com a maior nota de choro
            for (float[] linha : saida) {
                for (int k : CLASSES) nota = Math.max(nota, linha[k]);
                for (int k : VOZ) voz = Math.max(voz, linha[k]);
            }
            Log.i(TAG, String.format(Locale.ROOT, "som %.0f dB, choro %.2f, voz %.2f", db, nota, voz)); // para calibrar
            anotar(String.format(Locale.ROOT, "%s  %4.0f dB  choro %.2f  voz %.2f  %s", hora.format(new Date()), db, nota, voz, principais(3)));
        }
        historico[pos] = nota >= Config.CHORO_LIMIAR;
        pos = (pos + 1) % historico.length;
        int sim = 0;
        for (boolean h : historico) if (h) sim++;
        long agora = System.currentTimeMillis();
        if (sim >= Config.CHORO_JANELAS_MINIMAS && agora - ultimoAviso > Config.CHORO_INTERVALO_MS) {
            ultimoAviso = agora;
            acordouEm = 0; // o choro já avisou
            java.util.Arrays.fill(historico, false);
            Log.i(TAG, "CHORO detectado (" + sim + " de " + historico.length + " janelas)");
            anotar(hora.format(new Date()) + "  >>> ALERTA na TV: chorando");
            principal.post(aviso::chorando);
        }
        chamado(voz >= Config.CHAMADO_LIMIAR || nota >= Config.CHORO_LIMIAR, agora);
    }

    /**
     * Alerta "chamando": voz de criança (VOZ) em CHORO_JANELAS_MINIMAS das últimas análises, logo depois de pelo
     * menos CHAMADO_SILENCIO_ANTES_MS sem a voz dela. Assim avisa quando ela acorda, e não a cada palavra enquanto
     * brinca acordada.
     */
    private void chamado(boolean temVoz, long agora) {
        if (!Config.CHAMADO_ATIVO) return;
        historicoVoz[pos == 0 ? historicoVoz.length - 1 : pos - 1] = temVoz;
        if (temVoz) {
            if (agora - ultimaVoz > Config.CHAMADO_SILENCIO_ANTES_MS) acordouEm = agora;
            ultimaVoz = agora;
        }
        if (acordouEm == 0) return;
        if (agora - acordouEm > 2 * 60_000L) { acordouEm = 0; return; } // foi só um barulho solto
        int sim = 0;
        for (boolean h : historicoVoz) if (h) sim++;
        if (sim >= Config.CHORO_JANELAS_MINIMAS) {
            acordouEm = 0;
            java.util.Arrays.fill(historicoVoz, false);
            Log.i(TAG, "VOZ depois de silêncio (" + sim + " de " + historicoVoz.length + " janelas)");
            anotar(hora.format(new Date()) + "  >>> ALERTA na TV: chamando");
            principal.post(aviso::chamando);
        }
    }

    /** Os n sons mais prováveis da última análise, com a nota (maior valor entre os quadros). */
    private String principais(int n) {
        int classes = saida[0].length;
        float[] m = new float[classes];
        for (float[] linha : saida) for (int k = 0; k < classes; k++) m[k] = Math.max(m[k], linha[k]);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            int melhor = 0;
            for (int k = 1; k < classes; k++) if (m[k] > m[melhor]) melhor = k;
            if (sb.length() > 0) sb.append(" | ");
            sb.append(melhor < rotulos.length ? rotulos[melhor] : String.valueOf(melhor))
              .append(String.format(Locale.ROOT, " %.2f", m[melhor]));
            m[melhor] = -1;
        }
        return sb.toString();
    }

    private void anotar(String linha) {
        try {
            File f = new File(ctx.getFilesDir(), "choro.txt");
            if (arquivo == null || f.length() > HISTORICO_MAX) {
                if (arquivo != null) arquivo.close();
                if (f.length() > HISTORICO_MAX) f.renameTo(new File(ctx.getFilesDir(), "choro.1.txt"));
                arquivo = new FileWriter(f, true);
            }
            arquivo.write(linha + "\n");
            arquivo.flush();
        } catch (Exception e) {
            Log.w(TAG, "histórico: " + e);
        }
    }

    private static void dormir(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }
}
