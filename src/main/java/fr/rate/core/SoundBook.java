package fr.rate.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Carnet des sons du jeu : chaque son entendu, combien de fois, quand, et où (activité en cours ou zone du
 * scoreboard). Sert à l'écran des sons pour couper ou remplacer n'importe quel son de SkyBlock.
 * Enregistré dans config/rate/sounds_seen.json.
 */
public final class SoundBook {
    public static class Seen {
        public String category;
        public long count;
        public long first;
        public long last;
        /** Où le son a été entendu → nombre de fois. */
        public Map<String, Long> where = new LinkedHashMap<>();
        /** Qui fait ce son (sea creature la plus proche quand il a joué) → nombre de fois. */
        public Map<String, Long> sources = new LinkedHashMap<>();
    }

    /** Un son entendu récemment (pour « le son qui vient de jouer »). */
    public record Recent(String id, String where, long time, boolean changed) {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int MAX_WHERE = 12;

    private final Path file;
    private Map<String, Seen> seen = new TreeMap<>();
    private final ArrayDeque<Recent> recent = new ArrayDeque<>();
    private boolean dirty;

    public SoundBook(Path file) {
        this.file = file;
    }

    public synchronized void load() {
        if (file == null || !Files.exists(file)) return;
        try {
            Map<String, Seen> m = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), new TypeToken<TreeMap<String, Seen>>() {}.getType());
            if (m != null) seen = new TreeMap<>(m);
        } catch (Exception e) {
            System.err.println("[Rate] sounds_seen.json illisible : " + e);
        }
    }

    public synchronized void saveIfDirty() {
        if (!dirty || file == null) return;
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(seen), StandardCharsets.UTF_8);
            dirty = false;
        } catch (Exception e) {
            System.err.println("[Rate] Impossible d'enregistrer sounds_seen.json : " + e);
        }
    }

    /** Note un son joué par le jeu. */
    public synchronized void record(String id, String category, String where, long now, boolean changed) {
        record(id, category, where, null, now, changed);
    }

    /** @param source créature qui a fait le son (ou null) */
    public synchronized void record(String id, String category, String where, String source, long now, boolean changed) {
        Seen s = seen.computeIfAbsent(id, k -> new Seen());
        if (s.count == 0) s.first = now;
        s.count++;
        s.last = now;
        if (category != null) s.category = category;
        if (where != null) {
            if (s.where.containsKey(where) || s.where.size() < MAX_WHERE) s.where.merge(where, 1L, Long::sum);
        }
        if (source != null) {
            if (s.sources == null) s.sources = new LinkedHashMap<>();
            if (s.sources.containsKey(source) || s.sources.size() < MAX_WHERE) s.sources.merge(source, 1L, Long::sum);
        }
        recent.addFirst(new Recent(id, where, now, changed));
        while (recent.size() > 40) recent.removeLast();
        dirty = true;
    }

    public synchronized Seen get(String id) {
        return seen.get(id);
    }

    /** Tous les sons entendus, du plus fréquent au moins fréquent. */
    public synchronized List<String> ids() {
        List<String> out = new ArrayList<>(seen.keySet());
        out.sort((a, b) -> Long.compare(seen.get(b).count, seen.get(a).count));
        return out;
    }

    /** Sons récents, du plus récent au plus ancien, sans doublons consécutifs. */
    public synchronized List<Recent> recent(int max) {
        List<Recent> out = new ArrayList<>();
        for (Recent r : recent) {
            if (!out.isEmpty() && out.get(out.size() - 1).id().equals(r.id())) continue;
            out.add(r);
            if (out.size() >= max) break;
        }
        return out;
    }

    /** Lieu principal d'un son (là où il a été le plus entendu). */
    public synchronized String mainPlace(String id) {
        Seen s = seen.get(id);
        if (s == null || s.where.isEmpty()) return "";
        return s.where.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("");
    }

    /** Sons entendus de cette créature, du plus fréquent au moins fréquent. */
    public synchronized List<String> soundsOf(String source) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Seen> e : seen.entrySet()) {
            if (e.getValue().sources != null && e.getValue().sources.containsKey(source)) out.add(e.getKey());
        }
        out.sort((a, b) -> Long.compare(seen.get(b).sources.get(source), seen.get(a).sources.get(source)));
        return out;
    }

    /** Sons entendus pendant une activité dont le nom commence par ce préfixe (ex. "Fishing"). */
    public synchronized List<String> heardIn(String prefix) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Seen> e : seen.entrySet()) {
            for (String w : e.getValue().where.keySet()) {
                if (w.startsWith(prefix)) {
                    out.add(e.getKey());
                    break;
                }
            }
        }
        out.sort((a, b) -> Long.compare(seen.get(b).count, seen.get(a).count));
        return out;
    }

    public synchronized int size() {
        return seen.size();
    }

    public synchronized void clear() {
        seen.clear();
        recent.clear();
        dirty = true;
    }
}
