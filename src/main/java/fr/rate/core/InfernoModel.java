package fr.rate.core;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * Rendement théorique d'un Inferno Minion (wiki Hypixel SkyBlock) :
 * <ul>
 *   <li>temps entre actions = base / ((1 + bonus) × (1 + carburant)) : le carburant 10x/15x/20x multiplie par 11/16/21 ;
 *       bonus = Rising Celsius (+18 % par Inferno Minion de l'île, max +180 %) + ceux du minion et de l'île ({@link MinionSpeed}) ;</li>
 *   <li>une récolte toutes les 2 actions, 1 Crude Gabagool par récolte ; avec carburant, 4/5 des récoltes donnent
 *       le distillat (quantité indiquée sur le carburant) ;</li>
 *   <li>carburant Hypergolic : Chili Pepper 1/136, Inferno Vertex 1/5 950, Inferno Apex 1/1 309 091 (2 à partir du tier X),
 *       Reaper Pepper 1/458 192, Gabagool the Fish 1/3 927 273 par récolte ; +30 % avec les Capsaicin Eyedrops ;
 *       chaque carburant Hypergolic usé laisse un Hypergolic Ionized Ceramics.</li>
 * </ul>
 */
public final class InfernoModel {
    private InfernoModel() {}

    public static final String GABAGOOL = "Crude Gabagool";
    /** Ce que donne le Super Compactor 3000 : 192 Crude Gabagool. */
    public static final String COMPACTED = "Very Crude Gabagool";
    public static final int PER_COMPACTED = 192;
    public static final Map<String, Double> RARES = new LinkedHashMap<>();
    static {
        RARES.put("Chili Pepper", 1 / 136.0);
        RARES.put("Inferno Vertex", 1 / 5_950.0);
        RARES.put("Inferno Apex", 1 / 1_309_091.0);
        RARES.put("Reaper Pepper", 1 / 458_192.0);
        RARES.put("Gabagool the Fish", 1 / 3_927_273.0);
    }
    public static final String EYEDROPS = "Capsaicin Eyedrops", EYEDROPS_ID = "CAPSAICIN_EYEDROPS_NO_CHARGES";

    /** Les Eyedrops n'agissent que sur le carburant Hypergolic. @param fuelKey clé du carburant ({@link MinionFuel#infernoKey}) */
    public static boolean usesEyedrops(String fuelKey, boolean on) {
        return on && fuelKey != null && fuelKey.contains("Hypergolic");
    }

    public static final String CERAMICS = "Hypergolic Ionized Ceramics";

    /**
     * @param seconds       temps réel entre deux actions
     * @param celsiusPct    Rising Celsius (+%)
     * @param otherPct      autres bonus (+%), hors carburant
     * @param itemsPerDay   objets attendus par jour (moyenne)
     * @param storedPerDay  place prise par jour dans le stockage (après le Super Compactor)
     */
    public record Result(double seconds, double celsiusPct, double otherPct, double harvestsPerDay, Map<String, Double> itemsPerDay,
                         double storedPerDay, double valuePerDay, double fuelPerDay, double netPerDay) {}

    /**
     * @param baseSeconds  temps entre actions du tier sans bonus
     * @param fuel         carburant (null = aucun)
     * @param infernoCount nombre d'Inferno Minions sur l'île (Rising Celsius)
     * @param extraPct     autres bonus de vitesse (+%) : ceux du minion et de l'île
     * @param compactor    Super Compactor 3000 posé
     * @param fuelPrice    prix d'un carburant (ton prix d'achat ou de craft)
     */
    public static Result compute(int tier, double baseSeconds, MinionFuel fuel, int infernoCount, double extraPct,
                                 boolean eyedrops, boolean compactor, ToDoubleFunction<String> price, double fuelPrice) {
        double celsius = MinionSpeed.celsius("INFERNO", infernoCount);
        double sec = MinionSpeed.seconds(baseSeconds, fuel, celsius, extraPct);
        double harvests = sec > 0 ? 86_400 / (2 * sec) : 0;

        Map<String, Double> items = new LinkedHashMap<>();
        if (fuel != null && fuel.inferno()) {
            items.merge(GABAGOOL, harvests * 0.2, Double::sum);
            items.merge(fuel.specialty(), harvests * 0.8 * Math.max(1, fuel.specialtyAmount()), Double::sum);
            if (fuel.hypergolic()) {
                double boost = eyedrops ? 1.3 : 1.0;
                for (Map.Entry<String, Double> r : RARES.entrySet()) {
                    double n = harvests * r.getValue() * boost;
                    if (r.getKey().equals("Inferno Apex") && tier >= 10) n *= 2; // Apex Minion
                    items.put(r.getKey(), n);
                }
                items.put(CERAMICS, fuel.durationH() > 0 ? 24 / fuel.durationH() : 1);
            }
        } else {
            items.put(GABAGOOL, harvests);
        }
        double stored = 0;
        for (Map.Entry<String, Double> e : items.entrySet()) {
            boolean raw = e.getKey().equals(GABAGOOL) || (fuel != null && e.getKey().equals(fuel.specialty()));
            stored += compactor && raw ? e.getValue() / (e.getKey().equals(GABAGOOL) ? PER_COMPACTED : 160) : e.getValue();
        }
        if (compactor && price.applyAsDouble(COMPACTED) > 0) { // vendu sous sa forme compactée
            Map<String, Double> packed = new LinkedHashMap<>();
            for (Map.Entry<String, Double> e : items.entrySet()) {
                if (e.getKey().equals(GABAGOOL)) packed.put(COMPACTED, e.getValue() / PER_COMPACTED);
                else packed.put(e.getKey(), e.getValue());
            }
            items = packed;
        }
        double value = 0;
        for (Map.Entry<String, Double> e : items.entrySet()) value += e.getValue() * Math.max(0, price.applyAsDouble(e.getKey()));
        double fuelDay = fuel != null && fuel.durationH() > 0 ? Math.max(0, fuelPrice) * 24 / fuel.durationH() : 0;
        return new Result(sec, celsius, extraPct, harvests, items, stored, value, fuelDay, value - fuelDay);
    }
}
