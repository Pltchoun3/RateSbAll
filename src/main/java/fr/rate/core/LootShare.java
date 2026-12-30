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
 * Cocons : le mob qui en sort est à celui qui a fait le cocon, pas à celui qui l'a pêché. Il donne du lootshare comme les
 * autres. Log du 23/12, message LOOT SHARE à la mort (Hub Guardian, Water Hydra) : 10 sur 12 pour un mob de cocon frappé,
 * 251 sur 287 pour un mob normal frappé, 7 sur 78 pour les miens (témoin). Donc à un autre = rouge jusqu'à 1 % de dégâts.
 * Mobs « à coups » (chaque coup enlève 1 PV, ex. 35 PV) : 1 % fait moins d'un PV, un seul coup suffit.
 */
public final class LootShare {
    public static final double RANGE = 30, SHARE = 0.01;
    /** Après un coup : temps pendant lequel un nombre de dégâts sur ce mob est considéré comme le tien. */
    private static final long DIRECT_MS = 600, ARMED_MS = 1100, FORGET_MS = 10_000;
    /** Au milieu d'autres joueurs, on attend un peu le nombre de dégâts avant de croire une perte de PV. */
    private static final long HOLD_MS = 250;
    /** Une capture : le mob naît à l'endroit du bouchon, juste avant ou juste après le message. */
    private static final long BORN_BEFORE = 300, BORN_AFTER = 500, SETTLE_MS = 400;
    private static final double HOOK_RANGE = 2.5;
    /** Le message de prise peut arriver deux fois (l'original, puis celui d'un mod) : c'est la même prise. */
    private static final long SAME_CATCH_MS = 800;
    /** Un bouchon qui disparaît au moment où un mob naît : c'est ce joueur qui l'a pêché. */
    private static final long REEL_MS = 600;
    /** Le mob ressort du cocon après environ 6,4 s. */
    private static final long HATCH_MIN = 5000, HATCH_MAX = 9000;
    private static final double ABILITY_RANGE = 13;

    public static final class Mob {
        public final int id;
        public final String name, rarity;
        public double hp, max, mine;
        /** Pêché par toi : son loot est à toi, pas besoin de lootshare. */
        public boolean own;
        /** Sorti d'un cocon. */
        public boolean hatched;
        /** Le cocon d'où il semble sorti. */
        private Cocoon from;
        private boolean reported;
        public double x, y, z;
        public long first, last;
        /** Où le mob est apparu. */
        private double bx, by, bz;
        private long dropAt = -1;
        /** Aura d'armure : début de la seconde en cours (-1 = hors de portée), dégâts dus et déjà ajoutés. */
        private long auraAt = -1;
        private double auraDue, auraDone;
        /** Dégâts d'aura déjà comptés au dernier message LOOT SHARE : ceux-là sont sûrs. */
        private double auraProven;
        /** Ton dernier coup : jusqu'à quand il compte, PV perdus et nombre affiché ensuite, et ce qui a déjà été ajouté. */
        private long armedUntil = -1, armDropAt;
        private double armDrop = -1, armSplash = -1, armCredit;
        /** D'où viennent tes dégâts (diagnostic). */
        private final java.util.Set<String> why = new java.util.TreeSet<>();
        private String how = "";

        /**
         * Ajoute les dégâts de ton dernier coup. Une seule perte de PV et un seul nombre par coup, et le plus petit des deux :
         * la perte de PV peut contenir les coups des autres.
         */
        private void settle(boolean sure) {
            // un nombre plus grand que ses PV alors qu'il reste debout sans rien perdre : mob « à coups », ce coup n'a pas compté
            // (ou c'est celui d'un autre). Log du 23/12 à 16:56 : vert sans lootshare.
            if (armDrop < 0 && armSplash >= hp) return;
            double v = armDrop >= 0 && armSplash >= 0 ? Math.min(armDrop, armSplash) : armSplash >= 0 ? armSplash : armDrop >= 0 && sure ? armDrop : -1;
            if (v < 0 || v == armCredit) return;
            mine += v - armCredit;
            armCredit = v;
            why.add(how);
        }

        private void arm(long now, long until, String by) {
            // clics rapides : on laisse au nombre de dégâts du coup d'avant le temps d'arriver
            if (armDrop >= 0 && armSplash < 0 && now - armDropAt < HOLD_MS) {
                armedUntil = until;
                return;
            }
            settle(true); // le coup d'avant
            armedUntil = until;
            armDrop = armSplash = -1;
            armCredit = 0;
            how = by;
        }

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
            return own || mine >= need();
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
    /** Une de tes captures, dont le mob n'a pas encore été trouvé. x = NaN : bouchon inconnu. */
    private record Catch(String name, long at, double x, double y, double z) {}

    private final List<Catch> caught = new ArrayList<>();
    private String lastCatch;
    private long lastCatchAt;
    private int lastCount;
    /** Bouchons des autres joueurs remontés il y a peu : {x, z, heure}. */
    private final List<double[]> reels = new ArrayList<>();
    /** Lignes de diagnostic à écrire. */
    private final List<String> notes = new ArrayList<>();
    /** Capacité dont tous les mobs touchés n'ont pas encore été trouvés. */
    private int abilityLeft;
    private double abilityEach, abilityX, abilityY, abilityZ;
    private long abilityUntil = -1;
    private final Map<Integer, Long> splashes = new LinkedHashMap<>();

    /** « [Lv600] ♆⚙♣ Lord Jawbus 69M/100M❤ » → Lord Jawbus ; null si ce n'est pas une sea creature. */
    /**
     * Ce mob a-t-il reçu un Extremely Real Shuriken ? Hypixel ajoute une étoile ✯ bleue à son nom.
     * L'étoile dorée des mobs de donjon est autre chose ; les dégâts critiques aussi ont une étoile, mais pas de PV.
     *
     * @param color couleur de l'étoile, -1 si inconnue
     */
    public static boolean shuriken(String name, int color) {
        if (name == null) return false;
        int star = star(name), hp = Math.max(name.lastIndexOf('❤'), name.lastIndexOf("Hit"));
        if (star < 0 || hp < 0) return false;
        int code = name.lastIndexOf('§', star);
        if (code >= 0 && code == star - 2) return name.charAt(star - 1) != '6';
        return color >= 0 ? color != 0xFFAA00 : star > hp;
    }

    /** L'étoile du Magic Find : ✯, ou l'icône qui la remplace dans le pack SkyBlock (celle de « +192 Magic Find » dans le chat). */
    public static int star(String name) {
        return Math.max(name.lastIndexOf('✯'), name.lastIndexOf('\uE01A'));
    }

    /** Ce qui est écrit après les PV d'un mob (« » le plus souvent, ✯ après un shuriken), null si ce n'est pas un nom de mob. */
    public static String tail(String name) {
        int hp = name.lastIndexOf('❤');
        return hp < 0 || !name.contains("/") && !name.contains("[Lv") ? null : name.substring(hp + 1).replaceAll("§.", "").trim();
    }

    public static Tag tag(String raw) {
        if (raw == null || !raw.contains("❤") && !raw.contains("Hit")) return null;
        String label = raw.replaceAll("§.", "").replaceFirst("^[✯\uE01Aᛤ\\s]+(?=\\[)", "").trim();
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
        if (sharedAt < 0) sharedAt = now;
        Mob m = mobs.get(id);
        if (m != null && !m.name.equals(t.name())) m = null; // identifiant réutilisé
        boolean fresh = m == null;
        if (fresh) {
            m = new Mob(id, t.name(), t.rarity(), now);
            mobs.put(id, m);
            m.hp = t.hp();
            m.bx = x;
            m.by = y;
            m.bz = z;
            hatch(m, x, y, z, now);
            split(m, x, y, z, now);
        }
        m.x = x;
        m.y = y;
        m.z = z;
        m.last = now;
        m.max = Math.max(m.max, t.max());
        if (!caught.isEmpty()) claim(now);
        if (t.hp() < m.hp) {
            double lost = m.hp - t.hp();
            m.dropAt = now;
            if (alone) {
                m.mine += lost;
                m.why.add("seul");
            } else if (abilityLeft > 0 && now <= abilityUntil && m.dist2(abilityX, abilityY, abilityZ) <= ABILITY_RANGE * ABILITY_RANGE) {
                abilityLeft--;
                m.mine += abilityEach;
                m.why.add("capacité");
            } else if (now <= m.armedUntil && m.armDrop < 0) {
                m.armDrop = lost;
                m.armDropAt = now;
            }
        }
        // mob « à coups » : la perte de PV est déjà le coup, pas besoin d'attendre
        m.settle(m.max < 1000 || now - m.armDropAt >= HOLD_MS);
        m.hp = t.hp();
        return m;
    }

    /**
     * Relie tes captures aux mobs : même nom, apparu au moment du message, le plus près de ton bouchon.
     * On laisse un court instant aux autres candidats, pour ne pas prendre le mob d'un voisin.
     */
    private void claim(long now) {
        for (int i = 0; i < caught.size(); i++) {
            Catch c = caught.get(i);
            if (now - c.at > BORN_AFTER + SETTLE_MS) {
                notes.add("PRISE  " + c.name + "  mob pas trouvé");
                caught.remove(i--);
                continue;
            }
            boolean known = !Double.isNaN(c.x);
            Mob best = null;
            double bd = known ? HOOK_RANGE * HOOK_RANGE : Double.MAX_VALUE;
            int candidates = 0;
            for (Mob m : mobs.values()) {
                if (m.own && !m.hatched || !m.name.equals(c.name) || m.first < c.at - BORN_BEFORE || m.first > c.at + BORN_AFTER) continue;
                // cocon resté là où tu pêches : un mob né pile sur ton bouchon à l'instant du message est ta prise, pas le mob du cocon
                if (m.hatched && (!known || Math.hypot(m.bx - c.x, m.bz - c.z) > 0.7 || Math.abs(m.first - c.at) > 250)) continue;
                candidates++;
                double d = known ? (m.bx - c.x) * (m.bx - c.x) + (m.bz - c.z) * (m.bz - c.z) : 0;
                if (known && reeledByOther(m, d)) continue;
                if (d < bd) {
                    bd = d;
                    best = m;
                }
            }
            long same = caught.stream().filter(o -> o.name.equals(c.name)).count();
            if (best == null || !known && candidates > same) continue; // bouchon inconnu et plusieurs mobs possibles : on ne devine pas
            if (now - c.at < SETTLE_MS && (!known || candidates > 1 || bd > 0.7 * 0.7)) continue;
            Cocoon back = best.hatched ? best.from : null;
            best.own = true;
            best.hatched = false;
            best.from = null;
            if (back != null) giveBack(back, best, now);
            notes.add(String.format(java.util.Locale.ROOT, "PRISE  %s  à %.1f blocs du bouchon, %+d ms, %d possible(s)", c.name, known ? Math.sqrt(bd) : -1, best.first - c.at, candidates));
            caught.remove(i--);
        }
    }

    /** Ce cocon n'était pas celui de ta prise : il est au vrai mob, déjà sorti ou à venir. */
    private void giveBack(Cocoon c, Mob not, long now) {
        cocoons.add(c);
        for (Mob m : mobs.values()) if (m != not && !m.own && !m.hatched && m.first >= not.first) hatch(m, m.bx, m.by, m.bz, m.first);
    }

    /** Le bouchon d'un autre joueur a été remonté plus près de ce mob que le mien, à l'instant où il est né. */
    private boolean reeledByOther(Mob m, double mine) {
        for (double[] h : reels) {
            if (Math.abs(h[2] - m.first) <= REEL_MS && (m.bx - h[0]) * (m.bx - h[0]) + (m.bz - h[1]) * (m.bz - h[1]) < mine) return true;
        }
        return false;
    }

    /** Un autre joueur vient de remonter sa ligne ici. */
    public synchronized void reeled(double x, double z, long now) {
        reels.removeIf(h -> now - h[2] > FORGET_MS);
        reels.add(new double[]{x, z, now});
    }

    /** Tu viens de pêcher cette créature (message du chat). @param x place de ton bouchon, NaN si inconnue */
    public synchronized void caught(String creature, int count, double x, double y, double z, long now) {
        int already = creature.equals(lastCatch) && now - lastCatchAt < SAME_CATCH_MS ? lastCount : 0;
        if (already == 0) lastCatchAt = now;
        lastCatch = creature;
        lastCount = Math.max(already, count);
        for (int i = already; i < count; i++) caught.add(new Catch(creature, now, x, y, z));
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
        if (mob != null) add(mob.name, false, x, y, z, now);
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
        // le message arrive en même temps que le cocon : le plus récent, puis le plus proche de toi
        Cocoon best = null;
        double score = Double.MAX_VALUE;
        for (Cocoon c : cocoons) {
            if (c.own || !c.mob.equals(name) || now - c.at > 2500) continue;
            double d = (now - c.at) / 100.0 + Math.hypot(c.x - px, c.z - pz) / 10;
            if (d < score) {
                score = d;
                best = c;
            }
        }
        if (best != null) {
            best.own = true;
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
        // un autre joueur vient de remonter sa ligne ici : c'est sa prise, pas le mob d'un cocon
        for (double[] h : reels) if (Math.abs(h[2] - now) <= 250 && Math.hypot(h[0] - x, h[1] - z) < 0.7) return;
        for (int i = 0; i < cocoons.size(); i++) {
            Cocoon c = cocoons.get(i);
            if (!c.mob.equals(m.name) || now - c.at < HATCH_MIN || Math.abs(c.x - x) > 3 || Math.abs(c.z - z) > 3 || Math.abs(c.y - y) > 6) continue;
            m.hatched = true;
            m.from = c;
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
        if (auraOff && !warned && now - sharedAt >= WARN_MS && mobs.values().stream().anyMatch(m -> !m.own && m.auraAt >= 0 && now - m.last < 400)) warned = warn = true;
        List<String> out = new ArrayList<>(notes);
        notes.clear();
        for (Mob m : mobs.values()) {
            if (m.reported || now - m.last < 600) continue;
            m.reported = true;
            expected(m);
            out.add(String.format(java.util.Locale.ROOT, "LOOTSHARE  %s  %s  PV %.0f/%.0f  tes dégâts %.0f (%.2f %%)%s%s", m.name, m.qualified() ? "VERT" : "ROUGE",
                    m.hp, m.max, m.mine, 100 * m.mine / Math.max(1, m.max), m.own ? "  à toi" : "", (m.hatched ? "  cocon" : "") + (m.why.isEmpty() ? "" : "  par " + String.join("+", m.why))
                    + (m.armDrop < 0 && m.armSplash >= m.hp ? String.format(java.util.Locale.ROOT, "  (%.0f affichés sans PV perdu)", m.armSplash) : "")));
        }
        return out;
    }

    // ---- l'aura tape-t-elle vraiment ? Log du 28/12 : par moments (jusqu'à 76 s), plus un seul message LOOT SHARE ni Kill Combo
    // alors que l'armure est portée. Hors de ces trous, mobs verts et messages tombent juste (41 pour 42, 45 pour 41).
    /** Mobs verts seulement grâce à l'aura, morts sans aucun message, et temps sans message, avant de ne plus y croire. */
    private static final int MISSES = 5;
    private static final long SILENT_MS = 7000, LATE_MS = 2400, WARN_MS = 20_000;
    private static final Pattern SHARED = Pattern.compile("^LOOT SHARE You received loot for assisting");
    /** Dernier message (ou début dans ce monde), et message isolé reçu pendant une panne. */
    private long sharedAt = -1, loneAt = -1;
    private int misses;
    /** Un message a déjà été vu : ils ne sont pas désactivés dans les réglages du jeu. */
    private boolean everShared;
    private boolean auraOff, warned, warn;

    private void shared(long now) {
        everShared = true;
        // pendant une panne, un seul message peut venir d'un mob tapé avant : il en faut deux de suite
        if (auraOff && (loneAt < 0 || now - loneAt > 8000)) {
            loneAt = now;
            return;
        }
        auraOff = warned = false;
        loneAt = -1;
        misses = 0;
        sharedAt = now;
        for (Mob m : mobs.values()) m.auraProven = m.auraDone;
    }

    /** Un mob vert vient de disparaître : le message aurait dû arriver. */
    private void expected(Mob m) {
        if (m.own || m.hatched || m.auraAt < 0 || !m.qualified() || m.why.size() != 1 || !m.why.contains("aura") || m.hp > m.max * 0.5) return;
        long silent = m.last - sharedAt;
        if (!everShared || silent <= LATE_MS) return;
        misses++;
        if (!auraOff && misses >= MISSES && silent >= SILENT_MS) {
            auraOff = true;
            loneAt = -1;
            notes.add("AURA  ne tape plus : " + misses + " mobs verts sans message LOOT SHARE en " + silent / 1000 + " s");
            for (Mob o : mobs.values()) { // ce qui a été compté depuis le dernier message était faux
                o.mine = Math.max(0, o.mine - (o.auraDone - o.auraProven));
                o.auraDone = o.auraDue = o.auraProven;
                if (o.auraDone == 0) o.why.remove("aura");
            }
        }
    }

    /** Vrai une seule fois par panne : ton aura ne donne plus de lootshare depuis un moment. */
    public synchronized boolean auraLost() {
        boolean w = warn;
        warn = false;
        return w;
    }

    public synchronized boolean auraWorks() {
        return !auraOff;
    }

    /** Aura de la Blaze / Frozen Blaze armor : dégâts par seconde aux mobs proches. */
    public record Aura(double range, double base, double pct, double max) {
        private static final Pattern RANGE_P = Pattern.compile("(\\d+) blocks?"), BASE = Pattern.compile("([\\d,]+) base"),
                PCT = Pattern.compile("([\\d.]+)% of their max"), MAX = Pattern.compile("([\\d,]+) (?:max )?damage(?: cap|/s)", Pattern.CASE_INSENSITIVE);

        /** @param names les 4 pièces portées ; @param lore description d'une pièce. null si ce n'est pas l'armure complète */
        public static Aura of(List<String> names, String lore) {
            if (names.size() != 4) return null;
            boolean frozen = true;
            for (String n : names) {
                if (n == null || !n.contains("Blaze ")) return null;
                frozen &= n.contains("Frozen Blaze");
            }
            String l = lore.replaceAll("§.", "").replaceAll("\\s+", " ");
            int i = l.indexOf("Blazing Aura");
            if (i >= 0) l = l.substring(i);
            return new Aura(find(RANGE_P, l, 5), find(BASE, l, frozen ? 300 : 0), find(PCT, l, 3) / 100, find(MAX, l, 500));
        }

        private static double find(Pattern p, String s, double or) {
            Matcher m = p.matcher(s);
            return m.find() ? Double.parseDouble(m.group(1).replace(",", "")) : or;
        }

        public double perSecond(double maxHp) {
            return Math.min(max, base + pct * maxHp);
        }
    }

    /**
     * Dégâts de ton aura, une fois par seconde passée à portée du mob. Jamais plus que ce que le mob a perdu en tout
     * (à l'arrondi près pour les PV affichés en millions). Mobs « à coups » : on ne sait pas si l'aura leur enlève 1 PV, on ne compte rien.
     */
    public synchronized void aura(int id, boolean near, Aura a, long now) {
        Mob m = mobs.get(id);
        if (m == null) return;
        if (!near || a == null || m.max < 40) {
            m.auraAt = -1;
            return;
        }
        if (m.auraAt < 0) m.auraAt = now;
        if (auraOff) { // en panne : le mob est suivi, mais rien n'est compté
            m.auraAt = now;
            return;
        }
        while (now - m.auraAt >= 1000) {
            m.auraAt += 1000;
            m.auraDue += a.perSecond(m.max);
        }
        double sure = Math.min(m.auraDue, m.max - m.hp + (m.max >= 1e6 ? m.max * 0.05 : 0));
        if (sure <= m.auraDone) return;
        m.mine += sure - m.auraDone;
        m.auraDone = sure;
        m.why.add("aura");
    }

    /** Coup direct au corps à corps sur l'entité placée ici : le mob dont l'étiquette est juste au-dessus. */
    public synchronized void strike(double x, double y, double z, long now) {
        Mob best = null;
        double bd = 2.5 * 2.5;
        for (Mob m : mobs.values()) {
            double d = (m.x - x) * (m.x - x) + (m.z - z) * (m.z - z);
            if (now - m.last > 500 || d >= bd || m.y < y - 1.5 || m.y > y + 8) continue;
            bd = d;
            best = m;
        }
        if (best != null) best.arm(now, now + DIRECT_MS, "coup");
    }

    private static final Pattern SHOOTS = Pattern.compile("RIGHT CLICK (?:Shoots?|Throws?|Fires?) (?!.*(?:explo|buffing|terrain))", Pattern.CASE_INSENSITIVE);
    /** Clic droit maintenu : un tir de temps en temps, pas un par passage. */
    private static final long SHOT_MS = 400;
    private long shotAt = -1;

    /**
     * Arme dont le clic droit tire sur UNE cible (crâne de la Dreadlord Sword, Livid Dagger, Frozen Scythe…). Le jeu n'écrit pas
     * « Your … hit 1 enemy » pour elles, au contraire de l'Implosion : il faut les suivre comme un tir à l'arc.
     */
    public static boolean shooter(String lore) {
        return lore != null && SHOOTS.matcher(lore.replaceAll("§.", "").replaceAll("\\s+", " ")).find();
    }

    /** Tir d'une de ces armes sur le mob visé, même si d'autres joueurs le tapent aussi. */
    public synchronized void shoot(int id, long now) {
        if (shotAt >= 0 && now - shotAt < SHOT_MS) return;
        shotAt = now;
        aim(id, "tir", now);
    }

    /** Ce mob est la cible d'un tir ou d'une capacité, ou peut être touché par ta zone. */
    public synchronized void aim(int id, String how, long now) {
        Mob m = mobs.get(id);
        if (m != null) m.arm(now, now + ARMED_MS, how);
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
        if (best == null || now > best.armedUntil || best.armSplash >= 0) return;
        best.armSplash = amount;
        best.settle(false);
    }

    /** Message de dégâts d'une capacité. @return true si c'en était un */
    public synchronized boolean onChat(String raw, double px, double py, double pz, long now) {
        String msg = Tracker.clean(raw);
        if (SHARED.matcher(msg).find()) {
            shared(now);
            return false;
        }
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
        near.sort(Comparator.comparingDouble(mob -> mob.dist2(px, py, pz)));
        // plus de mobs autour que de touchés : seulement ceux qui perdent des PV à ce moment-là, les plus proches d'abord
        boolean all = near.size() <= n;
        int left = n;
        for (Mob mob : near) {
            if (left == 0 || !all && (mob.dropAt < 0 || now - mob.dropAt > 400)) continue;
            left--;
            mob.mine += each;
            mob.why.add("capacité");
        }
        abilityLeft = all ? 0 : left;
        abilityEach = each;
        abilityX = px;
        abilityY = py;
        abilityZ = pz;
        abilityUntil = now + 400;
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
        reels.clear();
        lastCatch = null;
        notes.clear();
        cocoons.clear();
        myCocoons.clear();
        abilityLeft = 0;
        sharedAt = loneAt = -1;
        misses = 0;
        auraOff = warned = warn = false;
    }

    private static final List<String> RARITIES = List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC");

    public static int rank(String rarity) {
        return RARITIES.indexOf(rarity);
    }

    public static boolean atLeast(String rarity, String min) {
        return RARITIES.indexOf(rarity) >= RARITIES.indexOf(min);
    }
}
