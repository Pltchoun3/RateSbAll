package fr.rate.core;

import java.util.Map;

/**
 * Vrai profit : ce que rapporte la Box of Whale Bait quand la session a déjà donné tout ce qu'il faut pour la fabriquer.
 * 1 Glistening Scale + 1 Enchanted Raw Cod (ou 160 Raw Cod) + 1 Hydra Heart = 1 boîte, qui s'ouvre en 160 Whale Bait.
 * On garde le plus cher des deux : la boîte, ou ses 160 appâts, en ordre de vente au Bazaar.
 */
public final class BaitCraft {
    private BaitCraft() {}

    public static final String BOX = "Box of Whale Bait", BAIT = "Whale Bait";
    public static final int BAITS = 160;
    private static final String SCALE = "Glistening Scale", COD = "Enchanted Raw Cod", RAW_COD = "Raw Cod", HEART = "Hydra Heart", HEAD = "Water Hydra Head";
    private static final int RAW_PER_COD = 160;

    /**
     * @param boxes  boîtes fabricables avec les drops
     * @param asBox  true : vendre la boîte, false : l'ouvrir et vendre les 160 appâts
     * @param value  ce que rapportent toutes ces boîtes, vendues de la meilleure façon
     * @param used   quantité de chaque ingrédient qui part dans le craft
     * @param parts  ce que rapporteraient les ingrédients vendus tels quels
     */
    public record Craft(long boxes, boolean asBox, double value, double parts, double boxPrice, double baitsPrice, Map<String, Long> used) {
        /** Ce que le craft ajoute au profit ; 0 s'il vaut mieux vendre les ingrédients. */
        public double bonus() {
            return Math.max(0, value - parts);
        }

        public boolean worth() {
            return value > parts;
        }
    }

    /** Ordre de vente au Bazaar, sauf si l'utilisateur a saisi son propre prix. */
    private static double sellOffer(Prices prices, String item) {
        Prices.Source src = prices.sourceFor(item) == Prices.Source.MANUAL ? Prices.Source.MANUAL : Prices.Source.BAZAAR_OFFER;
        return Math.max(0, prices.quote(item, src).price());
    }

    /** Boîtes fabricables avec ces drops. */
    public static long possible(Map<String, Long> drops) {
        long scale = drops.getOrDefault(SCALE, 0L), heart = drops.getOrDefault(HEART, 0L);
        if (scale <= 0 || heart <= 0) return 0;
        long cod = Math.max(0, drops.getOrDefault(COD, 0L)), raw = Math.max(0, drops.getOrDefault(RAW_COD, 0L));
        return Math.min(Math.min(scale, heart), cod + raw / RAW_PER_COD);
    }

    /**
     * Profit par heure d'une session en vendant ses Whale Box (ou leurs 160 appâts) à la place des ingrédients.
     * @param sold   sans rien crafter : tous les ingrédients vendus tels quels
     * @param noHead la même chose sans compter les Water Hydra Head, un coup de chance qui fausse la moyenne
     */
    public record Hourly(long boxes, double sold, double profit, double noHead, long heads) {}

    /** null si la session n'a pas de quoi fabriquer une boîte et n'a pas eu de Water Hydra Head. */
    public static Hourly hourly(Session s, Prices prices) {
        Craft c = craft(s.drops, prices);
        long heads = s.drops.getOrDefault(HEAD, 0L);
        if (c == null && heads == 0) return null;
        double sold = Stats.profit(s, prices) - bonus(s.drops, prices); // les deux chiffres ne dépendent pas de l'option « Whale Box »
        double profit = c == null ? sold : sold + c.value() - c.parts();
        double head = heads * Math.max(0, prices.price(HEAD));
        return new Hourly(c == null ? 0 : c.boxes(), sold / s.hours(), profit / s.hours(), (profit - head) / s.hours(), heads);
    }

    /** null si une boîte complète n'est pas fabricable, si l'option est coupée ou si les prix manquent. */
    public static Craft of(Map<String, Long> drops, Prices prices) {
        return prices == null || prices.config() == null || !prices.config().whaleBoxCraft ? null : craft(drops, prices);
    }

    private static Craft craft(Map<String, Long> drops, Prices prices) {
        long boxes = possible(drops), cod = Math.max(0, drops.getOrDefault(COD, 0L));
        if (boxes <= 0) return null;
        double box = sellOffer(prices, BOX), baits = sellOffer(prices, BAIT) * BAITS;
        if (box <= 0 && baits <= 0) return null;
        long usedCod = Math.min(cod, boxes);
        double parts = boxes * (Math.max(0, prices.price(SCALE)) + Math.max(0, prices.price(HEART)))
                + usedCod * Math.max(0, prices.price(COD)) + (boxes - usedCod) * RAW_PER_COD * Math.max(0, prices.price(RAW_COD));
        return new Craft(boxes, box >= baits, boxes * Math.max(box, baits), parts, box, baits,
                Map.of(SCALE, boxes, HEART, boxes, COD, usedCod, RAW_COD, (boxes - usedCod) * RAW_PER_COD));
    }

    public static double bonus(Map<String, Long> drops, Prices prices) {
        Craft c = of(drops, prices);
        return c == null ? 0 : c.bonus();
    }
}
