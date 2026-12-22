package fr.rate.core;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Consommation réelle d'appâts, d'après le stock du sac d'appâts.
 * Hypixel montre l'appât actif dans le slot 9 de la hotbar quand on tient une canne, avec une ligne
 * « Bait Remaining: 1,234 » (total du Bait Sack / Fishing Bag). Quand ce nombre baisse, c'est un appât consommé.
 * Un lancer ne consomme pas toujours (préservation, Caster, Bait Ring…) : seule la baisse du stock compte.
 * <ul>
 *   <li>+1 juste après une baisse = appât remboursé (lancer annulé) : on garde l'ancienne référence, rien n'est compté en trop.</li>
 *   <li>Hausse plus grande = recharge du sac : nouvelle référence.</li>
 *   <li>Grosse baisse d'un coup ou menu ouvert = appâts déplacés à la main : pas compté.</li>
 * </ul>
 */
public final class BaitStock {
    private static final Pattern REMAINING = Pattern.compile("(?i)bait remaining\\s*:\\s*([\\d,]+)");
    /** Baisse maximale comptée entre deux lectures (une par seconde) ; au-delà, l'utilisateur a déplacé des appâts. */
    static final int MAX_STEP = 3;

    private String name;
    private long remaining = -1;
    private long seenAt;

    /** Nombre de la ligne « Bait Remaining: N » de l'aperçu, -1 si absente. */
    public static long parseRemaining(List<String> lore) {
        if (lore == null) return -1;
        for (String l : lore) {
            Matcher m = REMAINING.matcher(Tracker.clean(l));
            if (m.find()) {
                try {
                    return Long.parseLong(m.group(1).replace(",", ""));
                } catch (NumberFormatException e) {
                    return -1;
                }
            }
        }
        return -1;
    }

    /**
     * Nouvelle lecture du stock.
     * @param menuOpen un menu est ouvert (sac, Fishing Bag…) : la baisse vient de l'utilisateur, pas d'un lancer
     * @return appâts consommés depuis la lecture précédente
     */
    public synchronized int update(String bait, long rem, boolean menuOpen, long now) {
        if (bait == null || rem < 0) return 0;
        seenAt = now;
        if (!bait.equals(name) || remaining < 0) {
            name = bait;
            remaining = rem;
            return 0;
        }
        if (rem == remaining + 1) return 0; // remboursement : la référence reste sur la valeur basse
        if (rem > remaining) { // recharge du sac
            remaining = rem;
            return 0;
        }
        long d = remaining - rem;
        remaining = rem;
        if (menuOpen || d > MAX_STEP) return 0;
        return (int) d;
    }

    /** Le stock a été lu il y a moins de 5 s : la consommation est mesurée (pas d'estimation par lancer). */
    public synchronized boolean active(long now) {
        return remaining >= 0 && now - seenAt < 5_000;
    }

    public synchronized String name() {
        return name;
    }

    public synchronized long remaining() {
        return remaining;
    }
}
