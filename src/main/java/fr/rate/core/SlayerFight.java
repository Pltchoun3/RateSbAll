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
            hits = b.hits();
            steak = b.steak();
            if (b.hp() >= 0) hp = b.hp();
            max = b.max() > 0 ? b.max() : Math.max(max, hp);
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
                    if (far < 25 && (m = EGGS.matcher(n)).find() && near(stands, s, "SHOOT ME!")) {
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
                    if (far < 12 && (m = SHIELD.matcher(n)).find()) sh.add(new Shield(m.group(1), m.group(2) == null ? 0 : Integer.parseInt(m.group(2)), s, on));
                    if ((m = PILLAR.matcher(n)).find() && (boss == null ? far : s.dist(boss)) < 22 && (pillar == null || seconds(n) < seconds(plain(pillar.name())))) pillar = s;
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

    /** @return {phase (à partir de 1), nombre de phases, part restante de cette phase}, ou null */
    double[] phase() {
        if (hp < 0 || max <= 0) return null;
        int n = switch (type) {
            case VOIDGLOOM -> tier == 4 ? 6 : 3;
            case INFERNO -> tier >= 3 ? 3 : 2;
            case SVEN -> tier == 5 ? 3 : 1;
            default -> 1;
        };
        if (n == 1) return null;
        double step = max / n;
        int left = Math.max(1, Math.min(n, (int) Math.ceil(hp / step)));
        return new double[]{n - left + 1, n, (hp - (left - 1) * step) / step};
    }

    static String color(String shield) {
        return switch (shield) {
            case "ASHEN" -> "§8§l";
            case "SPIRIT" -> "§f§l";
            case "AURIC" -> "§e§l";
            default -> "§b§l";
        };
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
        if (hp >= 0) out.add(new Line("§f" + bosses(hp) + "§c❤" + (ph == null ? "" : " §7phase " + (int) ph[0] + "/" + (int) ph[1]), max > 0 ? "§f" + (int) Math.ceil(hp * 100 / max) + "%" : "", max > 0 ? hp / max : -1));
        if (on.test("hud:time")) out.add(new Line(Lang.t("§7Temps"), "§f" + sec(now - started) + (best > 0 ? " §8/ " + sec(best) : ""), -1));
        if (clock != null && on.test("hud:clock")) out.add(new Line(Lang.t("§7Disparaît dans"), "§f" + clock, -1));
        switch (type) {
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
                if (hits > 0 && on.test("void:hits")) out.add(new Line(Lang.t("§5Bouclier"), "§f" + hits + Lang.t(" coups"), Math.min(1, hits / (double) full)));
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
