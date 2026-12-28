package fr.rate.core;

import java.util.List;
import java.util.Map;

/**
 * Coûts d'une session de slayer, retirés du profit : Extremely Real Shuriken lancés sur les boss
 * et prix des quêtes chez Maddox (moitié prix avec la perk « Slashed Pricing » d'Aatrox).
 */
public final class Costs {
    private Costs() {}

    public static final String SHURIKEN = "Extremely Real Shuriken";
    /** Compteur des shurikens vraiment lancés pendant la session (voir {@link ShurikenWatch}). */
    public static final String THROWN = "shurikens";
    /** Boss faits pendant que les shurikens étaient comptés. */
    public static final String COUNTED = "shurikenBosses";
    /** Quêtes payées à moitié prix, dans une somme de sessions (voir {@link #sum}). */
    static final String HALF = "halfQuests";
    private static final String[] TIERS = {"I", "II", "III", "IV", "V"};

    /** Prix des quêtes par tier (pièces), modifiables dans la config. */
    public static Map<String, long[]> defaultQuestCosts() {
        long[] base = {2_000, 7_500, 20_000, 50_000, 100_000};
        return new java.util.LinkedHashMap<>(Map.of(
                "revenant", base.clone(), "tarantula", base.clone(), "sven", base.clone(), "voidgloom", base.clone(),
                "inferno", new long[]{10_000, 25_000, 60_000, 150_000, 0},
                "riftstalker", new long[]{0, 0, 0, 0, 0}));
    }

    public record Breakdown(long shurikens, double shurikenCost, long quests, double questCost, long baits, double baitCost, long keys, double keyCost) {
        public Breakdown(long shurikens, double shurikenCost, long quests, double questCost, long baits, double baitCost) {
            this(shurikens, shurikenCost, quests, questCost, baits, baitCost, 0, 0);
        }

        public Breakdown(long shurikens, double shurikenCost, long quests, double questCost) {
            this(shurikens, shurikenCost, quests, questCost, 0, 0);
        }

        public double total() {
            return shurikenCost + questCost + baitCost + keyCost;
        }
    }

    /**
     * Coût des appâts d'une session de pêche.
     * Mesuré : compteurs "baitUsed:<nom>" (baisse réelle du stock du sac, pas un appât par lancer).
     * Estimé (anciennes sessions, ou aperçu d'appât absent) : compteurs "bait:<nom>", un par lancer moins la préservation.
     */
    private static Breakdown fishing(Session s, RateConfig cfg, Prices prices) {
        long sh = s.get(THROWN);
        double shCost = sh * shurikenPrice(cfg, prices);
        if (!cfg.fishingCosts.enabled) return new Breakdown(sh, shCost, 0, 0);
        double keep = 1 - Math.max(0, Math.min(100, cfg.fishingCosts.preservation)) / 100.0;
        long n = 0;
        double cost = 0;
        for (Map.Entry<String, Long> e : s.counters.entrySet()) {
            if (e.getKey().startsWith("baitUsed:")) {
                long used = e.getValue();
                n += used;
                double p = prices == null ? -1 : prices.price(e.getKey().substring(9));
                if (p > 0) cost += used * p;
                continue;
            }
            if (!e.getKey().startsWith("bait:")) continue;
            String bait = e.getKey().substring(5);
            if (bait.equals("none")) continue; // lancer sans appât
            if (bait.equals("?")) bait = cfg.fishingCosts.defaultBait;
            if (bait == null || bait.isEmpty() || bait.equals("Aucun")) continue;
            double used = e.getValue() * keep;
            n += Math.round(used);
            double p = prices == null ? -1 : prices.price(bait);
            if (p > 0) cost += used * p;
        }
        return new Breakdown(sh, shCost, 0, 0, n, cost);
    }

    /** Appâts vraiment consommés (mesurés sur le stock du sac). */
    public static long baitsUsed(Session s) {
        long n = 0;
        for (Map.Entry<String, Long> e : s.counters.entrySet()) if (e.getKey().startsWith("baitUsed:")) n += e.getValue();
        return n;
    }

    /** Prix d'un shuriken : manuel si saisi, sinon 2 Sun Gecko Essence (16 shurikens = 32 essences chez Oruo). */
    public static double shurikenPrice(RateConfig cfg, Prices prices) {
        if (cfg.slayerCosts.shurikenPrice >= 0) return cfg.slayerCosts.shurikenPrice;
        double p = prices == null ? -1 : prices.price(SHURIKEN);
        if (p > 0) return p;
        double ess = prices == null ? -1 : prices.price("Sun Gecko Essence");
        return ess > 0 ? 2 * ess : 0;
    }

    public static long questCost(RateConfig cfg, String activity, String tier) {
        long[] t = cfg.questCosts.get(activity);
        int i = java.util.Arrays.asList(TIERS).indexOf(tier);
        if (t == null || i < 0 || i >= t.length) return 0;
        return t[i];
    }

    /** Quêtes payées. Un boss mis en cocon revient une 2e fois sans nouvelle quête : il y a plus de boss que de quêtes. */
    static long paid(Session s) {
        long quests = s.get("quests"), bosses = s.get("bosses");
        return quests * 2 >= bosses ? quests : bosses; // presque aucune quête vue : on prend les boss
    }

    /** Quêtes à moitié prix : le maire enregistré avec la session le dit ; sans maire connu, c'est le réglage. */
    static long half(Session s, RateConfig cfg) {
        Long summed = s.counters.get(HALF);
        if (summed != null) return summed;
        if (s.perks == null || s.perks.isEmpty()) return cfg != null && cfg.slayerCosts.aatrox ? paid(s) : 0;
        return slashed(s) ? paid(s) : 0;
    }

    private static boolean slashed(Session s) {
        return s.perks != null && s.perks.stream().anyMatch(p -> p.toLowerCase(java.util.Locale.ROOT).startsWith("slashed pricing"));
    }

    /** Pour une somme de sessions : garde les quêtes à moitié prix, puisque la somme n'a plus de maire. */
    static void sum(List<Session> sessions, Session total, RateConfig cfg) {
        if (sessions.stream().noneMatch(s -> s.counters.containsKey(HALF) || slashed(s))) return;
        long n = 0;
        for (Session s : sessions) n += half(s, cfg);
        total.counters.put(HALF, n);
    }

    public static Breakdown of(Session s, RateConfig cfg, Prices prices) {
        RateConfig.Activity a = cfg == null ? null : cfg.activity(s.activity);
        if (a != null && "fishing".equals(a.group)) return fishing(s, cfg, prices);
        if (a == null) return new Breakdown(0, 0, 0, 0);
        if (Mining.is(a)) { // clés des corpses et scraps des fossiles
            double[] k = Mining.spent(s, prices, null);
            return new Breakdown(0, 0, 0, 0, 0, 0, (long) k[0], k[1]);
        }
        if (!"slayer".equals(a.group)) return new Breakdown(s.get(THROWN), s.get(THROWN) * shurikenPrice(cfg, prices), 0, 0); // Diana
        long bosses = s.get("bosses");
        // comptés en jeu, plus une estimation pour les boss des sessions d'avant ce compteur
        long guessed = Math.max(0, bosses - s.get(COUNTED));
        long shurikens = s.get(THROWN) + Math.round(guessed * cfg.slayerCosts.shurikensPerBoss);
        double shurikenCost = shurikens * shurikenPrice(cfg, prices);
        double questCost = 0;
        long quests = 0;
        if (cfg.slayerCosts.questCost) {
            long tiered = 0;
            double sum = 0;
            for (String t : TIERS) {
                long n = s.get("tier:" + t);
                tiered += n;
                sum += n * questCost(cfg, a.id, t);
            }
            quests = paid(s);
            if (tiered > 0) questCost = sum / tiered * (quests - half(s, cfg) / 2.0); // quêtes ratées : au coût moyen des tiers faits
        }
        return new Breakdown(shurikens, shurikenCost, quests, questCost);
    }
}
