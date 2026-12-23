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
        return s.coins + (!s.closed || prices.loaded() ? prices.value(s.drops) : s.dropValue);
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
            out.add(new Metric("Lancers/SC", Stats::castsPerCatch, false));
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
    private static final Map<String, String> LABELS = Map.of("spawned", "Sea creatures", "casts", "Lancers",
            "doubleHooks", "Double hooks", "catches", "Captures", "lootShare", "Loot share", "cocooned", "Cocooned");

    public static String pretty(String key) {
        if (LABELS.containsKey(key)) return LABELS.get(key);
        if (key.startsWith("tier:")) return "Tier " + key.substring(5);
        int i = key.indexOf(':');
        String s = i >= 0 ? key.substring(i + 1) : key;
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public static String oneIn(long num, long den) {
        if (num <= 0 || den <= 0) return "—";
        return "1/" + fmt(den / (double) num);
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
        return t;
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
        out.put("g:castsPerCatch", "§bLancers/SC:" + COL + "§f" + (cpc > 0 ? String.format(java.util.Locale.ROOT, "%.1f", cpc) : "—"));
        out.put("g:doubleHook", "§bDouble hook:" + COL + "§f" + s.get("doubleHooks") + COL + "§7(" + String.format(java.util.Locale.ROOT, "%.1f%%", doubleHookPct(s)) + ")");
        out.put("g:lootShare", "§bLoot share:" + COL + "§f" + s.get("lootShare") + COL + "§7(" + fmt(perHour(s, "lootShare")) + "/h)");
        out.put("g:cocooned", "§bCocooned:" + COL + "§f" + s.get("cocooned") + COL + "§7(" + fmt(perHour(s, "cocooned")) + "/h)");
        long used = Costs.baitsUsed(s);
        if (used > 0 || baitLine != null) { // consommation réelle (stock du sac), pas un appât par lancer
            out.put("g:baits", "§bAppâts utilisés:" + COL + "§f" + used + (s.get("casts") > 0 ? COL + "§7/ " + s.get("casts") + " lancers" : ""));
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
        int n = 0;
        for (String item : a.knownLoot) if (!a.treasureLoot.contains(item) && n++ < 8) s.drops.put(item, 9L - n);
        n = 0;
        for (String item : a.treasureLoot) if (n++ < 3) s.drops.put(item, 4L - n);
        if (s.drops.isEmpty()) s.drops.put("Exemple de drop", 1L);
        s.coins = 1_800_000;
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

    private static final Map<String, String> ROW_NAMES = Map.of("g:castsPerCatch", "Lancers/SC", "g:doubleHook", "Double hook (%)", "g:lootShare", "Loot share",
            "g:cocooned", "Cocooned", "g:baits", "Appâts utilisés", "g:profit", "Profit", "g:coins", "Pièces", "g:costs", "Coûts",
            "g:unpriced", "Objets sans prix", "section:treasure", "Toute la partie Trésors");

    /** « fishing/loot:Raw Cod » → « Raw Cod ». */
    public static String hiddenName(String hidden) {
        String key = hidden.substring(hidden.indexOf('/') + 1);
        if (ROW_NAMES.containsKey(key)) return ROW_NAMES.get(key);
        if (key.startsWith("g:")) return pretty(key.substring(2));
        return key.startsWith("loot:") ? key.substring(5) : pretty(key);
    }

    /** « fishing/loot:Raw Cod » → « Pêche ». */
    public static String hiddenGroup(String hidden) {
        String g = hidden.substring(0, Math.max(0, hidden.indexOf('/')));
        return switch (g) {
            case "fishing" -> "Pêche";
            case "slayer" -> "Slayers";
            case "diana" -> "Diana";
            default -> g;
        };
    }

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
            general.add("g:" + k, "§e" + pretty(k) + ":" + COL + "§f" + s.get(k) + COL + "§7(" + fmt(perHour(s, k)) + "/h)");
        }
        if ("fishing".equals(a.group)) fishingRows(s).forEach(general::add);
        if (showProfit) {
            Costs.Breakdown cost = Costs.of(s, prices.config(), prices);
            double profit = s.coins + prices.value(drops) - cost.total();
            int unpriced = prices.unpricedCount(drops);
            general.add("g:profit", "§aProfit:" + COL + "§f" + fmt(profit) + COL + "§7(" + fmt(profit / s.hours()) + "/h)");
            if (s.coins > 0) general.add("g:coins", "§6Pièces:" + COL + "§f" + fmt(s.coins));
            if (cost.total() > 0) general.add("g:costs", "§cCoûts:" + COL + "§f-" + fmt(cost.total()) + COL + ("fishing".equals(a.group) ? "§8(appâts)" : "§8(quêtes…)"));
            if (unpriced > 0) general.add("g:unpriced", "§8" + unpriced + " objet(s) sans prix");
            if (!prices.loaded()) general.add(null, "§8prix en chargement…");
        }
        cols.add(general.column("§6§l" + a.name + " §7" + duration(s.activeMs) + (scopeLabel.isEmpty() ? "" : " §8" + scopeLabel), "general"));

        // ---- Détail par type (clés "mob:..." pour Diana, "boss:..." pour les slayers)
        if (showMobs) {
            java.util.Set<String> rare = new java.util.HashSet<>();
            for (RateConfig.Ratio r : a.ratios) rare.add(r.num);
            List<Map.Entry<String, Long>> sub = new ArrayList<>();
            for (Map.Entry<String, Long> e : s.counters.entrySet()) {
                String k = e.getKey(); // seulement les mobs / boss / tiers (pas les appâts ni les compteurs de dyes)
                if (k.startsWith("mob:") || k.startsWith("boss:") || k.startsWith("tier:")) sub.add(e);
            }
            sub.sort((x, y) -> Long.compare(y.getValue(), x.getValue()));
            Rows lines = new Rows(hc, a);
            long base = s.get(a.rateBase);
            for (Map.Entry<String, Long> e : sub) {
                String color = rare.contains(e.getKey()) ? "§d" : "§f";
                lines.add(e.getKey(), listStyle ? "§7- §f" + e.getValue() + "x " + color + pretty(e.getKey()) + COL + "§8" + oneIn(e.getValue(), base)
                        : color + pretty(e.getKey()) + ":" + COL + "§f" + e.getValue() + COL + "§7(" + oneIn(e.getValue(), base) + ")");
            }
            if (lines.lines.isEmpty()) lines.add(null, "§7—");
            cols.add(lines.column("§e§l" + pretty(a.rateBase), "mobs"));
        }

        // ---- Loot des mobs / Trésors
        if (showLoot) {
            Map<String, Long> mobLoot = new java.util.LinkedHashMap<>(), treasure = new java.util.LinkedHashMap<>();
            for (Map.Entry<String, Long> d : drops.entrySet()) {
                if (isHidden(hc, a, "loot:" + d.getKey())) continue; // masqué : l'objet suivant prend sa place dans la liste
                (a.treasureLoot.contains(d.getKey()) ? treasure : mobLoot).put(d.getKey(), d.getValue());
            }
            // Loot des mobs puis Trésors, empilés dans la même colonne pour garder un HUD étroit
            lastLootSize = mobLoot.size();
            lastTreasureSize = treasure.size();
            Rows lines = new Rows(hc, a);
            lootLines(lines, a, s, prices, mobLoot, maxItems, sort, lootOffset);
            if (!a.treasureLoot.isEmpty() && !isHidden(hc, a, "section:treasure")) {
                lines.add(null, "");
                lines.add("section:treasure", "§6§lTrésors");
                lootLines(lines, a, s, prices, treasure, maxItems, sort, treasureOffset);
            }
            cols.add(lines.column("§b§lLoot des mobs", "loot"));
        }
        return cols;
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
            case "EVENT" -> "événement";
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
                e -> e.getValue() / (double) Math.max(1, s.get(a.sourceOf(e.getKey()))));
        list.sort(switch (sort) {
            case "COUNT" -> byCount;
            case "RARE" -> byRare;
            default -> byValue.thenComparing(byCount);
        });
        max = Math.max(1, max);
        int from = Math.max(0, Math.min(offset, list.size() - max));
        if (from > 0) lines.add(null, "§8▲ " + from + " de plus");
        int n = 0;
        for (Map.Entry<String, Long> d : list.subList(from, list.size())) {
            if (n++ >= max) {
                lines.add(null, "§8▼ " + (list.size() - from - max) + " de plus");
                break;
            }
            String item = d.getKey();
            long c = d.getValue();
            String shown = item.length() > 20 ? item.substring(0, 19) + "…" : item;
            String color = prices.rarityCode(item);
            Prices.Quote q = prices.quote(item);
            if (listStyle) { // « - 82x Glistening Scale  12M »
                StringBuilder l = new StringBuilder("§7- §f").append(c).append("x ").append(color).append(shown);
                if (q.known()) l.append(COL).append("§6").append(fmt(q.price() * c));
                lines.add("loot:" + item, l.toString());
                continue;
            }
            StringBuilder l = new StringBuilder(color).append(shown).append(COL).append("§fx").append(c)
                    .append(COL).append("§7").append(oneIn(c, s.get(a.sourceOf(item))));
            if (q.known()) l.append(COL).append("§a").append(fmt(q.price() * c));
            lines.add("loot:" + item, l.toString());
        }
        if (list.isEmpty()) lines.add(null, "§7—");
    }

    /** Version « liste » : toutes les colonnes l'une sous l'autre. */
    public static List<String> hudLines(RateConfig.Activity a, Session s, Prices prices) {
        List<String> out = new ArrayList<>();
        for (Column c : hudColumns(a, s, prices, true, true, true)) {
            out.add(c.title());
            for (String l : c.lines()) out.add(l.replace(COL, ' '));
        }
        return out;
    }
}
