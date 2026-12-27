package fr.rate.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Minage : un tracker par lieu (Dwarven Mines, Glacite, Crystal Hollows). Le lieu vient du scoreboard et du Tab, donc
 * les Glacite Tunnels et les Mineshafts ne se mélangent jamais avec les Dwarven Mines.
 * Ce module donne les noms, les objets, les lieux et la lecture des blocs de loot du chat (corpses, coffres, nucleus, fossiles).
 */
public final class Mining {
    private Mining() {}

    public static final String GROUP = "mining";
    public static final String DWARVEN = "mining_dwarven", GLACITE = "mining_glacite", HOLLOWS = "mining_hollows";
    /** Corpses des mineshafts : à part du minage, avec leur propre profit. */
    public static final String CORPSE = "mining_corpses";

    /** Corpses, du plus courant au plus rare, et la clé qu'ils demandent. */
    public static final List<String> CORPSES = List.of("LAPIS", "UMBER", "TUNGSTEN", "VANGUARD");
    private static final Map<String, String> KEYS = Map.of("UMBER", "Umber Key", "TUNGSTEN", "Tungsten Key", "VANGUARD", "Skeleton Key");
    public static final String SCRAP = "Suspicious Scrap";
    /** Compteurs : objets dépensés, loot des corpses, poudre gagnée. */
    public static final String USED = "used:", CORPSE_LOOT = "corpseLoot:", POWDER = "powder:";

    /** Clé d'un corpse, null pour un Lapis (gratuit). */
    public static String key(String corpse) {
        return KEYS.get(corpse);
    }

    // ------------------------------------------------------------------ lieu

    /**
     * @param zone   ligne « ⏣ … » du scoreboard, ou null
     * @param island « Area: … » du Tab, ou null
     * @return l'activité de minage de cet endroit, null si ce n'est pas un lieu suivi
     */
    public static String place(String zone, String island) {
        String z = zone == null ? "" : zone.toLowerCase(Locale.ROOT), i = island == null ? "" : island.toLowerCase(Locale.ROOT);
        if (i.contains("mineshaft") || z.contains("mineshaft") || z.contains("glacite") || z.contains("dwarven base camp")) return GLACITE;
        if (i.contains("crystal hollows")) return HOLLOWS;
        // Dwarven Mines sans zone lisible : on ne sait pas si ce sont les Glacite Tunnels, donc on ne devine pas
        if (i.contains("dwarven mines") && !z.isEmpty()) return DWARVEN;
        return null;
    }

    /** Dans un Glacite Mineshaft (et non dans les tunnels). */
    public static boolean shaft(String zone, String island) {
        // « Glacite Mineshafts » est aussi une zone des Dwarven Mines, près des entrées
        if (island != null && island.toLowerCase(Locale.ROOT).contains("dwarven")) return false;
        return island != null && island.toLowerCase(Locale.ROOT).contains("mineshaft") || zone != null && zone.toLowerCase(Locale.ROOT).contains("mineshaft");
    }

    // ------------------------------------------------------------------ objets

    private static final String[][] ORES = {
            {"Mithril", "MITHRIL_ORE", "ENCHANTED_MITHRIL"}, {"Titanium", "TITANIUM_ORE", "ENCHANTED_TITANIUM"},
            {"Umber", "UMBER", "ENCHANTED_UMBER"}, {"Tungsten", "TUNGSTEN", "ENCHANTED_TUNGSTEN"}, {"Glacite", "GLACITE", "ENCHANTED_GLACITE"},
            {"Hard Stone", "HARD_STONE", "ENCHANTED_HARD_STONE"}, {"Coal", "COAL", "ENCHANTED_COAL"}, {"Iron Ingot", "IRON_INGOT", "ENCHANTED_IRON"},
            {"Gold Ingot", "GOLD_INGOT", "ENCHANTED_GOLD"}, {"Redstone Dust", "REDSTONE", "ENCHANTED_REDSTONE"},
            {"Lapis Lazuli", "INK_SACK:4", "ENCHANTED_LAPIS_LAZULI"}, {"Diamond", "DIAMOND", "ENCHANTED_DIAMOND"},
            {"Emerald", "EMERALD", "ENCHANTED_EMERALD"}, {"Nether Quartz", "QUARTZ", "ENCHANTED_QUARTZ"},
            {"Cobblestone", "COBBLESTONE", "ENCHANTED_COBBLESTONE"}, {"Stone", "STONE", null}, {"Ice", "ICE", "ENCHANTED_ICE"},
            {"Packed Ice", "PACKED_ICE", "ENCHANTED_PACKED_ICE"}, {"Gravel", "GRAVEL", null}, {"Flint", "FLINT", "ENCHANTED_FLINT"},
            {"Copper Ingot", "COPPER_INGOT", "ENCHANTED_COPPER_INGOT"}, {"Netherrack", "NETHERRACK", "ENCHANTED_NETHERRACK"},
            {"Sulphur", "SULPHUR_ORE", "ENCHANTED_SULPHUR"}, {"Obsidian", "OBSIDIAN", "ENCHANTED_OBSIDIAN"},
            {"End Stone", "ENDER_STONE", "ENCHANTED_ENDSTONE"}, {"Sand", "SAND", "ENCHANTED_SAND"}, {"Red Sand", "SAND:1", "ENCHANTED_RED_SAND"},
            {"Mycelium", "MYCEL", "ENCHANTED_MYCELIUM"}, {"Snow Block", "SNOW_BLOCK", "ENCHANTED_SNOW_BLOCK"}};
    private static final String[] BLOCKS = {"Coal", "Iron", "Gold", "Redstone", "Lapis Lazuli", "Diamond", "Emerald", "Quartz", "Copper"};
    public static final List<String> GEMS = List.of("Ruby", "Amber", "Sapphire", "Jade", "Amethyst", "Topaz", "Jasper", "Opal",
            "Onyx", "Aquamarine", "Citrine", "Peridot");
    private static final List<String> COMMON = List.of("Refined Mineral", "Glossy Gemstone", "Starfall", "Treasurite", "Concentrated Stone",
            "Biofuel", "Oil Barrel", "Plasma", "Volta", "Sunflower Oil", "Goblin Egg", "Blue Goblin Egg", "Green Goblin Egg", "Red Goblin Egg", "Yellow Goblin Egg");

    /** Nom affiché → ID SkyBlock, pour les prix. */
    public static Map<String, String> ids() {
        Map<String, String> m = new LinkedHashMap<>();
        for (String[] o : ORES) {
            m.put(o[0], o[1]);
            if (o[2] != null) m.put("Enchanted " + o[0], o[2]);
        }
        for (String b : BLOCKS) m.put("Enchanted " + b + " Block", "ENCHANTED_" + b.toUpperCase(Locale.ROOT).replace(' ', '_') + "_BLOCK");
        for (String g : GEMS) for (String q : QUALITY) m.put(q + " " + g + " Gemstone", (q + "_" + g + "_GEM").toUpperCase(Locale.ROOT));
        for (String c : new String[]{"Blue", "Green", "Red", "Yellow"}) m.put(c + " Goblin Egg", "GOBLIN_EGG_" + c.toUpperCase(Locale.ROOT));
        m.put("Helix Fossil", "HELIX");
        return m;
    }

    private static final String[] QUALITY = {"Rough", "Flawed", "Fine", "Flawless", "Perfect"};

    /** Objets qui comptent dans un lieu : tout ce qui se mine, plus ce que ce lieu donne en propre. */
    static List<String> loot(String place) {
        List<String> out = new ArrayList<>();
        if (CORPSE.equals(place)) {
            out.addAll(List.of("Glacite Jewel", "Glacite Amalgamation", "Bejeweled Handle", "Umber Key", "Tungsten Key", "Skeleton Key", "Refined Umber",
                    "Refined Tungsten", "Umber Plate", "Tungsten Plate", "Shattered Locket", "Frozen Scute", "Dwarven O's Metallic Minis", "Frostbitten Dye",
                    SCRAP, "Enchanted Umber", "Enchanted Tungsten", "Enchanted Glacite"));
            for (String g : List.of("Onyx", "Citrine", "Aquamarine", "Peridot")) for (String q : new String[]{"Flawed", "Fine", "Flawless"}) out.add(q + " " + g + " Gemstone");
            for (String e : COMMON) if (e.endsWith("Egg")) out.add(e);
            return out;
        }
        if (GLACITE.equals(place)) {
            out.addAll(List.of("Umber", "Enchanted Umber", "Tungsten", "Enchanted Tungsten", "Glacite", "Enchanted Glacite", "Glacite Jewel", SCRAP,
                    "Umber Key", "Tungsten Key", "Umber Plate", "Tungsten Plate", "Bejeweled Handle", "Glacite Amalgamation",
                    "Dwarven O's Block Bran", "Mithril Plate", "Sorrow", "Fossil Dye"));
        } else if (DWARVEN.equals(place)) {
            out.addAll(List.of("Mithril", "Enchanted Mithril", "Titanium", "Enchanted Titanium", "Sorrow"));
        } else {
            out.addAll(List.of("Jade Dye", "Sorrow"));
        }
        for (String g : GEMS) for (String q : new String[]{"Rough", "Flawed", "Fine"}) out.add(q + " " + g + " Gemstone");
        for (String[] o : ORES) {
            out.add(o[0]);
            if (o[2] != null) out.add("Enchanted " + o[0]);
        }
        for (String b : BLOCKS) out.add("Enchanted " + b + " Block");
        out.addAll(COMMON);
        out.add("Nyanza Dye");
        return new ArrayList<>(new java.util.LinkedHashSet<>(out));
    }

    /** Enlève le symbole devant le nom d'une gemme (« ❈ Flawed Amethyst Gemstone »). */
    public static String name(String item) {
        String s = Tracker.clean(item);
        int i = 0;
        while (i < s.length() && !Character.isLetterOrDigit(s.charAt(i))) i++;
        s = s.substring(i);
        return Tracker.normalizeItem(s.replaceAll("(Rough|Flawed|Fine|Flawless|Perfect) [^A-Za-z]+ ", "$1 "));
    }

    private static final Map<String, Long> WEIGHT = new LinkedHashMap<>();

    static {
        for (String[] o : ORES) {
            WEIGHT.put(o[0], 1L);
            if (o[2] != null) WEIGHT.put("Enchanted " + o[0], 160L);
        }
        for (String b : BLOCKS) WEIGHT.put("Enchanted " + b + " Block", 25_600L);
        for (String g : GEMS) {
            WEIGHT.put("Rough " + g + " Gemstone", 1L);
            WEIGHT.put("Flawed " + g + " Gemstone", 80L);
            WEIGHT.put("Fine " + g + " Gemstone", 6_400L);
        }
    }

    /** Équivalent en minerai brut (Enchanted ×160, Flawed ×80…), 0 pour ce qui ne se mine pas. */
    public static long raw(String item) {
        return WEIGHT.getOrDefault(item, 0L);
    }

    // ------------------------------------------------------------------ activités

    static List<RateConfig.Activity> activities() {
        List<RateConfig.Activity> out = new ArrayList<>();
        out.add(activity(DWARVEN, "Dwarven Mines", "mined", "commissions"));
        out.add(activity(GLACITE, "Glacite", "mined", "mineshafts", "commissions"));
        RateConfig.Activity c = activity(CORPSE, "Corpses", "corpses", "shafts");
        c.rateBase = "corpses";
        c.idleMinutes = 45; // un mineshaft de temps en temps : c'est la même session (le temps ne compte que dedans)
        c.sackLoot.clear();
        out.add(c);
        out.add(activity(HOLLOWS, "Crystal Hollows", "mined", "chests", "nucleus", "commissions"));
        return out;
    }

    private static RateConfig.Activity activity(String id, String name, String... hud) {
        RateConfig.Activity a = new RateConfig.Activity();
        a.id = id;
        a.name = name;
        a.group = GROUP;
        a.rateBase = "mined";
        a.idleMinutes = 5;
        a.hudKeys.addAll(List.of(hud));
        a.sackLoot.addAll(loot(id));
        a.knownLoot.addAll(a.sackLoot);
        return a;
    }

    public static boolean is(RateConfig.Activity a) {
        return a != null && GROUP.equals(a.group);
    }

    // ------------------------------------------------------------------ blocs de loot du chat

    /** kind = « corpse », « chest », « nucleus » ou « fossil » ; type = LAPIS, UMBER… pour un corpse. */
    record Head(String kind, String type) {}

    private static final Pattern CORPSE_HEAD = Pattern.compile("^(LAPIS|UMBER|TUNGSTEN|VANGUARD) CORPSE LOOT!?$");
    private static final Pattern ITEM = Pattern.compile("^(.+?)(?: x([\\d,]+))?$");
    static final Pattern COMMISSION = Pattern.compile("^.+ Commission Complete! Visit the King");
    static final Pattern KEY_SAVED = Pattern.compile("^LUCKY! Your Resourceful perk saved your key");
    static final Pattern MINESHAFT = Pattern.compile("^MINESHAFT! A Mineshaft portal spawned nearby");
    static final Pattern NO_FOSSIL = Pattern.compile("^You didn't find anything\\. Maybe next time!$");

    static Head head(String msg) {
        Matcher m = CORPSE_HEAD.matcher(msg);
        if (m.matches()) return new Head("corpse", m.group(1));
        if (msg.startsWith("CRYSTAL NUCLEUS LOOT BUNDLE")) return new Head("nucleus", null);
        if (msg.equals("CHEST LOCKPICKED") || msg.equals("LOOT CHEST COLLECTED")) return new Head("chest", null);
        if (msg.equals("EXCAVATION COMPLETE")) return new Head("fossil", null);
        return null;
    }

    static boolean line(String msg) {
        return msg.length() > 20 && msg.chars().allMatch(c -> c == '▬');
    }

    /** Une ligne d'un bloc : l'objet et sa quantité. */
    static Map.Entry<String, Long> item(String msg) {
        Matcher m = ITEM.matcher(msg);
        if (!m.matches()) return null;
        String n = name(m.group(1));
        return n == null || n.isEmpty() ? null : Map.entry(n, m.group(2) == null ? 1L : Long.parseLong(m.group(2).replace(",", "")));
    }

    // ------------------------------------------------------------------ comptes

    /** Dépenses d'une session : clés des corpses et Suspicious Scrap des fossiles. {nombre, valeur} */
    public static double[] spent(Session s, Prices prices, String only) {
        double n = 0, cost = 0;
        for (Map.Entry<String, Long> e : s.counters.entrySet()) {
            if (!e.getKey().startsWith(USED)) continue;
            String item = e.getKey().substring(USED.length());
            if (only != null && !only.equals(item)) continue;
            n += e.getValue();
            cost += e.getValue() * Math.max(0, prices == null ? 0 : prices.price(item));
        }
        return new double[]{n, cost};
    }

    /** Les corpses étaient comptés dans la session Glacite : on les en sort. @return leur session, ou null s'il n'y en a pas */
    public static Session split(Session s) {
        if (!GLACITE.equals(s.activity) || s.get("corpses") == 0) return null;
        Session c = new Session();
        c.activity = CORPSE;
        c.start = s.start;
        c.lastEvent = s.lastEvent;
        c.end = s.end;
        c.closed = s.closed;
        c.activeMs = s.activeMs; // on ne sait pas quelle part du temps leur revient
        c.mayor = s.mayor;
        c.minister = s.minister;
        c.sbYear = s.sbYear;
        c.perks = s.perks;
        c.imported = s.imported;
        for (String k : new ArrayList<>(s.counters.keySet())) {
            boolean key = k.startsWith(USED) && KEYS.containsValue(k.substring(USED.length()));
            if (!k.equals("corpses") && !k.startsWith("corpse:") && !k.startsWith(CORPSE_LOOT) && !k.equals("keysSaved") && !key) continue;
            long n = s.counters.remove(k);
            if (k.startsWith(CORPSE_LOOT)) {
                String item = k.substring(CORPSE_LOOT.length());
                c.drops.merge(item, n, Long::sum);
                long left = s.drops.getOrDefault(item, 0L) - n;
                if (left > 0) s.drops.put(item, left);
                else s.drops.remove(item);
            } else {
                c.counters.put(k, n);
            }
        }
        return c;
    }

    /** Clés dépensées seulement. */
    public static double[] keys(Session s, Prices prices) {
        double[] out = new double[2];
        for (String k : KEYS.values()) {
            double[] one = spent(s, prices, k);
            out[0] += one[0];
            out[1] += one[1];
        }
        return out;
    }

    /** Poudre gagnée, par type : {« Glacite » : 12 000}. */
    public static Map<String, Long> powder(Session s) {
        Map<String, Long> out = new java.util.TreeMap<>();
        for (Map.Entry<String, Long> e : s.counters.entrySet()) if (e.getKey().startsWith(POWDER)) out.put(e.getKey().substring(POWDER.length()), e.getValue());
        return out;
    }

    private static final Pattern BOARD_POWDER = Pattern.compile("(Mithril|Gemstone|Glacite)(?: Powder)?: ([\\d,]{1,15})$");

    /** Poudre totale lue sur une ligne du scoreboard : {type, total}, ou null. */
    public static Map.Entry<String, Long> boardPowder(String line) {
        Matcher m = BOARD_POWDER.matcher(Tracker.clean(line));
        return m.find() ? Map.entry(m.group(1), Long.parseLong(m.group(2).replace(",", ""))) : null;
    }
}
