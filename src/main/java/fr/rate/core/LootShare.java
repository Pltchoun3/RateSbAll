package fr.rate.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * As-tu le lootshare de chaque sea creature ? Règle d'Hypixel (wiki, page Loot Share) : avoir fait au moins 1 % des PV max
 * et être à moins de 30 blocs quand elle meurt. Le jeu ne dit pas qui a fait quels dégâts, on additionne donc les tiens :
 * <ul>
 *   <li>« Your Implosion hit 2 enemies for 800,824 damage. » : chiffre exact, partagé entre les mobs proches ;</li>
 *   <li>les PV (ou les coups) qu'un mob perd juste après que tu l'as frappé, et les dégâts affichés sur lui ;</li>
 *   <li>toute la perte de PV quand aucun autre joueur n'est autour.</li>
 * </ul>
 * Cocons : le mob qui en sort n'a pas de lootshare. Il est à toi (vert) ou à quelqu'un d'autre (rouge, quoi que tu fasses).
 * Mobs « à coups » (chaque coup enlève 1 PV, ex. 35 PV) : 1 % fait moins d'un PV, un seul coup suffit.
 */
public final class LootShare {
    public static final double RANGE = 30, SHARE = 0.01;
    /** Après un coup : temps pendant lequel un nombre de dégâts sur ce mob est considéré comme le tien. */
    private static final long ARMED_MS = 1100, CATCH_MS = 4000, FORGET_MS = 10_000;
    /** Le mob ressort du cocon après environ 6,4 s. */
    private static final long HATCH_MIN = 3000, HATCH_MAX = 12_000;
    private static final double ABILITY_RANGE = 13;

    public static final class Mob {
        public final int id;
        public final String name, rarity;
        public double hp, max, mine;
        /** Pêché par toi : son loot est à toi, pas besoin de lootshare. */
        public boolean own;
        /** Sorti d'un cocon. */
        public boolean hatched;
        private boolean reported;
        public double x, y, z;
        public long first, last;
        private long armedAt = -1, dropAt = -1;

        Mob(int id, String name, String rarity, long now) {
            this.id = id;
            this.name = name;
            this.rarity = rarity;
            first = now;
        }

        /** Dégâts à faire pour avoir le lootshare. */
        public double need() {
            return Math.max(1e-9, max * SHARE);
        }

        public boolean qualified() {
            return own || !hatched && mine >= need();
        }

        /** Le loot est assuré si le mob meurt maintenant : assez de dégâts, et assez près. */
        public boolean ok(double px, double py, double pz) {
            return qualified() && dist2(px, py, pz) <= RANGE * RANGE;
        }

        double dist2(double px, double py, double pz) {
            return (x - px) * (x - px) + (y - py) * (y - py) + (z - pz) * (z - pz);
        }
    }

    /** Nom, PV et PV max lus au-dessus d'un mob. */
    public record Tag(String name, String rarity, double hp, double max) {}

    private static final Pattern NAMETAG = Pattern.compile("^\\[Lv[\\d,]+\\]\\s*(.+?)\\s+([\\d.,]+[kKmMbB]?)/([\\d.,]+[kKmMbB]?)\\s*❤.*$");
    /** Mobs comptés en coups : « Name 12/35 Hits », « Name 12 Hits ». */
    private static final Pattern HITS = Pattern.compile("^\\[Lv[\\d,]+\\]\\s*(.+?)\\s+([\\d,]+)(?:/([\\d,]+))?\\s*Hits?\\b.*$");
    private static final Pattern ABILITY = Pattern.compile("^Your .+? hit (\\d+) enem(?:y|ies) for ([\\d,.]+) damage\\.?.*$");
    private static final Pattern SPLASH = Pattern.compile("^[✧✯]?([\\d,]{1,15})[^\\w\\s]*$");
    private static List<FishingData.Creature> creatures;

    private final Map<Integer, Mob> mobs = new LinkedHashMap<>();
    /** Tes captures dont le mob n'a pas encore été vu : {nom, heure}. */
    private final List<Object[]> caught = new ArrayList<>();
    private final Map<Integer, Long> splashes = new LinkedHashMap<>();

    /** « [Lv600] ♆⚙♣ Lord Jawbus 69M/100M❤ » → Lord Jawbus ; null si ce n'est pas une sea creature. */
    public static Tag tag(String raw) {
        if (raw == null || !raw.contains("❤") && !raw.contains("Hit")) return null;
        String label = raw.replaceAll("§.", "").trim();
        Matcher m = NAMETAG.matcher(label);
        if (!m.matches() && !(m = HITS.matcher(label)).matches()) return null;
        FishingData.Creature c = creature(m.group(1));
        double hp = number(m.group(2)), max = m.group(3) == null ? hp : number(m.group(3));
        return c == null || max <= 0 ? null : new Tag(c.name, c.rarity, hp, max);
    }

    private static synchronized FishingData.Creature creature(String label) {
        if (creatures == null) {
            Map<String, FishingData.Creature> all = new LinkedHashMap<>();
            for (FishingData.Location l : FishingData.get().locations) for (FishingData.Creature c : l.creatures) all.putIfAbsent(c.name, c);
            FishingData.Creature slug = all.get("Magma Slug");
            if (slug != null) { // les petits après la division : pas pêchables, donc absents des listes de pêche
                FishingData.Creature b = new FishingData.Creature();
                b.name = "Baby Magma Slug";
                b.rarity = slug.rarity;
                all.put(b.name, b);
            }
            creatures = new ArrayList<>(all.values());
            creatures.sort(Comparator.comparingInt(c -> -c.name.length())); // « Night Squid » avant « Squid »
        }
        for (FishingData.Creature c : creatures) {
            String n = c.name.startsWith("The ") ? c.name.substring(4) : c.name;
            int at = label.indexOf(n);
            if (at < 0) continue;
            // les icônes et « Corrupted » peuvent entourer le nom, pas un autre mot (« Jawbus Follower » n'est pas « Lord Jawbus »)
            String rest = (label.substring(0, at) + " " + label.substring(at + n.length())).replace("Corrupted", " ").replaceAll("[^A-Za-z ]", " ").trim();
            if (rest.replaceAll("\\b(a|The)\\b", "").isBlank()) return c;
        }
        return null;
    }

    static double number(String s) {
        double mult = switch (Character.toLowerCase(s.charAt(s.length() - 1))) {
            case 'k' -> 1e3;
            case 'm' -> 1e6;
            case 'b' -> 1e9;
            default -> 1;
        };
        try {
            return Double.parseDouble((mult > 1 ? s.substring(0, s.length() - 1) : s).replace(",", "")) * mult;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Nombre de dégâts affiché sur un mob (« ✧12,345✧ »), ou -1. */
    public static double splash(String raw) {
        if (raw == null || raw.length() > 60) return -1;
        Matcher m = SPLASH.matcher(raw.replaceAll("§.", "").trim());
        return m.matches() ? number(m.group(1)) : -1;
    }

    /** Un mob est visible. @param alone aucun autre joueur autour de lui */
    public synchronized Mob see(int id, Tag t, double x, double y, double z, boolean alone, long now) {
        Mob m = mobs.get(id);
        if (m != null && !m.name.equals(t.name())) m = null; // identifiant réutilisé
        boolean fresh = m == null;
        if (fresh) {
            m = new Mob(id, t.name(), t.rarity(), now);
            mobs.put(id, m);
            m.hp = t.hp();
            hatch(m, x, y, z, now);
            split(m, x, y, z, now);
        }
        m.x = x;
        m.y = y;
        m.z = z;
        m.last = now;
        m.max = Math.max(m.max, t.max());
        if (!m.own && !m.hatched && now - m.first < CATCH_MS) claim(m, now);
        if (t.hp() < m.hp) {
            m.dropAt = now;
            if (alone || m.armedAt >= 0 && now - m.armedAt <= ARMED_MS) m.mine += m.hp - t.hp();
        }
        m.hp = t.hp();
        return m;
    }

    private void claim(Mob m, long now) {
        caught.removeIf(c -> now - (Long) c[1] > CATCH_MS);
        for (int i = 0; i < caught.size(); i++) {
            Object[] c = caught.get(i);
            if (!c[0].equals(m.name) || m.first < (Long) c[1] - CATCH_MS / 2) continue;
            m.own = true;
            caught.remove(i);
            return;
        }
    }

    /** Tu viens de pêcher cette créature (message du chat). */
    public synchronized void caught(String creature, int count, long now) {
        for (int i = 0; i < count; i++) caught.add(new Object[]{creature, now});
    }

    // ---- cocons

    private static final class Cocoon {
        String mob;
        boolean own;
        double x, y, z;
        long at;
    }

    private final List<Cocoon> cocoons = new ArrayList<>();
    private static final Pattern COCOONED = Pattern.compile("^CAUGHT! You cocooned (?:an? |the )?(.+?)!?$", Pattern.CASE_INSENSITIVE);
    /** Tes derniers messages « You cocooned a … » pas encore reliés à un cocon : {nom, heure}. */
    private final List<Object[]> myCocoons = new ArrayList<>();

    /** Un cocon est visible ici. */
    public synchronized void cocoon(double x, double y, double z, long now) {
        for (Cocoon c : cocoons) if (Math.abs(c.x - x) < 1.2 && Math.abs(c.z - z) < 1.2) return; // plusieurs morceaux, un seul cocon
        Mob mob = nearestDying(null, x, z, 3.5, now);
        if (mob != null) add(mob.name, mob.own, x, y, z, now);
    }

    private void add(String name, boolean own, double x, double y, double z, long now) {
        Cocoon c = new Cocoon();
        c.mob = name;
        c.x = x;
        c.y = y;
        c.z = z;
        c.at = now;
        c.own = own || myCocoons.removeIf(o -> o[0].equals(name) && now - (Long) o[1] < 2500);
        cocoons.add(c);
    }

    /** Mob vu il y a peu à cet endroit (il vient de mourir ou va disparaître). */
    private Mob nearestDying(String name, double x, double z, double range, long now) {
        Mob best = null;
        double bd = range * range;
        for (Mob m : mobs.values()) {
            if (now - m.last > 2500 || name != null && !m.name.equals(name)) continue;
            double d = (m.x - x) * (m.x - x) + (m.z - z) * (m.z - z);
            if (m.hp > m.max * 0.3) d += 4; // plutôt celui qui n'avait presque plus de vie
            if (d < bd) {
                bd = d;
                best = m;
            }
        }
        return best;
    }

    private void myCocoon(String name, double px, double pz, long now) {
        for (Cocoon c : cocoons) {
            if (c.own || !c.mob.equals(name) || now - c.at > 2500) continue;
            c.own = true;
            return;
        }
        myCocoons.removeIf(o -> now - (Long) o[1] > 10_000);
        myCocoons.add(new Object[]{name, now});
        // cocon pas encore vu : celui du mob de ce nom qui vient de mourir le plus près
        Mob m = nearestDying(name, px, pz, 20, now);
        if (m != null && m.hp <= m.max * 0.3) add(name, true, m.x, m.y, m.z, now);
    }

    private void hatch(Mob m, double x, double y, double z, long now) {
        cocoons.removeIf(c -> now - c.at > HATCH_MAX);
        for (int i = 0; i < cocoons.size(); i++) {
            Cocoon c = cocoons.get(i);
            if (!c.mob.equals(m.name) || now - c.at < HATCH_MIN || Math.abs(c.x - x) > 3 || Math.abs(c.z - z) > 3 || Math.abs(c.y - y) > 6) continue;
            m.hatched = true;
            m.own = c.own;
            cocoons.remove(i);
            return;
        }
    }

    /** Mob né de la division d'un des tiens (Magma Slug, Water Hydra) : il est à toi aussi. */
    private void split(Mob m, double x, double y, double z, long now) {
        boolean baby = m.name.startsWith("Baby ");
        if (m.own || !baby && !m.name.equals("Water Hydra")) return;
        String parent = m.name.replaceFirst("^Baby ", "");
        for (Mob o : mobs.values()) {
            if (o == m || !o.own || now - o.last > 2500 || o.first == now) continue;
            if (!o.name.equals(parent) && !o.name.equals(m.name)) continue;
            if (!baby && o.hp > o.max * 0.6) continue; // une hydre se divise à la moitié de sa vie
            if (Math.abs(o.x - x) < 5 && Math.abs(o.z - z) < 5 && Math.abs(o.y - y) < 5) {
                m.own = true;
                return;
            }
        }
    }

    /** Lignes de diagnostic des mobs qui viennent de disparaître : ce que Rate avait compté pour toi. */
    public synchronized List<String> report(long now) {
        List<String> out = new ArrayList<>();
        for (Mob m : mobs.values()) {
            if (m.reported || now - m.last < 600) continue;
            m.reported = true;
            out.add(String.format(java.util.Locale.ROOT, "LOOTSHARE  %s  %s  PV %.0f/%.0f  tes dégâts %.0f (%.2f %%)%s%s", m.name, m.qualified() ? "VERT" : "ROUGE",
                    m.hp, m.max, m.mine, 100 * m.mine / Math.max(1, m.max), m.own ? "  à toi" : "", m.hatched ? "  cocon" : ""));
        }
        return out;
    }

    /** Tu frappes ce mob, ou une capacité de zone peut le toucher. */
    public synchronized void aim(int id, long now) {
        Mob m = mobs.get(id);
        if (m != null) m.armedAt = now;
    }

    /** Un nombre de dégâts vient d'apparaître. */
    public synchronized void onSplash(int entityId, double amount, double x, double y, double z, long now) {
        if (amount <= 0 || splashes.putIfAbsent(entityId, now) != null) return;
        Mob best = null;
        double bd = 3.5 * 3.5;
        for (Mob m : mobs.values()) {
            double d = (m.x - x) * (m.x - x) + (m.z - z) * (m.z - z);
            if (d < bd && Math.abs(m.y - y) < 5 && now - m.last < 1000) {
                bd = d;
                best = m;
            }
        }
        if (best == null || best.armedAt < 0 || now - best.armedAt > ARMED_MS) return;
        best.mine += amount;
    }

    /** Message de dégâts d'une capacité. @return true si c'en était un */
    public synchronized boolean onChat(String raw, double px, double py, double pz, long now) {
        String msg = Tracker.clean(raw);
        Matcher cm = COCOONED.matcher(msg);
        if (cm.matches()) {
            FishingData.Creature c = creature(cm.group(1));
            if (c != null) myCocoon(c.name, px, pz, now);
            return true;
        }
        Matcher m = ABILITY.matcher(msg);
        if (!m.matches()) return false;
        int n = Integer.parseInt(m.group(1));
        double each = number(m.group(2).replaceAll("\\.$", "")) / Math.max(1, n);
        List<Mob> near = new ArrayList<>();
        for (Mob mob : mobs.values()) if (now - mob.last < 1500 && mob.dist2(px, py, pz) <= ABILITY_RANGE * ABILITY_RANGE) near.add(mob);
        // plus de mobs autour que de touchés : d'abord ceux qui viennent de perdre des PV, puis les plus proches
        near.sort(Comparator.comparingInt((Mob mob) -> mob.dropAt >= 0 && now - mob.dropAt < 700 ? 0 : 1).thenComparingDouble(mob -> mob.dist2(px, py, pz)));
        for (int i = 0; i < Math.min(n, near.size()); i++) near.get(i).mine += each;
        return true;
    }

    public synchronized List<Mob> visible(long now) {
        List<Mob> out = new ArrayList<>();
        for (Mob m : mobs.values()) if (now - m.last < 400) out.add(m);
        return out;
    }

    public synchronized void clean(long now) {
        mobs.values().removeIf(m -> now - m.last > FORGET_MS);
        splashes.values().removeIf(t -> now - t > FORGET_MS);
    }

    public synchronized void clear() {
        mobs.clear();
        splashes.clear();
        caught.clear();
        cocoons.clear();
        myCocoons.clear();
    }

    private static final List<String> RARITIES = List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC");

    public static boolean atLeast(String rarity, String min) {
        return RARITIES.indexOf(rarity) >= RARITIES.indexOf(min);
    }
}
