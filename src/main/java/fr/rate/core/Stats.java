package fr.rate.core;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/** Calculs de taux et formatage, partagés entre le HUD, l'écran et l'export. */
public final class Stats {
    private Stats() {}

    public record Metric(String label, ToDoubleFunction<Session> fn, boolean percent) {}

    public static double perHour(Session s, String key) {
        return s.get(key) / s.hours();
    }

    /** Profit net : pièces + valeur des drops − coûts (shurikens, quêtes de slayer). */
    public static double profit(Session s, Prices prices) {
        return grossProfit(s, prices) - Costs.of(s, prices.config(), prices).total();
    }

    public static double grossProfit(Session s, Prices prices) {
        // drops estimés aux prix actuels (si chargés), sinon à la valeur notée à la fin de la session
        return s.coins + (!s.closed || prices.loaded() ? prices.value(s.drops) + BaitCraft.bonus(s.drops, prices) : s.dropValue);
    }

    public static double profitPerHour(Session s, Prices prices) {
        return profit(s, prices) / s.hours();
    }

    /** Métriques disponibles pour les graphiques d'une activité. */
    public static List<Metric> metrics(RateConfig.Activity a, Prices prices) {
        return metrics(a, prices, null);
    }

    /** Idem, en ne gardant que les tiers présents dans les sessions données (toutes si null). */
    public static List<Metric> metrics(RateConfig.Activity a, Prices prices, List<Session> sessions) {
        List<Metric> out = new ArrayList<>();
        out.add(new Metric(pretty(a.rateBase) + "/h", s -> perHour(s, a.rateBase), false));
        out.add(new Metric("Profit/h", s -> profitPerHour(s, prices), false));
        for (String k : a.hudKeys) {
            if (k.equals(a.rateBase)) continue;
            out.add(new Metric(pretty(k) + "/h", s -> perHour(s, k), false));
        }
        List<String> tiers = new ArrayList<>(tierKeys(a));
        if (sessions != null) {
            for (Session s : sessions) for (String k : s.counters.keySet()) if (k.startsWith("tier:") && !tiers.contains(k)) tiers.add(k);
            tiers.removeIf(k -> sessions.stream().noneMatch(s -> s.get(k) > 0));
            tiers.sort(java.util.Comparator.comparingInt(k -> java.util.List.of("tier:I","tier:II","tier:III","tier:IV","tier:V").indexOf(k)));
        }
        if (tiers.size() <= 1) tiers.clear(); // un seul tier : la courbe "Bosses/h" suffit
        for (String tierKey : tiers) {
            out.add(new Metric(pretty(tierKey) + "/h", s -> perHour(s, tierKey), false));
        }
        if ("fishing".equals(a.group)) {
            out.add(new Metric(Lang.t("Lancers/SC"), Stats::castsPerCatch, false));
            out.add(new Metric("Double hook %", Stats::doubleHookPct, true));
        }
        for (RateConfig.Ratio r : a.ratios) {
            out.add(new Metric(r.label + " %", s -> {
                long den = s.get(r.den);
                return den == 0 ? 0 : 100.0 * s.get(r.num) / den;
            }, true));
        }
        return out;
    }

    private static List<String> tierKeys(RateConfig.Activity a) {
        List<String> keys = new ArrayList<>();
        for (String t : new String[]{"I", "II", "III", "IV", "V"}) {
            if (a.tierXp.containsValue(t)) keys.add("tier:" + t);
        }
        return keys;
    }

    /** "mob:Minos Inquisitor" -> "Minos Inquisitor", "burrows" -> "Burrows". */
    private static final Map<String, String> LABELS = Map.ofEntries(Map.entry("spawned", "Sea creatures"), Map.entry("casts", "Lancers"),
            Map.entry("doubleHooks", "Double hooks"), Map.entry("catches", "Captures"), Map.entry("lootShare", "Loot share"), Map.entry("cocooned", "Cocooned"),
            Map.entry("mined", "Minerais"), Map.entry("shafts", "Mineshafts"), Map.entry("chests", "Coffres"), Map.entry("nucleus", "Nucleus"));

    public static String pretty(String key) {
        if (LABELS.containsKey(key)) return Lang.t(LABELS.get(key));
        if (key.startsWith("shaft:")) return Shafts.type(key.substring(6)).name();
        if (key.startsWith("corpse:")) return key.charAt(7) + key.substring(8).toLowerCase(Locale.ROOT);
        if (key.startsWith("tier:")) return "Tier " + key.substring(5);
        int i = key.indexOf(':');
        String s = i >= 0 ? key.substring(i + 1) : key;
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Taux en %, avec assez de chiffres pour rester lisible : « 33.3% », « 9.5% », « 0.56% », « 0.0012% ». */
    public static String pct(long num, long den) {
        return num <= 0 || den <= 0 ? "—" : pct(100.0 * num / den);
    }

    public static String pct(double p) {
        int digits = p >= 100 ? 0 : p >= 1 ? 1 : (int) Math.min(8, 1 - Math.floor(Math.log10(p)));
        String t = String.format(Locale.ROOT, "%." + digits + "f", p);
        return (t.contains(".") ? t.replaceFirst("0+$", "").replaceFirst("\\.$", "") : t) + "%";
    }

    public static String fmt(double v) {
        double a = Math.abs(v);
        if (a >= 1e9) return trim(v / 1e9) + "B";
        if (a >= 1e6) return trim(v / 1e6) + "M";
        if (a >= 1e3) return trim(v / 1e3) + "k";
        if (a >= 100 || v == Math.rint(v)) return String.valueOf(Math.round(v));
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static String trim(double v) {
        return String.format(Locale.ROOT, Math.abs(v) >= 100 ? "%.0f" : "%.1f", v);
    }

    public static String duration(long ms) {
        long min = ms / 60_000;
        return min >= 60 ? (min / 60) + "h" + String.format("%02d", min % 60) : min + "min";
    }

    public static String date(long epochMs) {
        return new SimpleDateFormat("dd/MM HH:mm").format(new Date(epochMs));
    }

    /** Somme de toutes les sessions (pour les taux globaux, plus fiables sur les drops rares). */
    public static Session total(List<Session> sessions, String activity) {
        Session t = new Session();
        t.activity = activity;
        t.closed = true;
        for (Session s : sessions) {
            t.activeMs += s.activeMs;
            t.eventMs += s.eventMs;
            t.coins += s.coins;
            t.dropValue += s.dropValue;
            for (Map.Entry<String, Long> e : s.counters.entrySet()) t.counters.merge(e.getKey(), e.getValue(), Long::sum);
            for (Map.Entry<String, Long> e : s.drops.entrySet()) t.drops.merge(e.getKey(), e.getValue(), Long::sum);
            for (Map.Entry<String, Long> e : s.mfSum.entrySet()) t.mfSum.merge(e.getKey(), e.getValue(), Long::sum);
            for (Map.Entry<String, Long> e : s.mfCount.entrySet()) t.mfCount.merge(e.getKey(), e.getValue(), Long::sum);
        }
        Costs.sum(sessions, t, config);
        return t;
    }

    /** Réglages, pour les sommes de sessions. */
    public static volatile RateConfig config;

    /**
     * Session relue dans les logs dont le loot des sacks manque : les logs écrivent « +223 items », jamais lesquels.
     * Son profit est donc plus bas qu'en vrai.
     */
    public static boolean missingSacks(Session s, RateConfig.Activity a) {
        return s.imported && a != null && "slayer".equals(a.group) && !a.sackLoot.isEmpty() && s.get("bosses") > 0
                && a.sackLoot.stream().noneMatch(s.drops::containsKey);
    }

    /** Lancers de canne par sea creature pêchée (0 si inconnu). */
    public static double castsPerCatch(Session s) {
        return s.get("catches") > 0 && s.get("casts") > 0 ? (double) s.get("casts") / s.get("catches") : 0;
    }

    /** % de captures en double hook. */
    public static double doubleHookPct(Session s) {
        return s.get("catches") > 0 ? 100.0 * s.get("doubleHooks") / s.get("catches") : 0;
    }

    /** Lignes propres à la pêche (HUD et totaux). */
    public static List<String> fishingLines(Session s) {
        List<String> out = new ArrayList<>();
        for (String l : fishingRows(s).values()) out.add(l.replace(COL, ' '));
        return out;
    }

    /** Clé de la ligne (pour la masquer) → texte. */
    private static Map<String, String> fishingRows(Session s) {
        Map<String, String> out = new java.util.LinkedHashMap<>();
        double cpc = castsPerCatch(s);
        out.put("g:castsPerCatch", Lang.t("§bLancers/SC:") + COL + "§f" + (cpc > 0 ? String.format(java.util.Locale.ROOT, "%.1f", cpc) : "—"));
        out.put("g:doubleHook", "§bDouble hook:" + COL + "§f" + s.get("doubleHooks") + COL + "§7(" + String.format(java.util.Locale.ROOT, "%.1f%%", doubleHookPct(s)) + ")");
        out.put("g:lootShare", "§bLoot share:" + COL + "§f" + s.get("lootShare") + COL + "§7(" + fmt(perHour(s, "lootShare")) + "/h)");
        out.put("g:cocooned", "§bCocooned:" + COL + "§f" + s.get("cocooned") + COL + "§7(" + fmt(perHour(s, "cocooned")) + "/h)");
        long used = Costs.baitsUsed(s);
        if (used > 0 || baitLine != null) { // consommation réelle (stock du sac), pas un appât par lancer
            out.put("g:baits", Lang.t("§bAppâts utilisés:") + COL + "§f" + used + (s.get("casts") > 0 ? COL + "§7/ " + s.get("casts") + Lang.t(" lancers") : ""));
        }
        return out;
    }

    /** Sessions regroupées par jour de début (fuseau local) : une session totale par jour. */
    public static java.util.TreeMap<java.time.LocalDate, Session> byDay(List<Session> sessions, String activity, java.time.ZoneId zone) {
        Map<java.time.LocalDate, List<Session>> groups = new java.util.HashMap<>();
        for (Session s : sessions) {
            if (s.start <= 0) continue;
            java.time.LocalDate d = java.time.Instant.ofEpochMilli(s.start).atZone(zone).toLocalDate();
            groups.computeIfAbsent(d, k -> new ArrayList<>()).add(s);
        }
        java.util.TreeMap<java.time.LocalDate, Session> out = new java.util.TreeMap<>();
        for (Map.Entry<java.time.LocalDate, List<Session>> e : groups.entrySet()) {
            Session t = total(e.getValue(), activity);
            t.start = e.getValue().get(0).start;
            out.put(e.getKey(), t);
        }
        return out;
    }

    /** Fausse session pour prévisualiser le HUD dans l'éditeur quand rien n'est en cours. */
    public static Session sample(RateConfig.Activity a) {
        Session s = new Session();
        s.activity = a.id;
        s.activeMs = 47 * 60_000L;
        for (String k : a.hudKeys) s.counters.put(k, 120L);
        s.counters.put(a.rateBase, 96L);
        for (RateConfig.Ratio r : a.ratios) {
            s.counters.putIfAbsent(r.den, 96L);
            s.counters.put(r.num, 2L);
            break;
        }
        // quelques vrais noms de l'activité, pour pouvoir masquer des lignes avant même d'avoir joué
        FishingData.Location loc = FishingData.get().location(a.id);
        if (loc != null) for (int i = 0; i < Math.min(5, loc.creatures.size()); i++) s.counters.put("mob:" + loc.creatures.get(i).name, 30L - 5 * i);
        if (Mining.GLACITE.equals(a.id)) {
            s.counters.putAll(Map.of("mined", 184_000L, "commissions", 6L, "mineshafts", 4L, "powder:Glacite", 61_000L));
        }
        if (Mining.CORPSE.equals(a.id)) {
            s.counters.putAll(Map.of("corpses", 14L, "corpse:LAPIS", 9L, "corpse:UMBER", 3L, "corpse:TUNGSTEN", 2L, "shafts", 4L,
                    "used:Umber Key", 3L, "used:Tungsten Key", 1L, "keysSaved", 1L));
        }
        int n = 0;
        for (String item : a.knownLoot) if (!a.treasureLoot.contains(item) && n++ < 8) s.drops.put(item, 9L - n);
        n = 0;
        for (String item : a.treasureLoot) if (n++ < 3) s.drops.put(item, 4L - n);
        if (s.drops.isEmpty()) s.drops.put("Exemple de drop", 1L);
        if (!Mining.is(a)) s.coins = 1_800_000;
        return s;
    }

    /** Regroupe les sessions par maire (+ ministre), dans l'ordre chronologique d'apparition. */
    public record MayorGroup(String label, Session total, int sessions) {}

    public static List<MayorGroup> byMayor(List<Session> sessions, String activity) {
        Map<String, List<Session>> groups = new java.util.LinkedHashMap<>();
        for (Session s : sessions) groups.computeIfAbsent(s.mayorLabel(), k -> new ArrayList<>()).add(s);
        List<MayorGroup> out = new ArrayList<>();
        for (Map.Entry<String, List<Session>> e : groups.entrySet()) {
            out.add(new MayorGroup(e.getKey(), total(e.getValue(), activity), e.getValue().size()));
        }
        return out;
    }

    /** Une colonne du HUD : un titre et ses lignes (avec codes couleur §). */
    /** @param kind partie du HUD : "general", "mobs" ou "loot" */
    /** @param keys clé de chaque ligne (même ordre que {@code lines}), null si la ligne ne se masque pas */
    public record Column(String title, List<String> lines, String kind, List<String> keys) {}

    /** Lignes d'une colonne avec leur clé ; une ligne masquée par l'utilisateur n'est pas ajoutée. */
    private static final class Rows {
        final List<String> lines = new ArrayList<>(), keys = new ArrayList<>();
        final RateConfig cfg;
        final RateConfig.Activity a;

        Rows(RateConfig cfg, RateConfig.Activity a) {
            this.cfg = cfg;
            this.a = a;
        }

        void add(String key, String line) {
            if (key != null && isHidden(cfg, a, key)) return;
            lines.add(line);
            keys.add(key);
        }

        Column column(String title, String kind) {
            return new Column(title, lines, kind, keys);
        }
    }

    // ---- lignes masquées (croix de l'éditeur de HUD)

    /** Une ligne masquée l'est pour toute la famille : tous les slayers, tous les lieux de pêche, ou Diana. */
    public static String hideKey(RateConfig.Activity a, String key) {
        return (a.group == null || a.group.isEmpty() ? a.id : a.group) + "/" + key;
    }

    public static boolean isHidden(RateConfig cfg, RateConfig.Activity a, String key) {
        return cfg != null && cfg.hudHidden != null && !cfg.hudHidden.isEmpty() && cfg.hudHidden.contains(hideKey(a, key));
    }

    private static final Map<String, String> ROW_NAMES = rowNames("g:castsPerCatch", "Lancers/SC", "g:doubleHook", "Double hook (%)", "g:lootShare", "Loot share",
            "g:cocooned", "Cocooned", "g:baits", "Appâts utilisés", "g:profit", "Profit", "g:coins", "Pièces", "g:costs", "Coûts", "g:shurikens", "Shurikens",
            "g:unpriced", "Objets sans prix", "g:keys", "Clés", "g:keysSaved", "Clés gardées", "g:corpseProfit", "Profit par corpse", "section:treasure", "Toute la partie Trésors", "g:whaleBox", "Craft Whale Box");

    private static Map<String, String> rowNames(String... kv) {
        Map<String, String> m = new java.util.HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    /** Couleur d'un mob du HUD : celle de sa rareté (Water Hydra = MYTHIC = rose), sinon {@code other}. */
    public static String mobColor(String key, String other) {
        if (!key.startsWith("mob:")) return other;
        Object[] c = FishingData.byName(key.substring(4));
        String rarity = c == null ? null : ((FishingData.Creature) c[1]).rarity;
        return rarity == null || rarity.isEmpty() ? other : Prices.tierCode(rarity, other);
    }

    static final List<String> TIERS = List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC");

    private static int rarityRank(String key) {
        Object[] c = key.startsWith("mob:") ? FishingData.byName(key.substring(4)) : null;
        return c == null ? -1 : TIERS.indexOf(((FishingData.Creature) c[1]).rarity);
    }

    /** Mobs du plus rare au moins rare : la rareté d'abord, puis le moins vu. Boss et tiers de slayer : le plus fait d'abord. */
    public static final java.util.Comparator<Map.Entry<String, Long>> RAREST = (x, y) -> {
        boolean mx = x.getKey().startsWith("mob:"), my = y.getKey().startsWith("mob:");
        if (!mx || !my) return mx != my ? Boolean.compare(my, mx) : Long.compare(y.getValue(), x.getValue());
        int r = Integer.compare(rarityRank(y.getKey()), rarityRank(x.getKey()));
        return r != 0 ? r : Long.compare(x.getValue(), y.getValue());
    };

    // ---- lignes déplacées à la main (glisser-déposer)

    /** Place choisie pour cette ligne, ou null : la sienne (aussi quand la partie choisie est éteinte). */
    static RateConfig.HudPlace placeOf(RateConfig cfg, RateConfig.Activity a, String key) {
        if (cfg == null || key == null || cfg.hudPlaces == null || cfg.hudPlaces.isEmpty()) return null;
        RateConfig.HudPlace p = cfg.hudPlaces.get(hideKey(a, key));
        if (p == null || p.part == null || !RateConfig.HUD_PARTS.contains(p.part)) return null;
        RateConfig.HudPart part = cfg.hudPart(p.part);
        return part != null && !part.enabled ? null : p;
    }

    /** Rang des lignes posées tout en bas : elles y restent quand la liste s'allonge. */
    private static final int END = 10_000;

    private record Moved(String key, String line, RateConfig.HudPlace place) {
        int rank() {
            return bottomOnly(key, place.part) ? 2 * END : place.index;
        }
    }

    /** Le profit, une fois hors de Général, reste toujours la dernière ligne de sa colonne. */
    public static boolean bottomOnly(String key, String part) {
        return "g:profit".equals(key) && !"general".equals(part);
    }

    /**
     * Met les cellules d'une ligne déplacée dans les colonnes de sa nouvelle place : le montant du profit s'aligne avec
     * les prix du loot, et « (2M/h) » se range à côté du nom au lieu d'élargir la fenêtre.
     */
    static String reshape(String line, String from, String to) {
        String[] c = line.split(String.valueOf(COL), -1);
        if (c.length == 1 || from.equals(to)) return line;
        String label = c[0], value, note = "";
        if ("loot".equals(from) && !listStyle) {
            label += " " + c[1];
            note = c.length > 2 ? c[2] : "";
            value = c.length > 3 ? c[3] : "";
        } else {
            value = c[1];
            if (c.length > 2) note = c[2];
        }
        String named = note.isEmpty() ? label : label + " " + note;
        if ("general".equals(to) || "mobs".equals(to) && !listStyle) return label + COL + value + (note.isEmpty() ? "" : COL + note);
        return listStyle ? named + COL + value : named + COL + COL + COL + value;
    }

    /** Sort les lignes déplacées de leur colonne et les pose à la place choisie. */
    private static void arrange(List<Column> cols, RateConfig cfg, RateConfig.Activity a) {
        if (cfg == null || cfg.hudPlaces == null || cfg.hudPlaces.isEmpty()) return;
        List<Moved> moved = new ArrayList<>();
        for (Column c : cols) {
            for (int i = 0; i < c.keys().size(); i++) {
                RateConfig.HudPlace p = placeOf(cfg, a, c.keys().get(i));
                if (p == null || cols.stream().noneMatch(o -> o.kind().equals(p.part))) continue;
                moved.add(new Moved(c.keys().remove(i), reshape(c.lines().remove(i), c.kind(), p.part), p));
                i--;
            }
        }
        moved.sort(java.util.Comparator.comparingInt(Moved::rank));
        for (Moved m : moved) {
            for (Column c : cols) {
                if (!c.kind().equals(m.place().part)) continue;
                int at = Math.max(0, Math.min(m.rank(), c.lines().size()));
                c.lines().add(at, m.line());
                c.keys().add(at, m.key());
            }
        }
    }

    /**
     * Ligne déposée dans une colonne. Les autres lignes déjà déplacées gardent la place qu'elles ont à l'écran.
     *
     * @param from   clés de la colonne de départ, dans l'ordre affiché
     * @param to     clés de la colonne d'arrivée (la même liste si la ligne reste dans sa colonne)
     * @param index  rang voulu parmi les lignes d'arrivée, la ligne déplacée comprise si elle y est déjà
     * @return true si quelque chose a changé
     */
    public static boolean drop(RateConfig cfg, RateConfig.Activity a, String key, List<String> from, String part, List<String> to, int index, boolean same) {
        List<String> order = new ArrayList<>(to);
        int at = Math.max(0, Math.min(index, order.size()));
        if (same) {
            int old = order.indexOf(key);
            if (at == old || at == old + 1) return false;
            order.remove(old);
            if (at > old) at--;
        } else {
            reindex(cfg, a, from, key);
        }
        order.add(at, key);
        RateConfig.HudPlace p = new RateConfig.HudPlace();
        p.part = part;
        cfg.hudPlaces.put(hideKey(a, key), p);
        // un mob rangé à la main : toute la liste garde l'ordre affiché, au lieu de se retrier au kill suivant
        if (same && key.startsWith("mob:")) {
            for (String k : order) {
                if (k == null || !k.startsWith("mob:") || cfg.hudPlaces.containsKey(hideKey(a, k))) continue;
                RateConfig.HudPlace o = new RateConfig.HudPlace();
                o.part = part;
                cfg.hudPlaces.put(hideKey(a, k), o);
            }
            int i = 0;
            for (String k : order) {
                RateConfig.HudPlace o = k == null ? null : cfg.hudPlaces.get(hideKey(a, k));
                if (o != null) o.index = i;
                i++;
            }
            return true;
        }
        reindex(cfg, a, order, null);
        return true;
    }

    private static void reindex(RateConfig cfg, RateConfig.Activity a, List<String> order, String skip) {
        int i = 0, bottom = order.size(); // début du groupe de lignes placées qui termine la colonne
        while (bottom > 0 && order.get(bottom - 1) != null && (order.get(bottom - 1).equals(skip) || cfg.hudPlaces.containsKey(hideKey(a, order.get(bottom - 1))))) bottom--;
        for (int n = 0; n < order.size(); n++) {
            String k = order.get(n);
            if (k != null && k.equals(skip)) continue;
            RateConfig.HudPlace p = k == null ? null : cfg.hudPlaces.get(hideKey(a, k));
            if (p != null) p.index = n >= bottom && bottom > 0 ? END + i : i;
            i++;
        }
    }

    /** « fishing/loot:Raw Cod » → « Raw Cod ». */
    public static String hiddenName(String hidden) {
        String key = hidden.substring(hidden.indexOf('/') + 1);
        if (ROW_NAMES.containsKey(key)) return Lang.t(ROW_NAMES.get(key));
        if (key.startsWith("g:")) return pretty(key.substring(2));
        return key.startsWith("loot:") ? key.substring(5) : pretty(key);
    }

    /** « fishing/loot:Raw Cod » → « Pêche ». */
    public static String hiddenGroup(String hidden) {
        String g = hidden.substring(0, Math.max(0, hidden.indexOf('/')));
        return switch (g) {
            case "fishing" -> Lang.t("Pêche");
            case "slayer" -> "Slayers";
            case "mining" -> Lang.t("Minage");
            case "diana" -> "Diana";
            default -> g;
        };
    }

    /** Dans un titre : ce qui suit va tout à droite du HUD (le chrono). */
    public static final char RIGHT = '\u0001';
    /** Sépare les colonnes d'une ligne du HUD : la première est à gauche, les suivantes sont alignées à droite. */
    public static final char COL = '\t';

    /** Style « liste » (façon SkyHanni / Feesh) : lignes « - 82x Objet  12M ». Réglé par le HUD avant de construire. */
    public static boolean listStyle;
    /** Appât en cours et stock restant (aperçu du slot 9 de la hotbar) ; null si inconnu. La ligne du HUD montre la consommation. */
    public static volatile String baitLine;

    /**
     * HUD découpé en colonnes : Général (compteurs + profit), Mobs/Bosses (détail par type),
     * Loot (drops des mobs) et Trésors (drops des burrows). Taux de chaque loot calculé sur le mob qui le donne.
     */
    public static List<Column> hudColumns(RateConfig.Activity a, Session s, Prices prices,
                                          boolean showMobs, boolean showLoot, boolean showProfit) {
        return hudColumns(a, s, prices, showMobs, showLoot, showProfit, 6, "VALUE", "");
    }

    public static List<Column> hudColumns(RateConfig.Activity a, Session s, Prices prices, RateConfig cfg, String scopeLabel) {
        return hudColumns(a, s, prices, cfg, scopeLabel, 0, 0);
    }

    /** Avec un décalage de défilement pour le loot des mobs et les trésors (molette dans l'inventaire). */
    public static List<Column> hudColumns(RateConfig.Activity a, Session s, Prices prices, RateConfig cfg, String scopeLabel,
                                          int lootOffset, int treasureOffset) {
        return hudColumns(a, s, prices, cfg.hudShowRatios, cfg.hudShowDrops, cfg.hudShowProfit,
                cfg.hudMaxItems, cfg.hudLootSort, scopeLabel, lootOffset, treasureOffset);
    }

    /** Nombre d'objets des dernières listes affichées (pour borner le défilement). */
    public static int lastLootSize, lastTreasureSize;

    public static List<Column> hudColumns(RateConfig.Activity a, Session s, Prices prices, RateConfig cfg) {
        return hudColumns(a, s, prices, cfg, "");
    }

    public static List<Column> hudColumns(RateConfig.Activity a, Session s, Prices prices,
                                          boolean showMobs, boolean showLoot, boolean showProfit,
                                          int maxItems, String sort, String scopeLabel) {
        return hudColumns(a, s, prices, showMobs, showLoot, showProfit, maxItems, sort, scopeLabel, 0, 0);
    }

    public static List<Column> hudColumns(RateConfig.Activity a, Session s, Prices prices,
                                          boolean showMobs, boolean showLoot, boolean showProfit,
                                          int maxItems, String sort, String scopeLabel, int lootOffset, int treasureOffset) {
        List<Column> cols = new ArrayList<>();
        Map<String, Long> drops = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Long> d : s.drops.entrySet()) if (a.isLoot(d.getKey())) drops.put(d.getKey(), d.getValue());

        // ---- Général
        RateConfig hc = prices.config();
        Rows general = new Rows(hc, a);
        for (String k : a.hudKeys) {
            general.add("g:" + k, "§e" + pretty(k) + ":" + COL + "§f" + (s.get(k) >= 100_000 ? fmt(s.get(k)) : String.valueOf(s.get(k))) + COL + "§7(" + fmt(perHour(s, k)) + "/h)");
        }
        if ("fishing".equals(a.group)) fishingRows(s).forEach(general::add);
        boolean mining = Mining.is(a);
        if (mining) {
            for (Map.Entry<String, Long> e : Mining.powder(s).entrySet()) {
                general.add("g:powder" + e.getKey(), "§2" + e.getKey() + " Powder:" + COL + "§f" + fmt(e.getValue()) + COL + "§7(" + fmt(e.getValue() / s.hours()) + "/h)");
            }
        }
        if (showProfit) {
            Costs.Breakdown cost = Costs.of(s, prices.config(), prices);
            double profit = s.coins + prices.value(drops) + BaitCraft.bonus(drops, prices) - cost.total();
            int unpriced = prices.unpricedCount(drops);
            general.add("g:profit", "§aProfit:" + COL + "§f" + fmt(profit) + COL + "§7(" + fmt(profit / s.hours()) + "/h)");
            if (s.coins > 0) general.add("g:coins", Lang.t("§6Pièces:") + COL + "§f" + fmt(s.coins));
            if (cost.total() > 0) general.add("g:costs", Lang.t("§cCoûts:") + COL + "§f-" + fmt(cost.total()) + COL + (Mining.CORPSE.equals(a.id) ? Lang.t("§8(clés)") : mining ? "§8(scraps)" : "fishing".equals(a.group) && cost.shurikens() == 0 ? Lang.t("§8(appâts)") : Lang.t("§8(tout)")));
            if (cost.shurikens() > 0) general.add("g:shurikens", "§bShurikens:" + COL + "§f" + cost.shurikens() + COL + "§7(-" + fmt(cost.shurikenCost()) + ")");
            if (unpriced > 0) general.add("g:unpriced", "§8" + unpriced + Lang.t(" objet(s) sans prix"));
            if (!prices.loaded()) general.add(null, Lang.t("§8prix en chargement…"));
        }
        cols.add(general.column("§6§l" + a.name + (scopeLabel.isEmpty() ? "" : " §8" + scopeLabel) + RIGHT + "§l" + duration(s.activeMs), "general"));

        // ---- Détail par type (clés "mob:..." pour Diana, "boss:..." pour les slayers)
        if (showMobs && mining) {
            if (Mining.CORPSE.equals(a.id)) cols.add(corpses(hc, a, s, prices));
        } else if (showMobs) {
            java.util.Set<String> rare = new java.util.HashSet<>();
            for (RateConfig.Ratio r : a.ratios) rare.add(r.num);
            List<Map.Entry<String, Long>> sub = new ArrayList<>();
            for (Map.Entry<String, Long> e : s.counters.entrySet()) {
                String k = e.getKey(); // seulement les mobs / boss / tiers (pas les appâts ni les compteurs de dyes)
                if (k.startsWith("mob:") || k.startsWith("boss:") || k.startsWith("tier:")) sub.add(e);
            }
            sub.sort(RAREST);
            Rows lines = new Rows(hc, a);
            long base = s.get(a.rateBase);
            for (Map.Entry<String, Long> e : sub) {
                String color = mobColor(e.getKey(), rare.contains(e.getKey()) ? "§d" : "§f");
                color += bold(a, e.getKey());
                lines.add(e.getKey(), listStyle ? "§7- §f" + e.getValue() + "x " + color + pretty(e.getKey()) + COL + "§8" + pct(e.getValue(), base)
                        : color + pretty(e.getKey()) + ":" + COL + "§f" + e.getValue() + COL + "§7(" + pct(e.getValue(), base) + ")");
            }
            if (lines.lines.isEmpty()) lines.add(null, "§7—");
            cols.add(lines.column("§e§l" + pretty(a.rateBase), "mobs"));
        }

        // ---- Loot des mobs / Trésors
        if (showLoot) {
            BaitCraft.Craft box = "fishing".equals(a.group) ? BaitCraft.of(drops, prices) : null;
            Map<String, Long> left = new java.util.LinkedHashMap<>(drops);
            if (box != null && box.worth()) { // les ingrédients partis dans le craft ne sont plus du loot à vendre
                box.used().forEach((k, n) -> left.computeIfPresent(k, (i, have) -> have > n ? have - n : null));
            }
            Map<String, Long> mobLoot = new java.util.LinkedHashMap<>(), treasure = new java.util.LinkedHashMap<>();
            List<Map.Entry<String, Long>> placed = new ArrayList<>();
            for (Map.Entry<String, Long> d : left.entrySet()) {
                if (placeOf(hc, a, "loot:" + d.getKey()) != null) { // déplacé à la main : toujours affiché, hors de la liste triée
                    placed.add(d);
                    continue;
                }
                if (isHidden(hc, a, "loot:" + d.getKey())) continue; // masqué : l'objet suivant prend sa place dans la liste
                (a.treasureLoot.contains(d.getKey()) ? treasure : mobLoot).put(d.getKey(), d.getValue());
            }
            // Loot des mobs puis Trésors, empilés dans la même colonne pour garder un HUD étroit
            lastLootSize = mobLoot.size();
            lastTreasureSize = treasure.size();
            Rows lines = new Rows(hc, a);
            if (box != null) {
                String how = box.worth() ? box.asBox() ? Lang.t("§7boîte") : "§7160 baits" : Lang.t("§8non rentable"), val = (box.worth() ? "§a" : "§8") + fmt(box.value());
                lines.add("g:whaleBox", listStyle ? "§7- §f" + box.boxes() + "x §dCraft Whale Box " + how + COL + val
                        : "§dCraft Whale Box" + COL + "§fx" + box.boxes() + COL + how + COL + val);
            }
            lootLines(lines, a, s, prices, mobLoot, maxItems, sort, lootOffset);
            for (Map.Entry<String, Long> d : placed) lines.add("loot:" + d.getKey(), lootLine(a, s, prices, d.getKey(), d.getValue()));
            if (!a.treasureLoot.isEmpty() && !isHidden(hc, a, "section:treasure")) {
                lines.add(null, "");
                lines.add("section:treasure", Lang.t("§6§lTrésors"));
                lootLines(lines, a, s, prices, treasure, maxItems, sort, treasureOffset);
            }
            cols.add(lines.column(Lang.t(mining ? Lang.t("§b§lButin") : Lang.t("§b§lLoot des mobs")), "loot"));
        }
        arrange(cols, hc, a);
        return cols;
    }

    private static final Map<String, String> CORPSE_COLOR = Map.of("LAPIS", "§9", "UMBER", "§6", "TUNGSTEN", "§7", "VANGUARD", "§f");

    /** Colonne des corpses : nombre par type, clés dépensées, valeur du loot et profit par corpse. */
    private static Column corpses(RateConfig hc, RateConfig.Activity a, Session s, Prices prices) {
        Rows r = new Rows(hc, a);
        long all = s.get("corpses");
        for (String c : Mining.CORPSES) {
            long n = s.get("corpse:" + c);
            if (n == 0 && all > 0) continue;
            r.add("corpse:" + c, CORPSE_COLOR.get(c) + bold(a, "corpse:" + c) + pretty("corpse:" + c) + ":" + COL + "§f" + n + COL + "§7(" + pct(n, all) + ")");
        }
        double[] keys = Mining.keys(s, prices);
        double loot = prices.value(s.drops);
        r.add("g:keys", Lang.t("§cClés:") + COL + "§f" + (long) keys[0] + COL + "§7(-" + fmt(keys[1]) + ")");
        if (s.get("keysSaved") > 0) r.add("g:keysSaved", Lang.t("§aClés gardées:") + COL + "§f" + s.get("keysSaved"));
        if (all > 0) r.add("g:corpseProfit", Lang.t("§aPar corpse:") + COL + "§f" + fmt((loot - keys[1]) / all));
        List<Map.Entry<String, Long>> shafts = new ArrayList<>();
        for (Map.Entry<String, Long> e : s.counters.entrySet()) if (e.getKey().startsWith("shaft:")) shafts.add(e);
        shafts.sort((x, y) -> Long.compare(y.getValue(), x.getValue()));
        for (int k = 0; k < Math.min(4, shafts.size()); k++) {
            Shafts.Type t = Shafts.type(shafts.get(k).getKey().substring(6));
            r.add(shafts.get(k).getKey(), t.color() + t.name() + ":" + COL + "§f" + shafts.get(k).getValue());
        }
        return r.column("§e§lTypes", "mobs");
    }

    /**
     * Données à afficher selon la portée : SESSION = la session en cours, EVENT = toutes les sessions
     * depuis {@code eventStart} (mandat en cours), TOTAL = tout l'historique. La session en cours est toujours incluse.
     */
    public static Session scoped(List<Session> history, Session open, String scope, long eventStart) {
        if (open != null && "SESSION".equals(scope)) return open;
        List<Session> list = new ArrayList<>();
        for (Session h : history) if (!"EVENT".equals(scope) || h.start >= eventStart) list.add(h);
        if (open != null) list.add(open);
        String activity = open != null ? open.activity : list.isEmpty() ? "" : list.get(0).activity;
        return total(list, activity);
    }

    public static String scopeLabel(String scope) {
        return switch (scope) {
            case "EVENT" -> Lang.t("événement");
            case "TOTAL" -> "total";
            default -> "session";
        };
    }

    /** Lignes de loot triées et limitées ; taux sur le compteur source de chaque objet. */
    private static void lootLines(Rows lines, RateConfig.Activity a, Session s, Prices prices, Map<String, Long> loot, int max, String sort,
                                  int offset) {
        List<Map.Entry<String, Long>> list = new ArrayList<>(loot.entrySet());
        java.util.Comparator<Map.Entry<String, Long>> byValue = java.util.Comparator.comparingDouble(
                e -> -Math.max(0, prices.price(e.getKey())) * e.getValue());
        java.util.Comparator<Map.Entry<String, Long>> byCount = (x, y) -> Long.compare(y.getValue(), x.getValue());
        java.util.Comparator<Map.Entry<String, Long>> byRare = java.util.Comparator.comparingDouble(
                e -> s.drops.getOrDefault(e.getKey(), e.getValue()) / (double) Math.max(1, s.get(a.sourceOf(e.getKey()))));
        list.sort(switch (sort) {
            case "COUNT" -> byCount;
            case "RARE" -> byRare;
            default -> byValue.thenComparing(byCount);
        });
        max = Math.max(1, max);
        int from = Math.max(0, Math.min(offset, list.size() - max));
        if (from > 0) lines.add(null, "§8▲ " + from + Lang.t(" de plus"));
        int n = 0;
        for (Map.Entry<String, Long> d : list.subList(from, list.size())) {
            if (n++ >= max) { // hors de la liste, mais tout juste reçu : affiché quand même quelques secondes
                int extra = 0;
                for (Map.Entry<String, Long> o : list.subList(from + max, list.size())) {
                    if (extra >= 3 || bold(a, "loot:" + o.getKey()).isEmpty()) continue;
                    lines.add("loot:" + o.getKey(), lootLine(a, s, prices, o.getKey(), o.getValue()));
                    extra++;
                }
                int more = list.size() - from - max - extra;
                if (more > 0) lines.add(null, "§8▼ " + more + Lang.t(" de plus"));
                break;
            }
            lines.add("loot:" + d.getKey(), lootLine(a, s, prices, d.getKey(), d.getValue()));
        }
        if (list.isEmpty()) lines.add(null, "§7—");
    }

    /** Drops et mobs tout récents, mis en gras. */
    public static final Fresh FRESH = new Fresh();

    private static String bold(RateConfig.Activity a, String key) {
        return FRESH.is(a.id, key, System.currentTimeMillis()) ? "§l" : "";
    }

    private static String lootLine(RateConfig.Activity a, Session s, Prices prices, String item, long c) {
        String shown = item.length() > 20 ? item.substring(0, 19) + "…" : item;
        String color = prices.rarityCode(item) + bold(a, "loot:" + item);
        Prices.Quote q = prices.quote(item);
        if (listStyle) { // « - 82x Glistening Scale  12M »
            return "§7- §f" + c + "x " + color + shown + (q.known() ? COL + "§6" + fmt(q.price() * c) : "");
        }
        if (Mining.is(a)) { // un % n'a pas de sens ici : le rythme par heure
            return color + shown + COL + "§fx" + (c >= 100_000 ? fmt(c) : String.valueOf(c)) + COL + "§7" + fmt(s.drops.getOrDefault(item, c) / s.hours()) + "/h" + (q.known() ? COL + "§a" + fmt(q.price() * c) : "");
        }
        return color + shown + COL + "§fx" + c + COL + "§7" + pct(s.drops.getOrDefault(item, c), s.get(a.sourceOf(item))) + (q.known() ? COL + "§a" + fmt(q.price() * c) : "");
    }

    /** Version « liste » : toutes les colonnes l'une sous l'autre. */
    public static List<String> hudLines(RateConfig.Activity a, Session s, Prices prices) {
        List<String> out = new ArrayList<>();
        for (Column c : hudColumns(a, s, prices, true, true, true)) {
            out.add(c.title().replace(RIGHT, ' '));
            for (String l : c.lines()) out.add(l.replace(COL, ' '));
        }
        return out;
    }
}
