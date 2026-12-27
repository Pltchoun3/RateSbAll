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
 * Coupe les animations de drop des autres mods et les fonctions en double choisies par l'utilisateur ({@link Rivals}).
 * Seules les valeurs concernées sont remplacées dans leurs fichiers de réglages : tout le reste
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

    /** Les mêmes, plus ceux qui n'ont pas d'animation de drop mais des fonctions en double ({@link Rivals}). */
    public static final List<Mod> MODS;

    static {
        List<Mod> l = new ArrayList<>(ALL);
        l.add(new Mod("skyocean", "SkyOcean", "skyocean/config.jsonc", List.of()));
        l.add(new Mod("skysoft", "Skysoft", "skysoft/skysoft.json", List.of()));
        l.add(new Mod("sbo", "SBO", "sbo/config.jsonc", List.of()));
        l.add(new Mod("dyeaddons", "DyeAddons", "dyeaddons/config.jsonc", List.of()));
        l.add(new Mod("enhancedsoundcontrol", "Enhanced Sound Control", "enhancedsoundcontrol.json", List.of()));
        MODS = List.copyOf(l);
    }

    public static String name(String id) {
        for (Mod m : MODS) if (m.id().equals(id)) return m.name();
        return id;
    }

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
        if (choice != null) return choice;
        for (Mod m : ALL) for (String p : m.paths()) if (cut.getOrDefault(m.id(), Set.of()).contains(p)) return true; // les animations seulement
        return false;
    }

    static Map<String, Set<String>> readCut(Path stateFile) throws IOException {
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
        Set<String> keep = new HashSet<>(), dup = new HashSet<>();
        Boolean choice = null;
        Map<String, Set<String>> cut = new LinkedHashMap<>(); // ce que Rate a coupé lui-même : seul ça est rallumé
        try {
            Path rules = rate.resolve("rules.json");
            if (Files.exists(rules)) {
                JsonObject o = JsonParser.parseString(Files.readString(rules, StandardCharsets.UTF_8)).getAsJsonObject();
                if (o.has("muteOtherMods") && o.get("muteOtherMods").isJsonPrimitive()) choice = o.get("muteOtherMods").getAsBoolean();
                if (o.has("keepAnimations")) o.getAsJsonArray("keepAnimations").forEach(e -> keep.add(e.getAsString()));
                if (o.has("modOff")) o.getAsJsonArray("modOff").forEach(e -> dup.add(e.getAsString()));
            }
            cut.putAll(readCut(stateFile));
        } catch (Exception e) {
            log.add("réglages de Rate illisibles : " + e);
            return log; // dans le doute on ne touche à rien
        }
        boolean mute = enabled(choice, cut);
        for (Mod mod : MODS) {
            Path f = configDir.resolve(mod.file());
            if (!Files.isRegularFile(f)) continue;
            try {
                Set<String> mine = cut.computeIfAbsent(mod.id(), k -> new java.util.TreeSet<>());
                Map<String, String> off = new java.util.HashMap<>(), back = new java.util.HashMap<>(); // chemin → valeur à écrire
                if (mute && !keep.contains(mod.id())) for (String p : mod.paths()) off.put(p, "false");
                for (String p : Rivals.chosen(mod.id(), dup)) off.put(path(p), offValue(p));
                for (String p : mine) if (!off.containsKey(path(p))) back.put(path(p), p.equals(path(p)) ? "true" : offValue(p));
                if (off.isEmpty() && back.isEmpty()) continue;
                String text = Files.readString(f, StandardCharsets.UTF_8);
                Map<String, String> cutNow = new java.util.HashMap<>();
                Set<String> changed = new HashSet<>(), restored = new HashSet<>();
                String out = edit(text, (path, value) -> {
                    String no = off.get(path), yes = back.get(path);
                    if (no != null && !no.equals(value) && value.startsWith("\"") == no.startsWith("\"")) {
                        cutNow.put(path, value.equals("true") ? path : path + "=" + value.substring(1, value.length() - 1));
                        changed.add(path);
                        return no;
                    }
                    // rallumé seulement si c'est encore éteint : un choix fait entre-temps dans l'autre mod est gardé
                    if (yes != null && (value.equals("false") || value.equalsIgnoreCase("\"off\"")) && value.startsWith("\"") == yes.startsWith("\"")) {
                        changed.add(path);
                        restored.add(path);
                        return yes;
                    }
                    return null;
                });
                if (!changed.isEmpty()) {
                    Path bak = rate.resolve("sauvegarde-mods").resolve(mod.id() + "-" + f.getFileName());
                    Files.createDirectories(bak.getParent());
                    if (!Files.exists(bak)) Files.copy(f, bak); // l'original, une seule fois
                    Path tmp = f.resolveSibling(f.getFileName() + ".rate-tmp");
                    Files.writeString(tmp, out, StandardCharsets.UTF_8);
                    Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
                    if (!cutNow.isEmpty()) log.add(mod.name() + " : " + cutNow.size() + " fonction(s) coupée(s)");
                    if (!restored.isEmpty()) log.add(mod.name() + " : " + restored.size() + " réglage(s) rallumé(s)");
                }
                mine.removeIf(p -> back.containsKey(path(p)) || cutNow.containsKey(path(p)));
                mine.addAll(cutNow.values());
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

    /** « chemin=VALEUR » → chemin. */
    static String path(String spec) {
        int i = spec.indexOf('=');
        return i < 0 ? spec : spec.substring(0, i);
    }

    /** Valeur écrite dans le fichier : false, ou la valeur donnée après « = », entre guillemets. */
    static String offValue(String spec) {
        int i = spec.indexOf('=');
        return i < 0 ? "false" : '"' + spec.substring(i + 1) + '"';
    }

    /** Met à {@code value} les booléens situés à ces chemins. */
    static String set(String s, Set<String> paths, boolean value, Set<String> changed) {
        String v = String.valueOf(value);
        return edit(s, (path, cur) -> !paths.contains(path) || cur.startsWith("\"") || cur.equals(v) || !changed.add(path) ? null : v);
    }

    /**
     * Parcourt les valeurs true/false et texte ; {@code change} reçoit (chemin, valeur telle qu'écrite) et rend la nouvelle, ou null.
     * Le reste du texte (JSON avec ou sans commentaires) ne bouge pas.
     */
    static String edit(String s, java.util.function.BinaryOperator<String> change) {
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
                    String now = key == null ? null : change.apply(path.peek() + key, s.substring(st - 1, i));
                    if (now != null) {
                        out.append(s, copied, st - 1).append(now);
                        copied = i;
                    }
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
                int len = c == 't' ? 4 : 5;
                String now = change.apply(path.peek() + key, s.substring(i, i + len));
                if (now != null) {
                    out.append(s, copied, i).append(now);
                    copied = i + len;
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
