package fr.rate.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Calcul des chances de drop des dyes.
 * Chance par kill = base × (1 + Looting × 0,15) × (1 + MF / 100) × (1 + bonus dyes / 100) × Vincent (×1/×2/×3),
 * appliquée à TES rythmes (kills/h tirés de l'historique de Rate).
 * Taux de base : Hypixel SkyBlock Wiki (page Dyes, décembre 2026).
 */
public final class DyeCalc {
    private DyeCalc() {}

    /** Une source de drop : le compteur Rate qui compte ces kills, et la chance de base (1 sur oneIn). */
    public record Source(String label, String counterKey, double oneIn) {}

    /** groups = options exclusives (ex. tiers d'un slayer) ; une seule est utilisée à la fois si exclusive. */
    public record Dye(String name, String activity, boolean exclusiveSources, List<Source> sources, int color, String unit, Count count, boolean mobs) {
        /** Drop sur un mob : la Magic Find et le Looting comptent. */
        Dye(String name, String activity, boolean exclusiveSources, List<Source> sources, int color, String unit) {
            this(name, activity, exclusiveSources, sources, color, unit, Count.TRACKER, true);
        }

        /** « kills », « treasures », « corpses »… */
        public String unitText() {
            return Lang.t(unit);
        }
    }

    /** D'où vient le nombre d'essais. */
    public enum Count {
        /** Un tracker de Rate (sessions, donc aussi un rythme par heure). */
        TRACKER,
        /** Le Bestiary du jeu, lu quand tu l'ouvres. */
        BESTIARY,
        /** Un message du chat, compté tout le temps. */
        CHAT,
        /** Rien ne le donne : le joueur entre son nombre. */
        MANUAL
    }

    /** Overbloom : + X % de chance sur les cultures et les pests (jamais sur les visiteurs). */
    public static volatile double overbloom;
    private static final java.util.Set<String> BLOOMS = new java.util.HashSet<>();

    static double bloom(Source s) {
        if (overbloom <= 0) return 1;
        if (BLOOMS.isEmpty()) {
            for (Source p : byName("Dung Dye").sources()) BLOOMS.add(p.counterKey());
            BLOOMS.add(Crops.KEY);
        }
        return BLOOMS.contains(s.counterKey()) ? 1 + overbloom / 100 : 1;
    }

    /** Activité des dyes qui ne dépendent d'aucun tracker. */
    public static final String OTHER = "other";

    public static Dye byName(String name) {
        for (Dye d : dyes()) if (d.name().equals(name)) return d;
        return null;
    }

    public record Line(Source source, double chance, long kills, double killsPerHour) {}

    public record Result(List<Line> lines, double dyesPerHour, double killsPerDye,
                         double expectedHours, double hours50, double hours90, double chanceSoFar) {}

    public static List<Dye> dyes() {
        List<Dye> out = new ArrayList<>();
        out.add(new Dye("Mythological Dye", "diana", false, List.of(
                new Source("Minos Hunter", "mob:Minos Hunter", 1_000_000),
                new Source("Siamese Lynxes", "mob:Siamese Lynxes", 1_000_000),
                new Source("Stranded Nymph", "mob:Stranded Nymph", 1_000_000),
                new Source("Cretan Bull", "mob:Cretan Bull", 1_000_000),
                new Source("Harpy", "mob:Harpy", 500_000),
                new Source("Gaia Construct", "mob:Gaia Construct", 500_000),
                new Source("Minotaur", "mob:Minotaur", 250_000),
                new Source("Minos Champion", "mob:Minos Champion", 250_000),
                new Source("Sphinx", "mob:Sphinx", 50_000),
                new Source("Minos Inquisitor", "mob:Minos Inquisitor", 50_000),
                new Source("Manticore", "mob:Manticore", 10_000),
                new Source("King Minos", "mob:King Minos", 10_000)), 0x6F6F0C, "kills"));
        // Couleurs : codes hex du wiki.
        // Pêche : activité "fishing" = tous les lieux de pêche. Chance selon la rareté de la sea creature (wiki, page Dyes).
        out.add(fishing("Aquamarine Dye", "aq", 0x7FFFD4, 10_000_000, 5_000_000, 2_500_000, 500_000, 50_000, 25_000));
        out.add(fishing("Carmine Dye", "mag", 0x960018, 10_000_000, 5_000_000, 2_500_000, 500_000, 50_000, 25_000));
        out.add(fishing("Iceberg Dye", "ice", 0x71A6D2, 2_500_000, 1_000_000, 500_000, 100_000, 25_000, 10_000));
        // Spooky Festival : chances des pages Scarecrow, Nightmare, Werewolf, Phantom Fisher et Grim Reaper.
        List<Source> mid = new ArrayList<>(fishing("Midnight Dye", "mid", 0x50216C, 1_000_000, 1_000_000, 1_000_000, 100_000, 50_000, 10_000).sources());
        mid.addAll(mobs(100_000, "Crazy Witch", "Phantom Spirit", "Scary Jerry", "Trick or Treater", "Wither Gourd", "Wraith"));
        mid.addAll(mobs(10_000, "Headless Horseman"));
        out.add(new Dye("Midnight Dye", "fishing", false, mid, 0x50216C, "kills"));
        out.add(new Dye("Treasure Dye", "fishing", false, List.of(
                new Source("Good Catch", "treasure:GOOD", 1_000_000),
                new Source("Great Catch", "treasure:GREAT", 100_000),
                new Source("Outstanding Catch", "treasure:OUTSTANDING", 10_000)), 0xFCD12A, Lang.t("trésors"), Count.TRACKER, false));
        out.add(slayer("Matcha Dye", "revenant", 0x74A12E, 2_500_000, 1_000_000, 500_000, 250_000, 100_000));
        out.add(slayer("Brick Red Dye", "tarantula", 0xCB4154, 2_500_000, 1_000_000, 500_000, 250_000, 100_000));
        out.add(slayer("Celeste Dye", "sven", 0xB2FFFF, 2_500_000, 1_000_000, 500_000, 250_000, 100_000));
        out.add(slayer("Byzantium Dye", "voidgloom", 0x702963, 2_500_000, 1_000_000, 500_000, 250_000));
        out.add(slayer("Flame Dye", "inferno", 0xE25822, 2_500_000, 1_000_000, 500_000, 250_000));
        out.add(slayer("Sangria Dye", "riftstalker", 0xD40808, 25_000, 20_000, 15_000, 10_000, 5_000));

        // ---- minage
        out.add(new Dye("Frostbitten Dye", Mining.GROUP, false, List.of(
                new Source("Lapis Corpse", "corpse:LAPIS", 250_000), new Source("Umber Corpse", "corpse:UMBER", 25_000),
                new Source("Tungsten Corpse", "corpse:TUNGSTEN", 25_000), new Source("Vanguard Corpse", "corpse:VANGUARD", 10_000)),
                0x09D8EB, "corpses", Count.TRACKER, false));
        out.add(one("Nyanza Dye", Mining.GROUP, "Commission", "commissions", 100_000, 0xE9FFDB, "commissions", Count.TRACKER));
        out.add(one("Fossil Dye", Mining.GROUP, "Suspicious Scrap", "excavations", 250_000, 0x866F12, "scraps", Count.TRACKER));
        out.add(one("Jade Dye", Mining.GROUP, "Crystal Nucleus", "nucleus", 100_000, 0x00A86B, "nucleus", Count.TRACKER));

        // ---- mobs du Bestiary
        out.add(bestiary("Cyclamen Dye", 0xF56FA1,
                mobs(10_000_000, "Blaze", "Flaming Spider", "Flare", "Kada Knight", "Magma Cube", "Magma Cube Rider", "Mushroom Bull", "Wither Skeleton", "Wither Spectre"),
                mobs(2_500_000, "Ghast", "Millennia-Aged Blaze", "Smoldering Blaze"),
                mobs(250_000, "Ashfang", "Barbarian Duke X", "Bladesoul", "Tentacle", "Mage Outlaw", "Magma Boss", "Matcho", "Vanquisher")));
        // le Bestiary réunit Zealots et Bruisers, Endermites et Nest Endermites : le taux du plus courant
        out.add(bestiary("Pearlescent Dye", 0x115555,
                mobs(10_000_000, "Enderman", "Endermite", "Obsidian Defender", "Seer", "Zealot"),
                mobs(5_000_000, "Voidling Extremist", "Voidling Fanatic"), mobs(100_000, "End Stone Protector", "Dragon")));
        out.add(bestiary("Bone Dye", 0xE3DAC9, mobs(3_000_000, "Skeleton", "Flint Skeleton", "Miner Skeleton", "Obsidian Defender", "Sea Archer",
                "Wither Skeleton", "Wither Spectre", "Bladesoul", "Wither Gourd", "Scared Skeleton", "Skeleton Grunt", "Skeleton Lord", "Skeleton Master",
                "Skeleton Soldier", "Skeletor", "Sniper", "Super Archer", "Undead Skeleton", "Wither Guard", "Wither Husk", "Wither Miner", "Wither Sentry", "Withermancer")));
        List<Source> pests = new ArrayList<>(mobs(250_000, "Beetle", "Cricket", "Dragonfly", "Earthworm", "Firefly", "Fly", "Locust", "Mite", "Mosquito",
                "Moth", "Praying Mantis", "Rat", "Slug"));
        pests.addAll(mobs(50_000, "Field Mouse", "Lunar Moth"));
        out.add(new Dye("Dung Dye", OTHER, false, pests, 0x4F2A2A, "pests", Count.BESTIARY, false));

        // ---- comptés dans le chat
        out.add(chat("Archfiend Dye", 0xB80036, Lang.t("dés"), "Archfiend Dice", "dice:ARCHFIEND", 6_666, "High Class Archfiend Dice", "dice:HIGH", 666));
        out.add(chat("Livid Dye", 0xCEB7AA, Lang.t("coffres"), "Bedrock Chest M5", "chest:M5", 5_000));
        out.add(chat("Necron Dye", 0xE7413C, Lang.t("coffres"), "Bedrock Chest M7", "chest:M7", 2_500));
        out.add(chat("Tentacle Dye", 0x324D6C, Lang.t("coffres"), "Kuudra Basic", "kuudra:1", 50_000, "Kuudra Hot", "kuudra:2", 40_000,
                "Kuudra Burning", "kuudra:3", 30_000, "Kuudra Fiery", "kuudra:4", 20_000, "Kuudra Infernal", "kuudra:5", 10_000));
        out.add(chat("Brass Dye", 0xB87333, Lang.t("visiteurs"), "Uncommon", "visitor:UNCOMMON", 100_000, "Rare", "visitor:RARE", 50_000,
                "Legendary", "visitor:LEGENDARY", 25_000, "Mythic", "visitor:MYTHIC", 5_000, "Special", "visitor:SPECIAL", 500));
        out.add(chat("Mango Dye", 0xFDBE02, Lang.t("arbres"), "Fig", "tree:Fig", 1_000_000, "Mangrove", "tree:Mangrove", 500_000, "Helix", "tree:Helix", 100_000));
        out.add(chat("Nadeshiko Dye", 0xF6ADC6, "superpairs", "Supreme", "pairs:Supreme", 30_000, "Transcendent", "pairs:Transcendent", 20_000,
                "Metaphysical", "pairs:Metaphysical", 10_000));
        out.add(chat("Pelt Dye", 0x50414C, Lang.t("animaux"), "Trackable", "trapper:TRACKABLE", 50_000, "Untrackable", "trapper:UNTRACKABLE", 25_000,
                "Undetected", "trapper:UNDETECTED", 10_000, "Endangered", "trapper:ENDANGERED", 5_000, "Elusive", "trapper:ELUSIVE", 2_500));

        // ---- à entrer à la main : rien dans le jeu ne permet de les compter de façon sûre
        out.add(manual("Celadon Dye", 0xACE1AF, "kills", "Bacte", 1_000, "Leech Supreme", 2_500, "Leech Alpha", 5_000, "Blobbercyst", 10_000, "Leech Swarm", 25_000));
        out.add(manual("Emerald Dye", 0x50C878, "critters", "Common", 500_000, "Uncommon", 250_000, "Rare", 100_000, "Epic", 50_000, "Legendary", 25_000));
        out.add(manual("Periwinkle Dye", 0xCCCCFF, "kills", "Runic Lv 1-49", 400_000, "Runic Lv 50-99", 200_000, "Runic Lv 100-149", 100_000,
                "Runic Lv 150-199", 50_000, "Runic Lv 200+", 25_000));
        out.add(manual("Secret Dye", 0x7D7D7D, "secrets", "Dungeon Secret", 250_000));
        out.add(manual("Holly Dye", 0x3C6746, Lang.t("cadeaux"), "Red Gift", 8_000));
        out.add(manual("Dark Purple Dye", 0x301934, Lang.t("enchères"), "Dark Auction", 400));
        out.add(manual("Mocha Dye", 0x967969, "potions", "Potion VIII", 100_000, "Potion VII", 250_000, "Potion VI", 500_000, "Potion V", 750_000,
                "Potion IV", 1_000_000, "Potion III", 2_500_000, "Potion II", 5_000_000, "Potion I", 100_000_000));
        out.add(new Dye("Wild Strawberry Dye", OTHER, false, List.of(new Source("Mature crop", Crops.KEY, 150_000_000),
                new Source("Vincent (Garden)", Visitors.VINCENT, 2_500)), 0xFF43A4, Lang.t("cultures"), Count.MANUAL, false));
        return out;
    }

    private static List<Source> mobs(double oneIn, String... names) {
        List<Source> s = new ArrayList<>();
        for (String n : names) s.add(new Source(n, "mob:" + n, oneIn));
        return s;
    }

    @SafeVarargs
    private static Dye bestiary(String name, int color, List<Source>... parts) {
        List<Source> s = new ArrayList<>();
        for (List<Source> p : parts) s.addAll(p);
        return new Dye(name, OTHER, false, s, color, "kills", Count.BESTIARY, true);
    }

    private static Dye one(String name, String activity, String label, String key, double oneIn, int color, String unit, Count count) {
        return new Dye(name, activity, false, List.of(new Source(label, key, oneIn)), color, unit, count, false);
    }

    /** lignes = nom, compteur, 1 sur N… */
    private static Dye chat(String name, int color, String unit, Object... rows) {
        List<Source> s = new ArrayList<>();
        for (int i = 0; i < rows.length; i += 3) s.add(new Source((String) rows[i], (String) rows[i + 1], ((Number) rows[i + 2]).doubleValue()));
        return new Dye(name, OTHER, false, s, color, unit, Count.CHAT, false);
    }

    /** lignes = nom, 1 sur N… */
    private static Dye manual(String name, int color, String unit, Object... rows) {
        List<Source> s = new ArrayList<>();
        for (int i = 0; i < rows.length; i += 2) s.add(new Source((String) rows[i], "man:" + name + ":" + rows[i], ((Number) rows[i + 1]).doubleValue()));
        return new Dye(name, OTHER, false, s, color, unit, Count.MANUAL, "kills".equals(unit));
    }

    /** Dye de pêche : une source par rareté de sea creature ("aq:EPIC"…). */
    private static Dye fishing(String name, String cat, int color, double... byRarity) {
        String[] rar = {"COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC"};
        List<Source> s = new ArrayList<>();
        for (int i = 0; i < byRarity.length; i++) {
            s.add(new Source(rar[i].charAt(0) + rar[i].substring(1).toLowerCase(java.util.Locale.ROOT), cat + ":" + rar[i], byRarity[i]));
        }
        return new Dye(name, "fishing", false, s, color, "SC");
    }

    /** Dye de slayer : une source par tier, comptée sur les boss de ce tier ("tier:IV") de l'activité du slayer. */
    private static Dye slayer(String name, String activity, int color, double... tiers) {
        String[] roman = {"I", "II", "III", "IV", "V"};
        List<Source> s = new ArrayList<>();
        for (int i = 0; i < tiers.length; i++) s.add(new Source("Tier " + roman[i], "tier:" + roman[i], tiers[i]));
        return new Dye(name, activity, true, s, color, Lang.t("boss"));
    }

    /** Stat du joueur qui augmente la chance d'une dye. */
    public enum Stat { MAGIC_FIND, OVERBLOOM, NONE }

    /** Mobs : Magic Find. Cultures et pests : Overbloom (il a remplacé la Magic Find). Trésors, corpses, coffres, visiteurs, dés… : rien. */
    public static Stat stat(Dye d) {
        if (d.name().equals("Dung Dye") || d.name().equals("Wild Strawberry Dye")) return Stat.OVERBLOOM;
        return d.mobs() || d.name().equals("Pelt Dye") ? Stat.MAGIC_FIND : Stat.NONE; // Pelt : les animaux de Trevor sont des mobs
    }

    /** Pour ce dye : la Magic Find et le Looting ne jouent que sur les mobs (pas sur un trésor, un corpse, un coffre…). */
    public static double multiplier(Dye d, double mf, int looting, double dyeBonusPct, int vincent) {
        return d.mobs() ? multiplier(mf, looting, dyeBonusPct, vincent) : multiplier(stat(d) == Stat.MAGIC_FIND ? mf : 0, 0, dyeBonusPct, vincent);
    }

    public static double multiplier(double mf, int looting, double dyeBonusPct) {
        return multiplier(mf, looting, dyeBonusPct, 1);
    }

    /** vincent = ×1, ×2 ou ×3 selon le choix de Vincent pour l'année. */
    public static double multiplier(double mf, int looting, double dyeBonusPct, int vincent) {
        return (1 + looting * 0.15) * (1 + Math.max(0, mf) / 100.0) * (1 + Math.max(0, dyeBonusPct) / 100.0)
                * Math.max(1, vincent);
    }

    /**
     * @param sources sources à prendre en compte (toutes pour Diana, un seul tier pour un slayer)
     * @param totals  cumul de l'historique de l'activité (compteurs + temps actif)
     */
    public static Result compute(List<Source> sources, Session totals, double mult) {
        return compute(sources, totals, null, mult);
    }

    /** @param counts essais à prendre pour les chances (Bestiary, compteurs du chat), null = ceux des sessions */
    public static Result compute(List<Source> sources, Session totals, Map<String, Long> counts, double mult) {
        List<Line> lines = new ArrayList<>();
        double perHour = 0, logNone = 0, kills = 0, expectedDrops = 0;
        double hours = totals.activeMs > 0 ? totals.activeMs / 3_600_000.0 : 0;
        for (Source s : sources) {
            double p = Math.min(1.0, mult * bloom(s) / s.oneIn());
            long n = counts == null ? totals.get(s.counterKey()) : counts.getOrDefault(s.counterKey(), 0L);
            double kph = hours > 0 ? totals.get(s.counterKey()) / hours : 0;
            lines.add(new Line(s, p, n, kph));
            perHour += kph * p;
            logNone += n * Math.log1p(-Math.min(p, 0.999999));
            kills += n;
            expectedDrops += n * p;
        }
        double killsPerDye = expectedDrops > 0 ? kills / expectedDrops
                : sources.isEmpty() ? 0 : sources.get(0).oneIn() / (mult * bloom(sources.get(0))); // pas encore de kills : chance brute
        double expected = perHour > 0 ? 1 / perHour : Double.POSITIVE_INFINITY;
        return new Result(lines, perHour, killsPerDye, expected,
                perHour > 0 ? Math.log(2) / perHour : Double.POSITIVE_INFINITY,
                perHour > 0 ? Math.log(10) / perHour : Double.POSITIVE_INFINITY,
                1 - Math.exp(logNone));
    }

    /** MF moyenne vue dans les drops de ces sessions (pondérée par le nombre de drops), ou -1. */
    public static double averageMf(List<Session> sessions) {
        long sum = 0, count = 0;
        for (Session s : sessions) {
            for (Map.Entry<String, Long> e : s.mfSum.entrySet()) sum += e.getValue();
            for (long c : s.mfCount.values()) count += c;
        }
        return count == 0 ? -1 : sum / (double) count;
    }

    /** "3j 4h", "5h12", "47min". */
    public static String hoursText(double h) {
        if (Double.isInfinite(h) || Double.isNaN(h)) return "—";
        if (h >= 48) return String.format(java.util.Locale.ROOT, Lang.t("%dj %dh"), (long) (h / 24), Math.round(h % 24));
        if (h >= 1) return String.format(java.util.Locale.ROOT, "%dh%02d", (long) h, Math.round((h % 1) * 60) % 60);
        return Math.max(1, Math.round(h * 60)) + "min";
    }
}
