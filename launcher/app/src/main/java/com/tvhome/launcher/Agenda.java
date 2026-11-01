package com.tvhome.launcher;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.List;

/**
 * Próximos eventos de uma agenda publicada em iCal (link secreto do iCloud/Google, em segredos.properties).
 * Guarda a última cópia baixada para funcionar sem internet.
 */
final class Agenda {
    static final String URL_AGENDA = BuildConfig.AGENDA_URL.replaceFirst("(?i)^webcal://", "https://");

    private final File cache;

    Agenda(Context c) {
        cache = new File(c.getFilesDir(), "agenda.ics");
    }

    static boolean configurada() { return !URL_AGENDA.isEmpty(); }

    /** Roda fora da thread principal. */
    boolean baixar() {
        if (!configurada()) return false;
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(URL_AGENDA).openConnection();
            con.setConnectTimeout(10000);
            con.setReadTimeout(15000);
            if (con.getResponseCode() != 200) return false;
            InputStream in = con.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            if (!out.toString("UTF-8").contains("BEGIN:VCALENDAR")) return false;
            File tmp = new File(cache.getPath() + ".tmp");
            try (FileOutputStream f = new FileOutputStream(tmp)) { out.writeTo(f); }
            return tmp.renameTo(cache);
        } catch (Exception e) {
            return false;
        } finally {
            if (con != null) con.disconnect();
        }
    }

    /** Roda fora da thread principal: lê a cópia guardada e calcula os próximos eventos. */
    List<Ics.Evento> proximos(int quantos) {
        if (!cache.isFile()) return Collections.emptyList();
        try (InputStream in = new FileInputStream(cache)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return Ics.proximos(out.toString("UTF-8"), ZonedDateTime.now(), quantos);
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }
}
