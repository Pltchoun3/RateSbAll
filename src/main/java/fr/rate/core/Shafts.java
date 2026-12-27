package fr.rate.core;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Types de Glacite Mineshaft et endroits où un corpse peut apparaître dans chacun.
 * Le type est écrit sur le scoreboard (« TOPA_1 »). Endroits : liste publique du projet SkyHanni (SkyHanni-REPO, FrozenCorpses.json).
 */
public final class Shafts {
    private Shafts() {}

    /** @param color code couleur Minecraft (§) */
    public record Type(String code, String name, String color) {}

    private static final Map<String, Type> TYPES = new LinkedHashMap<>();

    static {
        String[][] gems = {{"RUBY", "Ruby", "§c"}, {"AMBE", "Amber", "§6"}, {"SAPP", "Sapphire", "§b"}, {"JADE", "Jade", "§a"}, {"AMET", "Amethyst", "§5"},
                {"TOPA", "Topaz", "§e"}, {"JASP", "Jasper", "§d"}, {"OPAL", "Opal", "§f"}, {"ONYX", "Onyx", "§8"}, {"AQUA", "Aquamarine", "§3"},
                {"CITR", "Citrine", "§6"}, {"PERI", "Peridot", "§2"}};
        for (String[] g : gems) for (String n : new String[]{"1", "2", "C"}) {
            TYPES.put(g[0] + "_" + n, new Type(g[0] + "_" + n, g[1] + ("C".equals(n) ? " Crystal" : " " + n), g[2]));
        }
        TYPES.put("TITA_1", new Type("TITA_1", "Titanium", "§7"));
        TYPES.put("UMBE_1", new Type("UMBE_1", "Umber", "§6"));
        TYPES.put("TUNG_1", new Type("TUNG_1", "Tungsten", "§7"));
        TYPES.put("FAIR_1", new Type("FAIR_1", "Fairy (Vanguard)", "§d"));
        TYPES.put("LITT_L", new Type("LITT_L", "Littlefoot", "§b"));
    }

    public static Type type(String code) {
        Type t = TYPES.get(code);
        return t != null ? t : new Type(code, code, "§7");
    }

    private static final Pattern CODE = Pattern.compile("\\b([A-Z]{4}_[12CL])\\b");

    /** Code du mineshaft lu sur le scoreboard, ou null. */
    public static String code(List<String> board) {
        for (String l : board) {
            Matcher m = CODE.matcher(l);
            if (m.find()) return m.group(1);
        }
        return null;
    }

    private static final Pattern SERVER = Pattern.compile("^\\d\\d/\\d\\d/\\d\\d\\s+([mML][A-Za-z0-9]+)");

    /** Serveur du scoreboard (« 12/26/26 m184BE ») : le même pour tous ceux du mineshaft. */
    public static String server(List<String> board) {
        for (String l : board) {
            Matcher m = SERVER.matcher(l.trim());
            if (m.find()) return m.group(1);
        }
        return null;
    }

    private static Map<String, int[][]> spots;

    /** Endroits possibles {x, y, z} ; vide pour un type inconnu. */
    public static synchronized int[][] spots(String code) {
        if (spots == null) {
            spots = new LinkedHashMap<>();
            try (Reader r = new InputStreamReader(Shafts.class.getResourceAsStream("/rate_corpses.json"), StandardCharsets.UTF_8)) {
                spots.putAll(new Gson().fromJson(r, new com.google.gson.reflect.TypeToken<Map<String, int[][]>>() {}.getType()));
            } catch (Exception e) {
                System.err.println("[Rate] rate_corpses.json illisible : " + e);
            }
        }
        return spots.getOrDefault(code, new int[0][]);
    }

    /** Type de corpse d'après son casque, ou null. */
    public static String corpse(String helmet) {
        if (helmet == null) return null;
        String h = helmet.toUpperCase(java.util.Locale.ROOT);
        return h.contains("LAPIS") ? "LAPIS" : h.contains("MINERAL") ? "TUNGSTEN" : h.contains("YOG") ? "UMBER" : h.contains("VANGUARD") ? "VANGUARD" : null;
    }

    private static final Pattern TAB = Pattern.compile("^(Lapis|Umber|Tungsten|Vanguard): (NOT )?LOOTED$");

    /** Ligne « Frozen Corpses » du Tab : {type, « 1 » si déjà ouvert}, ou null. */
    public static String[] tab(String line) {
        Matcher m = TAB.matcher(line.trim());
        return m.matches() ? new String[]{m.group(1).toUpperCase(java.util.Locale.ROOT), m.group(2) == null ? "1" : "0"} : null;
    }

    /** Position envoyée dans le chat de la party. @param label texte entre parenthèses, ou null */
    public record Shared(String player, int x, int y, int z, String label) {}

    private static final Pattern SHARED = Pattern.compile("^Party > (?:[^\\w\\[]+ ?)?(?:\\[[^\\]]+\\] )?(\\w{1,16})[^:]*: .*?x: ?(-?\\d{1,5}),? y: ?(-?\\d{1,3}),? z: ?(-?\\d{1,5})(?:.*?\\(([^)]{1,30})\\))?");

    /** « Party > [MVP+] Nom: x: -138, y: 4, z: -170 | (Vanguard Corpse) » : même forme que SkyHanni et Skyblocker. */
    public static Shared shared(String raw) {
        Matcher m = SHARED.matcher(Tracker.clean(raw).replace('»', '>'));
        if (!m.find()) return null;
        return new Shared(m.group(1), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)), m.group(5));
    }

    public static String share(int x, int y, int z, String label) {
        return "x: " + x + ", y: " + y + ", z: " + z + (label == null ? "" : " | (" + label + ")");
    }
}
