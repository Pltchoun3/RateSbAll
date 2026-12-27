package fr.rate.core;

/** Décide si un drop mérite l'animation. */
public final class RareDrops {
    private RareDrops() {}

    public static boolean isRare(DropEvent e, RateConfig.Activity a, Prices prices) {
        if (a == null) return e.item().endsWith(" Dye"); // obtenue hors d'une activité suivie
        Boolean forced = prices.config() != null ? prices.config().itemAnimation.get(e.item()) : null;
        if (forced != null) return forced; // réglé à la main pour cet objet dans l'écran des prix
        RateConfig.AnimRule r = prices.config() != null ? prices.config().animRule(a) : null;
        if (r == null) { // sans config : réglages de l'activité
            r = new RateConfig.AnimRule();
            r.minValue = a.rareMinValue;
            r.rngesus = !a.rareKeywords.isEmpty();
        }
        if (!r.enabled) return false;
        if (e.item().endsWith(" Dye")) return true; // une dye se fête toujours, même si son prix est inconnu
        double value = Math.max(0, prices.price(e.item())) * e.qty();
        if (r.minValue > 0 && value >= r.minValue) return true;
        if (e.prefix().equals("SACKS") || !r.rngesus) return false;
        return e.prefix().contains("PRAY TO RNGESUS") || e.prefix().contains("RNGESUS INCARNATE");
    }

    /** L'animation se lancerait-elle pour un exemplaire de cet objet (réglage de l'objet, sinon seuil de valeur) ? */
    public static boolean wouldAnimate(String item, RateConfig.Activity a, Prices prices) {
        return isRare(new DropEvent(a == null ? "" : a.id, item, 1, -1, "", null), a, prices);
    }
}
