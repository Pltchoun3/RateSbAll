package fr.rate.core;

import java.util.List;
import java.util.Locale;

/** Range les sons par activité (pêche, minage, farming…) et par lieu. Une clé de lieu s'écrit « Farming · The Garden ». */
public final class SoundPlace {
    private SoundPlace() {}

    public static final String FISHING = "Fishing", MINING = "Mining", FARMING = "Farming", FORAGING = "Foraging", DIANA = "Diana", SLAYER = "Slayer",
            DUNGEONS = "Dungeons", COMBAT = "Combat", MENUS = "Menus", OTHER = "Autre";
    public static final List<String> ORDER = List.of(FISHING, MINING, FARMING, FORAGING, DIANA, SLAYER, DUNGEONS, COMBAT, MENUS, OTHER);

    /** Source d'un son dont on ne sait pas qui l'a fait : sa famille. */
    public static final String FAMILY = "~";

    /** Zone du scoreboard sans ce qui change tout le temps : « The Garden x3 », « Plot - 22 », « Pseudo's Museum ». */
    public static String zone(String raw) {
        if (raw == null) return "";
        String z = raw.replaceAll("\\s+x\\d+$", "").trim();
        if (z.startsWith("Plot -") || z.equals("Plot")) return "The Garden";
        if (z.endsWith("'s Museum")) return "Museum";
        if (z.endsWith("'s Island") || z.equals("Your Island")) return "Private Island";
        if (z.startsWith("The Catacombs")) return "The Catacombs";
        return z.equals("None") ? "" : z;
    }

    /** Activité habituelle d'une zone, ou null si on peut y faire n'importe quoi. */
    public static String usual(String zone, String island) {
        String z = zone == null ? "" : zone.toLowerCase(Locale.ROOT), i = island == null ? "" : island.toLowerCase(Locale.ROOT);
        if (z.contains("catacombs") || i.contains("catacombs") || z.contains("kuudra")) return DUNGEONS;
        if (z.contains("garden") || i.contains("garden") || i.contains("farming islands") || z.equals("the barn") || z.equals("mushroom desert") || z.equals("farm")) return FARMING;
        if (Mining.place(zone, island) != null || i.contains("gold mine") || i.contains("deep caverns") || z.contains("dwarven") || z.contains("mineshaft") || z.equals("coal mine")) return MINING;
        if (i.equals("the park") || i.contains("galatea") || z.equals("forest") || z.contains("birch park") || z.contains("spruce woods") || z.contains("dark thicket")
                || z.contains("savanna woodland") || z.contains("jungle island")) return FORAGING;
        if (z.contains("fishing outpost") || i.contains("backwater")) return FISHING;
        if (i.contains("the end") || i.contains("spider") || i.contains("crimson") || z.contains("graveyard")) return COMBAT;
        return null;
    }

    public static String key(String activity, String zone) {
        return zone == null || zone.isEmpty() ? activity : activity + " · " + zone;
    }

    public static String activity(String key) {
        int i = key.indexOf(" · ");
        return i < 0 ? key : key.substring(0, i);
    }

    public static String zoneOf(String key) {
        int i = key.indexOf(" · ");
        return i < 0 ? "" : key.substring(i + 3);
    }

    /** Ancien lieu du carnet (« ⏣ The Garden x2 », « Fishing · Hub ») rangé comme les nouveaux, ou null s'il ne dit rien. */
    public static String old(String where) {
        if (where == null || where.equals("Ailleurs")) return null;
        if (!where.startsWith("⏣")) return ORDER.contains(activity(where)) ? where : null;
        String z = zone(where.substring(1).trim());
        if (z.isEmpty()) return null;
        String u = usual(z, null);
        return key(u == null ? OTHER : u, z);
    }

    // ---- portée d'une règle : « @lieu » ou « @lieu#source »

    public static String scope(String place, String source) {
        return "@" + place + (source == null ? "" : "#" + source);
    }

    /** Lieu d'une portée « @lieu#source », ou null si ce n'est pas une portée de lieu. */
    public static String placeOf(String scope) {
        if (scope == null || !scope.startsWith("@")) return null;
        int i = scope.indexOf('#');
        return i < 0 ? scope.substring(1) : scope.substring(1, i);
    }

    /** Texte d'une portée pour l'écran : « Farming · The Garden · Toi ». */
    public static String scopeName(String scope) {
        if (scope == null || !scope.startsWith("@")) return scope;
        int i = scope.indexOf('#');
        String p = i < 0 ? scope.substring(1) : scope.substring(1, i);
        return Lang.t(activity(p)) + (zoneOf(p).isEmpty() ? "" : " · " + zoneOf(p)) + (i < 0 ? "" : " · " + Lang.t(sourceName(scope.substring(i + 1))));
    }

    public static String sourceName(String source) {
        return switch (source) {
            case FAMILY + SoundNames.BLOCK -> Lang.t("Blocs");
            case FAMILY + SoundNames.MOB -> Lang.t("Mobs sans nom");
            case FAMILY + SoundNames.YOU -> Lang.t("Joueurs");
            case FAMILY + SoundNames.OTHER -> Lang.t("Effets et interface");
            default -> source;
        };
    }
}
