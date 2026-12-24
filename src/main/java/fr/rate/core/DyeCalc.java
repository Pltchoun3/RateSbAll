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
    public record Dye(String name, String activity, boolean exclusiveSources, List<Source> sources, int color) {}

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
                new Source("King Minos", "mob:King Minos", 10_000)), 0x6F6F0C));
        // Couleurs : codes hex du wiki.
        // Pêche : activité "fishing" = tous les lieux de pêche. Chance selon la rareté de la sea creature (wiki, page Dyes).
        out.add(fishing("Aquamarine Dye", "aq", 0x7FFFD4, 10_000_000, 5_000_000, 2_500_000, 500_000, 50_000, 25_000));
        out.add(fishing("Carmine Dye", "mag", 0x960018, 10_000_000, 5_000_000, 2_500_000, 500_000, 50_000, 25_000));
        out.add(fishing("Iceberg Dye", "ice", 0x71A6D2, 2_500_000, 1_000_000, 500_000, 100_000, 25_000, 10_000));
        // Spooky Festival : chances des pages Scarecrow, Nightmare, Werewolf, Phantom Fisher et Grim Reaper.
        out.add(fishing("Midnight Dye", "mid", 0x50216C, 1_000_000, 1_000_000, 1_000_000, 100_000, 50_000, 10_000));
        out.add(new Dye("Treasure Dye", "fishing", false, List.of(
                new Source("Good Catch", "treasure:GOOD", 1_000_000),
                new Source("Great Catch", "treasure:GREAT", 100_000),
                new Source("Outstanding Catch", "treasure:OUTSTANDING", 10_000)), 0xFCD12A));
        out.add(slayer("Matcha Dye", "revenant", 0x74A12E, 2_500_000, 1_000_000, 500_000, 250_000, 100_000));
        out.add(slayer("Brick Red Dye", "tarantula", 0xCB4154, 2_500_000, 1_000_000, 500_000, 250_000, 100_000));
        out.add(slayer("Celeste Dye", "sven", 0xB2FFFF, 2_500_000, 1_000_000, 500_000, 250_000));
        out.add(slayer("Byzantium Dye", "voidgloom", 0x702963, 2_500_000, 1_000_000, 500_000, 250_000));
        out.add(slayer("Flame Dye", "inferno", 0xE25822, 2_500_000, 1_000_000, 500_000, 250_000));
        return out;
    }

    /** Dye de pêche : une source par rareté de sea creature ("aq:EPIC"…). */
    private static Dye fishing(String name, String cat, int color, double... byRarity) {
        String[] rar = {"COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC"};
        List<Source> s = new ArrayList<>();
        for (int i = 0; i < byRarity.length; i++) {
            s.add(new Source(rar[i].charAt(0) + rar[i].substring(1).toLowerCase(java.util.Locale.ROOT), cat + ":" + rar[i], byRarity[i]));
        }
        return new Dye(name, "fishing", false, s, color);
    }

    /** Dye de slayer : une source par tier, comptée sur les boss de ce tier ("tier:IV") de l'activité du slayer. */
    private static Dye slayer(String name, String activity, int color, double... tiers) {
        String[] roman = {"I", "II", "III", "IV", "V"};
        List<Source> s = new ArrayList<>();
        for (int i = 0; i < tiers.length; i++) s.add(new Source("Tier " + roman[i], "tier:" + roman[i], tiers[i]));
        return new Dye(name, activity, true, s, color);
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
        List<Line> lines = new ArrayList<>();
        double perHour = 0, logNone = 0, kills = 0, expectedDrops = 0;
        double hours = totals.activeMs > 0 ? totals.activeMs / 3_600_000.0 : 0;
        for (Source s : sources) {
            double p = Math.min(1.0, mult / s.oneIn());
            long n = totals.get(s.counterKey());
            double kph = hours > 0 ? n / hours : 0;
            lines.add(new Line(s, p, n, kph));
            perHour += kph * p;
            logNone += n * Math.log1p(-Math.min(p, 0.999999));
            kills += n;
            expectedDrops += n * p;
        }
        double killsPerDye = expectedDrops > 0 ? kills / expectedDrops
                : sources.isEmpty() ? 0 : sources.get(0).oneIn() / mult; // pas encore de kills : chance brute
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
