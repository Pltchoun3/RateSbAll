package fr.rate.core;

import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;

/**
 * Minions de l'île et rendement mesuré de chaque type.
 * <ul>
 *   <li>Chaque minion est repéré par sa position. À chaque fermeture de son menu, on garde son stockage (après la récolte).</li>
 *   <li>À la réouverture : ce qui est apparu dans le stockage, les pièces de l'entonnoir et le carburant consommé
 *       depuis la dernière visite sont ajoutés au fichier de son type (config/rate/minions/&lt;type&gt;.json), jour par jour.</li>
 *   <li>Le fichier d'un type est gardé même quand tu n'as plus ce minion sur l'île.</li>
 * </ul>
 */
public class MinionBook {
    /** Un minion posé sur l'île. */
    public static class Minion {
        public String key;
        public String type;
        public int tier;
        public long firstSeen, lastSeen, lastOpen, lastClose;
        /** Stockage à la dernière fermeture du menu (après la récolte). */
        public Map<String, Long> storage = new LinkedHashMap<>();
        public long heldCoins = -1, resources = -1;
        public boolean full;
        public int maxStorage;
        /** Carburant vu à la dernière visite. */
        public String fuelKey;
        public double fuelDurationH, fuelRemainingH = -1, fuelSpeedPct, fuelSpecialtyAmount;
        public int fuelGrade;
        public String fuelSpecialty;
        public boolean fuelHypergolic;
        /** « Time Between Actions » affiché dans son menu, et ses bonus (nom → %). */
        public double seconds;
        public Map<String, Double> bonuses = new LinkedHashMap<>();
        /** Tous ses bonus de vitesse sauf le carburant et Rising Celsius (+%), -1 tant que son menu n'a pas été ouvert. */
        public double otherPct = -1;
        public boolean compactor;
        /** Gain depuis la visite précédente (affiché dans le menu). */
        public Map<String, Long> lastGain = new LinkedHashMap<>();
        public long lastGainMs, lastGainCoins;
        /** Coffre de stockage à côté du minion (Small à XX-Large Storage) : position, contenu à la dernière fermeture. */
        public String chestKey;
        public Map<String, Long> chest = new LinkedHashMap<>();
        public int chestSlots;
        public boolean chestFull;
        public long lastChestClose;
        transient int missing;

        public long stored() {
            long n = 0;
            for (long v : storage.values()) n += v;
            return n;
        }

        public long chestStored() {
            long n = 0;
            for (long v : chest.values()) n += v;
            return n;
        }

        public MinionFuel fuel() {
            if (fuelKey == null) return null;
            return new MinionFuel(fuelKey, fuelGrade > 0 ? MinionFuel.infernoId(fuelGrade, fuelSpecialty) : null, fuelSpeedPct,
                    fuelDurationH, fuelGrade, fuelSpecialty, fuelSpecialtyAmount, fuelHypergolic, fuelRemainingH);
        }
    }

    /** Une journée d'un type de minion (toutes ses unités additionnées). */
    public static class Day {
        public String date;
        /** Temps cumulé des minions suivis (2 minions pendant 1 h = 2 h). */
        public long minionMs;
        public Map<String, Long> items = new LinkedHashMap<>();
        public long coins;
        public double fuelCost;
        /** Carburant brûlé sans prix connu (nom → nombre) : compté dans fuelCost dès que son prix est saisi. */
        public Map<String, Double> fuelUnpriced = new LinkedHashMap<>();
        public long resources;
        public int intervals, full;
        /** Ouvertures du coffre de stockage qui ont apporté des objets. */
        public int chestVisits;
    }

    /** Fichier de rates d'un type de minion. */
    public static class Ledger {
        public String type;
        public String name;
        public List<Day> days = new ArrayList<>();

        public Day day(String date) {
            for (Day d : days) if (d.date.equals(date)) return d;
            Day d = new Day();
            d.date = date;
            days.add(d);
            days.sort((a, b) -> a.date.compareTo(b.date));
            return d;
        }
    }

    /** Ce qu'un minion a produit entre deux visites. */
    public record Interval(long ms, Map<String, Long> items, long coins, double fuelCost, long resources, boolean full) {}

    /** Rendement mesuré par minion et par jour. */
    public record Rates(double minionDays, Map<String, Long> items, Map<String, Double> perDay, double valuePerDay,
                        double coinsPerDay, double fuelPerDay, double netPerDay, long resources, int intervals, int full) {
        public boolean enough() {
            return minionDays >= 0.25;
        }
    }

    private final Path dir;
    private final Map<String, Minion> minions = new LinkedHashMap<>();
    private final Map<String, Ledger> ledgers = new TreeMap<>();
    /** Prix d'un carburant (ton prix d'achat ou de craft, sinon le marché). */
    public ToDoubleFunction<String> fuelPrice = k -> 0;
    private boolean islandDirty;

    /** @param dir dossier config/rate/minions, ou null pour tout garder en mémoire (tests) */
    public MinionBook(Path dir) {
        this.dir = dir;
    }

    // ------------------------------------------------------------------ fichiers

    public synchronized void load() {
        minions.clear();
        ledgers.clear();
        if (dir == null || !Files.isDirectory(dir)) return;
        try (var st = Files.list(dir)) {
            for (Path p : st.toList()) {
                String f = p.getFileName().toString();
                if (!f.endsWith(".json")) continue;
                try {
                    String json = Files.readString(p, StandardCharsets.UTF_8);
                    if (f.equals("_ile.json")) {
                        List<Minion> list = RateConfig.GSON.fromJson(json, new TypeToken<List<Minion>>() {}.getType());
                        if (list != null) for (Minion m : list) if (m.key != null && m.type != null) minions.put(m.key, m);
                    } else {
                        Ledger l = RateConfig.GSON.fromJson(json, Ledger.class);
                        if (l != null && l.type != null) ledgers.put(l.type, l);
                    }
                } catch (Exception e) {
                    System.err.println("[Rate] Fichier minion illisible " + f + " : " + e);
                }
            }
        } catch (IOException e) {
            System.err.println("[Rate] Dossier des minions illisible : " + e);
        }
    }

    private void write(String file, Object data) {
        if (dir == null) return;
        try {
            Files.createDirectories(dir);
            Path out = dir.resolve(file), tmp = dir.resolve(file + ".tmp");
            Files.writeString(tmp, RateConfig.GSON.toJson(data), StandardCharsets.UTF_8);
            Files.move(tmp, out, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("[Rate] Impossible d'enregistrer " + file + " : " + e);
        }
    }

    public static String fileName(String type) {
        return type.toLowerCase(Locale.ROOT) + ".json";
    }

    public synchronized void saveLedger(String type) {
        Ledger l = ledgers.get(type);
        if (l != null) write(fileName(type), l);
    }

    public synchronized void saveIsland() {
        write("_ile.json", new ArrayList<>(minions.values()));
        islandDirty = false;
    }

    public synchronized void saveIfDirty() {
        if (islandDirty) saveIsland();
    }

    // ------------------------------------------------------------------ minions de l'île

    public static String key(double x, double y, double z) {
        return (int) Math.floor(x) + "," + (int) Math.floor(y) + "," + (int) Math.floor(z);
    }

    public static double[] pos(String key) {
        String[] p = key.split(",");
        return new double[]{Integer.parseInt(p[0]) + 0.5, Integer.parseInt(p[1]), Integer.parseInt(p[2]) + 0.5};
    }

    /** Le scan a vu ce minion sur l'île. */
    public synchronized void seen(String key, String type, int tier, long now) {
        Minion m = minions.get(key);
        if (m == null || !type.equals(m.type) || tier < m.tier) { // tier plus bas au même endroit = un autre minion
            m = new Minion();
            m.key = key;
            m.type = type;
            m.firstSeen = now;
            minions.put(key, m);
            ledger(type); // le type a son fichier dès qu'on le voit
            islandDirty = true;
        }
        if (m.tier != tier) islandDirty = true;
        m.tier = tier;
        m.lastSeen = now;
        m.missing = 0;
    }

    /**
     * Le scan était tout près de ce minion et ne l'a pas vu.
     * @return true s'il a été retiré de l'île (5 scans d'affilée) — son fichier de rates est gardé
     */
    public synchronized boolean notSeen(String key) {
        Minion m = minions.get(key);
        if (m == null) return false;
        if (++m.missing < 5) return false;
        minions.remove(key);
        islandDirty = true;
        return true;
    }

    /** Minion ramassé (« You picked up a minion! »). Son fichier de rates est gardé. */
    public synchronized boolean remove(String key) {
        boolean had = minions.remove(key) != null;
        if (had) saveIsland();
        return had;
    }

    public synchronized List<Minion> island() {
        return new ArrayList<>(minions.values());
    }

    public synchronized Minion minion(String key) {
        return minions.get(key);
    }

    public synchronized int count(String type) {
        int n = 0;
        for (Minion m : minions.values()) if (m.type.equals(type)) n++;
        return n;
    }

    // ------------------------------------------------------------------ visites

    /**
     * Première lecture complète du menu : ajoute au fichier du type ce que le minion a produit depuis la dernière visite.
     * @return l'intervalle compté, ou null (première visite, autre minion au même endroit…)
     */
    public synchronized Interval onOpen(String key, MinionMenu.Snapshot s, long now, ZoneId zone) {
        Minion m = minions.get(key);
        // « Resources Generated » ne fait que monter : plus bas, c'est un autre minion posé au même endroit
        boolean replaced = m != null && (s.tier() < m.tier || (s.resources() >= 0 && s.resources() < m.resources));
        if (m == null || !s.type().equals(m.type) || replaced) {
            m = new Minion();
            m.key = key;
            m.type = s.type();
            m.firstSeen = now;
            minions.put(key, m);
            m.tier = s.tier();
            m.lastSeen = now;
            m.lastOpen = now;
            readSpeed(m, s);
            ledger(s.type());
            islandDirty = true;
            return null;
        }
        settleFuel(s.type());
        Interval in = null;
        long dt = now - m.lastClose;
        boolean hopper = m.heldCoins >= 0 && s.heldCoins() >= 0;
        long made = m.resources >= 0 && s.resources() >= 0 ? s.resources() - m.resources : -1;
        long[] sold = {0};
        Map<String, Long> items = m.lastClose <= 0 || dt <= 0 ? null
                : hopper ? hopperDiff(m.storage, s.storage(), made, sold) : diff(m.storage, s.storage());
        if (items != null) { // null = récolté par quelqu'un d'autre (co-op) : période inconnue, ni temps ni objets comptés
            // une pile vendue avait déjà été comptée quand elle a été produite : ses pièces ne s'ajoutent pas
            long coins = hopper && sold[0] == 0 ? Math.max(0, s.heldCoins() - m.heldCoins) : 0;
            long res = m.resources >= 0 && s.resources() >= 0 ? Math.max(0, s.resources() - m.resources) : 0;
            double fuel = 0, unpriced = 0;
            if (m.fuelKey != null && m.fuelDurationH > 0) {
                double hours = dt / 3_600_000.0;
                double left = m.fuelRemainingH > 0 ? Math.min(m.fuelRemainingH, m.fuelDurationH) : m.fuelDurationH;
                double burnt = Math.min(hours, left) / m.fuelDurationH;
                double unit = Math.max(0, fuelPrice.applyAsDouble(m.fuelKey));
                fuel = unit * burnt;
                if (unit <= 0 && burnt > 0) unpriced = burnt;
            }
            // stockage plein : production arrêtée, sauf s'il reste de la place dans le coffre à côté
            boolean capped = s.full() && (m.chestKey == null || m.chestFull);
            in = new Interval(dt, items, coins, fuel, res, capped);
            Day d = ledger(s.type()).day(date(now, zone));
            d.minionMs += dt;
            for (Map.Entry<String, Long> e : items.entrySet()) d.items.merge(e.getKey(), e.getValue(), Long::sum);
            d.coins += coins;
            d.fuelCost += fuel;
            if (unpriced > 0) d.fuelUnpriced.merge(m.fuelKey, unpriced, Double::sum);
            d.resources += res;
            d.intervals++;
            if (capped) d.full++;
            saveLedger(s.type());
            if (dt >= 60_000) {
                m.lastGain = new LinkedHashMap<>(items);
                m.lastGainMs = dt;
                m.lastGainCoins = coins;
            }
        }
        m.tier = s.tier();
        readSpeed(m, s);
        m.lastOpen = now;
        m.lastSeen = now;
        islandDirty = true;
        return in;
    }

    /** Garde le carburant, la vitesse affichée et les bonus de ce minion. */
    private void readSpeed(Minion m, MinionMenu.Snapshot s) {
        MinionFuel f = s.fuel();
        m.fuelKey = f == null ? null : f.key();
        m.fuelDurationH = f == null ? 0 : f.durationH();
        m.fuelRemainingH = f == null ? -1 : f.remainingH();
        m.fuelSpeedPct = f == null ? 0 : f.speedPct();
        m.fuelGrade = f == null ? 0 : f.infernoGrade();
        m.fuelSpecialty = f == null ? null : f.specialty();
        m.fuelSpecialtyAmount = f == null ? 0 : f.specialtyAmount();
        m.fuelHypergolic = f != null && f.hypergolic();
        m.compactor = s.superCompactor();
        MinionData.Type t = MinionData.type(s.type());
        MinionData.Tier tier = t == null ? null : t.tier(s.tier());
        if (tier == null || s.seconds() <= 0) return;
        m.seconds = s.seconds();
        m.bonuses = new LinkedHashMap<>(s.bonuses());
        m.otherPct = MinionSpeed.otherPct(tier.seconds(), s.seconds(), s.fuel(),
                MinionSpeed.celsius(s.type(), Math.max(1, count("INFERNO"))), MinionSpeed.sum(s.bonuses()));
    }

    /**
     * Ce qui a changé dans le stockage entre deux visites. Quand le compacteur transforme des objets (64 String de moins,
     * 1 Enchanted String de plus), la baisse est gardée en négatif : sans ça, les mêmes objets seraient comptés deux fois.
     * @return null si un objet a baissé sans avoir été compacté : quelqu'un a récolté entre-temps
     */
    static Map<String, Long> diff(Map<String, Long> before, Map<String, Long> after) {
        Map<String, Long> out = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : after.entrySet()) {
            long d = e.getValue() - before.getOrDefault(e.getKey(), 0L);
            if (d > 0) out.put(e.getKey(), d);
        }
        Map<String, Long> packed = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : before.entrySet()) {
            long d = after.getOrDefault(e.getKey(), 0L) - e.getValue();
            if (d >= 0) continue;
            boolean explained = false;
            for (Map.Entry<String, Long> up : out.entrySet()) {
                if (compactsTo(e.getKey(), up.getKey()) && -d <= up.getValue() * 640) explained = true;
            }
            if (!explained) return null;
            packed.put(e.getKey(), d);
        }
        out.putAll(packed);
        return out;
    }

    /**
     * Minion avec un entonnoir : il vend tout seul des piles entières quand il est plein. Une pile de 64 qui disparaît (ou qui
     * change de place) n'est donc pas une perte : on ne garde que ce qui a été produit.
     * @param made ressources produites entre les deux visites (-1 si inconnu)
     * @param sold reçoit le nombre de piles parties
     */
    static Map<String, Long> hopperDiff(Map<String, Long> before, Map<String, Long> after, long made, long[] sold) {
        Map<String, Long> d = new LinkedHashMap<>();
        java.util.Set<String> names = new java.util.LinkedHashSet<>(after.keySet());
        names.addAll(before.keySet());
        for (String n : names) {
            long v = after.getOrDefault(n, 0L) - before.getOrDefault(n, 0L);
            boolean packed = n.startsWith("Enchanted ");
            boolean impossible = packed && v >= 32 && made >= 0 && v * 64 > made * 3 / 2; // plus que ce qu'il a pu produire
            if (packed && v <= -32 || impossible) {
                long stacks = Math.round(v / 64.0);
                if (stacks < 0) sold[0] -= stacks;
                v -= stacks * 64;
            }
            if (v != 0) d.put(n, v);
        }
        Map<String, Long> out = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : d.entrySet()) {
            long v = e.getValue();
            if (v < 0) { // baisse : gardée seulement si ces objets ont été compactés, sinon ils ont été vendus
                boolean compacted = false;
                for (Map.Entry<String, Long> up : d.entrySet()) if (up.getValue() > 0 && compactsTo(e.getKey(), up.getKey())) compacted = true;
                if (!compacted) continue;
            }
            out.put(e.getKey(), v);
        }
        return out;
    }

    /** « String » → « Enchanted String », « Crude Gabagool » → « Very Crude Gabagool », « Snowball » → « Snow Block » : un mot en commun. */
    static boolean compactsTo(String raw, String packed) {
        if (raw.equals(packed)) return false;
        if (raw.startsWith("Enchanted ") && !packed.startsWith("Enchanted ")) return false; // jamais dans l'autre sens
        String p = packed.toLowerCase(Locale.ROOT);
        for (String w : raw.toLowerCase(Locale.ROOT).split(" ")) {
            if (w.length() < 4 || w.equals("enchanted") || w.equals("block") || w.equals("ingot")) continue;
            if (p.contains(w.substring(0, 4))) return true;
        }
        return raw.length() < 4 && p.contains(raw.toLowerCase(Locale.ROOT));
    }

    /** Le prix d'un carburant vient d'être connu : son coût est ajouté aux jours où il a été brûlé. */
    synchronized void settleFuel(String type) {
        boolean changed = false;
        for (Day d : ledger(type).days) {
            if (d.fuelUnpriced == null) d.fuelUnpriced = new LinkedHashMap<>();
            for (var it = d.fuelUnpriced.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, Double> e = it.next();
                double unit = Math.max(0, fuelPrice.applyAsDouble(e.getKey()));
                if (unit <= 0) continue;
                d.fuelCost += unit * e.getValue();
                it.remove();
                changed = true;
            }
        }
        if (changed) saveLedger(type);
    }

    /** Fermeture du menu : l'état après ta récolte devient la référence pour la prochaine visite. */
    public synchronized void onClose(String key, MinionMenu.Snapshot s, long now) {
        Minion m = minions.get(key);
        if (m == null || s == null || !s.type().equals(m.type)) return;
        m.storage = new LinkedHashMap<>(s.storage());
        m.heldCoins = s.heldCoins();
        m.resources = s.resources();
        m.full = s.full();
        m.maxStorage = s.maxStorage();
        m.tier = s.tier();
        readSpeed(m, s);
        m.lastClose = now;
        saveIsland();
    }

    /** Le coffre de stockage à côté de ce minion (bloc chestKey) est un coffre de minion. */
    public static boolean adjacent(String minionKey, String chestKey) {
        String[] a = minionKey.split(","), b = chestKey.split(",");
        int dx = Integer.parseInt(b[0]) - Integer.parseInt(a[0]), dy = Integer.parseInt(b[1]) - Integer.parseInt(a[1]),
                dz = Integer.parseInt(b[2]) - Integer.parseInt(a[2]);
        return (dy == 0 && Math.abs(dx) + Math.abs(dz) == 1) || (dy == -1 && dx == 0 && dz == 0);
    }

    /** Oublie le contenu de tous les coffres (lectures fausses) : la prochaine ouverture sert de nouvelle référence. */
    public synchronized void resetChests() {
        for (Minion m : minions.values()) {
            m.chestKey = null;
            m.chest = new LinkedHashMap<>();
            m.chestSlots = 0;
            m.chestFull = false;
            m.lastChestClose = 0;
        }
        saveIsland();
    }

    /** Minion de l'île dont ce bloc est le coffre de stockage, ou null. */
    public synchronized String chestOwner(String chestKey) {
        if (minions.containsKey(chestKey)) return null; // c'est la place d'un minion, pas un coffre
        for (Minion m : minions.values()) if (chestKey.equals(m.chestKey)) return m.key;
        for (Minion m : minions.values()) if (adjacent(m.key, chestKey)) return m.key;
        return null;
    }

    /**
     * Ouverture du coffre de stockage d'un minion : ce qui y est apparu depuis la dernière ouverture
     * part dans le fichier du type (le minion y range ce qu'il produit quand son stockage est plein).
     * @return objets apparus, ou null (première ouverture)
     */
    public synchronized Map<String, Long> onChestOpen(String key, String chestKey, Map<String, Long> contents, long now, ZoneId zone) {
        Minion m = minions.get(key);
        if (m == null) return null;
        Map<String, Long> gain = null;
        if (m.lastChestClose > 0 && chestKey.equals(m.chestKey)) {
            gain = new LinkedHashMap<>();
            for (Map.Entry<String, Long> e : contents.entrySet()) {
                long d = e.getValue() - m.chest.getOrDefault(e.getKey(), 0L);
                if (d > 0) gain.put(e.getKey(), d);
            }
            if (!gain.isEmpty()) {
                Day d = ledger(m.type).day(date(now, zone));
                for (Map.Entry<String, Long> e : gain.entrySet()) d.items.merge(e.getKey(), e.getValue(), Long::sum);
                d.chestVisits++;
                saveLedger(m.type);
            }
        }
        m.chestKey = chestKey;
        islandDirty = true;
        return gain;
    }

    /** Fermeture du coffre : son contenu (après ce que tu as pris) devient la référence. */
    public synchronized void onChestClose(String key, String chestKey, Map<String, Long> contents, int slots, boolean full, long now) {
        Minion m = minions.get(key);
        if (m == null) return;
        m.chestKey = chestKey;
        m.chest = new LinkedHashMap<>(contents);
        m.chestSlots = slots;
        m.chestFull = full;
        m.lastChestClose = now;
        saveIsland();
    }

    // ------------------------------------------------------------------ fichiers de rates

    public synchronized Ledger ledger(String type) {
        return ledgers.computeIfAbsent(type, t -> {
            Ledger l = new Ledger();
            l.type = t;
            MinionData.Type mt = MinionData.type(t);
            l.name = mt == null ? t : mt.name;
            return l;
        });
    }

    public synchronized Collection<Ledger> ledgers() {
        return new ArrayList<>(ledgers.values());
    }

    /** Efface les stats mesurées d'un type (le fichier repart de zéro ; une copie est faite avant). */
    public synchronized void clear(String type) {
        Ledger l = ledgers.get(type);
        if (l == null) return;
        if (dir != null && Files.exists(dir.resolve(fileName(type)))) {
            try {
                String stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH'h'mm'm'ss"));
                Files.copy(dir.resolve(fileName(type)), dir.resolve(type.toLowerCase(Locale.ROOT) + "-sauvegarde-" + stamp + ".bak"),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // pas de copie : on efface quand même
            }
        }
        l.days.clear();
        saveLedger(type);
    }

    public static String date(long t, ZoneId zone) {
        return Instant.ofEpochMilli(t).atZone(zone).toLocalDate().toString();
    }

    /** Rendement mesuré d'un type, par minion et par jour, sur les jours depuis {@code since} (null = tout). */
    public static Rates rates(Ledger l, ToDoubleFunction<String> price, LocalDate since) {
        long ms = 0, coins = 0, res = 0;
        double fuel = 0;
        int intervals = 0, full = 0;
        Map<String, Long> items = new LinkedHashMap<>();
        if (l != null) {
            for (Day d : l.days) {
                if (since != null && LocalDate.parse(d.date).isBefore(since)) continue;
                ms += d.minionMs;
                coins += d.coins;
                fuel += d.fuelCost;
                res += d.resources;
                intervals += d.intervals;
                full += d.full;
                for (Map.Entry<String, Long> e : d.items.entrySet()) items.merge(e.getKey(), e.getValue(), Long::sum);
            }
        }
        double days = ms / 86_400_000.0;
        Map<String, Double> per = new LinkedHashMap<>();
        double value = 0;
        for (Map.Entry<String, Long> e : items.entrySet()) {
            per.put(e.getKey(), days > 0 ? e.getValue() / days : 0);
            value += e.getValue() * Math.max(0, price.applyAsDouble(e.getKey()));
        }
        double vDay = days > 0 ? value / days : 0, cDay = days > 0 ? coins / days : 0, fDay = days > 0 ? fuel / days : 0;
        return new Rates(days, items, per, vDay, cDay, fDay, vDay + cDay - fDay, res, intervals, full);
    }
}
