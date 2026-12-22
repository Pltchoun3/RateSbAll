package fr.rate.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reconnaît les messages de capture (« You caught a Sea Walker ») pour pouvoir les cacher dans le chat, créature par créature :
 * le message d'origine du jeu, et ceux des mods qui le remplacent (RFU, Feesh…).
 */
public final class CatchMessages {
    private CatchMessages() {}

    private static final Pattern CAUGHT = Pattern.compile(
            "^(?:[A-Z ]+! )?You (?:caught|reeled in) (?:(an?|the|two|2x?|x2) )?(.+?)[.!]*$", Pattern.CASE_INSENSITIVE);

    /** Nom de la créature annoncée par ce message, ou null si ce n'est pas un message de capture. */
    public static String creature(String raw) {
        String msg = Tracker.clean(raw);
        if (msg.isEmpty()) return null;
        Object[] hit = FishingData.byMessage(msg);
        if (hit == null) {
            Matcher m = CAUGHT.matcher(msg);
            if (!m.matches()) return null;
            for (String n : singulars(m.group(2))) {
                hit = FishingData.byName(n);
                if (hit != null) break;
            }
        }
        return hit == null ? null : ((FishingData.Creature) hit[1]).name;
    }

    /** « Sea Leeches » → Sea Leeches, Sea Leeche, Sea Leech… (double hook écrit au pluriel). */
    private static List<String> singulars(String n) {
        List<String> out = new ArrayList<>(List.of(n, "The " + n));
        if (n.endsWith("s")) out.add(n.substring(0, n.length() - 1));
        if (n.endsWith("es")) out.add(n.substring(0, n.length() - 2));
        if (n.endsWith("ies")) out.add(n.substring(0, n.length() - 3) + "y");
        if (n.endsWith("ves")) out.add(n.substring(0, n.length() - 3) + "f");
        if (n.toLowerCase(java.util.Locale.ROOT).endsWith("men")) out.add(n.substring(0, n.length() - 3) + "man");
        return out;
    }

    public static boolean hidden(String raw, RateConfig cfg) {
        if (cfg == null || cfg.hiddenCatches.isEmpty()) return false;
        String c = creature(raw);
        return c != null && cfg.hiddenCatches.contains(c);
    }
}
