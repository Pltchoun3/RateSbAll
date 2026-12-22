package fr.rate.core;

import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Profit par jour d'un minion, pour les HUD : modèle théorique pour les Inferno Minions (valeur attendue,
 * les objets rares sont trop rares pour être mesurés vite), rendement mesuré pour les autres types.
 */
public final class MinionEstimate {
    private MinionEstimate() {}

    /** @param measured true = mesuré sur tes visites, false = calcul théorique */
    public record Est(double valuePerDay, double fuelPerDay, double netPerDay, double itemsPerDay, boolean measured) {}

    /** Carburant d'un Inferno Minion : le sien, sinon celui de tes autres Inferno Minions. */
    public static MinionFuel infernoFuel(MinionBook.Minion m, List<MinionBook.Minion> island) {
        MinionFuel f = m.fuel();
        if (f != null) return f;
        for (MinionBook.Minion o : island) if ("INFERNO".equals(o.type) && o.fuel() != null) return o.fuel();
        return null;
    }

    public static InfernoModel.Result inferno(MinionBook.Minion m, List<MinionBook.Minion> island, RateConfig cfg,
                                              ToDoubleFunction<String> price, ToDoubleFunction<String> fuelPrice) {
        MinionData.Type t = MinionData.type("INFERNO");
        MinionData.Tier tier = t == null ? null : t.tier(Math.max(1, m.tier));
        if (tier == null) return null;
        int count = 0;
        for (MinionBook.Minion o : island) if ("INFERNO".equals(o.type)) count++;
        MinionFuel f = infernoFuel(m, island);
        return InfernoModel.compute(m.tier, tier.seconds(), f, count, MinionSpeed.otherPct(m, island), cfg.minionEyedrops, m.compactor, price,
                f == null ? 0 : fuelPrice.applyAsDouble(f.key()));
    }

    /** Estimation pour un minion, ou null si son type n'a pas encore assez de mesures. */
    public static Est of(MinionBook.Minion m, List<MinionBook.Minion> island, MinionBook.Rates measured, RateConfig cfg,
                         ToDoubleFunction<String> price, ToDoubleFunction<String> fuelPrice) {
        if ("INFERNO".equals(m.type)) {
            InfernoModel.Result r = inferno(m, island, cfg, price, fuelPrice);
            if (r != null) {
                return new Est(r.valuePerDay(), r.fuelPerDay(), r.netPerDay(), r.storedPerDay(), false);
            }
        }
        if (measured != null && measured.enough()) {
            double items = 0;
            for (double v : measured.perDay().values()) items += v;
            return new Est(measured.valuePerDay() + measured.coinsPerDay(), measured.fuelPerDay(), measured.netPerDay(), items, true);
        }
        return null;
    }

    /** Net par jour de tous les minions de ce type sur l'île, chacun avec son tier et son carburant. */
    public static double islandNet(String type, List<MinionBook.Minion> island, MinionBook.Rates measured, RateConfig cfg,
                                   ToDoubleFunction<String> price, ToDoubleFunction<String> fuelPrice) {
        double sum = 0;
        for (MinionBook.Minion m : island) {
            if (!type.equals(m.type)) continue;
            Est e = of(m, island, measured, cfg, price, fuelPrice);
            if (e != null) sum += e.netPerDay();
        }
        return sum;
    }

    /** « VIII ×1 · VI ×9 » : nombre de minions par tier, du plus haut au plus bas. */
    public static String tiers(java.util.Map<Integer, Integer> byTier) {
        StringBuilder sb = new StringBuilder();
        java.util.List<Integer> keys = new java.util.ArrayList<>(byTier.keySet());
        keys.sort(java.util.Comparator.reverseOrder());
        for (int t : keys) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(MinionData.roman(t)).append(" ×").append(byTier.get(t));
        }
        return sb.toString();
    }

    /**
     * Heures avant que le stockage soit plein (minion + son coffre), d'après ta dernière visite et la production par jour.
     * @return heures restantes (0 = sans doute plein), ou -1 si inconnu
     */
    public static double hoursToFull(MinionBook.Minion m, double itemsPerDay, long now) {
        if (m.lastClose <= 0 || m.maxStorage <= 0 || itemsPerDay <= 0) return -1;
        // place libre du minion + celle de son coffre de stockage (contenu vu à la dernière ouverture)
        double free = Math.max(0, m.maxStorage - m.stored());
        if (m.chestSlots > 0) free += Math.max(0, m.chestSlots * 64L - m.chestStored());
        double since = (now - m.lastClose) / 3_600_000.0;
        return Math.max(0, free / (itemsPerDay / 24.0) - since);
    }
}
