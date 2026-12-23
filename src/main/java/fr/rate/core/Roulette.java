package fr.rate.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * La roulette des drops de slayer : une bande d'objets du boss défile, ralentit et s'arrête sur l'objet obtenu.
 * Purement visuel : le drop est déjà connu (annoncé par le jeu), la bande est construite autour de lui.
 */
public final class Roulette {
    /** Temps pour revenir au centre de la case une fois arrêtée. */
    public static final long SETTLE_MS = 350;
    /** Case sous le repère au départ (il faut des cases à gauche pour remplir l'écran). */
    static final int FIRST = 6;
    /** Cases après l'objet gagné, visibles à droite à l'arrêt. */
    static final int AFTER = 6;

    /** Loot du vampire, absent des règles (Rate ne connaît pas encore son loot) : sert seulement à remplir la bande. */
    private static final List<String> RIFTSTALKER = List.of("Coven Seal", "Bubba Blister", "Fang-tastic Chocolate Chip", "Guardian Lucky Block",
            "McGrubber's Burger", "Luscious Healing Melon", "Unfanged Vampire Part", "Sangria Dye");

    public final List<String> strip;
    /** Position de l'objet obtenu dans la bande. */
    public final int win;
    /** Où le repère s'arrête (en cases) : dans la case gagnée, mais souvent tout près du bord. */
    public final double stop;
    public final long spinMs;

    private Roulette(List<String> strip, int win, double stop, long spinMs) {
        this.strip = strip;
        this.win = win;
        this.stop = stop;
        this.spinMs = spinMs;
    }

    /** Objets qui peuvent passer dans la roulette de ce boss : son loot connu, plus les bons drops déjà eus. */
    public static List<String> pool(RateConfig.Activity a, Session history, ToDoubleFunction<String> price) {
        Set<String> out = new LinkedHashSet<>();
        if (a != null) out.addAll(a.knownLoot);
        if (history != null) {
            for (String item : history.drops.keySet()) if (price.applyAsDouble(item) >= 100_000) out.add(item);
        }
        if (out.size() < 6) out.addAll(RIFTSTALKER);
        out.removeIf(i -> i.endsWith(" Dye")); // les dyes ont leur propre animation
        return new ArrayList<>(out);
    }

    /**
     * @param winner objet obtenu : la roulette s'arrête toujours dessus
     * @param spinMs durée du défilement
     */
    public static Roulette of(String winner, List<String> pool, ToDoubleFunction<String> price, long spinMs, Random r) {
        List<String> others = new ArrayList<>(new LinkedHashSet<>(pool));
        others.remove(winner);
        if (others.isEmpty()) others.add(winner);
        others.sort(Comparator.comparingDouble(price)); // du moins cher au plus cher
        int n = others.size(), turn = (int) Math.max(14, Math.round(spinMs * 0.0075)); // cases parcourues
        int win = FIRST + turn;

        List<String> strip = new ArrayList<>();
        for (int i = 0; i <= win + AFTER; i++) {
            if (i == win) {
                strip.add(winner);
                continue;
            }
            String prev = i == 0 ? "" : strip.get(i - 1), pick = null;
            for (int k = 0; k < 12 && (pick == null || pick.equals(prev)); k++) {
                double x = r.nextDouble();
                pick = others.get((int) (n * x * Math.sqrt(x))); // les objets courants passent plus souvent que les gros drops
            }
            strip.add(pick);
        }
        // Suspense : un gros drop juste à côté de la case gagnée, et le repère s'arrête près de ce bord.
        boolean after = r.nextBoolean();
        String big = others.get(n - 1 - r.nextInt(Math.min(3, n)));
        strip.set(after ? win + 1 : win - 1, big);
        if (n > 3) { // et un autre deux cases avant la fin
            String second = others.get(n - 1 - r.nextInt(Math.min(4, n)));
            int at = win - (after ? 2 : 3);
            if (!second.equals(strip.get(at - 1)) && !second.equals(strip.get(at + 1))) strip.set(at, second);
        }
        double edge = 0.22 + r.nextDouble() * 0.22;
        return new Roulette(strip, win, win + (after ? edge : -edge), spinMs);
    }

    /** Durée totale, retour au centre compris. */
    public long duration() {
        return spinMs + SETTLE_MS;
    }

    /** Position du repère (en cases) au temps {@code t} : vite au début, très lentement à la fin, puis recentrage. */
    public double position(long t) {
        if (t <= 0) return FIRST;
        if (t < spinMs) {
            double left = 1 - t / (double) spinMs;
            return FIRST + (stop - FIRST) * (1 - left * left * left);
        }
        double p = Math.min(1, (t - spinMs) / (double) SETTLE_MS);
        return stop + (win - stop) * (1 - (1 - p) * (1 - p));
    }

    /** Case sous le repère. */
    public int cell(long t) {
        return (int) Math.floor(position(t) + 0.5);
    }
}
