package fr.rate.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Quelles dyes montrer selon ce que tu fais, et comment les ranger. */
public final class DyeAuto {
    private DyeAuto() {}

    /** Façons d'avoir une dye, dans l'ordre de l'écran. */
    public static final List<String> GROUPS = List.of("Fishing", "Slayers", "Diana", "Mining", "Garden", "Foraging", "Donjons et Kuudra", "Mobs", "Autres");

    private static final Map<String, String> GROUP = Map.ofEntries(Map.entry("Wild Strawberry Dye", "Garden"), Map.entry("Dung Dye", "Garden"), Map.entry("Brass Dye", "Garden"),
            Map.entry("Mango Dye", "Foraging"), Map.entry("Emerald Dye", "Foraging"), Map.entry("Livid Dye", "Donjons et Kuudra"), Map.entry("Necron Dye", "Donjons et Kuudra"),
            Map.entry("Secret Dye", "Donjons et Kuudra"), Map.entry("Tentacle Dye", "Donjons et Kuudra"), Map.entry("Cyclamen Dye", "Mobs"), Map.entry("Pearlescent Dye", "Mobs"),
            Map.entry("Bone Dye", "Mobs"), Map.entry("Celadon Dye", "Mobs"), Map.entry("Periwinkle Dye", "Mobs"), Map.entry("Pelt Dye", "Mobs"));

    public static String group(DyeCalc.Dye d) {
        return switch (d.activity()) {
            case "fishing" -> "Fishing";
            case "diana" -> "Diana";
            case Mining.GROUP -> "Mining";
            case DyeCalc.OTHER -> GROUP.getOrDefault(d.name(), Lang.t("Autres"));
            default -> "Slayers";
        };
    }

    /** Dyes d'un groupe : celles que tu as le plus de chances d'avoir d'abord dans la liste d'origine. */
    public static List<DyeCalc.Dye> in(String group) {
        List<DyeCalc.Dye> out = new ArrayList<>();
        for (DyeCalc.Dye d : DyeCalc.dyes()) if (group(d).equals(group)) out.add(d);
        return out;
    }

    /**
     * @param a      activité de la session affichée, ou null
     * @param spooky des mobs du Spooky Festival ont été pêchés dans cette session
     * @param doing  activité du moment (voir {@link SoundPlace})
     * @param floor  étage du donjon (« M5 », « M7 »), ou null
     * @return noms des dyes, vide si rien ne correspond
     */
    public static List<String> names(RateConfig.Activity a, boolean spooky, String doing, String zone, String island, String floor) {
        String z = zone == null ? "" : zone.toLowerCase(Locale.ROOT), i = island == null ? "" : island.toLowerCase(Locale.ROOT);
        // ce que tu fais maintenant passe avant une session pas encore fermée
        if (SoundPlace.FARMING.equals(doing)) {
            return z.contains("garden") || i.contains("garden") || z.startsWith("plot") ? List.of("Wild Strawberry Dye", "Dung Dye", "Brass Dye") : List.of("Wild Strawberry Dye");
        }
        if (z.contains("kuudra") || i.contains("kuudra")) return List.of("Tentacle Dye");
        if (SoundPlace.DUNGEONS.equals(doing)) return "M5".equals(floor) ? List.of("Livid Dye", "Secret Dye") : "M7".equals(floor) ? List.of("Necron Dye", "Secret Dye") : List.of("Secret Dye");
        if (SoundPlace.FORAGING.equals(doing)) return List.of("Mango Dye");
        if (a != null && "fishing".equals(a.group)) return fishing(a.id, spooky);
        if (a != null && Mining.is(a)) return mining(a.id);
        if (a != null) {
            for (DyeCalc.Dye d : DyeCalc.dyes()) if (d.activity().equals(a.id)) return List.of(d.name());
        }
        String mine = Mining.place(zone, island);
        if (mine != null) return mining(mine);
        if (z.contains("trapper")) return List.of("Pelt Dye");
        if (i.equals("the end")) return List.of("Pearlescent Dye");
        if (i.equals("crimson isle")) return List.of("Cyclamen Dye");
        return List.of();
    }

    private static List<String> mining(String place) {
        return switch (place) {
            case Mining.CORPSE -> List.of("Frostbitten Dye", "Nyanza Dye");
            case Mining.GLACITE -> List.of("Nyanza Dye", "Frostbitten Dye", "Fossil Dye");
            case Mining.HOLLOWS -> List.of("Jade Dye", "Nyanza Dye");
            default -> List.of("Nyanza Dye");
        };
    }

    private static List<String> fishing(String place, boolean spooky) {
        Set<String> out = new LinkedHashSet<>();
        for (FishingData.Location l : FishingData.get().locations) {
            if (!l.id.equals(place)) continue;
            for (FishingData.Creature c : l.creatures) {
                if (c.event || c.dye == null) continue;
                switch (c.dye) {
                    case "aq" -> out.add("Aquamarine Dye");
                    case "mag" -> out.add("Carmine Dye");
                    case "ice" -> out.add("Iceberg Dye");
                    default -> { }
                }
            }
        }
        if (out.isEmpty()) out.add("Aquamarine Dye");
        out.add("Treasure Dye");
        if (spooky) out.add("Midnight Dye");
        return new ArrayList<>(out);
    }
}
