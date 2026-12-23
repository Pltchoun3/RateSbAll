package fr.rate.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Catégorie « Spooky » : une vue calculée sur les sessions de pêche (Hub, Hollows, Mines…), qui ne garde que les créatures
 * et le loot du Spooky Festival. Rien n'est enregistré à part : les totaux de pêche ne comptent donc rien en double.
 */
public final class Spooky {
    public static final String ID = "spooky";

    private Spooky() {}

    private static Set<String> mobs() {
        Set<String> out = new HashSet<>();
        for (FishingData.Location l : FishingData.get().locations) for (FishingData.Creature c : l.creatures) if (c.event) out.add(c.name);
        return out;
    }

    /** Part Spooky d'une session, ou null si elle n'en a pas. */
    public static Session of(Session s) {
        Set<String> mobs = mobs();
        Session o = new Session();
        long n = 0;
        for (Map.Entry<String, Long> e : s.counters.entrySet()) {
            String k = e.getKey();
            boolean mob = k.startsWith("mob:") && mobs.contains(k.substring(4));
            if (mob) n += e.getValue();
            if (mob || k.startsWith("cocoon:") && mobs.contains(k.substring(7)) || k.startsWith("mid:")) o.counters.put(k, e.getValue());
        }
        if (n == 0) return null;
        o.counters.put("spawned", n);
        long all = 0, kept = 0;
        for (String item : FishingData.get().eventLoot) {
            Long q = s.drops.get(item);
            if (q == null) continue;
            o.drops.put(item, q);
            if (s.mfSum.containsKey(item)) o.mfSum.put(item, s.mfSum.get(item));
            if (s.mfCount.containsKey(item)) o.mfCount.put(item, s.mfCount.get(item));
            kept += q;
        }
        for (long q : s.drops.values()) all += q;
        o.dropValue = all == 0 ? 0 : s.dropValue * kept / all; // ne sert que si les prix ne sont pas chargés
        o.activity = ID;
        o.start = s.start;
        o.end = s.end;
        o.lastEvent = s.lastEvent;
        o.closed = s.closed;
        o.imported = s.imported;
        o.mayor = s.mayor;
        o.minister = s.minister;
        o.sbYear = s.sbYear;
        o.perks = s.perks;
        o.eventMs = s.eventMs;
        o.activeMs = s.eventMs > 0 ? Math.min(s.eventMs, s.activeMs) : s.activeMs;
        return o;
    }

    public static List<Session> of(List<Session> list) {
        List<Session> out = new ArrayList<>();
        for (Session s : list) {
            Session o = of(s);
            if (o != null) out.add(o);
        }
        return out;
    }

    /** Session de pêche en cours vue côté Spooky (la plus récente), ou null. */
    static Session current(Iterable<Session> open) {
        Session best = null;
        for (Session s : open) {
            Session o = of(s);
            if (o != null && (best == null || o.lastEvent > best.lastEvent)) best = o;
        }
        return best;
    }
}
