package fr.rate.core;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Les 3 dyes que Vincent booste cette année SkyBlock (deux en ×2, une en ×3), trouvées sans rien ouvrir : lues sur la page
 * « Vincent/Events » du Hypixel SkyBlock Wiki. Son menu en jeu, s'il est ouvert, passe avant.
 */
public final class Vincent {
    private Vincent() {}

    private static final Pattern ROW = Pattern.compile("(?s)<tr[^>]*>(.*?)</tr>"), DYE = Pattern.compile("(?:/w/|[\">]|representing )([A-Z][A-Za-z']*(?:[ _][A-Z][A-Za-z']*)*)[ _]Dye\\b"),
            YEAR = Pattern.compile("^\\s*(\\d{3,4})\\b"), LORE = Pattern.compile("This dye is\\s*(\\d+)x as common during SkyBlock Year\\s*(\\d+)");
    /** Page pas encore à jour : on réessaie plus tard, sans insister. */
    private static final long RETRY_MS = 60 * 60_000L;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();
    private static volatile long askedAt;

    /** Boosts d'une année dans la page du wiki, ou null si la ligne manque. */
    public static Map<String, Integer> parse(String html, int year) {
        Matcher r = ROW.matcher(html);
        while (r.find()) {
            Matcher y = YEAR.matcher(r.group(1).replaceAll("<[^>]*>", " "));
            if (!y.find() || Integer.parseInt(y.group(1)) != year) continue;
            LinkedHashMap<String, Integer> out = new LinkedHashMap<>();
            Matcher d = DYE.matcher(r.group(1));
            while (d.find()) out.putIfAbsent(d.group(1).replace('_', ' ') + " Dye", 2);
            if (out.size() != 3) return null;
            String last = null;
            for (String n : out.keySet()) last = n;
            out.put(last, 3); // la troisième colonne est celle du ×3
            return out;
        }
        return null;
    }

    /** Une dye du menu de Vincent : {boost, année}, ou null. */
    public static int[] item(List<String> lore) {
        Matcher m = LORE.matcher(Tracker.clean(String.join(" ", lore)));
        return m.find() ? new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))} : null;
    }

    /** Boosts lus dans le menu de Vincent. @return true si quelque chose a changé */
    public static boolean fromGame(RateConfig cfg, Map<String, Integer> boosts, int year) {
        if (boosts.isEmpty()) return false;
        if (cfg.vincentYear == year && cfg.vincentBoosts.equals(boosts)) {
            cfg.vincentSource = "GAME";
            return false;
        }
        set(cfg, boosts, year, "GAME");
        return true;
    }

    private static void set(RateConfig cfg, Map<String, Integer> boosts, int year, String source) {
        cfg.vincentBoosts = new LinkedHashMap<>(boosts);
        cfg.vincentYear = year;
        cfg.vincentSource = source;
    }

    /** Faut-il chercher les boosts de cette année ? */
    static boolean missing(RateConfig cfg, int year) {
        return cfg.vincentYear != year || cfg.vincentSource == null || cfg.vincentSource.isEmpty();
    }

    /** Appelé régulièrement : ne demande la page qu'une fois par année SkyBlock (ou toutes les heures tant qu'elle n'est pas à jour). */
    public static void refresh(RateConfig cfg, long now, Runnable changed) {
        int year = Mayors.currentYear(now);
        if (!missing(cfg, year) || now - askedAt < RETRY_MS) return;
        askedAt = now;
        String url = "https://hypixelskyblock.minecraft.wiki/w/Vincent/Events/" + year / 100 + "00s";
        HTTP.sendAsync(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).header("User-Agent", "Rate-mod (github.com/Pltchoun3/RateSbAll)").GET().build(),
                HttpResponse.BodyHandlers.ofString()).thenAccept(r -> {
            Map<String, Integer> b = r.statusCode() == 200 ? parse(r.body(), year) : null;
            if (b == null || !missing(cfg, year)) return;
            set(cfg, b, year, "WIKI");
            changed.run();
        }).exceptionally(e -> null);
    }
}
