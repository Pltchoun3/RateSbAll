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
    private static final int MAX_WHERE = 60;

    private final Path file;
    private Map<String, Seen> seen = new TreeMap<>();
    /** Lieu (voir {@link SoundPlace}) → « source TAB son » → nombre de fois. */
    private Map<String, Map<String, Long>> zones = new TreeMap<>();
    private static final int MAX_PER_ZONE = 2500;
    private final ArrayDeque<Recent> recent = new ArrayDeque<>();
    private boolean dirty;

    public SoundBook(Path file) {
        this.file = file;
    }

    private Path zoneFile() {
        String n = file.getFileName().toString();
        return file.resolveSibling(n.contains("seen") ? n.replace("seen", "zones") : "zones_" + n);
    }

    public synchronized void load() {
        if (file == null) return;
        loadSeen();
        try {
            if (Files.exists(zoneFile())) {
                Map<String, Map<String, Long>> z = GSON.fromJson(Files.readString(zoneFile(), StandardCharsets.UTF_8), new TypeToken<TreeMap<String, LinkedHashMap<String, Long>>>() {}.getType());
                if (z != null) zones = new TreeMap<>(z);
                return;
            }
        } catch (Exception e) {
            System.err.println("[Rate] sounds_zones.json illisible : " + e);
        }
        // première fois : on range ce qui avait déjà été entendu
        for (Map.Entry<String, Seen> e : seen.entrySet()) {
            if (e.getValue().where == null) continue;
            for (Map.Entry<String, Long> w : e.getValue().where.entrySet()) {
                String place = SoundPlace.old(w.getKey());
                if (place != null) inZone(place, null, e.getKey(), w.getValue());
            }
        }
    }

    private void inZone(String place, String source, String id, long n) {
        Map<String, Long> z = zones.computeIfAbsent(place, k -> new LinkedHashMap<>());
        String k = (source == null ? SoundPlace.FAMILY + SoundNames.family(id) : source) + "\t" + id;
        if (z.containsKey(k) || z.size() < MAX_PER_ZONE) z.merge(k, n, Long::sum);
        dirty = true;
    }

    /** Note un son dans le lieu où tu es. @param source qui l'a fait, ou null */
    public synchronized void recordZone(String place, String source, String id) {
        inZone(place, source, id, 1);
    }

    /** Lieux de cette activité, du plus au moins bruyant. */
    public synchronized List<String> places(String activity) {
        List<String> out = new ArrayList<>();
        for (String p : zones.keySet()) if (SoundPlace.activity(p).equals(activity)) out.add(p);
        out.sort((a, b) -> Long.compare(total(b), total(a)));
        return out;
    }

    private long total(String place) {
        long n = 0;
        for (long v : zones.get(place).values()) n += v;
        return n;
    }

    /** Sons d'un lieu : source → son → nombre de fois, les plus fréquents d'abord. */
    public synchronized Map<String, Map<String, Long>> inPlace(String place) {
        Map<String, Map<String, Long>> out = new LinkedHashMap<>();
        List<Map.Entry<String, Long>> all = new ArrayList<>(zones.getOrDefault(place, Map.of()).entrySet());
        all.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        for (Map.Entry<String, Long> e : all) {
            int t = e.getKey().indexOf('\t');
            out.computeIfAbsent(e.getKey().substring(0, t), k -> new LinkedHashMap<>()).put(e.getKey().substring(t + 1), e.getValue());
        }
        return out;
    }

    private void loadSeen() {
        if (!Files.exists(file)) return;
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
            Files.writeString(zoneFile(), GSON.toJson(zones), StandardCharsets.UTF_8);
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
        zones.clear();
        recent.clear();
        dirty = true;
    }
}
