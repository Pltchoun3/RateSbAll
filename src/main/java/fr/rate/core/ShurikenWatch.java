package fr.rate.core;

/**
 * Compte les Extremely Real Shuriken vraiment lancés : la baisse de ta pile, hors menu. Un shuriken rangé, vendu ou
 * absent parce que l'inventaire se recharge (changement de lobby) n'est pas un lancer.
 */
public final class ShurikenWatch {
    /** Recharge d'une seconde entre deux lancers : une plus grosse baisse d'un coup n'est pas un lancer. */
    private static final int MAX_STEP = 3;
    /** Inventaire pas encore rechargé en arrivant quelque part. */
    private static final long LOAD_MS = 4_000;
    private Object world;
    private long since;
    private int last = -1;

    /**
     * @param count shurikens dans l'inventaire
     * @param empty l'inventaire est entièrement vide : pas encore chargé
     * @param menu  un écran d'inventaire est ouvert
     * @return nombre lancé depuis le dernier appel
     */
    public int update(int count, boolean empty, boolean menu, Object level, long now) {
        if (level != world) {
            world = level;
            since = now;
        }
        if (empty || menu || now - since < LOAD_MS) {
            last = -1;
            return 0;
        }
        int used = last - count;
        boolean known = last >= 0;
        last = count;
        return known && used > 0 && used <= MAX_STEP ? used : 0;
    }
}
