package com.tvhome.launcher;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Leitor mínimo de agenda iCal (.ics), sem Android, para dar para testar no computador.
 * Cobre o que o iCloud e o Google publicam: eventos com fuso (TZID), em UTC (Z) ou de dia inteiro,
 * repetições (RRULE diária/semanal/mensal/anual com INTERVAL, COUNT, UNTIL, BYDAY, BYMONTHDAY, BYMONTH),
 * datas excluídas (EXDATE), ocorrências editadas (RECURRENCE-ID) e eventos cancelados.
 */
final class Ics {

    static final class Evento {
        final String titulo;
        final ZonedDateTime inicio, fim;
        final boolean diaInteiro;

        Evento(String titulo, ZonedDateTime inicio, ZonedDateTime fim, boolean diaInteiro) {
            this.titulo = titulo;
            this.inicio = inicio;
            this.fim = fim;
            this.diaInteiro = diaInteiro;
        }
    }

    /** Até onde procurar repetições, para não varrer séculos de "todo ano". */
    private static final int HORIZONTE_DIAS = 400;
    private static final int LIMITE_PASSOS = 20000;

    private static final class Data {
        LocalDateTime local;
        ZoneId zona;
        boolean soData;

        ZonedDateTime em(ZoneId padrao) { return local.atZone(zona != null ? zona : padrao); }
    }

    private static final class Bruto {
        String uid = "", titulo = "", rrule, status = "";
        Data inicio, fim, recorrencia;
        String duracao;
        final List<Data> excluidas = new ArrayList<>();
    }

    /** Próximos {@code quantos} eventos que ainda não terminaram em {@code agora}, em ordem de início. */
    static List<Evento> proximos(String ics, ZonedDateTime agora, int quantos) {
        ZoneId local = agora.getZone();
        List<Bruto> brutos = ler(ics);
        // ocorrências editadas: uid -> instantes que foram substituídos por um VEVENT próprio
        Map<String, Set<Long>> editadas = new HashMap<>();
        for (Bruto b : brutos)
            if (b.recorrencia != null)
                chaves(editadas, b.uid).add(b.recorrencia.em(local).toEpochSecond());

        ZonedDateTime limite = agora.plusDays(HORIZONTE_DIAS);
        List<Evento> saida = new ArrayList<>();
        for (Bruto b : brutos) {
            if (b.inicio == null || "CANCELLED".equalsIgnoreCase(b.status)) continue;
            ZoneId zona = b.inicio.zona != null ? b.inicio.zona : local;
            Duration dur = duracao(b, local);
            String titulo = b.titulo.isEmpty() ? "(sem título)" : b.titulo;
            if (b.rrule == null || b.recorrencia != null) {
                adicionar(saida, titulo, b.inicio.em(local), dur, b.inicio.soData, agora);
                continue;
            }
            Set<Long> fora = new HashSet<>();
            for (Data d : b.excluidas) fora.add(d.em(zona).toEpochSecond());
            Set<Long> subst = editadas.get(b.uid);
            for (LocalDateTime o : repeticoes(b.inicio.local, b.rrule, zona, limite)) {
                ZonedDateTime z = o.atZone(zona);
                long chave = z.toEpochSecond();
                if (fora.contains(chave) || (subst != null && subst.contains(chave))) continue;
                adicionar(saida, titulo, z, dur, b.inicio.soData, agora);
            }
        }
        Collections.sort(saida, (a, c) -> a.inicio.compareTo(c.inicio));
        return saida.size() > quantos ? new ArrayList<>(saida.subList(0, quantos)) : saida;
    }

    private static Set<Long> chaves(Map<String, Set<Long>> m, String uid) {
        Set<Long> s = m.get(uid);
        if (s == null) m.put(uid, s = new HashSet<>());
        return s;
    }

    private static void adicionar(List<Evento> saida, String titulo, ZonedDateTime ini, Duration dur,
                                  boolean diaInteiro, ZonedDateTime agora) {
        ZonedDateTime fim = diaInteiro ? ini.plusDays(Math.max(1, dur.toDays())) : ini.plus(dur);
        if (!fim.isAfter(agora)) return;
        saida.add(new Evento(titulo, ini, fim, diaInteiro));
    }

    private static Duration duracao(Bruto b, ZoneId local) {
        if (b.fim != null) {
            Duration d = Duration.between(b.inicio.em(local), b.fim.em(local));
            return d.isNegative() ? Duration.ZERO : d;
        }
        if (b.duracao != null) {
            try {
                String s = b.duracao.trim();
                if (s.startsWith("+")) s = s.substring(1);
                if (s.matches("P\\d+W")) return Duration.ofDays(7L * Integer.parseInt(s.substring(1, s.length() - 1)));
                return Duration.parse(s);
            } catch (Exception ignored) {}
        }
        return b.inicio.soData ? Duration.ofDays(1) : Duration.ZERO;
    }

    // ---------------- leitura ----------------

    private static List<Bruto> ler(String ics) {
        List<Bruto> lista = new ArrayList<>();
        // linhas longas continuam na linha seguinte começando com espaço ou tab
        String texto = ics.replace("\r\n", "\n").replace("\r", "\n").replace("\n ", "").replace("\n\t", "");
        Bruto atual = null;
        int profundidade = 0; // ignora VALARM e outros blocos dentro do VEVENT
        for (String linha : texto.split("\n")) {
            if (linha.isEmpty()) continue;
            int dois = indiceValor(linha);
            if (dois < 0) continue;
            String cabeca = linha.substring(0, dois), valor = linha.substring(dois + 1);
            String[] partes = cabeca.split(";");
            String nome = partes[0].toUpperCase(Locale.ROOT);
            if (nome.equals("BEGIN")) {
                if (valor.equalsIgnoreCase("VEVENT")) { atual = new Bruto(); profundidade = 0; }
                else if (atual != null) profundidade++;
                continue;
            }
            if (nome.equals("END")) {
                if (valor.equalsIgnoreCase("VEVENT")) { if (atual != null) lista.add(atual); atual = null; }
                else if (atual != null && profundidade > 0) profundidade--;
                continue;
            }
            if (atual == null || profundidade > 0) continue;
            Map<String, String> params = new HashMap<>();
            for (int i = 1; i < partes.length; i++) {
                int ig = partes[i].indexOf('=');
                if (ig > 0) params.put(partes[i].substring(0, ig).toUpperCase(Locale.ROOT),
                        partes[i].substring(ig + 1).replace("\"", ""));
            }
            switch (nome) {
                case "UID": atual.uid = valor; break;
                case "SUMMARY": atual.titulo = desescapar(valor); break;
                case "STATUS": atual.status = valor.trim(); break;
                case "RRULE": atual.rrule = valor.trim(); break;
                case "DURATION": atual.duracao = valor; break;
                case "DTSTART": atual.inicio = data(valor, params); break;
                case "DTEND": atual.fim = data(valor, params); break;
                case "RECURRENCE-ID": atual.recorrencia = data(valor, params); break;
                case "EXDATE":
                    for (String v : valor.split(",")) {
                        Data d = data(v, params);
                        if (d != null) atual.excluidas.add(d);
                    }
                    break;
                default: break;
            }
        }
        return lista;
    }

    /** Posição do ':' que separa nome/parâmetros do valor (ignora ':' dentro de aspas). */
    private static int indiceValor(String linha) {
        boolean aspas = false;
        for (int i = 0; i < linha.length(); i++) {
            char c = linha.charAt(i);
            if (c == '"') aspas = !aspas;
            else if (c == ':' && !aspas) return i;
        }
        return -1;
    }

    private static String desescapar(String s) {
        return s.replace("\\n", " ").replace("\\N", " ").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\").trim();
    }

    private static Data data(String v, Map<String, String> params) {
        try {
            v = v.trim();
            Data d = new Data();
            if (v.length() == 8 || "DATE".equalsIgnoreCase(params.get("VALUE"))) {
                d.local = LocalDate.parse(v.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay();
                d.soData = true;
                return d;
            }
            boolean utc = v.endsWith("Z");
            d.local = LocalDateTime.parse(utc ? v.substring(0, v.length() - 1) : v,
                    DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"));
            if (utc) d.zona = ZoneId.of("UTC");
            else if (params.containsKey("TZID")) d.zona = zona(params.get("TZID"));
            return d;
        } catch (Exception e) {
            return null;
        }
    }

    private static ZoneId zona(String tzid) {
        try {
            return ZoneId.of(tzid);
        } catch (Exception e) {
            // alguns exportadores usam nomes como "/mozilla.org/.../America/Sao_Paulo"
            int i = tzid.indexOf('/', tzid.indexOf('/') + 1);
            while (i > 0) {
                try { return ZoneId.of(tzid.substring(i + 1)); } catch (Exception ignored) {}
                i = tzid.indexOf('/', i + 1);
            }
            return null;
        }
    }

    // ---------------- repetições ----------------

    private static List<LocalDateTime> repeticoes(LocalDateTime inicio, String rrule, ZoneId zona, ZonedDateTime limite) {
        Map<String, String> r = new HashMap<>();
        for (String p : rrule.split(";")) {
            int ig = p.indexOf('=');
            if (ig > 0) r.put(p.substring(0, ig).toUpperCase(Locale.ROOT), p.substring(ig + 1));
        }
        String freq = r.containsKey("FREQ") ? r.get("FREQ").toUpperCase(Locale.ROOT) : "";
        int intervalo = Math.max(1, inteiro(r.get("INTERVAL"), 1));
        int contagem = inteiro(r.get("COUNT"), -1);
        LocalDateTime ate = null;
        if (r.containsKey("UNTIL")) {
            Map<String, String> sem = new HashMap<>();
            Data u = data(r.get("UNTIL"), sem);
            if (u != null) ate = u.soData ? u.local.toLocalDate().atTime(LocalTime.MAX)
                    : (u.zona != null ? u.local.atZone(u.zona).withZoneSameInstant(zona).toLocalDateTime() : u.local);
        }
        LocalDateTime fimBusca = limite.withZoneSameInstant(zona).toLocalDateTime();
        List<String> porDia = lista(r.get("BYDAY"));
        List<Integer> porDiaMes = inteiros(r.get("BYMONTHDAY"));
        List<Integer> porMes = inteiros(r.get("BYMONTH"));
        LocalTime hora = inicio.toLocalTime();

        List<LocalDateTime> saida = new ArrayList<>();
        int contadas = 0;
        for (int passo = 0; passo < LIMITE_PASSOS; passo++) {
            List<LocalDate> dias = new ArrayList<>();
            LocalDate base = inicio.toLocalDate();
            switch (freq) {
                case "DAILY": {
                    LocalDate d = base.plusDays((long) passo * intervalo);
                    if (porDia.isEmpty() || contemDia(porDia, d.getDayOfWeek())) dias.add(d);
                    break;
                }
                case "WEEKLY": {
                    LocalDate semana = base.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks((long) passo * intervalo);
                    if (porDia.isEmpty()) dias.add(semana.with(TemporalAdjusters.nextOrSame(base.getDayOfWeek())));
                    else for (int i = 0; i < 7; i++) {
                        LocalDate d = semana.plusDays(i);
                        if (contemDia(porDia, d.getDayOfWeek())) dias.add(d);
                    }
                    break;
                }
                case "MONTHLY":
                    diasDoMes(YearMonth.from(base).plusMonths((long) passo * intervalo), base, porDia, porDiaMes, dias);
                    break;
                case "YEARLY": {
                    int ano = base.getYear() + passo * intervalo;
                    List<Integer> meses = porMes.isEmpty() ? Collections.singletonList(base.getMonthValue()) : porMes;
                    for (int m : meses) diasDoMes(YearMonth.of(ano, m), base, porDia, porDiaMes, dias);
                    break;
                }
                default:
                    saida.add(inicio);
                    return saida;
            }
            Collections.sort(dias);
            for (LocalDate d : dias) {
                LocalDateTime o = d.atTime(hora);
                if (o.isBefore(inicio)) continue;
                if (ate != null && o.isAfter(ate)) return saida;
                if (o.isAfter(fimBusca)) return saida;
                saida.add(o);
                if (contagem > 0 && ++contadas >= contagem) return saida;
            }
        }
        return saida;
    }

    private static void diasDoMes(YearMonth mes, LocalDate base, List<String> porDia, List<Integer> porDiaMes, List<LocalDate> dias) {
        if (!porDiaMes.isEmpty()) {
            for (int n : porDiaMes) {
                int dia = n > 0 ? n : mes.lengthOfMonth() + n + 1;
                if (dia >= 1 && dia <= mes.lengthOfMonth()) dias.add(mes.atDay(dia));
            }
        } else if (!porDia.isEmpty()) {
            for (String bd : porDia) {
                DayOfWeek dw = diaSemana(bd.substring(bd.length() - 2));
                if (dw == null) continue;
                String num = bd.substring(0, bd.length() - 2);
                if (num.isEmpty() || num.equals("+")) {
                    for (LocalDate d = mes.atDay(1).with(TemporalAdjusters.nextOrSame(dw));
                         !d.isAfter(mes.atEndOfMonth()); d = d.plusWeeks(1)) dias.add(d);
                } else {
                    int n = Integer.parseInt(num.replace("+", ""));
                    LocalDate d = n > 0
                            ? mes.atDay(1).with(TemporalAdjusters.nextOrSame(dw)).plusWeeks(n - 1)
                            : mes.atEndOfMonth().with(TemporalAdjusters.previousOrSame(dw)).minusWeeks(-n - 1);
                    if (YearMonth.from(d).equals(mes)) dias.add(d);
                }
            }
        } else if (base.getDayOfMonth() <= mes.lengthOfMonth()) {
            dias.add(mes.atDay(base.getDayOfMonth())); // dia 31 não existe em todo mês: pula, como o iCloud
        }
    }

    private static boolean contemDia(List<String> porDia, DayOfWeek dw) {
        for (String bd : porDia) if (bd.length() >= 2 && dw == diaSemana(bd.substring(bd.length() - 2))) return true;
        return false;
    }

    private static DayOfWeek diaSemana(String s) {
        switch (s.toUpperCase(Locale.ROOT)) {
            case "MO": return DayOfWeek.MONDAY;
            case "TU": return DayOfWeek.TUESDAY;
            case "WE": return DayOfWeek.WEDNESDAY;
            case "TH": return DayOfWeek.THURSDAY;
            case "FR": return DayOfWeek.FRIDAY;
            case "SA": return DayOfWeek.SATURDAY;
            case "SU": return DayOfWeek.SUNDAY;
            default: return null;
        }
    }

    private static List<String> lista(String s) {
        List<String> l = new ArrayList<>();
        if (s != null) for (String p : s.split(",")) if (!p.trim().isEmpty()) l.add(p.trim());
        return l;
    }

    private static List<Integer> inteiros(String s) {
        List<Integer> l = new ArrayList<>();
        for (String p : lista(s)) {
            try { l.add(Integer.parseInt(p.replace("+", ""))); } catch (NumberFormatException ignored) {}
        }
        return l;
    }

    private static int inteiro(String s, int padrao) {
        try { return s == null ? padrao : Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return padrao; }
    }

    private Ics() {}
}
