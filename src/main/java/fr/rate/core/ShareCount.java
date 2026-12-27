package fr.rate.core;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Combien de joueurs ont le lootshare d'un mob. Le jeu ne donne pas les dégâts des autres : un joueur compte dès qu'on l'a vu
 * frapper ou viser ce mob, et tant qu'il reste à moins de 30 blocs. Pour toi, c'est le vrai calcul de {@link LootShare}.
 * Celui qui a pêché le mob compte aussi (son loot est à lui). Une capacité au clic droit ne montre aucun geste chez les autres :
 * quand le mob perd de la vie sans coup visible, elle est donnée au joueur armé le mieux placé.
 */
public final class ShareCount {
    /** Portée d'une capacité de zone, et d'un tir bien visé. */
    private static final double ZONE = 12, SHOT = 40, AIM = 0.94;
    private final Map<Integer, Map<Object, String>> hitters = new HashMap<>();

    /** Un joueur qui agit à cette distance, avec ce viseur (1 = plein centre), touche-t-il sans doute ce mob ? */
    public static boolean hits(double distance, double aim) {
        return distance <= ZONE || distance <= SHOT && aim >= AIM;
    }

    /** @param how comment on le sait (« coup », « pêché », « PV »…), pour le journal */
    public void hit(int mob, Object player, String how) {
        hitters.computeIfAbsent(mob, k -> new HashMap<>()).putIfAbsent(player, how);
    }

    public String how(int mob, Object player) {
        return hitters.getOrDefault(mob, Map.of()).get(player);
    }

    /** Joueur qui a pu causer une perte de PV. @param score plus petit = mieux placé */
    public record Suspect(Object player, double score) {}

    /**
     * Le mob a perdu des PV que personne n'a visiblement causés : on les donne aux joueurs armés les mieux placés, un par coup.
     * Ceux qui sont déjà comptés passent d'abord : c'est sans doute encore eux.
     */
    public void blame(int mob, List<Suspect> suspects, int hits) {
        Map<Object, String> known = hitters.getOrDefault(mob, Map.of());
        int left = hits;
        for (Suspect s : suspects) if (known.containsKey(s.player())) left--;
        List<Suspect> rest = new java.util.ArrayList<>(suspects);
        rest.removeIf(s -> known.containsKey(s.player()));
        rest.sort(java.util.Comparator.comparingDouble(Suspect::score));
        for (int i = 0; i < Math.min(left, rest.size()); i++) hit(mob, rest.get(i).player(), "PV");
    }

    /** @param near joueurs (sauf toi) à moins de 30 blocs du mob */
    public int count(int mob, Set<?> near) {
        int n = 0;
        for (Object p : hitters.getOrDefault(mob, Map.of()).keySet()) if (near.contains(p)) n++;
        return n;
    }

    /** Oublie les mobs disparus. */
    public void keep(Set<Integer> mobs) {
        hitters.keySet().retainAll(mobs);
    }

    /** « 3/5 LS » : 3 joueurs l'ont, sur 5 à portée. null s'il n'y a que toi. */
    public static String label(int have, int near) {
        return near < 2 ? null : " §8[" + (have >= near ? "§a" : have == 0 ? "§c" : "§e") + have + "§7/" + near + " LS§8]";
    }
}
