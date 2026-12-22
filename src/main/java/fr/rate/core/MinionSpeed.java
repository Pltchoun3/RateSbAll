package fr.rate.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Vitesse d'un minion et ses bonus, d'après le « Time Between Actions » affiché dans son menu (tous bonus compris).
 * <ul>
 *   <li>Minion classique : temps = base / (1 + carburant + tous les autres bonus).</li>
 *   <li>Inferno : temps = base / ((1 + autres bonus) × (1 + carburant)) — le carburant 10x/15x/20x multiplie (×11/×16/×21).
 *       Vérifié en jeu : Inferno VIII, Hypergolic, 10 Inferno, +40 % propres, +15 % d'île → 792 s devient 11.2 s.</li>
 * </ul>
 * Les bonus propres au minion (Mithril Infusion, Free Will, Flycatcher…) sont lus dans son menu ; ce qui reste vient de
 * l'île (balise, postcard, cristaux…). On garde ce total par minion, et on le réapplique si le tier, le carburant ou
 * le nombre d'Inferno change.
 */
public final class MinionSpeed {
    private MinionSpeed() {}

    /** Bonus d'île au-delà duquel la lecture est jugée fausse (ex. Inferno pas encore tous comptés). */
    static final double MAX_ISLAND = 60;

    /** Rising Celsius : +18 % par Inferno Minion de l'île, max +180 %. 0 pour les autres types. */
    public static double celsius(String type, int infernos) {
        return "INFERNO".equals(type) ? Math.min(180, 18.0 * Math.max(0, infernos)) : 0;
    }

    /** Temps entre deux actions. @param otherPct tous les bonus sauf le carburant et Rising Celsius */
    public static double seconds(double base, MinionFuel fuel, double celsiusPct, double otherPct) {
        double f = fuel == null ? 0 : fuel.speedPct();
        if (fuel != null && fuel.inferno()) return base / ((1 + f / 100) * (1 + (celsiusPct + otherPct) / 100));
        return base / (1 + (f + celsiusPct + otherPct) / 100);
    }

    /** Bonus (hors carburant et Rising Celsius) qui expliquent le temps affiché, ou -1 si inconnu. */
    public static double otherPct(double base, double shown, MinionFuel fuel, double celsiusPct, double ownPct) {
        if (base <= 0 || shown <= 0) return -1;
        double f = fuel == null ? 0 : fuel.speedPct();
        double total = fuel != null && fuel.inferno()
                ? (base / shown / (1 + f / 100) - 1) * 100 - celsiusPct
                : (base / shown - 1) * 100 - f - celsiusPct;
        return Math.max(ownPct, Math.min(total, ownPct + MAX_ISLAND));
    }

    public static double sum(Map<String, Double> bonuses) {
        double s = 0;
        if (bonuses != null) for (double v : bonuses.values()) s += v;
        return s;
    }

    /** Bonus d'île (balise, postcard…) : médiane de ce qui a été lu sur les minions de ce type, 0 si aucun. */
    public static double islandPct(String type, List<MinionBook.Minion> island) {
        List<Double> v = new ArrayList<>();
        for (MinionBook.Minion m : island) if (type.equals(m.type) && m.otherPct >= 0) v.add(Math.max(0, m.otherPct - sum(m.bonuses)));
        if (v.isEmpty()) return 0;
        Collections.sort(v);
        return v.get(v.size() / 2);
    }

    /** Bonus de ce minion : les siens s'ils ont été lus, sinon seulement ceux de l'île. */
    public static double otherPct(MinionBook.Minion m, List<MinionBook.Minion> island) {
        return m.otherPct >= 0 ? m.otherPct : islandPct(m.type, island);
    }

    /** Minions de ce type dont le menu n'a pas encore été ouvert (bonus inconnus). */
    public static int unread(String type, List<MinionBook.Minion> island) {
        int n = 0;
        for (MinionBook.Minion m : island) if (type.equals(m.type) && m.otherPct < 0) n++;
        return n;
    }
}
