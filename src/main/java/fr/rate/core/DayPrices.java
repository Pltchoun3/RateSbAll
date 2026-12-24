package fr.rate.core;

import com.google.gson.Gson;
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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Prix du Bazaar d'il y a un jour (médiane de 36 h à 12 h avant), pour que le calculateur de minions ne suive pas
 * un pic du moment. Source : SkyCofl (sky.coflnet.com), les données de skyblock.bz.
 * Un objet à la fois, moins d'une demande par seconde, et chaque réponse est gardée une journée sur le disque.
 */
public final class DayPrices {
    public static final String SITE = "https://sky.coflnet.com";
    private static final long FRESH = 22 * 3_600_000L, KEEP = 72 * 3_600_000L;

    /** {@code offer} = ordre de vente, {@code insta} = vente immédiate, {@code at} = moment de la lecture ; 0 = pas de données. */
    public static final class Day {
        double offer, insta;
        long at;
    }

    private final Map<String, Day> days = new ConcurrentHashMap<>();
    private final Path file;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private volatile boolean running;
    private volatile int left, version;
    private volatile long retryAt;

    public DayPrices(Path file) {
        this.file = file;
        if (file == null || !Files.exists(file)) return;
        try {
            Map<String, Day> m = new Gson().fromJson(Files.readString(file, StandardCharsets.UTF_8), new TypeToken<Map<String, Day>>() {}.getType());
            if (m != null) m.forEach((k, v) -> {
                if (v != null) days.put(k, v);
            });
        } catch (Exception e) {
            System.err.println("[Rate] Prix de la veille illisibles : " + e);
        }
    }

    private Day get(String id) {
        Day d = days.get(id);
        return d == null || System.currentTimeMillis() - d.at > KEEP ? null : d;
    }

    /** Ordre de vente d'hier, -1 si inconnu. */
    public double offer(String id) {
        Day d = get(id);
        return d == null || d.offer <= 0 ? -1 : d.offer;
    }

    /** Vente immédiate d'hier, -1 si inconnue. */
    public double insta(String id) {
        Day d = get(id);
        return d == null || d.insta <= 0 ? -1 : d.insta;
    }

    /** Objets encore à lire. */
    public int left() {
        return running ? left : 0;
    }

    /** Change tous les 20 objets lus et à la fin : le classement se recalcule sans clignoter à chaque objet. */
    public int version() {
        return version;
    }

    /** Lit en arrière-plan les prix qui manquent ou qui datent de plus d'un jour. */
    public synchronized void want(Collection<String> ids) {
        long now = System.currentTimeMillis();
        if (running || now < retryAt) return;
        List<String> todo = new ArrayList<>();
        for (String id : new LinkedHashSet<>(ids)) {
            Day d = days.get(id);
            if (d == null || now - d.at > FRESH) todo.add(id);
        }
        if (todo.isEmpty()) return;
        running = true;
        left = todo.size();
        Thread t = new Thread(() -> load(todo), "Rate-day-prices");
        t.setDaemon(true);
        t.start();
    }

    private void load(List<String> todo) {
        int errors = 0, n = 0;
        try {
            for (String id : todo) {
                Instant end = Instant.now().minus(12, ChronoUnit.HOURS).truncatedTo(ChronoUnit.HOURS);
                String url = SITE + "/api/bazaar/" + id + "/history?start=" + end.minus(24, ChronoUnit.HOURS) + "&end=" + end;
                try {
                    HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20))
                            .header("User-Agent", "Rate-mod").GET().build(), HttpResponse.BodyHandlers.ofString());
                    if (r.statusCode() == 429) { // trop de demandes : on s'arrête, la suite plus tard
                        retryAt = System.currentTimeMillis() + 5 * 60_000L;
                        break;
                    }
                    if (r.statusCode() == 200) {
                        days.put(id, parse(r.body(), System.currentTimeMillis()));
                        errors = 0;
                    } else if (++errors >= 5) {
                        retryAt = System.currentTimeMillis() + 10 * 60_000L;
                        break;
                    }
                } catch (java.io.IOException | RuntimeException e) {
                    if (++errors >= 5) {
                        retryAt = System.currentTimeMillis() + 10 * 60_000L;
                        break;
                    }
                }
                left--;
                if (++n % 20 == 0) {
                    version++;
                    save();
                }
                Thread.sleep(1100);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            save();
            version++;
            running = false;
        }
    }

    /** Médiane des prix de la réponse : « buy » = acheter tout de suite, donc l'ordre de vente le moins cher. */
    static Day parse(String json, long now) {
        Day d = new Day();
        d.at = now;
        List<Double> offer = new ArrayList<>(), insta = new ArrayList<>();
        JsonArray list = JsonParser.parseString(json).getAsJsonArray();
        for (JsonElement e : list) {
            JsonObject o = e.getAsJsonObject();
            add(offer, o, "buy");
            add(insta, o, "sell");
        }
        d.offer = median(offer);
        d.insta = median(insta);
        return d;
    }

    private static void add(List<Double> to, JsonObject o, String key) {
        if (o.has(key) && !o.get(key).isJsonNull() && o.get(key).getAsDouble() > 0) to.add(o.get(key).getAsDouble());
    }

    private static double median(List<Double> v) {
        if (v.isEmpty()) return 0;
        java.util.Collections.sort(v);
        int n = v.size();
        return n % 2 == 1 ? v.get(n / 2) : (v.get(n / 2 - 1) + v.get(n / 2)) / 2;
    }

    private synchronized void save() {
        if (file == null) return;
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, new Gson().toJson(days), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            System.err.println("[Rate] Prix de la veille non enregistrés : " + e);
        }
    }
}
