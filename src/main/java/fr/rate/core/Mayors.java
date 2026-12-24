package fr.rate.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Maire et ministre actuels, via l'API publique Hypixel (sans clé).
 * Chaque mandat vu est ajouté à config/rate/mayors.json pour garder un historique.
 */
public class Mayors {
    private static final String URL = "https://api.hypixel.net/v2/resources/skyblock/election";
    private static final long REFRESH_MS = 10 * 60_000L;

    public static class Term {
        public String mayor;
        public String minister;
        public int year;
        public List<String> perks = new ArrayList<>();
        public long firstSeen;
        public long lastSeen;

        /** Libellé utilisé pour grouper les stats : "Diana + Aatrox". */
        public String label() {
            return minister == null || minister.isEmpty() ? mayor : mayor + " + " + minister;
        }
    }

    /** Calendrier SkyBlock : début de l'année 1 et durée d'une année (124 h réelles). */
    static final long SB_EPOCH = 1560275700000L;
    static final long SB_YEAR = 446_400_000L;
    /** Le nouveau maire prend ses fonctions le 27 Late Spring (88 jours SkyBlock de 20 min après le début de l'année). */
    static final long TERM_OFFSET = 88L * 20 * 60_000;

    /** Année SkyBlock en cours à l'instant donné. */
    public static int currentYear(long now) {
        return (int) ((now - SB_EPOCH) / SB_YEAR) + 1;
    }

    /** Début (heure réelle) du mandat issu de l'élection de l'année {@code electionYear}. */
    public static long termStart(int electionYear) {
        return SB_EPOCH + electionYear * SB_YEAR + TERM_OFFSET;
    }

    /** Donne le maire actuel aux sessions importées qui ont commencé pendant son mandat. */
    public void tagImported(java.util.List<Session> sessions) {
        Term t = current;
        if (t == null || t.year <= 0) return;
        long start = termStart(t.year), end = start + SB_YEAR;
        for (Session s : sessions) {
            if (s.mayor == null && s.start >= start && s.start < end) s.setMayor(t);
        }
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final Path file;
    private final List<Term> history = new ArrayList<>();
    private volatile Term current;
    private volatile long lastFetch;
    private volatile boolean fetching;

    public Mayors(Path file) {
        this.file = file;
        try {
            if (Files.exists(file)) {
                List<Term> list = RateConfig.GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8),
                        new TypeToken<List<Term>>() {}.getType());
                if (list != null) history.addAll(list);
            }
        } catch (Exception e) {
            System.err.println("[Rate] mayors.json illisible : " + e);
        }
    }

    public Term current() {
        return current;
    }

    public synchronized List<Term> history() {
        return new ArrayList<>(history);
    }

    public void refreshIfNeeded(long now) {
        if (fetching || now - lastFetch < REFRESH_MS) return;
        fetching = true;
        lastFetch = now;
        HttpRequest req = HttpRequest.newBuilder(URI.create(URL)).timeout(Duration.ofSeconds(20)).GET().build();
        http.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                .thenAccept(resp -> {
                    if (resp.statusCode() == 200) update(parse(resp.body()), System.currentTimeMillis());
                })
                .whenComplete((v, err) -> fetching = false);
    }

    /** Lecture défensive : la structure interne n'est pas documentée officiellement. */
    static Term parse(String body) {
        JsonObject root = JsonParser.parseString(body).getAsJsonObject();
        JsonObject m = obj(root, "mayor");
        if (m == null) return null;
        Term t = new Term();
        t.mayor = str(m, "name");
        JsonObject election = obj(m, "election");
        if (election != null && election.has("year")) t.year = election.get("year").getAsInt();
        JsonArray perks = m.has("perks") && m.get("perks").isJsonArray() ? m.getAsJsonArray("perks") : new JsonArray();
        for (JsonElement p : perks) {
            String n = p.isJsonObject() ? str(p.getAsJsonObject(), "name") : null;
            if (n != null) t.perks.add(n);
        }
        JsonObject minister = obj(m, "minister");
        if (minister != null) {
            t.minister = str(minister, "name");
            JsonObject perk = obj(minister, "perk");
            if (perk != null && str(perk, "name") != null) t.perks.add(str(perk, "name") + Lang.t(" (ministre)"));
        }
        return t.mayor == null ? null : t;
    }

    synchronized void update(Term t, long now) {
        if (t == null) return;
        current = t;
        Term last = history.isEmpty() ? null : history.get(history.size() - 1);
        if (last != null && last.label().equals(t.label()) && last.year == t.year) {
            last.lastSeen = now;
            last.perks = t.perks;
        } else {
            t.firstSeen = now;
            t.lastSeen = now;
            history.add(t);
        }
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, RateConfig.GSON.toJson(history), StandardCharsets.UTF_8);
        } catch (Exception e) {
            System.err.println("[Rate] Impossible d'enregistrer mayors.json : " + e);
        }
    }

    private static JsonObject obj(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonObject() ? o.getAsJsonObject(k) : null;
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : null;
    }
}
