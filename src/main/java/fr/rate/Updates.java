package fr.rate;

import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Version installée et dernière version publiée sur GitHub (demandée une fois par heure, rien n'est téléchargé). */
final class Updates {
    private static final String API = "https://api.github.com/repos/Pltchoun3/RateSbAll/releases/latest";
    private static long lastCheck;
    private static String installed;
    /** null tant que GitHub n'a pas répondu. */
    static volatile String latest;

    private Updates() {}

    static String installed() {
        if (installed == null) {
            try {
                installed = FabricLoader.getInstance().getModContainer("rate").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
            } catch (RuntimeException e) {
                installed = "?";
            }
        }
        return installed;
    }

    static void check(long now) {
        if (now - lastCheck < 3_600_000L) return;
        lastCheck = now;
        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build()
                .sendAsync(HttpRequest.newBuilder(URI.create(API)).timeout(Duration.ofSeconds(20)).header("User-Agent", "Rate-mod").GET().build(),
                        HttpResponse.BodyHandlers.ofString())
                .thenAccept(r -> {
                    if (r.statusCode() == 200) latest = JsonParser.parseString(r.body()).getAsJsonObject().get("tag_name").getAsString().replaceFirst("^v", "");
                }).exceptionally(e -> null);
    }

    /** En arrivant sur Hypixel : nouvelle demande si la dernière a plus de 5 minutes. */
    static void recheck(long now) {
        if (now - lastCheck < 300_000L) return;
        lastCheck = 0;
        check(now);
    }

    static boolean outdated() {
        return latest != null && compare(installed(), latest) < 0;
    }

    /** « 1.9.0 » est avant « 1.10.0 ». */
    static int compare(String a, String b) {
        String[] x = a.split("[^0-9]+"), y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0, q = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }

    /** « 1.6.0 », ou « 1.6.0 ➜ 1.7.0 » en rouge et vert. */
    static String label() {
        return outdated() ? "§c" + installed() + " §e➜ §a" + latest : (latest == null ? "§7" : "§a") + installed();
    }
}
