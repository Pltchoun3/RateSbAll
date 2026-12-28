package fr.rate.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

/**
 * Reconstruit des sessions à partir des logs du jeu (logs/*.log.gz et latest.log) :
 * chaque ligne [CHAT] est rejouée dans un Tracker, avec l'heure du log.
 */
public final class LogImporter {
    private static final Pattern LINE = Pattern.compile("^\\[(\\d{2}):(\\d{2}):(\\d{2})] \\[[^]]*]: \\[CHAT] (.*)$");
    private static final Pattern FILE = Pattern.compile("^(\\d{4}-\\d{2}-\\d{2})-(\\d+)\\.log(\\.gz)?$");

    public record Result(List<Session> sessions, int files, long chatLines, long recognised, long from, long to) {}

    private LogImporter() {}

    /**
     * @param before on ignore tout ce qui est à partir de cet instant (là où le suivi en direct a commencé),
     *               pour ne pas compter deux fois les mêmes sessions.
     */
    public static Result run(Path logsDir, RateConfig cfg, Prices prices, long before, ZoneId zone) throws IOException {
        List<Path> files = new ArrayList<>();
        try (Stream<Path> list = Files.list(logsDir)) {
            list.filter(p -> FILE.matcher(p.getFileName().toString()).matches()).forEach(files::add);
        }
        files.sort(Comparator.comparing((Path p) -> fileDate(p))
                .thenComparingInt(p -> Integer.parseInt(fileMatcher(p).group(2))));
        Path latest = logsDir.resolve("latest.log");
        if (Files.exists(latest)) files.add(latest);

        History tmp = new History(null);
        Tracker tracker = new Tracker(cfg, tmp, prices);
        tracker.quiet = true; // sinon des milliers de vieux drops remplissent drops_log.txt, à l'heure d'aujourd'hui
        long chat = 0, recognised = 0, from = Long.MAX_VALUE, to = 0;

        outer:
        for (Path f : files) {
            LocalDate day = f.equals(latest)
                    ? LocalDate.ofInstant(Files.getLastModifiedTime(f).toInstant(), zone)
                    : fileDate(f);
            List<String> lines = readLines(f);
            if (f.equals(latest)) day = adjustStartDay(lines, day);
            int prev = -1;
            for (String line : lines) {
                Matcher m = LINE.matcher(line);
                if (!m.matches()) continue;
                int secs = Integer.parseInt(m.group(1)) * 3600 + Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3));
                if (prev >= 0 && secs < prev - 3600) day = day.plusDays(1); // passage de minuit
                prev = secs;
                long t = day.atTime(LocalTime.ofSecondOfDay(secs)).atZone(zone).toInstant().toEpochMilli();
                if (t >= before) break outer;
                chat++;
                tracker.tick(t);
                if (tracker.onMessage(m.group(4), t) != null) {
                    recognised++;
                    from = Math.min(from, t);
                    to = Math.max(to, t);
                }
            }
        }
        tracker.closeAll();
        List<Session> sessions = tmp.all();
        for (Session s : sessions) s.imported = true;
        return new Result(sessions, files.size(), chat, recognised, from == Long.MAX_VALUE ? 0 : from, to);
    }

    /** latest.log peut avoir commencé la veille : on recule d'un jour par passage de minuit dans le fichier. */
    private static LocalDate adjustStartDay(List<String> lines, LocalDate lastDay) {
        int prev = -1, rollovers = 0;
        for (String line : lines) {
            Matcher m = LINE.matcher(line);
            if (!m.matches()) continue;
            int secs = Integer.parseInt(m.group(1)) * 3600 + Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3));
            if (prev >= 0 && secs < prev - 3600) rollovers++;
            prev = secs;
        }
        return lastDay.minusDays(rollovers);
    }

    private static Matcher fileMatcher(Path p) {
        Matcher m = FILE.matcher(p.getFileName().toString());
        if (!m.matches()) throw new IllegalArgumentException(p.toString());
        return m;
    }

    private static LocalDate fileDate(Path p) {
        return LocalDate.parse(fileMatcher(p).group(1));
    }

    private static List<String> readLines(Path f) throws IOException {
        try (InputStream raw = Files.newInputStream(f);
             InputStream in = f.toString().endsWith(".gz") ? new GZIPInputStream(raw) : raw;
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            List<String> out = new ArrayList<>();
            String l;
            while ((l = r.readLine()) != null) out.add(l);
            return out;
        }
    }

    /** Pour l'affichage. */
    public static String when(long epochMs, ZoneId zone) {
        return Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDateTime().toString().replace('T', ' ');
    }
}
