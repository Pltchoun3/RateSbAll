package fr.rate.core;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Retrouve la bonne commande de Rate malgré les majuscules, accents, espaces en trop, mots en plus ou fautes de frappe.
 * « /RATE Edit », « /rate edti », « /rate test dye » ou « /rate prix » marchent toutes.
 */
public final class CommandFix {
    public enum Kind {
        /** Même commande, écrite autrement : on la lance. */
        SAME,
        /** Commande devinée : on la lance en le disant. */
        GUESS,
        /** Devinée, mais elle efface ou termine quelque chose : on demande de la taper en entier. */
        CONFIRM,
        /** Rien de proche : on ouvre le menu. */
        UNKNOWN
    }

    /** @param command commande correcte, sans « / » */
    public record Fix(Kind kind, String command) {}

    /** Jamais lancées sur une supposition. */
    private static final Set<String> CAREFUL = Set.of("reset", "end");
    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("prix", "prices"), Map.entry("son", "sounds"), Map.entry("sons", "sounds"), Map.entry("teinture", "dyes"),
            Map.entry("teintures", "dyes"), Map.entry("editer", "edit"), Map.entry("modifier", "edit"), Map.entry("importer", "import"),
            Map.entry("exporter", "export"), Map.entry("fin", "end"), Map.entry("recharger", "reload"));

    private final Map<String, List<String>> tree = new HashMap<>();

    /** @param path commande déjà connue (« rate testdye ») @param children mots possibles ensuite */
    public void add(String path, List<String> children) {
        tree.put(path, List.copyOf(children));
    }

    static String clean(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_ ]", " ").trim().replaceAll(" +", " ");
    }

    /** Commande de Rate (« rate », « fr ») écrite au début de ce texte, ou null si elle appartient à un autre mod ou au serveur. */
    public String root(String typed) {
        String first = clean(typed).split(" ")[0];
        if (first.equals("rates")) first = "rate";
        return tree.containsKey(first) ? first : null;
    }

    /** @return null si ce n'est pas une commande de Rate */
    public Fix fix(String typed) {
        String path = root(typed);
        if (path == null) return null;
        List<String> words = new ArrayList<>(List.of(clean(typed).split(" ")));
        words.remove(0);
        Kind kind = Kind.SAME;
        while (!words.isEmpty() && !tree.getOrDefault(path, List.of()).isEmpty()) {
            List<String> names = tree.get(path);
            String w = words.remove(0), next = words.isEmpty() ? null : words.get(0);
            String hit = names.contains(w) ? w : null;
            for (String glue : new String[]{"", "_"}) { // « test dye » → testdye, « brick red » → brick_red
                if (hit == null && next != null && names.contains(w + glue + next)) {
                    hit = w + glue + next;
                    words.remove(0);
                }
            }
            if (hit == null) {
                hit = guess(w, names);
                if (hit == null) return new Fix(Kind.UNKNOWN, path);
                kind = Kind.GUESS;
            }
            // « /rate reset peche » : on ne remet pas tout à zéro si autre chose était demandé
            if (CAREFUL.contains(hit) && (kind == Kind.GUESS || !words.isEmpty())) return new Fix(Kind.CONFIRM, path + " " + hit);
            path += " " + hit;
        }
        return new Fix(kind, path);
    }

    private static String guess(String w, List<String> names) {
        String alias = ALIASES.get(w);
        if (alias != null && names.contains(alias)) return alias;
        List<String> starts = names.stream().filter(n -> n.startsWith(w)).toList();
        if (starts.size() == 1 && w.length() >= 2) return starts.get(0);
        int max = w.length() <= 2 ? 0 : w.length() <= 4 ? 1 : 2, best = max + 1;
        Set<String> found = new HashSet<>();
        for (String n : names) {
            int d = distance(w, n);
            if (d < best) {
                best = d;
                found.clear();
            }
            if (d == best && d <= max) found.add(n);
        }
        return found.size() == 1 ? found.iterator().next() : null;
    }

    /** Fautes de frappe entre deux mots ; deux lettres inversées comptent pour une seule. */
    static int distance(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            for (int j = 0; j <= b.length(); j++) {
                if (i == 0 || j == 0) {
                    d[i][j] = i + j;
                    continue;
                }
                int same = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                d[i][j] = Math.min(Math.min(d[i - 1][j], d[i][j - 1]) + 1, d[i - 1][j - 1] + same);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
            }
        }
        return d[a.length()][b.length()];
    }
}
