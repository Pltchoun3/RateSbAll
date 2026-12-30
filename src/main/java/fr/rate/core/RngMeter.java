package fr.rate.core;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * RNG Meter des slayers, suivi sans ouvrir le menu :
 * <ul>
 *   <li>« RNG Meter - 1,334,550 Stored XP » après chaque boss → XP stockée (et XP gagnée par boss) ;</li>
 *   <li>« You set your Sven Packmaster RNG Meter to drop Celeste Dye! » → objet visé ;</li>
 *   <li>« You reset your selected drop for your Sven Packmaster RNG Meter! » → plus d'objet visé.</li>
 * </ul>
 * Formule (wiki) : chance = base × (1 + min(2 × XP stockée / XP requise, 2)), garanti à 100 %.
 */
public final class RngMeter {
    private RngMeter() {}

    /** État du meter d'un slayer (enregistré dans la config). */
    public static class State {
        public long stored = -1;
        public String selected;
        public long xpPerBoss;
        public long updated;
    }

    /** XP requise pour les objets connus (wiki, page RNG Meter). */
    public static final Map<String, Long> REQUIRED = new LinkedHashMap<>(Map.of(
            "Matcha Dye", 25_000_000L,
            "Brick Red Dye", 25_000_000L,
            "Celeste Dye", 25_000_000L,
            "Byzantium Dye", 25_000_000L,
            "Flame Dye", 25_000_000L,
            "Sangria Dye", 500_000L));

    private static final Map<String, String> BOSS = Map.of(
            "Revenant Horror", "revenant", "Tarantula Broodfather", "tarantula", "Sven Packmaster", "sven",
            "Voidgloom Seraph", "voidgloom", "Inferno Demonlord", "inferno", "Riftstalker Bloodfiend", "riftstalker");

    private static final Pattern STORED = Pattern.compile("^RNG Meter - ([\\d,]+) Stored XP");
    private static final Pattern SET = Pattern.compile("^You set your (.+?) RNG Meter to drop (.+?)!$");
    private static final Pattern RESET = Pattern.compile("^You reset your selected drop for your (.+?) RNG Meter!$");

    /**
     * @param recentSlayer activité slayer de la session la plus récente (pour « Stored XP », qui ne nomme pas le boss)
     * @return description pour /rate debug, ou null si le message n'est pas un message du meter
     */
    public static String onMessage(String msg, String recentSlayer, RateConfig cfg, long now) {
        Matcher m = STORED.matcher(msg);
        if (m.find()) {
            if (recentSlayer == null) return null;
            State s = state(cfg, recentSlayer);
            if (now < s.updated) return null; // import d'anciens logs : l'état en jeu est plus récent
            long v = Long.parseLong(m.group(1).replace(",", ""));
            long delta = v - s.stored;
            if (s.stored >= 0 && delta > 0 && delta < 200_000) s.xpPerBoss = delta;
            s.stored = v;
            s.updated = now;
            return "RNG Meter " + recentSlayer + " : " + v + " XP";
        }
        m = SET.matcher(msg);
        if (m.find() && BOSS.containsKey(m.group(1))) {
            State s = state(cfg, BOSS.get(m.group(1)));
            if (now < s.updated) return null;
            s.selected = m.group(2);
            s.updated = now;
            return "RNG Meter " + m.group(1) + " → " + s.selected;
        }
        m = RESET.matcher(msg);
        if (m.find() && BOSS.containsKey(m.group(1))) {
            State s = state(cfg, BOSS.get(m.group(1)));
            if (now < s.updated) return null;
            s.selected = null;
            s.updated = now;
            return "RNG Meter " + m.group(1) + Lang.t(" : aucun objet visé");
        }
        return null;
    }

    private static final Pattern MENU = Pattern.compile("^(.+?) RNG Meter$");

    /**
     * Objet visé lu dans un menu du jeu : le menu « Revenant Horror RNG Meter » (l'objet marqué SELECTED), ou l'objet du RNG Meter
     * dans le menu « Slayer » (« Selected Drop » puis son nom). Sert quand le choix a été fait avant Rate, donc jamais vu dans le chat.
     *
     * @return true si l'objet visé a changé
     */
    public static boolean fromMenu(String title, String item, java.util.List<String> lore, RateConfig cfg, long now) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        for (String l : lore) lines.add(Tracker.clean(l).trim());
        String boss = null, drop = null;
        Matcher m = MENU.matcher(Tracker.clean(title).trim());
        if (m.find() && BOSS.containsKey(m.group(1))) {
            if (!lines.contains("SELECTED")) return false;
            boss = m.group(1);
            drop = Tracker.clean(item).trim();
        } else if (!lines.isEmpty() && BOSS.containsKey(lines.get(0))) {
            int i = lines.indexOf("Selected Drop");
            if (i < 0 || i + 1 >= lines.size() || lines.get(i + 1).isEmpty()) return false;
            boss = lines.get(0);
            drop = lines.get(i + 1);
        }
        if (boss == null || drop.isEmpty()) return false;
        State s = state(cfg, BOSS.get(boss));
        if (drop.equals(s.selected)) return false;
        s.selected = drop;
        s.updated = now;
        return true;
    }

    public static State state(RateConfig cfg, String activity) {
        return cfg.rngMeters.computeIfAbsent(activity, k -> new State());
    }

    /** XP requise pour cet objet, ou 0 si inconnue. */
    public static long required(String item) {
        return REQUIRED.getOrDefault(item, 0L);
    }

    /** Remplissage du meter pour cet objet (0..1+), ou -1 si inconnu. */
    public static double progress(State s, String item) {
        long req = required(item);
        if (s == null || s.stored < 0 || req <= 0) return -1;
        return (double) s.stored / req;
    }

    /** Multiplicateur de chance que le meter donne à cet objet, avec stored XP donnée. */
    public static double multiplier(long stored, long required) {
        if (required <= 0 || stored < 0) return 1;
        return 1 + Math.min(2.0 * stored / required, 2);
    }

    /** Multiplicateur actuel : seulement si cet objet est celui visé. */
    public static double multiplier(State s, String item) {
        if (s == null || s.selected == null || !s.selected.equalsIgnoreCase(item)) return 1;
        return multiplier(s.stored, required(item));
    }

    public static boolean isSelected(State s, String item) {
        return s != null && s.selected != null && s.selected.equalsIgnoreCase(item);
    }

    /** Boss restants avant le drop garanti (si l'objet est visé), ou -1 si inconnu. */
    public static long bossesLeft(State s, String item) {
        long req = required(item);
        if (s == null || s.stored < 0 || req <= 0 || s.xpPerBoss <= 0) return -1;
        return Math.max(0, (long) Math.ceil((double) (req - s.stored) / s.xpPerBoss));
    }
}
