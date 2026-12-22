package fr.rate.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Coupe les animations et titres de drop des autres mods, pour ne garder que l'animation de Rate.
 * Seules les valeurs true/false concernées sont remplacées dans leurs fichiers de réglages : tout le reste
 * (commentaires, mise en page, autres réglages) est gardé au caractère près. À appeler avant que ces mods les lisent.
 */
public final class OtherMods {
    private OtherMods() {}

    /** @param paths réglages true/false à couper */
    public record Mod(String id, String name, String file, List<String> paths) {}

    public static final List<Mod> ALL = List.of(
            new Mod("skyblocker", "Skyblocker", "skyblocker.json", List.of(
                    "general.specialEffects.rareDropEffects", "general.specialEffects.rareDyeDropEffects",
                    "general.specialEffects.trophyDropEffects", "general.specialEffects.rareDungeonDropEffects")),
            new Mod("cariboustonks", "CaribouStonks", "cariboustonks.json", List.of("uiAndVisuals.rareDropVisualEffect")),
            new Mod("skyhanni", "SkyHanni", "skyhanni/config.json", List.of(
                    "misc.tracker.itemTracker.warnings.title",
                    "slayer.itemProfitTracker.perTrackerConfig.trackerConfig.itemTracker.warnings.title",
                    "fishing.fishingProfitTracker.perTrackerConfig.trackerConfig.itemTracker.warnings.title",
                    "event.diana.dianaProfitTracker.perTrackerConfig.trackerConfig.itemTracker.warnings.title")),
            new Mod("feesh", "Feesh", "feesh/config.jsonc", List.of("Alerts.alertOnRareDrops")),
            new Mod("rfu", "RFU", "rfu/settings.jsonc", List.of("Drops.rareDrop.enabled")));

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Coupure activée ? Sans choix de l'utilisateur : seulement si une version précédente de Rate coupait déjà quelque chose. */
    public static boolean enabled(Boolean choice, Path configDir) {
        if (choice != null) return choice;
        try {
            return enabled(null, readCut(configDir.resolve("rate").resolve("other_mods.json")));
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean enabled(Boolean choice, Map<String, Set<String>> cut) {
        return choice != null ? choice : cut.values().stream().anyMatch(s -> !s.isEmpty());
    }

    private static Map<String, Set<String>> readCut(Path stateFile) throws IOException {
        if (!Files.exists(stateFile)) return new LinkedHashMap<>();
        Map<String, Set<String>> m = GSON.fromJson(Files.readString(stateFile, StandardCharsets.UTF_8), new TypeToken<Map<String, Set<String>>>() {}.getType());
        return m != null ? m : new LinkedHashMap<>();
    }

    /**
     * Applique les choix de l'utilisateur ({@link RateConfig#muteOtherMods}, {@link RateConfig#keepAnimations}). Ne lève jamais d'exception : au pire, rien ne change.
     * @return ce qui a été fait, pour le journal
     */
    public static List<String> apply(Path configDir) {
        List<String> log = new ArrayList<>();
        Path rate = configDir.resolve("rate"), stateFile = rate.resolve("other_mods.json");
        Set<String> keep = new HashSet<>();
        Boolean choice = null;
        Map<String, Set<String>> cut = new LinkedHashMap<>(); // ce que Rate a coupé lui-même : seul ça est rallumé
        try {
            Path rules = rate.resolve("rules.json");
            if (Files.exists(rules)) {
                JsonObject o = JsonParser.parseString(Files.readString(rules, StandardCharsets.UTF_8)).getAsJsonObject();
                if (o.has("muteOtherMods") && o.get("muteOtherMods").isJsonPrimitive()) choice = o.get("muteOtherMods").getAsBoolean();
                if (o.has("keepAnimations")) o.getAsJsonArray("keepAnimations").forEach(e -> keep.add(e.getAsString()));
            }
            cut.putAll(readCut(stateFile));
        } catch (Exception e) {
            log.add("réglages de Rate illisibles : " + e);
            return log; // dans le doute on ne touche à rien
        }
        boolean mute = enabled(choice, cut);
        for (Mod mod : ALL) {
            Path f = configDir.resolve(mod.file());
            if (!Files.isRegularFile(f)) continue;
            try {
                boolean on = !mute || keep.contains(mod.id());
                Set<String> mine = cut.computeIfAbsent(mod.id(), k -> new java.util.TreeSet<>());
                Set<String> targets = new HashSet<>(on ? mine : mod.paths());
                if (targets.isEmpty()) continue;
                String text = Files.readString(f, StandardCharsets.UTF_8);
                Set<String> changed = new HashSet<>();
                String out = set(text, targets, on, changed);
                if (!changed.isEmpty()) {
                    Path bak = rate.resolve("sauvegarde-mods").resolve(mod.id() + "-" + f.getFileName());
                    Files.createDirectories(bak.getParent());
                    if (!Files.exists(bak)) Files.copy(f, bak); // l'original, une seule fois
                    Path tmp = f.resolveSibling(f.getFileName() + ".rate-tmp");
                    Files.writeString(tmp, out, StandardCharsets.UTF_8);
                    Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
                    log.add(mod.name() + " : " + changed.size() + (on ? " réglage(s) rallumé(s)" : " animation(s) coupée(s)"));
                }
                if (on) mine.clear();
                else mine.addAll(changed);
            } catch (Exception e) {
                log.add(mod.name() + " non modifié : " + e);
            }
        }
        try {
            Files.createDirectories(rate);
            Files.writeString(stateFile, GSON.toJson(cut), StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.add("état non enregistré : " + e);
        }
        return log;
    }

    /** Met à {@code value} les booléens situés à ces chemins ; le reste du texte (JSON avec ou sans commentaires) ne bouge pas. */
    static String set(String s, Set<String> paths, boolean value, Set<String> changed) {
        StringBuilder out = new StringBuilder();
        Deque<String> path = new ArrayDeque<>(); // chemin des objets ouverts
        String key = null;
        int copied = 0, i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                while (i < n && s.charAt(i) != '\n') i++;
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                int e = s.indexOf("*/", i + 2);
                if (e < 0) throw new IllegalArgumentException("commentaire non fermé");
                i = e + 2;
            } else if (c == '"') {
                int st = ++i;
                while (i < n && s.charAt(i) != '"') i += s.charAt(i) == '\\' ? 2 : 1;
                if (i >= n) throw new IllegalArgumentException("texte non fermé");
                String str = s.substring(st, i++);
                int k = i;
                while (k < n && Character.isWhitespace(s.charAt(k))) k++;
                if (k < n && s.charAt(k) == ':') {
                    key = str;
                    i = k + 1;
                } else {
                    key = null;
                }
            } else if (c == '{' || c == '[') {
                String parent = path.isEmpty() ? "" : path.peek();
                path.push(c == '[' ? parent + "[]." : key == null ? parent : parent + key + ".");
                key = null;
                i++;
            } else if (c == '}' || c == ']') {
                path.pop();
                key = null;
                i++;
            } else if (key != null && (s.startsWith("true", i) || s.startsWith("false", i))) {
                boolean cur = c == 't';
                int len = cur ? 4 : 5;
                String full = path.peek() + key;
                if (cur != value && paths.contains(full)) {
                    out.append(s, copied, i).append(value);
                    copied = i + len;
                    changed.add(full);
                }
                i += len;
                key = null;
            } else {
                i++;
            }
        }
        if (!path.isEmpty()) throw new IllegalArgumentException("fichier incomplet");
        return out.append(s, copied, n).toString();
    }
}
