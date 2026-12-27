package fr.rate.core;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lit l'info-bulle des messages "[Sacks] +48 items, -3 items." : une ligne par objet,
 * ex. "  +48 Ancient Claw (Mythological Sack)" (ajouté) ou "  -3 Griffin Feather (Mythological Sack)" (retiré).
 * Une ligne sans signe prend le sens de la section où elle est ("Added items:" / "Removed items:").
 */
public final class SackParser {
    private static final Pattern LINE = Pattern.compile("^\\s*([+-])?\\s*([\\d,]+)x?\\s+(.+?)(?:\\s*\\([^()]*Sack[^()]*\\))?\\s*$");

    private SackParser() {}

    public record Changes(Map<String, Long> added, Map<String, Long> removed) {}

    public static boolean isSackMessage(String plain) {
        return Tracker.clean(plain).startsWith("[Sacks]");
    }

    public static Changes parse(String hoverText) {
        Map<String, Long> added = new LinkedHashMap<>(), removed = new LinkedHashMap<>();
        int section = 0; // 1 = ajoutés, -1 = retirés
        for (String raw : hoverText.split("\n")) {
            String line = Tracker.clean(raw);
            String low = line.toLowerCase(java.util.Locale.ROOT);
            if (low.startsWith("added")) {
                section = 1;
                continue;
            }
            if (low.startsWith("removed")) {
                section = -1;
                continue;
            }
            Matcher m = LINE.matcher(line);
            if (!m.matches()) continue;
            String item = m.group(3).trim();
            if (item.isEmpty() || item.endsWith(":") || item.matches("(?i)(?:other|more)(?: other)? items?\\.?")) continue; // « 297 other items. » : liste coupée par le jeu
            int sign = m.group(1) != null ? (m.group(1).equals("-") ? -1 : 1) : section;
            if (sign == 0) continue;
            (sign > 0 ? added : removed).merge(item, Long.parseLong(m.group(2).replace(",", "")), Long::sum);
        }
        return new Changes(added, removed);
    }

    /**
     * Objets compactés tout seuls par le sack : « -160 Raw Cod » et « +1 Enchanted Raw Cod » dans le même message.
     * Aussi au niveau suivant : « -160 Enchanted Raw Cod » et « +1 Enchanted Cooked Cod ».
     * Ils n'ont pas été sortis à la main : leur retour suivant est bien un drop.
     */
    public static java.util.Set<String> compacted(Changes ch) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (String r : ch.removed().keySet()) if (ch.added().containsKey("Enchanted " + r)) out.add(r);
        for (Map.Entry<String, Long> r : ch.removed().entrySet()) {
            if (!r.getKey().startsWith("Enchanted ") || r.getValue() % 160 != 0) continue;
            for (Map.Entry<String, Long> a : ch.added().entrySet()) {
                if (a.getValue() * 160 >= r.getValue() && (MinionBook.compactsTo(r.getKey(), a.getKey()) || sameWord(r.getKey(), a.getKey()))) out.add(r.getKey());
            }
        }
        return out;
    }

    /** « Enchanted Raw Cod » et « Enchanted Cooked Cod » : un mot en commun, même court. */
    private static boolean sameWord(String a, String b) {
        java.util.List<String> w = java.util.List.of(b.split(" "));
        if (a.equals(b)) return false;
        for (String x : a.split(" ")) if (!x.equals("Enchanted") && !x.equals("Raw") && !x.equals("Block") && w.contains(x)) return true;
        return false;
    }

    /** Objets ajoutés seulement. */
    public static Map<String, Long> added(String hoverText) {
        return parse(hoverText).added();
    }
}
