package fr.rate.core;

import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Historique des sessions terminées, dans config/rate/sessions.json. */
public class History {
    private final Path file;
    private final List<Session> sessions = new ArrayList<>();

    public History(Path file) {
        this.file = file;
    }

    public synchronized void load() throws IOException {
        sessions.clear();
        if (file == null || !Files.exists(file)) return;
        List<Session> list = RateConfig.GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8),
                new TypeToken<List<Session>>() {}.getType());
        if (list != null) {
            for (Session s : list) {
                Tracker.repair(s);
                splitSlayer(s);
                if ("spooky".equals(s.activity)) s.activity = "hub"; // ancien tracker séparé du Spooky Festival
            }
            sessions.addAll(list);
            mergeWater();
        }
    }

    /**
     * Avant la 1.5, les créatures classiques (Squid, Sea Witch…) allaient dans « Eau » pendant que celles du lieu allaient dans
     * le sien : deux sessions pour une seule partie de pêche. On les réunit dans celle du lieu quand elles se recouvrent.
     */
    private void mergeWater() {
        List<Session> done = new ArrayList<>();
        for (Session w : sessions) {
            if (!"water".equals(w.activity)) continue;
            Session best = null;
            long most = 0;
            for (Session s : sessions) {
                FishingData.Location l = FishingData.get().location(s.activity);
                if (s == w || l == null || "water".equals(l.id) || "crimson".equals(l.id)) continue;
                long both = Math.min(s.end, w.end) - Math.max(s.start, w.start), small = Math.min(s.end - s.start, w.end - w.start);
                if (both > most && both >= small * 0.7) {
                    most = both;
                    best = s;
                }
            }
            if (best == null) continue;
            Session t = Stats.total(List.of(best, w), best.activity);
            best.counters = t.counters;
            best.drops = t.drops;
            best.mfSum = t.mfSum;
            best.mfCount = t.mfCount;
            best.coins = t.coins;
            best.dropValue = t.dropValue;
            best.activeMs = Math.max(best.activeMs, w.activeMs);
            best.start = Math.min(best.start, w.start);
            best.end = Math.max(best.end, w.end);
            best.lastEvent = Math.max(best.lastEvent, w.lastEvent);
            done.add(w);
        }
        if (done.isEmpty()) return;
        backup();
        sessions.removeAll(done);
        save();
    }

    /** Ancienne activité "slayer" unique -> activité du boss (d'après les compteurs boss:Wolf, etc.). */
    static void splitSlayer(Session s) {
        if (!"slayer".equals(s.activity)) return;
        String best = null;
        long max = 0;
        for (java.util.Map.Entry<String, Long> e : s.counters.entrySet()) {
            if (e.getKey().startsWith("boss:") && e.getValue() > max) {
                max = e.getValue();
                best = e.getKey().substring(5);
            }
        }
        s.activity = switch (best == null ? "" : best) {
            case "Zombie" -> "revenant";
            case "Spider" -> "tarantula";
            case "Wolf" -> "sven";
            case "Enderman" -> "voidgloom";
            case "Blaze" -> "inferno";
            case "Vampire" -> "riftstalker";
            default -> "sven";
        };
        s.counters.keySet().removeIf(k -> k.startsWith("boss:"));
    }

    /**
     * Efface tout l'historique. Une copie de sécurité du fichier est faite avant (sessions-sauvegarde-AAAA-MM-JJ_HHhMM.json).
     * @return nombre de sessions effacées
     */
    public synchronized int clearAll() {
        return removeIf(s -> true);
    }

    /**
     * Supprime les sessions choisies (après une copie de sécurité du fichier).
     * @return nombre de sessions supprimées
     */
    public synchronized int removeIf(java.util.function.Predicate<Session> which) {
        return remove(which).size();
    }

    /**
     * Supprime les sessions choisies (après une copie de sécurité du fichier).
     * @return les sessions supprimées (pour pouvoir les remettre)
     */
    public synchronized List<Session> remove(java.util.function.Predicate<Session> which) {
        List<Session> gone = new ArrayList<>();
        for (Session s : sessions) if (which.test(s)) gone.add(s);
        if (gone.isEmpty()) return gone;
        backup();
        sessions.removeAll(gone);
        save();
        return gone;
    }

    /** Remet des sessions supprimées (annulation), triées par date. */
    public synchronized void restore(List<Session> list) {
        if (list.isEmpty()) return;
        for (Session s : list) if (!sessions.contains(s)) sessions.add(s);
        sessions.sort(java.util.Comparator.comparingLong(s -> s.start));
        save();
    }

    /** Copie du fichier avant un effacement ; on garde les 10 copies les plus récentes. */
    private void backup() {
        if (file == null || !Files.exists(file)) return;
        try {
            String stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH'h'mm'm'ss"));
            Files.copy(file, file.resolveSibling("sessions-sauvegarde-" + stamp + ".json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            List<Path> old = new ArrayList<>();
            try (var st = Files.list(file.getParent())) {
                st.filter(p -> p.getFileName().toString().startsWith("sessions-sauvegarde-")).sorted().forEach(old::add);
            }
            for (int i = 0; i < old.size() - 10; i++) Files.deleteIfExists(old.get(i));
        } catch (Exception e) {
            System.err.println("[Rate] Copie de sécurité impossible : " + e);
        }
    }

    public synchronized void add(Session s) {
        sessions.add(s);
        save();
    }

    public synchronized void save() {
        if (file == null) return; // historique en mémoire (import)
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, RateConfig.GSON.toJson(sessions), StandardCharsets.UTF_8);
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("[Rate] Impossible d'enregistrer l'historique : " + e);
        }
    }

    /** Remplace les sessions importées par une nouvelle liste, puis trie tout par date. */
    /**
     * Remplace les sessions importées, et aussi les sessions enregistrées en direct que les logs recouvrent
     * (elles sont recalculées avec la version actuelle du mod). Une session dont les logs ont disparu est gardée.
     */
    public synchronized void replaceImported(List<Session> imported) {
        sessions.removeIf(s -> s.imported || imported.stream().anyMatch(i -> i.activity.equals(s.activity)
                && i.start <= Math.max(s.end, s.start) && s.start <= Math.max(i.end, i.start)));
        sessions.addAll(imported);
        sessions.sort(java.util.Comparator.comparingLong(s -> s.start));
        save();
    }

    /**
     * Reprend les tiers de boss des sessions relues dans les logs. Seuls les compteurs « tier:… » changent, et leur total reste
     * le nombre de boss de la session.
     * @return sessions corrigées
     */
    public synchronized int retier(List<Session> fresh) {
        int n = 0;
        for (Session s : sessions) {
            long bosses = s.get("bosses");
            if (bosses <= 0 || s.counters.keySet().stream().noneMatch(k -> k.startsWith("tier:"))) continue;
            Session best = null;
            long most = 0;
            for (Session f : fresh) {
                long common = Math.min(end(f), end(s)) - Math.max(f.start, s.start);
                if (f.activity.equals(s.activity) && common > most && f.get("bosses") > 0) {
                    best = f;
                    most = common;
                }
            }
            if (best == null) continue;
            java.util.Map<String, Long> now = tiers(s), real = tiers(best);
            if (real.isEmpty() || real.containsKey("tier:?")) continue;
            if (best.get("bosses") != bosses) { // pas tout à fait le même compte : sûr seulement si tous les boss ont le même tier
                if (real.size() != 1) continue;
                real.replaceAll((k, v) -> bosses);
            }
            if (real.equals(now)) continue;
            s.counters.keySet().removeIf(k -> k.startsWith("tier:"));
            s.counters.putAll(real);
            n++;
        }
        if (n > 0) save();
        return n;
    }

    private static long end(Session s) {
        return Math.max(s.start + 1, Math.max(s.end, s.lastEvent));
    }

    private static java.util.Map<String, Long> tiers(Session s) {
        java.util.Map<String, Long> t = new java.util.TreeMap<>();
        for (var e : s.counters.entrySet()) if (e.getKey().startsWith("tier:")) t.put(e.getKey(), e.getValue());
        return t;
    }

    /** Efface le loot (drops, valeur, Magic Find) des sessions choisies. @return nombre de sessions touchées */
    /** Corpses comptés dans les sessions Glacite par les versions de test : chacun sa session. */
    public synchronized int splitCorpses() {
        List<Session> out = new java.util.ArrayList<>();
        for (Session s : all()) {
            Session c = Mining.split(s);
            if (c != null) out.add(c);
        }
        for (Session c : out) add(c);
        if (!out.isEmpty()) save();
        return out.size();
    }

    public synchronized int clearLoot(java.util.function.Predicate<Session> which) {
        int n = 0;
        for (Session s : sessions) {
            if (!which.test(s)) continue;
            clearLoot(s);
            n++;
        }
        if (n > 0) save();
        return n;
    }

    public static void clearLoot(Session s) {
        s.drops.clear();
        s.dropValue = 0;
        s.mfSum.clear();
        s.mfCount.clear();
    }

    /** Retire de toutes les sessions les compteurs qui commencent par ce préfixe. */
    public synchronized int stripCounters(String prefix) {
        int n = 0;
        for (Session s : sessions) {
            int before = s.counters.size();
            s.counters.keySet().removeIf(k -> k.startsWith(prefix));
            n += before - s.counters.size();
        }
        if (n > 0) save();
        return n;
    }

    public synchronized List<Session> all() {
        return new ArrayList<>(sessions);
    }

    public synchronized List<Session> of(String activity) {
        if (Spooky.ID.equals(activity)) return Spooky.of(sessions);
        if (AllFishing.ID.equals(activity)) return AllFishing.of(sessions);
        List<Session> out = new ArrayList<>();
        for (Session s : sessions) if (s.activity.equals(activity)) out.add(s);
        return out;
    }
}
