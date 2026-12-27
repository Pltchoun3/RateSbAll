package fr.rate.core;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Visiteurs du Garden, pour la Brass Dye : la dye peut être dans l'offre de chaque visite, que tu l'acceptes ou non.
 * Le jeu écrit « Times Visited: 12 » dans le menu du visiteur et dans le Visitor's Logbook : on garde ce total par visiteur,
 * donc rien n'est compté deux fois et les visites d'avant Rate comptent aussi.
 */
public final class Visitors {
    private Visitors() {}

    public static final String KEY = "visitor:", VINCENT = KEY + "VINCENT";

    /** @param rarity UNCOMMON, RARE… */
    public record Visit(String name, String rarity, long visits) {}

    private static final Pattern VISITED = Pattern.compile("Times Visited: ([\\d,.]+)");
    private static final Pattern RARITY = Pattern.compile("\\b(UNCOMMON|RARE|LEGENDARY|MYTHIC|SPECIAL)\\b");
    private static Map<String, String> known;

    public static boolean isLogbook(String title) {
        return Tracker.clean(title).contains("Visitor's Logbook");
    }

    /** Objet d'un menu qui décrit un visiteur, ou null. */
    public static Visit parse(String name, List<String> lore) {
        String n = Tracker.clean(name), rarity = null;
        long visits = -1;
        for (String l : lore) {
            String c = Tracker.clean(l);
            Matcher m = VISITED.matcher(c);
            if (m.find()) visits = Long.parseLong(m.group(1).replaceAll("[,.]", ""));
            m = RARITY.matcher(c);
            if (rarity == null && m.find()) rarity = m.group(1);
        }
        if (visits < 0 || n.isEmpty()) return null;
        if (rarity == null) rarity = known().get(n.toLowerCase(Locale.ROOT).replace("'", "").replace(' ', '_'));
        return rarity == null ? null : new Visit(n, rarity, visits);
    }

    /** @return true si ce visiteur est venu plus souvent que ce qu'on savait */
    public static boolean record(Visit v, RateConfig cfg) {
        cfg.visitorRarity.put(v.name(), v.rarity());
        Long old = cfg.visitorVisits.get(v.name());
        if (old != null && old >= v.visits()) return false;
        cfg.visitorVisits.put(v.name(), v.visits());
        return true;
    }

    /** Visites par rareté, plus celles de Vincent (il peut aussi donner la Wild Strawberry Dye). */
    public static Map<String, Long> totals(RateConfig cfg) {
        Map<String, Long> out = new HashMap<>();
        for (Map.Entry<String, Long> e : cfg.visitorVisits.entrySet()) {
            out.merge(KEY + cfg.visitorRarity.getOrDefault(e.getKey(), "UNCOMMON"), e.getValue(), Long::sum);
            if (e.getKey().equals("Vincent")) out.merge(VINCENT, e.getValue(), Long::sum);
        }
        return out;
    }

    private static synchronized Map<String, String> known() {
        if (known == null) {
            known = new HashMap<>();
            try (Reader r = new InputStreamReader(Visitors.class.getResourceAsStream("/rate_visitors.json"), StandardCharsets.UTF_8)) {
                known.putAll(new Gson().fromJson(r, new com.google.gson.reflect.TypeToken<Map<String, String>>() {}.getType()));
            } catch (Exception e) {
                System.err.println("[Rate] rate_visitors.json illisible : " + e);
            }
        }
        return known;
    }
}
