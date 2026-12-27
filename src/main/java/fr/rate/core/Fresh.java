package fr.rate.core;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Ce qui vient d'augmenter dans la session en cours (drop reçu, mob pêché) : son nom passe en gras quelques secondes dans le HUD. */
public final class Fresh {
    public static final long SHOW_MS = 5_000;
    /** Une session vue pour la première fois : ses drops ne sont nouveaux que si elle vient de commencer. */
    private static final long NEW_SESSION_MS = 10_000;

    private final Map<Session, Map<String, Long>> seen = new IdentityHashMap<>();
    private final Map<String, Long> until = new HashMap<>();

    /** @param open sessions en cours */
    public synchronized void update(List<Session> open, long now) {
        seen.keySet().removeIf(s -> open.stream().noneMatch(o -> o == s));
        until.values().removeIf(t -> t <= now);
        for (Session s : open) {
            Map<String, Long> old = seen.get(s);
            boolean first = old == null && now - s.start > NEW_SESSION_MS;
            if (old == null) seen.put(s, old = new HashMap<>());
            for (Map.Entry<String, Long> e : s.drops.entrySet()) check(old, s.activity, "loot:" + e.getKey(), e.getValue(), first, now);
            for (Map.Entry<String, Long> e : s.counters.entrySet()) {
                if (e.getKey().startsWith("mob:") || e.getKey().startsWith("corpse:") || e.getKey().startsWith("boss:")) check(old, s.activity, e.getKey(), e.getValue(), first, now);
            }
        }
    }

    private void check(Map<String, Long> old, String activity, String key, long n, boolean first, long now) {
        Long before = old.put(key, n);
        if (!first && n > (before == null ? 0 : before)) until.put(activity + "/" + key, now + SHOW_MS);
    }

    public synchronized boolean is(String activity, String key, long now) {
        Long t = until.isEmpty() ? null : until.get(activity + "/" + key);
        return t != null && t > now;
    }
}
