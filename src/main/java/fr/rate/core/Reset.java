package fr.rate.core;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Effacement ciblé des stats : tout, une section (Diana, Slayer, Pêche), un boss ou un lieu, un jour, une session.
 * <ul>
 *   <li>Les graphiques par session, par maire et le calendrier sont recalculés sans les sessions effacées.</li>
 *   <li>Une session effacée ne revient pas quand on réimporte les logs ({@link #filterImported}).</li>
 *   <li>Le suivi des dyes ne bouge pas pour un effacement partiel (les kills ont bien eu lieu) ;
 *       seul le hard reset complet le remet à zéro.</li>
 *   <li>La dernière suppression peut être annulée tant que le jeu est ouvert ({@link #undo}).</li>
 * </ul>
 */
public final class Reset {
    private Reset() {}

    /**
     * Ce qu'on efface.
     * @param activities   activités visées, null = toutes
     * @param day          jour visé (date de début de la session, comme le calendrier), null = tous les jours
     * @param sessionStart début de la session visée, 0 = toutes les sessions
     */
    public record Scope(String title, Set<String> activities, LocalDate day, long sessionStart) {
        public static Scope all() {
            return new Scope("tout", null, null, 0);
        }

        /** Hard reset complet (toutes les activités, tous les jours). */
        public boolean full() {
            return activities == null && day == null && sessionStart == 0;
        }

        public boolean matches(Session s, ZoneId zone) {
            if (activities != null && !activities.contains(s.activity)) return false;
            if (sessionStart != 0) return s.start == sessionStart;
            if (day != null) return s.start > 0 && Instant.ofEpochMilli(s.start).atZone(zone).toLocalDate().equals(day);
            return true;
        }
    }

    /** Période effacée, gardée dans la config pour que l'import des logs ne la fasse pas revenir. */
    public static class Erased {
        /** null = toutes les activités. */
        public List<String> activities;
        public long from;
        public long to;

        public boolean covers(Session s) {
            return (activities == null || activities.contains(s.activity)) && s.start >= from && s.start <= to;
        }
    }

    /** Ce que l'effacement va toucher, pour l'écran de confirmation. */
    public record Preview(int sessions, int live, long activeMs, long mainCount, String mainKey, long drops) {
        public boolean empty() {
            return sessions == 0 && live == 0;
        }
    }

    /** De quoi annuler la dernière suppression. */
    public static final class Undo {
        final Scope scope;
        final List<Session> removed = new ArrayList<>();
        final List<Session> live = new ArrayList<>();
        Erased erased;
        final Map<String, Long> offsetAdded = new LinkedHashMap<>();
        Map<String, Long> dyeOwned, dyeKillOffset, dyeCounts, bestiaryAt;
        Map<String, Map<String, Long>> dyeBaseline;

        Undo(Scope scope) {
            this.scope = scope;
        }

        public Scope scope() {
            return scope;
        }

        /** Nombre de sessions effacées (historique + en cours). */
        public int count() {
            return removed.size() + live.size();
        }
    }

    public static Preview preview(Scope sc, History h, Tracker t, RateConfig cfg, ZoneId zone) {
        int n = 0, live = 0;
        long ms = 0, main = 0, drops = 0;
        String key = null;
        boolean sameKey = true;
        List<Session> list = new ArrayList<>(h.all());
        int histCount = list.size();
        list.addAll(t.openSessions());
        for (int i = 0; i < list.size(); i++) {
            Session s = list.get(i);
            if (!sc.matches(s, zone)) continue;
            if (i < histCount) n++;
            else live++;
            ms += s.activeMs;
            for (long v : s.drops.values()) drops += v;
            RateConfig.Activity a = cfg.activity(s.activity);
            String k = a == null ? null : a.rateBase;
            if (key == null) key = k;
            else if (k != null && !k.equals(key)) sameKey = false;
            if (k != null) main += s.get(k);
        }
        return new Preview(n, live, ms, sameKey ? main : -1, sameKey ? key : null, drops);
    }

    /** Efface ce que vise le scope. @return de quoi annuler */
    public static Undo apply(Scope sc, History h, Tracker t, RateConfig cfg, ZoneId zone, long now) {
        Undo u = new Undo(sc);
        // sessions en cours
        for (Session s : t.openSessions()) {
            if (!sc.matches(s, zone)) continue;
            u.live.add(s);
            t.discard(s.activity);
        }
        if (sc.full()) t.discardAll();
        // historique (copie de sécurité faite avant)
        u.removed.addAll(h.remove(s -> sc.matches(s, zone)));

        if (sc.full()) {
            // le suivi des dyes repart de zéro
            u.dyeOwned = new LinkedHashMap<>(cfg.dyeOwned);
            u.dyeBaseline = new LinkedHashMap<>(cfg.dyeBaseline);
            u.dyeKillOffset = new LinkedHashMap<>(cfg.dyeKillOffset);
            u.dyeCounts = new LinkedHashMap<>(cfg.dyeCounts);
            u.bestiaryAt = new LinkedHashMap<>(cfg.bestiaryRateAtRead);
            cfg.dyeCounts.clear();
            cfg.bestiaryRateAtRead.clear(); // Rate repart de 0 : les prochains kills s'ajoutent tout de suite au Bestiary
            cfg.dyeOwned.clear();
            cfg.dyeBaseline.clear();
            cfg.dyeKillOffset.clear();
        } else {
            // effacement partiel : les kills restent comptés pour les dyes
            for (List<Session> l : List.of(u.removed, u.live)) {
                for (Session s : l) {
                    for (Map.Entry<String, Long> e : s.counters.entrySet()) {
                        if (e.getValue() == null || e.getValue() <= 0) continue;
                        // « tier:IV » existe chez chaque slayer : on garde lequel
                        String k = e.getKey().startsWith("tier:") ? s.activity + "/" + e.getKey() : e.getKey();
                        u.offsetAdded.merge(k, e.getValue(), Long::sum);
                        cfg.dyeKillOffset.merge(k, e.getValue(), Long::sum);
                    }
                }
            }
        }

        // la période effacée ne revient pas à l'import
        Erased er = new Erased();
        er.activities = sc.activities() == null ? null : new ArrayList<>(sc.activities());
        if (sc.sessionStart() != 0) {
            long end = sc.sessionStart();
            for (Session s : u.removed) end = Math.max(end, Math.max(s.end, s.lastEvent));
            for (Session s : u.live) end = Math.max(end, Math.max(s.end, s.lastEvent));
            er.from = sc.sessionStart() - 10 * 60_000L; // la session reconstruite depuis les logs peut commencer un peu avant
            er.to = end;
        } else if (sc.day() != null) {
            er.from = sc.day().atStartOfDay(zone).toInstant().toEpochMilli();
            er.to = sc.day().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1;
        } else {
            er.from = 0;
            er.to = now;
        }
        if (u.count() > 0 || sc.full()) {
            cfg.erased.add(er);
            u.erased = er;
        }
        return u;
    }

    /** Remet ce qu'a effacé {@link #apply}. */
    public static void undo(Undo u, History h, Tracker t, RateConfig cfg) {
        if (u == null) return;
        h.restore(u.removed);
        for (Session s : u.live) t.restore(s);
        if (u.erased != null) cfg.erased.remove(u.erased);
        for (Map.Entry<String, Long> e : u.offsetAdded.entrySet()) {
            long v = cfg.dyeKillOffset.getOrDefault(e.getKey(), 0L) - e.getValue();
            if (v > 0) cfg.dyeKillOffset.put(e.getKey(), v);
            else cfg.dyeKillOffset.remove(e.getKey());
        }
        if (u.dyeOwned != null) {
            cfg.dyeOwned.putAll(u.dyeOwned);
            cfg.dyeBaseline.putAll(u.dyeBaseline);
            cfg.dyeKillOffset.putAll(u.dyeKillOffset);
            cfg.dyeCounts.putAll(u.dyeCounts);
            cfg.bestiaryRateAtRead.putAll(u.bestiaryAt);
        }
    }

    /** Retire des sessions importées celles qui tombent dans une période effacée. */
    public static List<Session> filterImported(List<Session> imported, RateConfig cfg) {
        if (cfg.erased.isEmpty()) return imported;
        List<Session> out = new ArrayList<>();
        for (Session s : imported) {
            boolean gone = false;
            for (Erased e : cfg.erased) {
                if (e.covers(s)) {
                    gone = true;
                    break;
                }
            }
            if (!gone) out.add(s);
        }
        return out;
    }
}
