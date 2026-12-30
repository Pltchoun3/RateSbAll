package fr.rate.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Le combat contre TON boss de slayer, compris à partir de ce qui est écrit à l'écran : noms au-dessus des mobs, scoreboard et chat.
 * Donne les lignes du HUD et les alertes. Aucun accès à Minecraft ici.
 */
public final class SlayerFight {
    public enum Type { REVENANT, TARANTULA, SVEN, VOIDGLOOM, INFERNO, RIFTSTALKER }

    /** Un nom affiché dans le monde (armor stand). */
    public record Stand(int id, String name, double x, double y, double z) {
        double flat(Stand o) {
            return Math.hypot(x - o.x, z - o.z);
        }

        double dist(Stand o) {
            return Math.sqrt((x - o.x) * (x - o.x) + (y - o.y) * (y - o.y) + (z - o.z) * (z - o.z));
        }
    }

    /** @param tier 1 à 5 @param hp -1 = pas écrit @param hits bouclier du Voidgloom, 0 = aucun @param steak cœur barré : Steak Stake possible */
    public record Boss(Type type, String name, int tier, double hp, double max, int hits, boolean steak) {}

    /** Une ligne du HUD : gauche, droite, barre (-1 = aucune). */
    public record Line(String left, String right, double bar) {}

    public record Alert(String key, String text, int color) {}

    /** Bouclier d'attunement d'un mob de l'Inferno. */
    public record Shield(String kind, int left, Stand at, boolean boss) {}

    private static final Pattern FORMAT = Pattern.compile("§.");
    private static final Pattern BOSS = Pattern.compile(
            "(Revenant Horror|Atoned Horror|Tarantula Broodfather|Conjoined Brood|Sven Packmaster|Packmaster Soul|Voidgloom Seraph|Inferno Demonlord|(?:Riftstalker )?Bloodfiend)(?: ([IV]+)\\b)?(.*)");
    private static final Pattern HP = Pattern.compile("([\\d.,]+[kKmMbB]?)(?:/([\\d.,]+[kKmMbB]?))?\\s*[❤\uE010]"), HITS = Pattern.compile("(\\d+) Hits?\\b");
    /** « Pseudo's SLAYER BOSS », « Pseudos' SLAYER BOSS ». */
    private static final Pattern OWNER = Pattern.compile("(\\w{1,16})['’]s? SLAYER BOSS");
    private static final Pattern CLOCK = Pattern.compile("(\\d{1,2}):(\\d{2})$");
    private static final Pattern FRENZY = Pattern.compile("(?:^|\\s)(\\d+) \\d{1,2}:\\d{2}$"), VULNERABLE = Pattern.compile("Vulnerable \\((\\d+)s\\)"), PROTECTED = Pattern.compile("Protected \\((\\d+)%\\)");
    private static final Pattern SHIELD = Pattern.compile("\\b(ASHEN|SPIRIT|AURIC|CRYSTAL)\\b(?:\\s*[^\\w\\s:]+\\s*(\\d+))?"), STRIKE = Pattern.compile("^Strike using the (ASHEN|SPIRIT|AURIC|CRYSTAL) attunement on your dagger!");
    private static final Pattern PILLAR = Pattern.compile("^(\\d+)s (\\d+) hits?$"), EGGS = Pattern.compile("^(\\d+)s (\\d+)/(\\d+)$"), CLAWS = Pattern.compile("TWINCLAWS\\s*([\\d.]+s)?"), MANIA = Pattern.compile("MANIA\\s*([\\d.]+s)?");
    private static final Pattern CHIEF = Pattern.compile("(Warrior|Ranger|Howling|Explosive) Wolf\\b(.*)");
    private static final Pattern PROGRESS = Pattern.compile("^\\(?([\\d.,]+k?)/([\\d.,]+k?)\\)? (?:Combat XP|Kills)");
    private static final Pattern MINI = Pattern.compile("(Revenant Sycophant|Revenant Champion|Deformed Revenant|Atoned Champion|Atoned Revenant|Tarantula Vermin|Tarantula Beast|Mutant Tarantula|Primordial Jockey|Primordial Viscount"
            + "|Pack Enforcer|Sven Follower|Sven Alpha|Follower Soul|Primal Soul|Voidling Devotee|Voidling Radical|Voidcrazed Maniac|Flare Demon|Kindleheart Demon|Burningsoul Demon)");
    private static final List<String> ROMAN = List.of("I", "II", "III", "IV", "V");
    private static final int[] VOID_HITS = {15, 30, 60, 100};
    /** Laser du Voidgloom et temps avant l'explosion d'un Yang Glyph. */
    public static final long LASER_MS = 8200, GLYPH_MS = 5000;
    /** Revenant : « Boom! » du tier V et colère des tiers III et IV, depuis l'apparition du boss. */
    static final long BOOM_MS = 30_000, RAGE_MS = 45_000;

    public static String plain(String s) {
        return FORMAT.matcher(s == null ? "" : s).replaceAll("").replace('\u00A0', ' ').trim();
    }

    /** « 28.4M » → 28 400 000. */
    static double number(String s) {
        String t = s.replace(",", "").toLowerCase(Locale.ROOT);
        double k = t.endsWith("k") ? 1e3 : t.endsWith("m") ? 1e6 : t.endsWith("b") ? 1e9 : 1;
        try {
            return Double.parseDouble(k == 1 ? t : t.substring(0, t.length() - 1)) * k;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Boss écrit dans ce nom ou cette ligne, ou null. */
    public static Boss parse(String raw) {
        Matcher m = BOSS.matcher(plain(raw));
        if (!m.find()) return null;
        String n = m.group(1), rest = m.group(3);
        Type t = n.contains("Horror") ? Type.REVENANT : n.contains("Brood") ? Type.TARANTULA : n.contains("Packmaster") ? Type.SVEN
                : n.contains("Voidgloom") ? Type.VOIDGLOOM : n.contains("Inferno") ? Type.INFERNO : Type.RIFTSTALKER;
        int tier = m.group(2) == null ? 5 : ROMAN.indexOf(m.group(2)) + 1; // les boss V au nom à part n'ont pas de chiffre
        double hp = -1, max = -1;
        Matcher h = HP.matcher(rest);
        if (h.find()) {
            hp = number(h.group(1));
            if (h.group(2) != null) max = number(h.group(2));
        }
        Matcher k = HITS.matcher(rest);
        return new Boss(t, n, Math.max(1, tier), hp, max, k.find() ? Integer.parseInt(k.group(1)) : 0, rest.contains("҉"));
    }

    public static String miniboss(String raw) {
        Matcher m = MINI.matcher(plain(raw));
        return m.find() ? m.group(1) : null;
    }

    /** Ton boss : le nom de boss collé à « Pseudo's SLAYER BOSS ». */
    public static Stand mine(List<Stand> stands, String me) {
        return mine(stands, me, null, null);
    }

    /**
     * @param sure type du boss que le chat vient d'annoncer comme le tien, ou null : si ton pseudo n'est écrit nulle part,
     *             le seul boss de ce type que personne d'autre ne réclame est le tien
     * @param from d'où tu regardes, pour ce second cas
     */
    public static Stand mine(List<Stand> stands, String me, Type sure, Seen from) {
        Stand best = null, free = null;
        double bd = Double.MAX_VALUE;
        int alone = 0;
        for (Stand b : stands) {
            Boss boss = parse(b.name());
            if (boss == null || boss.hp() == 0) continue;
            Stand tag = owner(stands, b);
            if (tag != null && owned(tag, me)) {
                double d = Math.abs(b.id() - tag.id()) + b.dist(tag); // les noms d'un même boss ont des numéros qui se suivent
                if (d < bd) {
                    bd = d;
                    best = b;
                }
            } else if (tag == null && sure == boss.type() && from != null && Math.hypot(b.x() - from.px, b.z() - from.pz) < 30) {
                free = b;
                alone++;
            }
        }
        return best != null ? best : alone == 1 ? free : null;
    }

    private static boolean owned(Stand tag, String me) {
        Matcher m = OWNER.matcher(plain(tag.name()));
        return me != null && m.find() && m.group(1).equalsIgnoreCase(me);
    }

    /** L'étiquette du propriétaire la plus proche de ce mob, ou null. */
    private static Stand owner(List<Stand> stands, Stand b) {
        Stand best = null;
        double bd = Double.MAX_VALUE;
        for (Stand o : stands) {
            if (o.flat(b) > 1.5 || Math.abs(b.y() - o.y()) > 3 || !OWNER.matcher(plain(o.name())).find()) continue;
            double d = Math.abs(b.id() - o.id()) + b.dist(o);
            if (d < bd) {
                bd = d;
                best = o;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ à toi, ou à un autre joueur

    /** Numéro et dernière place du nom de ton boss. */
    private int bossId;
    private double[] place;

    /** Ton boss parmi ces noms. Un boss sans pseudo n'est accepté qu'au début du combat, puis seulement si c'est toujours le même. */
    public Stand find(List<Stand> stands, Seen see, long now) {
        Stand t = mine(stands, me);
        if (t != null) return t;
        for (Stand s : stands) if (bossId != 0 && s.id() == bossId && parse(s.name()) != null && owner(stands, s) == null) return s;
        return bossId == 0 && fighting() && now - started < 10_000 ? mine(stands, me, type, see) : null;
    }

    /** Le boss de quelqu'un d'autre est-il écrit ici ? */
    public boolean foreign(List<Stand> stands, Stand s) {
        if (parse(s.name()) != null) return s.id() != bossId;
        for (Stand o : stands) if (o.flat(s) < 1.5 && Math.abs(o.y() - s.y()) < 3 && Math.abs(o.id() - s.id()) <= 6 && o.id() != bossId && parse(o.name()) != null) {
            Stand tag = owner(stands, s);
            if (tag == null || !owned(tag, me)) return true;
        }
        Stand tag = OWNER.matcher(plain(s.name())).find() ? s : null;
        return tag != null && !owned(tag, me);
    }

    /** Ce mob ou cet objet va-t-il avec ton boss ? Non s'il est nettement plus près du boss d'un autre. @param margin blocs de tolérance */
    public boolean ours(List<Stand> stands, double x, double y, double z, double margin) {
        double mine = place == null ? 10 : dist(place[0], place[1], place[2], x, y, z);
        for (Stand o : stands) {
            if (o.id() == bossId) continue;
            Boss b = parse(o.name());
            if (b != null && b.hp() != 0 && dist(o.x(), o.y(), o.z(), x, y, z) + margin < mine) return false;
        }
        return true;
    }

    private static double dist(double x, double y, double z, double a, double b, double c) {
        return Math.sqrt((x - a) * (x - a) + (y - b) * (y - b) + (z - c) * (z - c));
    }

    /** Mobs qui font partie d'un combat de slayer : petits, loups, démons. */
    private static final Pattern HELPERS = Pattern.compile("(?:Warrior|Ranger|Howling|Explosive) Wolf\\b|\\bPups?\\b|Hatchling|Primordial|Broodling|Broodmother|Egg Sac|Quazii|Typhoeus|[ⓐ-ⓩⒶ-Ⓩ]{4}|Nukekubi", Pattern.CASE_INSENSITIVE);
    private static final Pattern MOB = Pattern.compile("\\[Lv\\d+].*(?:[❤\uE010]|\\d Hits?\\b)");

    /** Nom d'un mob avec un niveau et des PV. */
    public static boolean mob(String raw) {
        return MOB.matcher(plain(raw)).find();
    }

    /** Faut-il cacher le mob qui porte ce nom pendant ton boss ? Un nom inconnu sans PV (pet, joueur, PNJ) reste toujours visible. */
    public boolean hide(List<Stand> stands, Stand s) {
        String n = plain(s.name());
        if (s.id() == bossId) return false;
        if (parse(n) != null) return true;
        if (!MOB.matcher(n).find() || miniboss(n) != null) return false; // mini-boss : décidé par SlayerHud
        for (Shield h : shields) if (Math.abs(h.at().id() - s.id()) <= 6 && h.at().flat(s) < 1.5 && Math.abs(h.at().y() - s.y()) < 3) return false;
        Stand tag = owner(stands, s);
        if (tag != null) return !owned(tag, me);
        return !HELPERS.matcher(n).find() || !ours(stands, s.x(), s.y(), s.z(), 3);
    }

    // ------------------------------------------------------------------ étapes du boss

    /** Une étape : son nom, la part de vie où elle commence et finit, et les coups à donner d'abord (bouclier du Voidgloom). */
    public record Step(String name, double from, double to, int hits) {}

    /** Étapes de ce boss (wiki, décembre 2026), vide s'il n'en a pas. */
    public static List<Step> steps(Type type, int tier) {
        String boss = "Boss";
        return switch (type) {
            case VOIDGLOOM -> {
                List<Step> l = new ArrayList<>();
                int hits = VOID_HITS[Math.max(0, Math.min(4, tier) - 1)];
                for (int i = 0; i < 3; i++) {
                    double from = 1 - i / 3.0, to = 1 - (i + 1) / 3.0;
                    if (tier < 4) l.add(new Step(Lang.t("Bouclier"), from, to, hits));
                    else {
                        l.add(new Step(Lang.t("Bouclier"), from, (from + to) / 2, hits));
                        l.add(new Step("Laser", (from + to) / 2, to, 0));
                    }
                }
                yield l;
            }
            case INFERNO -> tier < 3 ? List.of(new Step(boss, 1, 0.5, 0), new Step(Lang.t("Démons"), 0.5, 0, 0))
                    : List.of(new Step(boss, 1, 2 / 3.0, 0), new Step(Lang.t("Démons, piliers"), 2 / 3.0, 1 / 3.0, 0), new Step(Lang.t("Démons, feu au sol"), 1 / 3.0, 0, 0));
            case SVEN -> tier < 5 ? List.of(new Step(boss, 1, 0.5, 0), new Step(Lang.t("Loups"), 0.5, 0, 0))
                    : List.of(new Step(Lang.t("Loups possédés"), 1, 2 / 3.0, 0), new Step("Invisible", 2 / 3.0, 1 / 3.0, 0), new Step(Lang.t("Attaque directe"), 1 / 3.0, 0, 0));
            case TARANTULA -> {
                if (tier < 3) yield List.of();
                List<Step> l = new ArrayList<>(List.of(new Step(boss, 1, 2 / 3.0, 0), new Step(Lang.t("Œufs"), 2 / 3.0, 1 / 3.0, 0), new Step(Lang.t("Œufs"), 1 / 3.0, 0, 0)));
                if (tier == 5) l.add(new Step("Conjoined Brood", 1, 0, 0));
                yield l;
            }
            case REVENANT -> tier < 5 ? List.of() : List.of(new Step(boss, 1, 1 / 3.0, 0), new Step("TNT ×2", 1 / 3.0, 0, 0));
            case RIFTSTALKER -> List.of(new Step(boss, 1, 0.2, 0), new Step("Steak", 0.2, 0, 0));
        };
    }

    /** Vie totale quand le nom ne la donne pas (wiki), 0 = inconnue. */
    private static double fullHp(Type type, int tier) {
        double[] t = switch (type) {
            case VOIDGLOOM -> new double[]{300e3, 12e6, 50e6, 210e6};
            case INFERNO -> new double[]{2.5e6, 10e6, 45e6, 150e6};
            default -> new double[0];
        };
        return tier >= 1 && tier <= t.length ? t[tier - 1] : 0;
    }

    private boolean conjoined() {
        return "Conjoined Brood".equals(name);
    }

    /** Étape en cours, à partir de 0. */
    private int step(List<Step> l) {
        if (conjoined()) return l.size() - 1;
        if (hp < 0 || max <= 0) return 0;
        double f = hp / max;
        if (hits > 0 && type == Type.VOIDGLOOM) { // pendant le bouclier la vie n'est plus écrite : le bouclier dont le début est le plus proche
            int best = 0;
            for (int i = 0; i < l.size(); i++) if (l.get(i).hits() > 0 && Math.abs(l.get(i).from() - f) < Math.abs(l.get(best).from() - f)) best = i;
            return best;
        }
        int n = conjoinedAhead() ? l.size() - 1 : l.size();
        for (int i = 0; i < n; i++) if (f > l.get(i).to() + 0.0005) return i;
        return n - 1;
    }

    private boolean conjoinedAhead() {
        return type == Type.TARANTULA && tier == 5;
    }

    private void stepLines(List<Line> out, List<Step> l) {
        int at = step(l);
        for (int i = 0; i < l.size(); i++) {
            Step s = l.get(i);
            String size = max > 0 && !(s.name().equals("Conjoined Brood") && !conjoined()) ? bosses(max * (s.from() - s.to())) + "❤" : "";
            if (i < at) {
                out.add(new Line("§8✔ " + s.name(), "", -1));
            } else if (i > at) {
                out.add(new Line("§7· " + s.name(), "§7" + (s.hits() > 0 ? s.hits() + Lang.t(" coups") + (size.isEmpty() ? "" : " + ") : "") + size, -1));
            } else if (hits > 0 && s.hits() > 0) {
                out.add(new Line("§5▶ §d" + s.name(), "§f" + hits + "§7/" + s.hits() + Lang.t(" coups") + (size.isEmpty() ? "" : " §8+ " + size), Math.min(1, hits / (double) s.hits())));
            } else if (hp >= 0 && max > 0) {
                double left = Math.max(0, hp - max * s.to());
                out.add(new Line("§c▶ §f" + (s.hits() > 0 ? Lang.t("Dégâts") : s.name()), "§f" + bosses(left) + "§c❤" + (i < l.size() - 1 ? Lang.t(" §7avant la suite") : ""), Math.min(1, left / (max * (s.from() - s.to())))));
            } else {
                out.add(new Line("§e▶ §f" + s.name(), "", -1));
            }
        }
    }

    // ------------------------------------------------------------------ combat suivi

    /** Ce que Minecraft montre en plus des noms. */
    public static final class Seen {
        /** Millisecondes depuis le début du laser, -1 = pas de laser. */
        public long laser = -1;
        public boolean carriesGlyph, invisible;
        /** Âge du glyph posé, -1 = aucun. */
        public long glyph = -1;
        public int nukekubi;
        /** Attunement de la dague en main (« SPIRIT »), sa famille (« Twilight » / « Firedust »), ou null. */
        public String attuned, dagger;
        /** Yeux et regard du joueur. */
        public double px, py, pz, lx, ly, lz;
    }

    /** Ton pseudo. */
    public String me;
    public Type type;
    public int tier;
    public String name;
    public double hp = -1, max = -1;
    public int hits;
    /** Début du combat ; 0 = pas de boss. */
    public long started;
    private long seenAt;
    private boolean soonSaid;
    private String need;
    private long needAt;
    /** Quête en cours lue au scoreboard. */
    public Boss quest;
    public double progress = -1;
    /** Dernier changement : la ligne du HUD disparaît quand tu fais autre chose. */
    private long progressAt;
    /** Mobs et endroits repérés à cette lecture. */
    public List<Shield> shields = List.of();
    public Stand pillar, eggs, possessed;
    private final Set<String> said = new HashSet<>();
    private final Map<Integer, Double> evidence = new HashMap<>();
    private final Map<Integer, double[]> last = new HashMap<>();
    private int frenzy;
    private boolean steak, vulnerable;
    private String clock, claws, mania, eggText, protect;
    private final Set<Integer> minis = new HashSet<>();

    public boolean fighting() {
        return started > 0;
    }

    public void reset() {
        end();
        quest = null;
        progress = -1;
        soonSaid = false;
        minis.clear();
    }

    private void end() {
        type = null;
        name = null;
        hp = max = -1;
        hits = frenzy = 0;
        started = seenAt = 0;
        bossId = 0;
        place = null;
        shields = List.of();
        pillar = eggs = possessed = null;
        clock = claws = mania = eggText = protect = need = null;
        steak = vulnerable = false;
        said.clear();
        evidence.clear();
        last.clear();
    }

    /** Scoreboard : quête et progression. */
    public Alert onBoard(List<String> lines) {
        Boss q = null;
        double p = -1;
        for (String l : lines) {
            String s = plain(l);
            if (q == null) q = parse(s);
            Matcher m = PROGRESS.matcher(s);
            if (m.find()) {
                double all = number(m.group(2));
                if (all > 0) p = number(m.group(1)) / all;
            }
        }
        quest = q;
        p = q == null ? -1 : p;
        if (p != progress) progressAt = System.currentTimeMillis();
        progress = p;
        if (progress < 0.9) {
            soonSaid = false;
            return null;
        }
        if (soonSaid || fighting()) return null;
        soonSaid = true;
        return new Alert("soon", Lang.t("Boss bientôt !"), 0xFFFF55);
    }

    /** Fin d'un combat. @param best meilleur temps d'avant, 0 = premier */
    public record Kill(String key, String name, long ms) {}

    private Kill lastKill;

    /** @return le combat qui vient de finir par une victoire, ou null */
    public Kill takeKill() {
        Kill k = lastKill;
        lastKill = null;
        return k;
    }

    public Alert onChat(String raw, long now) {
        String s = plain(raw);
        if (s.startsWith("SLAYER BOSS! The ") && s.contains(" spawned!")) {
            Boss b = parse(s);
            if (b == null || quest == null || quest.type() != b.type()) return null; // pas le tien
            start(b, now);
            return new Alert(Lang.t("boss"), b.name() + (b.name().equals("Sven Packmaster") || b.tier() < 5 ? " " + ROMAN.get(b.tier() - 1) : ""), 0xFF5555);
        }
        if (s.startsWith("SLAYER QUEST COMPLETE!") || s.startsWith("NICE! SLAYER BOSS SLAIN!") || s.startsWith("YOU COCOONED YOUR SLAYER BOSS")) {
            if (fighting()) lastKill = new Kill(type + " " + tier, name, now - started);
            end();
        } else if (s.startsWith("SLAYER QUEST FAILED!") || s.startsWith("Your Slayer Quest has been cancelled!") || s.startsWith("Your Slayer boss was despawned")) {
            end();
        }
        Matcher m = STRIKE.matcher(s);
        if (m.find()) {
            need = m.group(1);
            needAt = now;
        }
        if (s.startsWith("You need to kill the Broodfather's hatchlings") && said.add("hatch" + now / 6000)) return new Alert("tara:hatch", Lang.t("Tue les petits !"), 0xFFAA00);
        return null;
    }

    private void start(Boss b, long now) {
        end();
        type = b.type();
        tier = b.tier();
        name = b.name();
        started = seenAt = now;
    }

    /** Une alerte qui ne revient que quand sa cause a disparu entre-temps. */
    private void once(List<Alert> out, String key, boolean on, String text, int color) {
        if (!on) said.remove(key);
        else if (said.add(key)) out.add(new Alert(key, text, color));
    }

    /**
     * @param boss nom de ton boss ({@link #mine}), ou null s'il n'est pas visible
     * @return les alertes à montrer
     */
    public List<Alert> update(Stand boss, List<Stand> stands, Seen see, long now) {
        List<Alert> out = new ArrayList<>();
        Boss b = boss == null ? null : parse(boss.name());
        if (b != null) {
            // Broodfather V → Conjoined Brood : la même quête continue ; sinon c'est un nouveau boss
            if (!fighting() || type != b.type()) {
                boolean silent = fighting();
                start(b, now);
                if (!silent) out.add(new Alert(Lang.t("boss"), b.name(), 0xFF5555));
            }
            if (!b.name().equals(name)) {
                name = b.name();
                max = -1;
            }
            tier = Math.max(b.tier(), type == Type.TARANTULA ? tier : 0);
            seenAt = now;
            bossId = boss.id();
            place = new double[]{boss.x(), boss.y(), boss.z()};
            hits = b.hits();
            steak = b.steak();
            if (b.hp() >= 0) hp = b.hp();
            max = b.max() > 0 ? b.max() : Math.max(Math.max(max, hp), fullHp(type, tier));
        } else if (fighting() && now - seenAt > (quest != null && quest.type() == type ? 250_000 : 15_000)) {
            end(); // la quête n'est plus là ; tant qu'elle est au scoreboard, le chat dira comment le combat finit (4 min au plus)
        }
        if (!fighting()) return out;

        clock = claws = mania = eggText = protect = null;
        vulnerable = false;
        pillar = eggs = null;
        frenzy = 0;
        boolean boom = false, pups = false;
        List<Shield> sh = new ArrayList<>();
        Map<Integer, Stand> chiefs = new HashMap<>();
        for (Stand s : stands) {
            String n = plain(s.name());
            double far = Math.sqrt((s.x() - see.px) * (s.x() - see.px) + (s.y() - see.py) * (s.y() - see.py) + (s.z() - see.pz) * (s.z() - see.pz));
            boolean on = boss != null && s.flat(boss) < 1.5 && Math.abs(s.y() - boss.y()) < 3;
            Matcher m;
            if (on && (m = CLOCK.matcher(n)).find()) clock = m.group();
            switch (type) {
                case REVENANT -> boom |= on && n.toLowerCase(Locale.ROOT).contains("boom!");
                case TARANTULA -> {
                    if (far < 25 && ours(stands, s.x(), s.y(), s.z(), 4) && (m = EGGS.matcher(n)).find() && near(stands, s, "SHOOT ME!")) {
                        eggs = s;
                        eggText = n;
                    }
                }
                case SVEN -> {
                    pups |= on && n.contains("Calling the pups!");
                    if (on && (m = FRENZY.matcher(n)).find()) frenzy = Integer.parseInt(m.group(1));
                    if (on && VULNERABLE.matcher(n).find()) vulnerable = true;
                    if (on && (m = PROTECTED.matcher(n)).find()) protect = m.group(1) + "%";
                    if (tier == 5 && (m = CHIEF.matcher(n)).find()) {
                        Matcher h = HP.matcher(m.group(2));
                        Stand tag = owner(stands, s);
                        if (tag != null && me != null && !owned(tag, me)) continue; // les loups d'un autre joueur
                        if (!h.find() || number(h.group(1)) > 1) chiefs.put(s.id(), s); // un chef assommé ne peut pas être possédé
                    }
                }
                case INFERNO -> {
                    if (far < 12 && (m = SHIELD.matcher(n)).find() && (on || !foreign(stands, s) && ours(stands, s.x(), s.y(), s.z(), 3))) sh.add(new Shield(m.group(1), m.group(2) == null ? 0 : Integer.parseInt(m.group(2)), s, on));
                    if ((m = PILLAR.matcher(n)).find() && (boss == null ? far : s.dist(boss)) < 22 && ours(stands, s.x(), s.y(), s.z(), 4) && (pillar == null || seconds(n) < seconds(plain(pillar.name())))) pillar = s;
                }
                case RIFTSTALKER -> {
                    if (on && (m = CLAWS.matcher(n)).find()) claws = m.group(1) == null ? "" : m.group(1);
                    if (on && (m = MANIA.matcher(n)).find()) mania = m.group(1) == null ? "" : m.group(1);
                }
                default -> { }
            }
        }
        // le mob que tu regardes d'abord : c'est lui que tu vas taper
        sh.sort(java.util.Comparator.comparingDouble(s -> aim(s.at(), see)));
        shields = sh;
        if (!sh.isEmpty()) need = null;
        possess(boss, chiefs, see.invisible);

        once(out, "rev:boom", boom, "BOOM !", 0xFF5555);
        long age = now - started;
        once(out, "rev:rage", type == Type.REVENANT && (tier == 3 || tier == 4) && age >= RAGE_MS && age < RAGE_MS + 12_000, Lang.t("Enragé !"), 0xFF5555);
        once(out, "tara:eggs", eggs != null, Lang.t("Tire sur les œufs !"), 0xFFAA00);
        once(out, "sven:pups", pups, Lang.t("Les loups arrivent !"), 0xFFAA00);
        once(out, "sven:frenzy", frenzy >= 5, Lang.t("Clic droit : Bloodfrenzy ") + frenzy, 0xFF5555);
        once(out, "void:laser", see.laser >= 0, "Laser !", 0x55FFFF);
        once(out, "void:glyph", see.carriesGlyph || see.glyph >= 0, "Yang Glyph !", 0xFF5555);
        once(out, "void:heads", see.nukekubi > 0, Lang.t("Têtes Nukekubi !"), 0xFFAA00);
        once(out, "inferno:pillar", pillar != null, Lang.t("Pilier de feu !"), 0xFFAA00);
        once(out, "inferno:pits", type == Type.INFERNO && tier >= 3 && hp > 0 && max > 0 && hp < max / 3, Lang.t("Feu au sol !"), 0xFF5555);
        once(out, "vamp:claws", claws != null, "TWINCLAWS !", 0xFFAA00);
        once(out, "vamp:mania", mania != null, "MANIA !", 0xFF55FF);
        once(out, "vamp:steak", type == Type.RIFTSTALKER && steak, "STEAK !", 0x55FF55);
        return out;
    }

    private static boolean near(List<Stand> stands, Stand s, String text) {
        for (Stand o : stands) if (o != s && plain(o.name()).equalsIgnoreCase(text) && o.dist(s) < 2.5) return true;
        return false;
    }

    public static int pillarSeconds(Stand s) {
        return seconds(plain(s.name()));
    }

    /** « 5s · 8 coups ». */
    public static String pillarText(Stand s) {
        Matcher m = PILLAR.matcher(plain(s.name()));
        return m.find() ? Lang.t("Pilier") + " " + m.group(1) + "s · " + m.group(2) + Lang.t(" coups") : Lang.t("Pilier");
    }

    private static int seconds(String s) {
        Matcher m = PILLAR.matcher(s);
        return m.find() ? Integer.parseInt(m.group(1)) : 99;
    }

    private static double aim(Stand s, Seen see) {
        double dx = s.x() - see.px, dy = s.y() - 1 - see.py, dz = s.z() - see.pz, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return d < 0.01 ? 0 : d * (1.6 - (dx * see.lx + dy * see.ly + dz * see.lz) / d);
    }

    /** Sven V invisible : le loup possédé est celui qui reste sous le nom du boss. Il faut plusieurs lectures d'accord. */
    private void possess(Stand boss, Map<Integer, Stand> chiefs, boolean invisible) {
        if (type != Type.SVEN || tier != 5 || !invisible || boss == null) {
            possessed = null;
            evidence.clear();
            last.clear();
            return;
        }
        evidence.keySet().retainAll(chiefs.keySet());
        evidence.replaceAll((k, v) -> v * 0.85);
        Stand close = null;
        for (Stand c : chiefs.values()) if (c.flat(boss) < 1.5 && (close == null || c.flat(boss) < close.flat(boss))) close = c;
        if (close != null) {
            double[] p = last.get(close.id());
            // le nom qui suit un loup en mouvement compte plus qu'un nom posé au-dessus d'un loup immobile
            boolean moved = p != null && Math.hypot(p[0] - close.x(), p[1] - close.z()) > 0.3;
            evidence.merge(close.id(), moved ? 3.0 : 1.0, Double::sum);
        }
        for (Stand c : chiefs.values()) last.put(c.id(), new double[]{c.x(), c.z()});
        Stand best = null;
        for (Stand c : chiefs.values()) if (evidence.getOrDefault(c.id(), 0.0) > 4 && (best == null || evidence.get(c.id()) > evidence.get(best.id()))) best = c;
        possessed = best;
    }

    /** Un mini-boss vient d'apparaître près de toi (une alerte par mob), pendant une quête. */
    public Alert mini(int id, String label) {
        if (quest == null || !minis.add(id)) return null;
        if (minis.size() > 300) minis.clear();
        return new Alert("mini", label, 0x55FFFF);
    }

    // ------------------------------------------------------------------ HUD

    /** @return {étape (à partir de 1), nombre d'étapes}, ou null si ce boss n'en a pas */
    double[] phase() {
        List<Step> l = steps(type, tier);
        return l.size() < 2 ? null : new double[]{step(l) + 1, l.size()};
    }

    static String color(String shield) {
        return switch (shield) {
            case "ASHEN" -> "§8§l";
            case "SPIRIT" -> "§f§l";
            case "AURIC" -> "§e§l";
            default -> "§b§l";
        };
    }

    /** « 2.1M❤ 52% » d'après le nom d'un mob, ou null s'il n'a pas de PV écrits. */
    public static String life(String raw) {
        Matcher h = HP.matcher(plain(raw));
        if (!h.find()) return null;
        double hp = number(h.group(1)), max = h.group(2) == null ? 0 : number(h.group(2));
        return "§f" + bosses(hp) + "§c❤" + (max > 0 ? " §7" + (int) Math.ceil(hp * 100 / max) + "%" : "");
    }

    /** Infos écrites sur un démon : son bouclier, et sa vie si un nom proche la donne. */
    public static List<String> onDemon(Shield s, List<Stand> stands) {
        List<String> out = new ArrayList<>(List.of(color(s.kind()) + s.kind() + (s.left() > 0 ? " §7♨" + s.left() : "")));
        for (Stand o : stands) if (Math.abs(o.id() - s.at().id()) <= 6 && o.flat(s.at()) < 1.5 && parse(o.name()) == null && life(o.name()) != null) {
            out.add(life(o.name()));
            break;
        }
        return out;
    }

    /** Infos écrites sur ton boss, courtes : ce qu'il reste à faire maintenant, puis ce qui presse. */
    public List<String> onBoss(Seen see, long now) {
        List<String> out = new ArrayList<>();
        if (!fighting()) return out;
        List<Step> l = steps(type, tier);
        int at = l.isEmpty() ? 0 : step(l);
        String where = l.size() < 2 ? "" : Lang.t("§7étape ") + (at + 1) + "/" + l.size();
        if (hits > 0) {
            int full = VOID_HITS[Math.min(4, tier) - 1];
            out.add("§d§l" + hits + "§7/" + full + Lang.t(" coups"));
            if (!l.isEmpty() && max > 0) out.add(where + " · " + Lang.t("puis ") + "§f" + bosses(max * (l.get(at).from() - l.get(at).to())) + "§c❤");
        } else if (hp >= 0) {
            out.add("§f§l" + bosses(hp) + "§c❤" + (max > 0 ? " §7" + (int) Math.ceil(hp * 100 / max) + "%" : ""));
            if (at < l.size() - 1 && max > 0 && !(type == Type.TARANTULA && at == 2))
                out.add(where + " · §e" + bosses(Math.max(0, hp - max * l.get(at).to())) + "❤ " + Lang.t("§7avant ") + l.get(at + 1).name());
            else if (!where.isEmpty()) out.add(where + " · " + l.get(at).name());
        }
        long age = now - started;
        switch (type) {
            case VOIDGLOOM -> {
                if (see.glyph >= 0 && see.glyph < GLYPH_MS) out.add("§c§lGlyph " + sec(GLYPH_MS - see.glyph));
                else if (see.carriesGlyph) out.add("§c§lGlyph !");
                if (see.laser >= 0 && see.laser < LASER_MS) out.add("§b§lLaser " + sec(LASER_MS - see.laser));
            }
            case INFERNO -> {
                for (Shield s : shields) if (s.boss()) out.add(color(s.kind()) + s.kind() + (s.left() > 0 ? " §7♨" + s.left() : ""));
            }
            case SVEN -> {
                if (vulnerable) out.add(Lang.t("§a§lVulnérable"));
                if (frenzy > 0) out.add("§cBloodfrenzy " + frenzy);
            }
            case REVENANT -> {
                if (tier == 5 && age < BOOM_MS + 5000) out.add(age < BOOM_MS ? "§7BOOM §f" + sec(BOOM_MS - age) : "§c§lBOOM " + sec(BOOM_MS + 5000 - age));
                if ((tier == 3 || tier == 4) && age < RAGE_MS + 12_000) out.add((age < RAGE_MS ? Lang.t("§7Enragé dans") : Lang.t("§c§lEnragé")) + " §f" + sec(age < RAGE_MS ? RAGE_MS - age : RAGE_MS + 12_000 - age));
            }
            case RIFTSTALKER -> {
                if (steak) out.add("§a§lSTEAK !");
                if (claws != null) out.add("§6Twinclaws " + claws);
                if (mania != null) out.add("§dMania " + mania);
            }
            default -> { }
        }
        return out;
    }

    private static String bosses(double v) {
        return Stats.fmt(v);
    }

    /** @param on réglage allumé ? @param best meilleur temps en ms, 0 = aucun */
    public List<Line> lines(Seen see, long now, long best, java.util.function.Predicate<String> on) {
        List<Line> out = new ArrayList<>();
        if (!fighting()) {
            if (quest != null && progress >= 0 && now - progressAt < 180_000 && on.test("hud:progress")) out.add(new Line(Lang.t("§eAvant le boss"), "§f" + (int) (progress * 100) + "%", progress));
            return out;
        }
        double[] ph = phase();
        if (hp >= 0) out.add(new Line("§f" + bosses(hp) + "§c❤" + (ph == null ? "" : Lang.t(" §7étape ") + (int) ph[0] + "/" + (int) ph[1]), max > 0 ? "§f" + (int) Math.ceil(hp * 100 / max) + "%" : "", max > 0 ? hp / max : -1));
        boolean all = on.test("hud:steps");
        if (ph != null && all) stepLines(out, steps(type, tier));
        if (on.test("hud:time")) out.add(new Line(Lang.t("§7Temps"), "§f" + sec(now - started) + (best > 0 ? " §8/ " + sec(best) : ""), -1));
        if (clock != null && on.test("hud:clock")) out.add(new Line(Lang.t("§7Disparaît dans"), "§f" + clock, -1));
        switch (type) {
            case REVENANT -> {
                long t = now - started;
                if (tier == 5 && t < BOOM_MS + 5000 && on.test("rev:boom")) out.add(t < BOOM_MS ? new Line(Lang.t("§7BOOM dans"), "§f" + sec(BOOM_MS - t), -1) : new Line("§c§lBOOM", "§f" + sec(BOOM_MS + 5000 - t), -1));
                if ((tier == 3 || tier == 4) && t < RAGE_MS + 12_000 && on.test("rev:rage")) out.add(t < RAGE_MS ? new Line(Lang.t("§7Enragé dans"), "§f" + sec(RAGE_MS - t), -1) : new Line(Lang.t("§c§lEnragé"), "§f" + sec(RAGE_MS + 12_000 - t), -1));
            }
            case TARANTULA -> {
                if (eggs != null && on.test("tara:eggs")) out.add(new Line(Lang.t("§6Œufs"), "§e" + eggText, -1));
            }
            case SVEN -> {
                if (tier == 5 && on.test("sven:soul")) {
                    if (vulnerable) out.add(new Line(Lang.t("§a§lVulnérable"), protect == null ? "" : "§7-" + protect, -1));
                    if (possessed != null) {
                        Matcher m = CHIEF.matcher(plain(possessed.name()));
                        if (m.find()) out.add(new Line(Lang.t("§dPossédé"), "§f" + m.group(1) + " §7" + m.group(2).trim(), -1));
                    }
                }
                if (frenzy > 0 && on.test("sven:frenzy")) out.add(new Line("§cBloodfrenzy", (frenzy >= 5 ? "§c§l" : "§f") + frenzy, -1));
            }
            case VOIDGLOOM -> {
                int full = VOID_HITS[Math.min(4, tier) - 1];
                if (hits > 0 && !all && on.test("void:hits")) out.add(new Line(Lang.t("§5Bouclier"), "§f" + hits + "§7/" + full + Lang.t(" coups"), Math.min(1, hits / (double) full)));
                if (see.laser >= 0 && see.laser < LASER_MS && on.test("void:laser")) out.add(new Line("§bLaser", "§f" + sec(LASER_MS - see.laser), 1 - see.laser / (double) LASER_MS));
                if (on.test("void:glyph")) {
                    if (see.glyph >= 0 && see.glyph < GLYPH_MS) out.add(new Line("§cYang Glyph", "§f" + sec(GLYPH_MS - see.glyph), 1 - see.glyph / (double) GLYPH_MS));
                    else if (see.carriesGlyph) out.add(new Line("§cYang Glyph", Lang.t("§7il va le lancer"), -1));
                }
                if (see.nukekubi > 0 && on.test("void:heads")) out.add(new Line("§6Nukekubi", "§f" + see.nukekubi + Lang.t(" tête(s)"), -1));
            }
            case INFERNO -> {
                if (on.test("inferno:shield")) {
                    int i = 0;
                    for (Shield s : shields.subList(0, Math.min(3, shields.size()))) {
                        out.add(new Line((i++ == 0 ? "§6▶ " : "§8▷ ") + (s.boss() ? Lang.t("§7Boss") : Lang.t("§7Démon")), color(s.kind()) + s.kind() + (s.left() > 0 ? " §7♨" + s.left() : ""), -1));
                    }
                    String want = shields.isEmpty() ? now - needAt < 1500 ? need : null : shields.get(0).kind();
                    if (want != null) out.add(new Line(Lang.t("§7Dague : ") + color(want) + want, advice(want, see), -1));
                }
                if (pillar != null && on.test("inferno:pillar")) {
                    Matcher m = PILLAR.matcher(plain(pillar.name()));
                    if (m.find()) out.add(new Line(Lang.t("§6Pilier de feu"), "§c" + m.group(1) + "s §7· §f" + m.group(2) + Lang.t(" coups"), Math.min(1, Integer.parseInt(m.group(1)) / 7.0)));
                }
            }
            case RIFTSTALKER -> {
                if (claws != null && on.test("vamp:claws")) out.add(new Line("§6Twinclaws", "§f" + claws, -1));
                if (mania != null && on.test("vamp:mania")) out.add(new Line("§dMania", mania.isEmpty() ? Lang.t("§areste sur le vert") : "§f" + mania, -1));
                if (on.test("vamp:steak") && hp > 0 && max > 0) {
                    double rest = hp - max * 0.2;
                    if (steak || rest <= 0) out.add(new Line("§a§lSTEAK !", "", -1));
                    else if (rest < 300) out.add(new Line(Lang.t("§7Avant le Steak"), "§f" + bosses(rest) + "§c❤", -1));
                }
            }
            default -> { }
        }
        return out;
    }

    /** Que faire avec ta dague pour ce bouclier. */
    static String advice(String want, Seen see) {
        String family = want.equals("SPIRIT") || want.equals("CRYSTAL") ? "Twilight" : "Firedust";
        if (want.equals(see.attuned)) return "§a✔";
        if (family.equals(see.dagger)) return see.attuned == null ? "§e" + family : Lang.t("§eclic droit");
        return Lang.t("§cprends ") + family;
    }

    /** Famille d'une dague d'après son nom, ou null. */
    public static String dagger(String item) {
        for (String s : new String[]{"Twilight Dagger", "Mawdredge Dagger", "Deathripper Dagger"}) if (item.contains(s)) return "Twilight";
        for (String s : new String[]{"Firedust Dagger", "Kindlebane Dagger", "Pyrochaos Dagger"}) if (item.contains(s)) return "Firedust";
        return null;
    }

    /** « Attuned: Spirit » dans la description → « SPIRIT ». */
    public static String attuned(List<String> lore) {
        for (String l : lore) {
            String s = plain(l);
            int i = s.indexOf("Attuned: ");
            if (i < 0) continue;
            String a = s.substring(i + 9).toUpperCase(Locale.ROOT);
            for (String k : new String[]{"ASHEN", "SPIRIT", "AURIC", "CRYSTAL"}) if (a.startsWith(k)) return k;
        }
        return null;
    }

    public String title() {
        Boss q = quest;
        String n = fighting() ? name : q == null ? "Slayer" : q.name();
        int t = fighting() ? tier : q == null ? 0 : q.tier();
        return n + (t == 0 || n.equals("Atoned Horror") || n.equals("Conjoined Brood") || n.equals("Packmaster Soul") ? "" : " " + ROMAN.get(t - 1));
    }

    public static String sec(long ms) {
        long t = Math.max(0, ms) / 100;
        return t >= 600 ? t / 600 + ":" + String.format(Locale.ROOT, "%04.1f", t % 600 / 10.0) : String.format(Locale.ROOT, "%.1fs", t / 10.0);
    }
}
