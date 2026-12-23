package fr.rate.core;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pause et remise à zéro de chaque colonne du HUD, séparément. Seul l'affichage de la session en cours change :
 * la vraie session continue d'être comptée et enregistrée en entier dans l'historique.
 */
public final class PartView {
    /** Par colonne puis par session : ce qui est retiré de l'affichage (avant la remise à zéro, et pendant les pauses). */
    private final Map<String, Map<String, Session>> base = new HashMap<>();
    /** Par colonne en pause puis par session : la session au moment de la pause. */
    private final Map<String, Map<String, Session>> frozen = new HashMap<>();
    private final Set<String> paused = new HashSet<>();

    private static String key(Session s) {
        return s.activity + "@" + s.start;
    }

    public synchronized boolean paused(String part) {
        return paused.contains(part);
    }

    /** Cette colonne n'affiche pas la session telle quelle. */
    public synchronized boolean active(String part) {
        return paused.contains(part) || !base.getOrDefault(part, Map.of()).isEmpty();
    }

    public synchronized void togglePause(String part, List<Session> open) {
        prune(part, open);
        if (paused.add(part)) {
            Map<String, Session> f = new HashMap<>();
            for (Session s : open) f.put(key(s), Stats.total(List.of(s), s.activity));
            frozen.put(part, f);
            return;
        }
        paused.remove(part);
        Map<String, Session> f = frozen.remove(part);
        for (Session s : open) { // tout ce qui s'est passé pendant la pause est retiré de la colonne
            Session during = minus(s, f == null ? null : f.get(key(s)));
            Session b = base.computeIfAbsent(part, k -> new HashMap<>()).get(key(s));
            base.get(part).put(key(s), b == null ? during : Stats.total(List.of(b, during), s.activity));
        }
    }

    /** La colonne repart de zéro. En pause, elle reste en pause. */
    public synchronized void reset(String part, List<Session> open) {
        prune(part, open);
        Map<String, Session> b = base.computeIfAbsent(part, k -> new HashMap<>()), f = frozen.get(part);
        for (Session s : open) {
            Session now = f == null ? s : f.get(key(s));
            if (now != null) b.put(key(s), Stats.total(List.of(now), s.activity));
        }
    }

    /** Session à afficher dans cette colonne. */
    public synchronized Session view(String part, Session s) {
        if (!active(part)) return s;
        Session now = s;
        if (paused.contains(part)) {
            now = frozen.getOrDefault(part, Map.of()).get(key(s));
            if (now == null) { // session commencée pendant la pause
                now = new Session();
                now.activity = s.activity;
            }
        }
        return minus(now, base.getOrDefault(part, Map.of()).get(key(s)));
    }

    private void prune(String part, Collection<Session> open) {
        Set<String> keys = new HashSet<>();
        for (Session s : open) keys.add(key(s));
        if (base.containsKey(part)) base.get(part).keySet().retainAll(keys);
        if (frozen.containsKey(part)) frozen.get(part).keySet().retainAll(keys);
    }

    static Session minus(Session a, Session b) {
        Session r = Stats.total(List.of(a), a.activity);
        r.start = a.start;
        r.lastEvent = a.lastEvent;
        r.closed = false;
        if (b == null) return r;
        r.activeMs = Math.max(0, r.activeMs - b.activeMs);
        r.coins = Math.max(0, r.coins - b.coins);
        r.counters = minus(r.counters, b.counters);
        r.drops = minus(r.drops, b.drops);
        r.mfSum = minus(r.mfSum, b.mfSum);
        r.mfCount = minus(r.mfCount, b.mfCount);
        return r;
    }

    private static Map<String, Long> minus(Map<String, Long> a, Map<String, Long> b) {
        Map<String, Long> out = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : a.entrySet()) {
            long n = e.getValue() - b.getOrDefault(e.getKey(), 0L);
            if (n > 0) out.put(e.getKey(), n);
        }
        return out;
    }
}
