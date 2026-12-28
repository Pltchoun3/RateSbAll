package fr.rate.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Progression vers chaque dye, comme le dye addon : nombre obtenu, % de chance de l'avoir eu
 * depuis le dernier drop, barre de progression.
 * Kills Diana : Bestiary (lu en jeu) + ce que Rate a compté depuis. Kills slayer : boss comptés par Rate.
 */
public final class DyeTracking {
    private DyeTracking() {}

    /** Une ligne du HUD des dyes. */
    /**
     * @param rngProgress remplissage du RNG Meter vers ce dye (0..1), -1 si pas de meter
     * @param rngSelected le dye est l'objet visé par le meter
     * @param rngMult     multiplicateur de chance actuel donné par le meter (1 si non visé)
     * @param bossesLeft  boss restants avant le drop garanti, -1 si inconnu
     * @param perBoss     chance actuelle par boss (avec MF, Vincent et meter)
     */
    public record Row(DyeCalc.Dye dye, int color, long owned, double chance, double expectedDrops,
                      long kills, String sourceLabel, double rngProgress, boolean rngSelected, double rngMult,
                      long bossesLeft, double perBoss) {}

    /** Somme des compteurs de toutes les sessions (historique + en cours). */
    public static Map<String, Long> rateTotals(List<Session> sessions) {
        Map<String, Long> t = new HashMap<>();
        for (Session s : sessions) for (Map.Entry<String, Long> e : s.counters.entrySet()) t.merge(e.getKey(), e.getValue(), Long::sum);
        return t;
    }

    /** Comme {@link #rateTotals(List)}, plus les kills des sessions effacées (ils ont bien eu lieu). */
    public static Map<String, Long> rateTotals(List<Session> sessions, RateConfig cfg) {
        Map<String, Long> t = rateTotals(sessions);
        if (cfg.dyeKillOffset != null) for (Map.Entry<String, Long> e : cfg.dyeKillOffset.entrySet()) t.merge(e.getKey(), e.getValue(), Long::sum);
        if (cfg.dyeCounts != null) for (Map.Entry<String, Long> e : cfg.dyeCounts.entrySet()) t.merge(e.getKey(), e.getValue(), Long::sum);
        if (cfg.visitorVisits != null) for (Map.Entry<String, Long> e : Visitors.totals(cfg).entrySet()) t.merge(e.getKey(), e.getValue(), Math::max);
        return t;
    }

    /** Les kills gardés d'une session effacée de cette activité (« sven/tier:V »), sous leur nom normal. */
    public static Map<String, Long> ofActivity(Map<String, Long> totals, String activity) {
        Map<String, Long> t = new HashMap<>(totals);
        String p = activity + "/";
        for (Map.Entry<String, Long> e : totals.entrySet()) if (e.getKey().startsWith(p)) t.merge(e.getKey().substring(p.length()), e.getValue(), Long::sum);
        return t;
    }

    /** Kills effectifs : Bestiary + kills comptés par Rate depuis la lecture du Bestiary (sinon compteurs Rate). */
    public static Map<String, Long> effectiveKills(Map<String, Long> rate, RateConfig cfg) {
        Map<String, Long> out = new HashMap<>(rate);
        for (Map.Entry<String, Long> e : cfg.bestiaryKills.entrySet()) {
            String k = e.getKey();
            long since = Math.max(0, rate.getOrDefault(k, 0L) - cfg.bestiaryRateAtRead.getOrDefault(k, 0L));
            out.put(k, e.getValue() + since);
        }
        return out;
    }

    public static List<DyeCalc.Source> sources(DyeCalc.Dye d, RateConfig cfg) {
        if (!d.exclusiveSources()) return d.sources();
        return List.of(d.sources().get(cfg.dyeTierIndex(d.name(), d.sources().size())));
    }

    public static Row row(DyeCalc.Dye d, RateConfig cfg, Map<String, Long> kills, double mf, int sbYear) {
        double mult = DyeCalc.multiplier(d, mf, cfg.dyeLooting, cfg.dyeBonusPct(), cfg.vincentBoost(d.name(), sbYear));
        Map<String, Long> base = cfg.dyeBaseline.getOrDefault(d.name(), Map.of());
        RngMeter.State meter = cfg.rngMeters.get(d.activity());
        long req = RngMeter.required(d.name());
        boolean selected = RngMeter.isSelected(meter, d.name());
        double expected = 0;
        long total = 0;
        double perBoss = 0;
        List<DyeCalc.Source> src = sources(d, cfg);
        long all = 0;
        for (DyeCalc.Source s : d.sources()) all += Math.max(0, kills.getOrDefault(s.counterKey(), 0L) - base.getOrDefault(s.counterKey(), 0L));
        // slayer : tes anciens boss d'un autre tier avaient aussi leur chance ; le tier choisi sert au prochain boss
        for (DyeCalc.Source s : d.sources()) {
            long n = Math.max(0, kills.getOrDefault(s.counterKey(), 0L) - base.getOrDefault(s.counterKey(), 0L));
            double rngAvg = 1;
            if (selected && n > 0 && meter.stored >= 0) {
                // meter moyen sur ces kills : il est monté d'environ n × XP/boss jusqu'à sa valeur actuelle
                long startXp = Math.max(0, meter.stored - all * Math.max(0, meter.xpPerBoss));
                rngAvg = RngMeter.multiplier((startXp + meter.stored) / 2, req);
            }
            expected += n * Math.min(1.0, mult * DyeCalc.bloom(s) * rngAvg / s.oneIn());
            total += n;
            if (src.contains(s)) perBoss = Math.max(perBoss, Math.min(1.0, mult * DyeCalc.bloom(s) * RngMeter.multiplier(meter, d.name()) / s.oneIn()));
        }
        String label = d.exclusiveSources() ? src.get(0).label() : "";
        double progress = req > 0 && meter != null ? RngMeter.progress(meter, d.name()) : -1;
        return new Row(d, d.color(), cfg.dyeOwned.getOrDefault(d.name(), 0L), 1 - Math.exp(-expected), expected, total, label,
                progress, selected, RngMeter.multiplier(meter, d.name()), RngMeter.bossesLeft(meter, d.name()), perBoss);
    }

    /** À appeler quand un dye est drop : +1 obtenu, et la progression repart de zéro. */
    public static void onDyeDropped(String dyeName, RateConfig cfg, Map<String, Long> killsNow) {
        DyeCalc.Dye d = DyeCalc.byName(dyeName);
        if (d == null) return;
        cfg.dyeOwned.merge(d.name(), 1L, Long::sum);
        Map<String, Long> snap = new LinkedHashMap<>();
        for (DyeCalc.Source s : d.sources()) snap.put(s.counterKey(), killsNow.getOrDefault(s.counterKey(), 0L));
        cfg.dyeBaseline.put(d.name(), snap);
    }

    /** Rien de lu pour l'instant alors que le jeu a le total : le menu à ouvrir, ou null. */
    public static String toOpen(DyeCalc.Dye d, RateConfig cfg) {
        if (d.count() == DyeCalc.Count.BESTIARY) {
            for (DyeCalc.Source s : d.sources()) if (cfg.bestiaryKills.containsKey(s.counterKey())) return null;
            return "Bestiary";
        }
        return d.name().equals("Brass Dye") && cfg.visitorVisits.isEmpty() ? "Visitor's Logbook" : null;
    }

    /** Dyes déjà obtenues d'après le fichier du mod DyeAddons. */
    public static void importOwned(com.google.gson.JsonObject data, RateConfig cfg) {
        if (!data.has("players")) return;
        Map<String, Long> got = new HashMap<>();
        for (var player : data.getAsJsonObject("players").entrySet()) {
            var profiles = player.getValue().getAsJsonObject().getAsJsonObject("profiles");
            if (profiles == null) continue;
            for (var profile : profiles.entrySet()) {
                var dyes = profile.getValue().getAsJsonObject().getAsJsonObject("dyeData");
                if (dyes == null) continue;
                for (var e : dyes.entrySet()) {
                    var n = e.getValue().getAsJsonObject().get("dropped");
                    if (n != null && n.getAsLong() > 0) got.merge(e.getKey() + " Dye", n.getAsLong(), Long::sum);
                }
            }
        }
        for (Map.Entry<String, Long> e : got.entrySet()) if (DyeCalc.byName(e.getKey()) != null) cfg.dyeOwned.merge(e.getKey(), e.getValue(), Math::max);
    }

    // ------------------------------------------------------------------ lecture du Bestiary

    private static final Pattern KILLS = Pattern.compile("(?i)\\bkills\\b[^\\d]*([\\d,]+)");
    private static final Pattern ROMAN_TIER = Pattern.compile("\\s+[IVXLC]+$");
    /** Noms du Bestiary -> clés Rate quand ils diffèrent. */
    private static final Map<String, String> ALIASES = Map.of("Siamese Lynx", "Siamese Lynxes");

    /**
     * Lit un objet d'un menu du jeu : si c'est un mob qui donne une dye, avec une ligne "Kills: N" dans sa description,
     * renvoie {"mob:Nom", N}. Sinon null.
     */
    public static Map.Entry<String, Long> parseBestiaryItem(String name, List<String> lore) {
        String n = ROMAN_TIER.matcher(Tracker.clean(name)).replaceAll("").trim();
        n = ALIASES.getOrDefault(n, n);
        boolean known = false;
        for (DyeCalc.Dye d : DyeCalc.dyes()) {
            if (d.exclusiveSources()) continue;
            for (DyeCalc.Source s : d.sources()) if (s.counterKey().equals("mob:" + n)) known = true;
        }
        if (!known) return null;
        for (String line : lore) {
            Matcher m = KILLS.matcher(Tracker.clean(line));
            if (m.find()) return Map.entry("mob:" + n, Long.parseLong(m.group(1).replace(",", "")));
        }
        return null;
    }

    /** Enregistre une lecture du Bestiary. @return true si quelque chose a changé. */
    public static boolean recordBestiary(Map<String, Long> read, Map<String, Long> rateNow, RateConfig cfg, long now) {
        if (read.isEmpty()) return false;
        boolean changed = false;
        for (Map.Entry<String, Long> e : read.entrySet()) {
            Long old = cfg.bestiaryKills.get(e.getKey());
            // même nom sur deux îles (Enderman, Skeleton, Blaze) : on garde la famille la plus tuée
            if (old != null && old > e.getValue() && !"diana".equals(home(e.getKey()))) continue;
            cfg.bestiaryKills.put(e.getKey(), e.getValue());
            if (!e.getValue().equals(old)) changed = true;
            cfg.bestiaryRateAtRead.put(e.getKey(), rateNow.getOrDefault(e.getKey(), 0L));
        }
        cfg.bestiaryReadAt = now;
        return changed;
    }

    private static String home(String key) {
        for (DyeCalc.Dye d : DyeCalc.dyes()) for (DyeCalc.Source s : d.sources()) if (s.counterKey().equals(key)) return d.activity();
        return null;
    }

    /** Dyes suivis dans le HUD, dans l'ordre choisi. */
    public static List<DyeCalc.Dye> hudDyes(RateConfig cfg) {
        List<DyeCalc.Dye> out = new ArrayList<>();
        for (String n : cfg.dyeHudList) {
            DyeCalc.Dye d = DyeCalc.byName(n);
            if (d != null) out.add(d);
        }
        return out;
    }
}
